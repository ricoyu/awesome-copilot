package com.awesomecopilot.search8x;

import com.awesomecopilot.search8x.builder.agg.sub.SubAggregations;
import com.awesomecopilot.search8x.enums.CalendarInterval;
import com.awesomecopilot.search8x.support.StatsAggResult;
import com.awesomecopilot.search8x.support.ValueCountAggResult;
import com.awesomecopilot.search8x.vo.ElasticPage;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 聚合结果解析的端到端验证: 全部通过 ElasticUtils.Aggs 入口发起查询, 断言 Elasticsearch 实际返回并被解析后的结果。
 * 不直接操作客户端的 Aggregate/Bucket 对象。
 */
public class AggsResultClusterTest {

	private static final Logger log = LoggerFactory.getLogger(AggsResultClusterTest.class);

	private static final String IDX = "es_agg_order";

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> terms(String field, int size) {
		return (List<Map<String, Object>>) (List<?>) ElasticUtils.Aggs.terms(IDX)
				.of("agg_" + field, field)
				.size(size)
				.get();
	}

	@Test
	public void testTermsOnKeywordReturnsBuckets() {
		List<Map<String, Object>> rows = terms("province", 10);
		log.info("sterms: {}", rows);

		assertThat(rows).isNotEmpty();
		assertThat(rows).hasSize(3); // 测试数据里 province 只有 江苏/浙江/上海
		assertThat(rows.get(0).get("key")).isInstanceOf(String.class);
		assertThat(((Number) rows.get(0).get("doc_count")).longValue()).isPositive();
	}

	@Test
	public void testTermsOnIntegerReturnsBuckets() {
		List<Map<String, Object>> rows = terms("quantity", 10);

		assertThat(rows).as("整型字段的 terms(lterms) 要解析出桶").isNotEmpty();
		// key 统一以字符串给出, 调用方按数字用需要自己转
		assertThat(rows.get(0).get("key")).isInstanceOf(String.class);
	}

	@Test
	public void testTermsOnDoubleReturnsBuckets() {
		List<Map<String, Object>> rows = terms("price", 10);

		assertThat(rows).as("浮点字段的 terms(dterms) 要解析出桶, 不能返回空列表").isNotEmpty();
		assertThat(Double.parseDouble(String.valueOf(rows.get(0).get("key")))).isPositive();
	}

	@Test
	public void testMultiTermsReturnsKeyArray() {
		List<Map<String, Object>> rows = (List<Map<String, Object>>) (List<?>) ElasticUtils.Aggs.multiTerms(IDX)
				.of("province_category", "province", "category")
				.size(10)
				.get();

		assertThat(rows).isNotEmpty();
		Object key = rows.get(0).get("key");
		assertThat(key).as("multi_terms 的 key 是每个分组字段一项的数组").isInstanceOf(List.class);
		assertThat((List<?>) key).hasSize(2);
	}

	@Test
	public void testRangeReturnsDocCountPerBucket() {
		List<Map<String, Object>> rows = ElasticUtils.Aggs.range(IDX)
				.of("amount_range", "total_amount")
				.addRange("low", 0, 2000)
				.addRange("mid", 2000, 6000)
				.addUnboundedFrom("high", 6000)
				.get();
		log.info("range: {}", rows);

		assertThat(rows).isNotEmpty();
		assertThat(rows).extracting("key").contains("low", "mid", "high");
		Map<String, Object> low = rows.stream().filter(r -> "low".equals(r.get("key"))).findFirst().orElseThrow();
		assertThat(((Number) low.get("doc_count")).longValue()).isPositive();
	}

	@Test
	public void testHistogramReturnsBuckets() {
		List<Map<String, Object>> rows = ElasticUtils.Aggs.histogram(IDX)
				.of("price_hist", "price")
				.interval(2000)
				.get();
		log.info("histogram: {}", rows);

		assertThat(rows).as("histogram 要解析出行结构(含 key 与 doc_count)").isNotEmpty();
		// min_doc_count 默认 0 时 ES 会返回空桶, 这里按总量守恒断言, 不要求每个桶都有文档
		long total = 0;
		for (Map<String, Object> row : rows) {
			assertThat(row.get("key")).isNotNull();
			total += ((Number) row.get("doc_count")).longValue();
		}
		assertThat(total).as("各桶文档数之和应等于索引文档总数").isEqualTo(50L);
	}

	@Test
	public void testDateHistogramReturnsBuckets() {
		List<Map<String, Object>> rows = ElasticUtils.Aggs.dateHistogram(IDX)
				.of("pay_month", "pay_time")
				.calendarInterval(CalendarInterval.MONTH)
				.format("yyyy-MM")
				.timezone("Asia/Shanghai")
				.subAggregation(SubAggregations.avg("avg_amount", "total_amount"))
				.get();
		log.info("dateHistogram: {}", rows);

		assertThat(rows).as("dateHistogram 要解析出按月分桶").isNotEmpty();
		assertThat(rows).hasSize(3); // 数据覆盖 2026-01 ~ 2026-03
		assertThat(rows).allSatisfy(row -> {
			// 请求设置了 format("yyyy-MM") 时, 解析层优先取 ES 返回的 key_as_string, key 是格式化后的年月串
			assertThat(String.valueOf(row.get("key"))).matches("\\d{4}-\\d{2}");
			assertThat(((Number) row.get("doc_count")).longValue()).isPositive();
			// 桶内挂的 avg 子聚合要平铺进同一行, 不能再丢
			assertThat(row.get("avg_amount")).isInstanceOf(Number.class);
		});
	}

