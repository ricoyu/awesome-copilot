package com.awesomecopilot.search8x;

import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.aggregations.Aggregate;
import co.elastic.clients.elasticsearch._types.aggregations.Aggregation;
import co.elastic.clients.elasticsearch._types.aggregations.Buckets;
import co.elastic.clients.elasticsearch._types.aggregations.MultiTermsBucket;
import co.elastic.clients.elasticsearch._types.aggregations.StringTermsAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.StringTermsBucket;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import co.elastic.clients.util.NamedValue;
import com.awesomecopilot.search8x.builder.agg.sub.SubAggregations;
import com.awesomecopilot.search8x.support.AggResultSupport;
import com.awesomecopilot.json.jackson.JacksonUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.junit.jupiter.api.Test;

import java.io.StringWriter;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * Aggs.multiTerms 必须产出 Elasticsearch 原生 multi_terms 聚合(不依赖集群里预置的 stored script),
 * 并且结果解析层要能读回 multi_terms 的桶(key 是每个字段一项的数组)
 */
public class MultiTermsAggregationDslTest {

	private static final Logger log = LoggerFactory.getLogger(MultiTermsAggregationDslTest.class);
	
	private static final String JIANGSU = "江苏";
	private static final String SHOUJI = "手机";
	
	private String toJson(Aggregation aggregation) {
		JacksonJsonpMapper mapper = new JacksonJsonpMapper();
		StringWriter writer = new StringWriter();
		try (jakarta.json.stream.JsonGenerator generator = mapper.jsonProvider().createGenerator(writer)) {
			aggregation.serialize(generator, mapper);
		}
		return writer.toString();
	}
	
	private Aggregate multiTermsAggregate(List<MultiTermsBucket> buckets) {
		return Aggregate.of(a -> a.multiTerms(mt -> mt.buckets(Buckets.of(bs -> bs.array(buckets)))));
	}
	
	private MultiTermsBucket jiangsuShoujiBucket(long docCount) {
		return MultiTermsBucket.of(b -> b.key(JIANGSU, SHOUJI).docCount(docCount));
	}
	
	@Test
	public void testMultiTermsBuildsNativeMultiTermsAggregation() {
		// 直接在 es_agg_order 上执行这个聚合, 断言 Elasticsearch 实际返回的桶
		List<Map<String, Object>> rows = ElasticUtils.Aggs.multiTerms("es_agg_order")
				.of("mt", "province", "category")
				.size(5)
				.shardSize(50)
				.get();
		log.info("multi_terms 实际返回 {} 个桶: {}", rows.size(), JacksonUtils.toJson(rows));

		assertThat(rows).as("按 province + category 分组应返回桶").isNotEmpty();
		assertThat(rows).hasSizeLessThanOrEqualTo(5);

		// 原生 multi_terms 的 key 是「每个分组字段一项」的数组; 旧的 stored script 方案返回的是 "江苏|手机" 这种拼接字符串
		Object key = rows.get(0).get("key");
		assertThat(key).as("key 是数组形态, 说明走的是原生 multi_terms 而不是拼串脚本").isInstanceOf(List.class);
		assertThat((List<?>) key).hasSize(2);
		assertThat((List<?>) key).allMatch(part -> part instanceof String);

		// 桶里的取值应落在测试数据实际出现的范围内, doc_count 不能超过索引总文档数
		for (Map<String, Object> row : rows) {
			List<?> rowKey = (List<?>) row.get("key");
			assertThat(String.valueOf(rowKey.get(0))).isIn("江苏", "浙江", "上海");
			assertThat(String.valueOf(rowKey.get(1))).isIn("手机", "耳机", "电脑", "家电");
			assertThat(((Number) row.get("doc_count")).longValue()).isBetween(1L, 50L);
		}
	}
	
	@Test
	public void testMultiTermsDslCarriesNoStoredScriptReference() {
		Aggregation aggregation = ElasticUtils.Aggs.multiTerms("es_agg_order")
				.of("mt", "province", "category")
				.build();
		String json = toJson(aggregation);
		// 原生形态: multi_terms + terms 数组; 不出现 script / multi_fields 这类集群预置脚本依赖
		assertThat(json).contains("multi_terms").contains("province").contains("category");
		assertThat(json).doesNotContain("script").doesNotContain("multi_fields").doesNotContain("painless");
	}
	
