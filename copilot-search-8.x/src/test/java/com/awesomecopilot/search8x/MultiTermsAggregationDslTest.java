package com.awesomecopilot.search8x;

import co.elastic.clients.elasticsearch._types.aggregations.Aggregation;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import co.elastic.clients.util.NamedValue;
import com.awesomecopilot.search8x.builder.agg.sub.SubAggregations;
import com.awesomecopilot.json.jackson.JacksonUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.junit.jupiter.api.Test;

import java.io.StringWriter;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * Aggs.multiTerms 必须产出 Elasticsearch 原生 multi_terms 聚合, 不依赖集群里预置的 stored script。
 * 测试只通过 ElasticUtils.Aggs 发起: 一条真跑查询看服务端返回的桶, 其余检查它生成的 DSL。
 * 结果解析层的多桶类型覆盖见 AggsResultClusterTest(全部走 Aggs)。
 */
public class MultiTermsAggregationDslTest {

	private static final Logger log = LoggerFactory.getLogger(MultiTermsAggregationDslTest.class);
	
	
	private String toJson(Aggregation aggregation) {
		JacksonJsonpMapper mapper = new JacksonJsonpMapper();
		StringWriter writer = new StringWriter();
		try (jakarta.json.stream.JsonGenerator generator = mapper.jsonProvider().createGenerator(writer)) {
			aggregation.serialize(generator, mapper);
		}
		return writer.toString();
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
	
	
	
	
	
}