	@Test
	public void testFilterReturnsDocCountWithSubAggregation() {
		Map<String, Object> result = ElasticUtils.Aggs.filter(IDX)
				.of("jiangsu_orders")
				.filter(ElasticUtils.Query.termQuery(IDX).query("province", "江苏"))
				.subAggregation(SubAggregations.avg("avg_amount", "total_amount"))
				.get();
		log.info("filter: {}", result);

		assertThat(result).containsKey("doc_count");
		assertThat(((Number) result.get("doc_count")).longValue()).isPositive();
		assertThat(result).containsKey("avg_amount");
	}

	@Test
	public void testMetricAggregationsReturnValues() {
		Double avg = ElasticUtils.Aggs.avg(IDX).of("avg_amount", "total_amount").get();
		Double min = ElasticUtils.Aggs.min(IDX).of("min_amount", "total_amount").get();
		Double max = ElasticUtils.Aggs.max(IDX).of("max_amount", "total_amount").get();
		Double sum = ElasticUtils.Aggs.sum(IDX).of("sum_amount", "total_amount").get();

		assertThat(avg).isNotNull().isPositive();
		assertThat(min).isLessThanOrEqualTo(max);
		assertThat(sum).isGreaterThan(avg);
	}

	@Test
	public void testStatsAndExtendedStatsReturnValues() {
		StatsAggResult stats = ElasticUtils.Aggs.stats(IDX).of("stats_amount", "total_amount").get();
		assertThat(stats).isNotNull();
		assertThat(stats.getCount()).isPositive();
		assertThat(stats.getAvg()).isPositive();

		Object extended = ElasticUtils.Aggs.extendedStats(IDX).of("ext_amount", "total_amount").get();
		assertThat(extended).isNotNull();
	}

	@Test
	public void testCardinalityAndValueCountReturnNumbers() {
		Long distinctProvinces = ElasticUtils.Aggs.cardinality(IDX).of("province_cnt", "province").get();
		assertThat(distinctProvinces).isEqualTo(3L);

		ValueCountAggResult valueCount = ElasticUtils.Aggs.valueCount(IDX).of("order_cnt", "total_amount").get();
		assertThat(valueCount.getValue()).isEqualTo(50L);
	}

	@Test
	public void testTopHitsSubAggregationReturnsDocuments() {
		List<Map<String, Object>> rows = (List<Map<String, Object>>) (List<?>) ElasticUtils.Aggs.terms(IDX)
				.of("province_agg", "province")
				.size(3)
				.subAggregation(SubAggregations.topHits("top_docs").size(2).includeSources("province", "product_name"))
				.get();

		Object topDocs = rows.get(0).get("top_docs");
		assertThat(topDocs).as("top_hits 必须解析成文档列表").isInstanceOf(List.class);
		List<Map<String, Object>> docs = (List<Map<String, Object>>) topDocs;
		assertThat(docs).isNotEmpty();
		for (Map<String, Object> doc : docs) {
			assertThat(doc.get("_id")).isNotNull();
			Map<String, Object> source = (Map<String, Object>) doc.get("_source");
			assertThat(source.get("province")).isEqualTo(rows.get(0).get("key"));
		}
	}

	@Test
	public void testTermsPageWithBucketSortReturnsRows() {
		ElasticPage page = ElasticUtils.Aggs.terms(IDX)
				.of("province_agg", "province")
				.subAggregation(SubAggregations.bucketSort("paging").paging(0, 2))
				.getPage();

		assertThat(page.getResults()).as("聚合分页要带回数据行").isNotEmpty();
		assertThat(page.getResults()).hasSize(2);
	}

	@Test
	public void testNestedSubAggregationsFlattenIntoRow() {
		List<Map<String, Object>> rows = (List<Map<String, Object>>) (List<?>) ElasticUtils.Aggs.terms(IDX)
				.of("province_agg", "province")
				.size(3)
				.subAggregation(SubAggregations.terms("category_agg", "category").size(2)
						.subAggregation(SubAggregations.avg("avg_amount", "total_amount")))
				.get();

		Map<String, Object> first = rows.get(0);
		// 子聚合按名字挂在自己的桶上: avg_amount 属于 category_agg 的桶, 不会冒到外层
		assertThat(first).containsKeys("key", "doc_count", "category_agg");
		assertThat(first.get("category_agg")).isInstanceOf(List.class);
		List<Map<String, Object>> inner = (List<Map<String, Object>>) first.get("category_agg");
		assertThat(inner).isNotEmpty();
		assertThat(inner.get(0)).containsKeys("key", "doc_count", "avg_amount");
	}
}