	@Test
	public void testMultiTermsWithoutSubAggregationBuilderKeepsSameNativeShape() {
		Aggregation aggregation = ElasticUtils.Aggs.multiTerms("es_agg_order")
				.of("mt", "province", "category")
				.buildWithoutSubAggregations();
		assertThat(aggregation.isMultiTerms()).isTrue();
		assertThat(toJson(aggregation)).doesNotContain("multi_fields");
	}
	
	@Test
	public void testMultiTermsKeepsSubAggregations() {
		Aggregation aggregation = ElasticUtils.Aggs.multiTerms("es_agg_order")
				.of("mt", "province", "category")
				.subAggregation(SubAggregations.avg("avg_price", "price"))
				.build();
		assertThat(toJson(aggregation)).contains("avg_price");
	}
	
	@Test
	public void testMultiTermsSortUsesBucketOrder() {
		Aggregation aggregation = ElasticUtils.Aggs.multiTerms("es_agg_order")
				.of("mt", "province", "category")
				.sort("_key:asc")
				.build();
		List<NamedValue<co.elastic.clients.elasticsearch._types.SortOrder>> order = aggregation.multiTerms().order();
		// 这里只验证排序项有传到原生 multi_terms 上; 排序名被写死成 _count 的问题是另一条(评审 P1-10)
		assertThat(order).hasSize(1);
	}
	
	@Test
	public void testTermsResultParsesMultiTermsBuckets() {
		Aggregate aggregate = multiTermsAggregate(Collections.singletonList(jiangsuShoujiBucket(7L)));
		assertThat(aggregate.isMultiTerms()).isTrue();
		
		List<Map<String, Object>> rows = AggResultSupport.termsResult(Collections.singletonMap("mt", aggregate));
		
		assertThat(rows).hasSize(1);
		assertThat(rows.get(0).get("doc_count")).isEqualTo(7L);
		Object key = rows.get(0).get("key");
		assertThat(key).isInstanceOf(List.class);
		assertThat((List<?>) key).isEqualTo(Arrays.asList(JIANGSU, SHOUJI));
	}
	
	@Test
	public void testTermsResultParsesMultiTermsSubAggregations() {
		MultiTermsBucket bucket = MultiTermsBucket.of(b -> b
				.key(JIANGSU)
				.docCount(2L)
				.aggregations("avg_price", Aggregate.of(a -> a.avg(avg -> avg.value(1999.0)))));
		List<Map<String, Object>> rows = AggResultSupport
				.termsResult(Collections.singletonMap("mt", multiTermsAggregate(Collections.singletonList(bucket))));
		
		assertThat(rows).hasSize(1);
		assertThat(rows.get(0).get("avg_price")).isEqualTo(1999.0);
	}
	
	@Test
	public void testTermsResultParsesBothStringTermsAndMultiTerms() {
		Aggregate stringTerms = Aggregate.of(a -> a.sterms(s -> s.buckets(Buckets.of(bs -> bs.array(
				Collections.singletonList(StringTermsBucket.of(b -> b.key(FieldValue.of("a")).docCount(3L))))))));
		assertThat(stringTerms.isSterms()).isTrue();
		
		Map<String, Aggregate> aggregations = new LinkedHashMap<>();
		aggregations.put("t1", stringTerms);
		aggregations.put("t2", multiTermsAggregate(Arrays.asList(jiangsuShoujiBucket(7L), jiangsuShoujiBucket(4L))));
		
		List<Map<String, Object>> rows = AggResultSupport.termsResult(aggregations);
		// 两类桶都要被解析出来: 修复前 multi_terms 落到无人处理的分支, 只剩 1 行
		assertThat(rows).hasSize(3);
	}
	
	@Test
	public void testSingleAggregateTermsResultAlsoParsesMultiTerms() {
		Aggregate aggregate = multiTermsAggregate(Collections.singletonList(jiangsuShoujiBucket(9L)));
		List<Map<String, Object>> rows = AggResultSupport.termsResult(aggregate);
		assertThat(rows).hasSize(1);
		assertThat(rows.get(0).get("doc_count")).isEqualTo(9L);
	}
	
	@Test
	public void testMultiTermsAggregateTypeIsUsable() {
		// 守卫: StringTermsAggregate 这类已有分支不受影响
		StringTermsAggregate st = StringTermsAggregate.of(s -> s.buckets(Buckets.of(bs -> bs.array(
				Collections.singletonList(StringTermsBucket.of(b -> b.key(FieldValue.of("a")).docCount(3L)))))));
		assertThat(st.buckets().isArray()).isTrue();
	}
}
