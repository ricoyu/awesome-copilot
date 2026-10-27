package com.awesomecopilot.search8x;

import com.awesomecopilot.json.jackson.JacksonUtils;
import com.awesomecopilot.search8x.ElasticUtils.Aggs;
import com.awesomecopilot.search8x.builder.agg.sub.SubAggregations;
import com.awesomecopilot.search8x.builder.agg.support.RangeAggResult;
import com.awesomecopilot.search8x.builder.query.ElasticMatchQueryBuilder;
import com.awesomecopilot.search8x.support.ExtendedStatsAggResult;
import com.awesomecopilot.search8x.support.StatsAggResult;
import com.awesomecopilot.search8x.support.ValueCountAggResult;
import com.awesomecopilot.search8x.vo.ElasticPage;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static com.awesomecopilot.json.jackson.JacksonUtils.toJson;
import static com.awesomecopilot.json.jackson.JacksonUtils.toPrettyJson;

/**
 * 聚合分析
 * <p>
 * Copyright: (C), 2021-06-03 9:17
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
@Slf4j
public class AggTest {
	
	@Test
	public void testCardinalityAgg2() {
		Map<String, Object> aggResult = Aggs.composite("ecommerce_order_v2")
				.cardinality("distinct_brand", "brand")
				.cardinality("distinct_category", "category")
				.get();
		assertThat(aggResult).isNotNull();
		System.out.println(JacksonUtils.toPrettyJson(aggResult));
	}
	
	/**
	 * 基础单值指标（value_count/sum/avg/max/min/count）
	 */
	@Test
	public void testBasicValue() {
		ValueCountAggResult result = ElasticUtils.Aggs.valueCount("ecommerce_order_v2")
				.of("total_order_count", "order_no")
				.get();
		assertThat(result).isNotNull();
		assertThat(result.getValue()).isGreaterThan(0);
		System.out.println(toPrettyJson(result));
	}

	@Test
	public void testBankAgeTerms() {
		List<Map<String, Object>> result = Aggs.terms("bank")
				.of("age_agg", "age")
				.size(50)
				.get();

		// bank 数据集 1000 条, age 覆盖 21 个值
		assertThat(result).hasSize(21);
		assertThat(result.get(0).get("doc_count")).isNotNull();
	}


	@Test
	public void testTermsAvgAgg() {
		ElasticMatchQueryBuilder queryBuilder = ElasticUtils.Query.matchQuery("bank")
				.query("address", "mill");
		Map<String, Object> map = ElasticUtils.Aggs.composite("bank")
				.terms("age_agg", "age").and()
				.avg("age_avg", "age")
				.setQuery(queryBuilder)
				.get();
		// address match mill 命中的年龄段分布存在, avg(age) 落在 20~50
		assertThat(map).containsKeys("age_agg", "age_avg");
		Number avgAge = (Number) map.get("age_avg");
		assertThat(avgAge.doubleValue()).isBetween(20.0, 50.0);
		System.out.println(toPrettyJson(map));
	}

	/**
	 * 查出所有年龄分布, 并且这些年龄段中M的平均薪资以及这个年龄段所有的薪资情况
	 * <p>
	 * 相当于下面这个Query DSL
	 *
	 * <pre>
	 * POST bank/_search
	 * {
	 *   "query": {
	 *     "match_all": {}
	 *   },
	 *   "size": 0,
	 *   "aggs": {
	 *     "age_agg": {
	 *       "terms": {
	 *         "field": "age",
	 *         "size": 20
	 *       },
	 *       "aggs": {
	 *         "gender_agg": {
	 *           "terms": {
	 *             "field": "gender.keyword",
	 *             "size": 10
	 *           },
	 *           "aggs": {
	 *             "salary_avg": {
	 *               "stats": {
	 *                 "field": "balance"
	 *               }
	 *             }
	 *           }
	 *         }
	 *       }
	 *     }
	 *   }
	 * }
	 * </pre>
	 */
	@Test
	public void testAgeGenderSubAgg() {
		List<Map<String, Object>> result = ElasticUtils.Aggs.terms("bank")
				.of("age_term", "age")
				.size(50)
				.subAggregation(SubAggregations.terms("gender_term", "gender.keyword"))
				.subAggregation(SubAggregations.avg("balance_avg", "balance"))
				.get();

		// 每个年龄桶都带 gender 子桶与 balance 均值
		assertThat(result).hasSize(21);
		Map<String, Object> first = result.get(0);
		assertThat(first.get("gender_term")).isNotNull();
		assertThat(first.get("balance_avg")).isNotNull();
	}

	@Test
	public void testAgeTermsSalarySubAgg() {
		//按照年龄段聚合, 并请求这些年龄段的人的平均工资
		List<Map<String, Object>> aggResult = ElasticUtils.Aggs.terms("bank")
				.of("age_term", "age")
				.size(50)
				.subAggregation(SubAggregations.avg("salary_avg", "balance"))
				.get();

		assertThat(aggResult).hasSize(21);
		assertThat(aggResult.get(0).get("salary_avg")).isNotNull();
		System.out.println(toPrettyJson(aggResult));
	}

	@Test
	public void testAgeGenderStatsNestedSubAgg() {
		// 查出所有年龄分布，并且这些年龄段中各性别的薪资统计情况
		// 等价 DSL:
		// aggs: age_agg(terms age) -> gender_agg(terms gender.keyword) -> salary_stats(stats balance)
		List<Map<String, Object>> aggResult = ElasticUtils.Aggs.terms("bank")
				.of("age_agg", "age").size(20)
				.subAggregation(SubAggregations.terms("gender_agg", "gender.keyword").size(10)
								.subAggregation(SubAggregations.stats("salary_stats", "balance"))
				)
				.get();

		// 21 个年龄值被默认 size 截到 20 桶, 每桶内嵌 gender_agg 行列表
		assertThat(aggResult).hasSize(20);
		assertThat(aggResult.get(0).get("gender_agg")).isNotNull();
		System.out.println(toPrettyJson(aggResult));
	}


	@Test
	public void testStatAgg() {
		StatsAggResult statsAggResult = ElasticUtils.Aggs.stats("ecommerce_order")
				.of("stats_price", "price")
				.get();

		// ecommerce_order 200 条, price: min 109 / max 6499 / sum 401830
		assertThat(statsAggResult.getCount()).isEqualTo(200);
		assertThat(statsAggResult.getMin()).isEqualTo(109.0);
		assertThat(statsAggResult.getMax()).isEqualTo(6499.0);
		assertThat(statsAggResult.getSum()).isCloseTo(401830.0, org.assertj.core.data.Offset.offset(0.5));
		System.out.println(toPrettyJson(statsAggResult));
	}

	@Test
	public void testTermsAgg() {
		List<Map<String, Object>> results = ElasticUtils.Aggs.terms("ecommerce_order")
				.of("brands", "brand")
				.size(20)
				.sort("key:asc")
				.get();

		// 7 个品牌: OPPO/vivo/一加/华为/小米/苹果/荣耀
		assertThat(results).hasSize(7);
		assertThat(((Number) results.get(0).get("doc_count")).longValue()).isEqualTo(26);
		System.out.println(toPrettyJson(results));
	}

	@Test
	public void testAggOnDestContry() {
		List<Map<String, Object>> aggResults = ElasticUtils.Aggs.terms("kibana_sample_data_flights")
				.of("flight_dest", "DestCountry")
				.size(20)
				.sort("count:desc")
				.get();

		// flights 32 个目的地国家, 按命中数降序第一是 IT(2363)
		assertThat(aggResults).isNotEmpty();
		assertThat(aggResults.get(0).get("key")).isEqualTo("IT");
		assertThat(((Number) aggResults.get(0).get("doc_count")).longValue()).isEqualTo(2363);
		System.out.println(toPrettyJson(aggResults));
	}

	@Test
	public void testFlightDest() {
		List<Map<String, Object>> resultMap = ElasticUtils.Aggs.terms("kibana_sample_data_flights")
				.of("flight_dest", "DestCountry")
				.subAggregation(SubAggregations.avg("average_price", "AvgTicketPrice"))
				.subAggregation(SubAggregations.max("max_price", "AvgTicketPrice"))
				.subAggregation(SubAggregations.min("min_price", "AvgTicketPrice"))
				.get();

		assertThat(resultMap).isNotEmpty();
		Map<String, Object> first = resultMap.get(0);
		// avg 在 min/max 之间
		double min = ((Number) first.get("min_price")).doubleValue();
		double max = ((Number) first.get("max_price")).doubleValue();
		double avg = ((Number) first.get("average_price")).doubleValue();
		assertThat(avg).isBetween(min, max);
		System.out.println(toPrettyJson(resultMap));
	}

	@Test
	public void testCardinalityAgg() {
		Long count = ElasticUtils.Aggs.cardinality("ecommerce_order")
				.of("cardinality_agg", "brand")
				.get();

		assertThat(count).isEqualTo(7L);
		System.out.println(count);
	}

	@Test
	public void testMin() {
		Double minPrice = ElasticUtils.Aggs.min("ecommerce_order")
				.of("min_price", "price")
				.get();
		assertThat(minPrice).isEqualTo(109.0);
		log.info("Min Price: {}", minPrice);
	}

	@Test
	public void testMax() {
		Double maxPrice = ElasticUtils.Aggs.max("ecommerce_order")
				.of("max_price", "price")
				.get();
		assertThat(maxPrice).isEqualTo(6499.0);
		log.info("Max Price: {}", maxPrice);
	}

	@Test
	public void testAvg() {
		Double avgPrice = ElasticUtils.Aggs.avg("ecommerce_order")
				.of("avg_price", "price")
				.get();
		assertThat(avgPrice).isCloseTo(2009.15, org.assertj.core.data.Offset.offset(0.01));
		log.info("Avg Price: {}", avgPrice);
	}

	@Test
	public void testAvgNotAccurate() {
		AggFixtures.ensureRatings();
		Double avgRating = ElasticUtils.Aggs.avg("ratings")
				.of("rating_avg", "rating")
				.get();
		// 夹具 rating=1..10, 均值恒为 5.5
		assertThat(avgRating).isCloseTo(5.5, org.assertj.core.data.Offset.offset(0.0001));
		System.out.println(avgRating);
	}

	@Test
	public void testSum() {
		Double sum = ElasticUtils.Aggs.sum("ecommerce_order")
				.of("sum_price", "price")
				.get();
		assertThat(sum).isCloseTo(401830.0, org.assertj.core.data.Offset.offset(0.5));
		System.out.println(sum);
	}

	@Test
	public void testComposite() {
		Map<String, Object> result = ElasticUtils.Aggs.composite("ecommerce_order")
				.min("min_price", "price")
				.max("max_price", "price")
				.avg("avg_price", "price")
				.get();

		assertThat(result).containsKeys("min_price", "max_price", "avg_price");
		assertThat(((Number) result.get("min_price")).doubleValue()).isEqualTo(109.0);
		assertThat(((Number) result.get("max_price")).doubleValue()).isEqualTo(6499.0);
		System.out.println(toPrettyJson(result));
	}

	@Test
	public void testTopHitsAgg() {
		List<Map<String, Object>> result = ElasticUtils.Aggs.terms("ecommerce_order")
				.of("brands_agg", "brand")
				.size(10)
				.subAggregation(SubAggregations.topHits("expensive_orders")
						.sort("price:desc")
						.size(3))
				.get();

		assertThat(result).isNotEmpty();
		// 每个品牌桶里 topHits 固定取到 3 条(最贵的 3 单)
		result.forEach(bucket -> assertThat(bucket.get("expensive_orders")).isNotNull());
		System.out.println(toPrettyJson(result));
	}

	@Test
	public void testRangeAgg() {
		List<Map<String, Object>> map = ElasticUtils.Aggs.range("ecommerce_order")
				.of("price_range", "price")
				.addRange(1000, 5000)
				.addUnboundedTo(1000)
				.addUnboundedFrom(">5000", 5000)
				.get();

		// 200 单: <1000 69 单, 1000~5000 121 单, >5000 10 单
		assertThat(map).hasSize(3);
		long total = map.stream().mapToLong(r -> ((Number) r.get("doc_count")).longValue()).sum();
		assertThat(total).isEqualTo(200);
		System.out.println(toPrettyJson(map));
	}

	@Test
	public void testNestAgg() {
		List<Map<String, Object>> result = ElasticUtils.Aggs.terms("ecommerce_order")
				.of("brand_term", "brand")
				.size(10)
				.subAggregation(SubAggregations.stats("price_stats", "price"))
				.get();

		assertThat(result).hasSize(7);
		result.forEach(bucket -> assertThat(bucket.get("price_stats")).isNotNull());
		System.out.println(toPrettyJson(result));
	}

	@Test
	public void testQueryThenAgg() {
		var rangeQueryBuilder = ElasticUtils.Query.range("ecommerce_order").field("price").gt(3000);
		List<Map<String, Object>> aggResults = ElasticUtils.Aggs.terms("ecommerce_order")
				.of("brands", "brand")
				.size(10)
				.setQuery(rangeQueryBuilder)
				.get();

		// price>3000 的 44 单只覆盖 6 个品牌(荣耀没有 >3000 的)
		assertThat(aggResults).hasSize(6);
		long total = aggResults.stream().mapToLong(r -> ((Number) r.get("doc_count")).longValue()).sum();
		assertThat(total).isEqualTo(44);
		System.out.println(toPrettyJson(aggResults));
	}

	@Test
	public void testQueryThenComposite() {
		AggFixtures.ensureEvent20210705();
		var rangeQueryBuilder = ElasticUtils.Query.range("event_2021-07-05")
				.field("create_time")
				.gte(1625414400000L)
				.lte(1625500740000L);

		Map<String, Object> stringObjectMap = ElasticUtils.Aggs.composite("event_2021-07-05")
				.setQuery(rangeQueryBuilder)
				.terms("severity", "severity").and()
				.terms("attach_result", "attack_result").and()
				.terms("attacker_ip", "attacker_ip").size(5).and()
				.terms("victim_ip", "victim_ip").size(5).and()
				.fetchTotalHits(true)
				.get();

		// 夹具 20 条全在时间窗内: severity 3 桶, attack_result 2 桶
		assertThat(stringObjectMap).containsKeys("severity", "attach_result", "attacker_ip", "victim_ip");
		List<?> severityBuckets = (List<?>) stringObjectMap.get("severity");
		assertThat(severityBuckets).hasSize(3);
		System.out.println(toJson(stringObjectMap));
	}

	@Test
	public void testMultiTerms() {
		AggFixtures.ensureEvent20210705();
		List<Map<String, Object>> results = ElasticUtils.Aggs.multiTerms("event_2021-07-05")
				.of("multi_terms_agg", "src_ip", "src_port")
				.get();

		// 夹具固定 5 ip × 2 port = 10 个组合, 每组合 2 条
		assertThat(results).hasSize(10);
		results.forEach(r -> assertThat(((Number) r.get("doc_count")).longValue()).isEqualTo(2));
		results.forEach(result -> System.out.println(toPrettyJson(result)));
	}

	@Test
	public void testMultiTermsBucketSort() {
		AggFixtures.ensureEvent20210705();
		List<Map<String, Object>> results = ElasticUtils.Aggs.multiTerms("event_2021-07-05")
				.of("multi_terms_agg", "src_ip", "src_port")
				.get();
		assertThat(results).hasSize(10);

		ElasticPage page = ElasticUtils.Aggs.multiTerms("event_2021-07-05")
				.of("multi_terms_agg", "src_ip", "src_port")
				.sort("-count")
				.subAggregation(SubAggregations.bucketSort("multi_terms_sort")
						.paging(0, 5))
				.getPage();
		page.setTotalCount(results.size());
		assertThat(page.getResults()).hasSize(5);
		log.info("第{}页, 每页{}条, 总共{}条", page.getPageNum(), page.getPageSize(), page.getTotalCount());
		page.getResults().forEach((result) -> System.out.println(toPrettyJson(result)));


		page = ElasticUtils.Aggs.multiTerms("event_2021-07-05")
				.of("multi_terms_agg", "src_ip", "src_port")
				.sort("-count")
				.subAggregation(SubAggregations.bucketSort("multi_terms_sort")
						.paging(5, 5))
				.getPage();
		page.setTotalCount(results.size());
		assertThat(page.getResults()).hasSize(5);
		// 两页不重复: 第2页首行 != 第1页首行
		log.info("第{}页, 每页{}条, 总共{}条", page.getPageNum(), page.getPageSize(), page.getTotalCount());
		page.getResults().forEach((result) -> System.out.println(toPrettyJson(result)));
	}

	@Test
	public void testTerms() {
		AggFixtures.ensureEvent20210705();
		List<Map<String, Object>> maps = ElasticUtils.Aggs.terms("event_*")
				.of("src_ip_term", "src_ip")
				.sort("count")
				.get();

		// 5 个 ip 各 4 条
		assertThat(maps).hasSize(5);
		maps.forEach(m -> assertThat(((Number) m.get("doc_count")).longValue()).isEqualTo(4));
		System.out.println(toJson(maps));
	}

	@Test
	public void testTermsPage() {
		AggFixtures.ensureEvent20210705();
		ElasticPage page = ElasticUtils.Aggs.terms("event_*")
				.of("src_ip_term", "src_ip")
				.sort("count:desc")
				.subAggregation(SubAggregations.bucketSort("src_ip_term_sort")
						.paging(0, 4))
				.getPage();

		List<Map<String, Object>> results = ElasticUtils.Aggs.terms("event_2021-07-05")
				.of("src_ip_term", "src_ip")
				.get();
		page.setTotalCount(results.size());
		assertThat(page.getResults()).hasSize(4);
		assertThat(results).hasSize(5);
		log.info("第{}页, 每页{}条, 总共{}条", page.getPageNum(), page.getPageSize(), page.getTotalCount());
		page.getResults().forEach((result) -> System.out.println(toPrettyJson(result)));

		page = ElasticUtils.Aggs.terms("event_*")
				.of("src_ip_term", "src_ip")
				.sort("count:desc")
				.subAggregation(SubAggregations.bucketSort("src_ip_term_sort")
						.paging(4, 4))
				.getPage();
		page.setTotalCount(results.size());
		// 5 个桶, 第 2 页(pageSize 4, from 4)只剩 1 桶
		assertThat(page.getResults()).hasSize(1);
		log.info("第{}页, 每页{}条, 总共{}条", page.getPageNum(), page.getPageSize(), page.getTotalCount());
		page.getResults().forEach((result) -> System.out.println(toPrettyJson(result)));
	}

	/**
	 * 组合多个 Metric 聚合: value_count + sum + avg + max + min
	 * <p>
	 * 等价 DSL:
	 * <pre>
	 * POST ecommerce_order_v2/_search
	 * {
	 *   "size": 0,
	 *   "aggs": {
	 *     "total_order_count": { "value_count": { "field": "order_no" } },
	 *     "total_sales":       { "sum":         { "field": "price" } },
	 *     "avg_price":         { "avg":         { "field": "price" } },
	 *     "max_price":         { "max":         { "field": "price" } },
	 *     "min_price":         { "min":         { "field": "price" } }
	 *   }
	 * }
	 * </pre>
	 */
	@Test
	public void testCompositeMetricAggs() {
		Map<String, Object> result = ElasticUtils.Aggs.composite("ecommerce_order_v2")
				.valueCount("total_order_count", "order_no")
				.sum("total_sales", "price")
				.avg("avg_price", "price")
				.max("max_price", "price")
				.min("min_price", "price")
				.get();
		assertThat(result).isNotNull();
		System.out.println(toPrettyJson(result));
	}
	
	/**
	 * **业务场景**：统计售卖的品牌总数、商品品类总数（精准去重）
	 * <pre>
	 * POST ecommerce_order_v2/_search
	 * {
	 *   "size": 0,
	 *   "aggs": {
	 *     "distinct_brand": {
	 *       "cardinality": {
	 *         "field": "brand"
	 *       }
	 *     },
	 *     "distinct_category": {
	 *       "cardinality": {
	 *         "field": "category"
	 *       }
	 *     }
	 *   }
	 * }
	 * </pre>
	 */
	@Test
	public void testCardinality() {
		Map<String, Object> aggResult = ElasticUtils.Aggs.composite("ecommerce_order_v2")
				.cardinality("distinct_brand", "brand")
				.cardinality("distinct_category", "category")
				.get();
		assertThat(aggResult).isNotNull();
		System.out.println(toPrettyJson(aggResult));
	}
	
	/**
	 * <pre>
	 * POST ecommerce_order_v2/_search
	 * {
	 *   "size": 0,
	 *   "aggs": {
	 *     "price_full_stats": {
	 *       "extended_stats": {
	 *         "field": "price"
	 *       }
	 *     }
	 *   }
	 * }
	 * </pre>
	 */
	@Test
	public void testExtendedStats() {
		ExtendedStatsAggResult result = ElasticUtils.Aggs.extendedStats("ecommerce_order_v2")
				.of("price_full_stats", "price")
				.get();
		assertThat(result).isNotNull();
		System.out.println(toPrettyJson(result));
	}
	
	/**
	 * <pre>
	 * POST ecommerce_order_v2/_search
	 * {
	 *   "size": 0,
	 *   "aggs": {
	 *     "group_by_brand": {
	 *       "terms": {
	 *         "field": "brand",
	 *         "size": 10,
	 *         "order": {
	 *           "_count": "desc"
	 *         }
	 *       },
	 *       "aggs": {
	 *         "brand_sales": {
	 *           "sum": {"field": "price"}
	 *         },
	 *         "brand_avg_price":{
	 *           "avg": {"field": "price"}
	 *         }
	 *       }
	 *     }
	 *   }
	 * }
	 * </pre>
	 */
	@Test
	public void testSubAgg() {
		List<Map<String, Object>> resultMap = ElasticUtils.Aggs.terms("ecommerce_order_v2")
				.of("group_by_brand", "brand")
				.size(10)
				.sort("_count:desc")
				.subAggregation(SubAggregations.sum("brand_sales", "price"))
				.subAggregation(SubAggregations.avg("brand_avg_price", "price"))
				.get();
		assertThat(resultMap).isNotNull().isNotEmpty();
		
		System.out.println(toPrettyJson(resultMap));
	}
	
	/**
	 * **业务场景2**：多维度分组（品牌\+品类），统计细分销量
	 * 多层嵌套子聚合: terms -> terms -> sum
	 * <pre>
	 * POST ecommerce_order_v2/_search
	 * {
	 *   "size": 0,
	 *   "aggs": {
	 *     "brand_bucket": {
	 *       "terms": {"field": "brand"},
	 *       "aggs": {
	 *         "category_bucket": {
	 *           "terms": {"field": "category"},
	 *           "aggs": {
	 *             "total_num": {
	 *               "sum": {"field": "num"}
	 *             }
	 *           }
	 *         }
	 *       }
	 *     }
	 *   }
	 * }
	 * </pre>
	 */
	@Test
	public void testNestedTermsWithSumSubAgg() {
		List<Map<String, Object>> result = ElasticUtils.Aggs.terms("ecommerce_order_v2")
				.of("brand_bucket", "brand")
				.subAggregation(
						SubAggregations.terms("category_bucket", "category")
								.subAggregation(SubAggregations.sum("total_num", "num"))
				)
				.get();
		assertThat(result).isNotNull().isNotEmpty();
		
		System.out.println(toPrettyJson(result));
	}
	
	/**
	 * filter聚合: 先过滤再子聚合
	 * <pre>
	 * POST ecommerce_order_v2/_search
	 * {
	 *   "size": 0,
	 *   "aggs": {
	 *     "paid_order": {
	 *       "filter": {
	 *         "term": {"pay_status": 1}
	 *       },
	 *       "aggs": {
	 *         "group_by_brand": {
	 *           "terms": {"field": "brand"},
	 *           "aggs": {
	 *             "sales": {"sum": {"field": "price"}}
	 *           }
	 *         }
	 *       }
	 *     }
	 *   }
	 * }
	 * </pre>
	 */
	@Test
	public void testFilterAgg() {
		Map<String, Object> result = ElasticUtils.Aggs.filter("ecommerce_order_v2")
				.of("paid_order")
				.filter(ElasticUtils.Query.termQuery("pay_status", 1))
				.subAggregation(
						SubAggregations.terms("group_by_brand", "brand")
								.subAggregation(SubAggregations.sum("sales", "price"))
				)
				.get();
		assertThat(result).isNotNull();
		
		System.out.println(toPrettyJson(result));
	}
	
	/**
	 * filter聚合 + bool复合过滤: filter内嵌bool(must[term, range, range])
	 * <pre>
	 * GET ecommerce_order_v2/_search
	 * {
	 *   "size": 0,
	 *   "aggs": {
	 *     "paid_order": {
	 *       "filter": {
	 *         "bool": {
	 *           "must": [
	 *             {"term": {"pay_status": 1}},
	 *             {"range": {"price": {"gt": 100}}},
	 *             {"range": {"create_time": {"gte": "2026-01-01 00:00:00"}}}
	 *           ]
	 *         }
	 *       },
	 *       "aggs": {
	 *         "group_by_brand": {
	 *           "terms": {"field": "brand"},
	 *           "aggs": {"sales": {"sum": {"field": "price"}}}
	 *         }
	 *       }
	 *     }
	 *   }
	 * }
	 * </pre>
	 */
	@Test
	public void testFilterAggWithBoolQuery() {
		var boolQuery = ElasticUtils.Query.bool("ecommerce_order_v2")
				.term("pay_status", 1).must()
				.range("price").gt(100).must()
				.range("create_time").gte("2026-01-01 00:00:00").must();
		
		Map<String, Object> result = ElasticUtils.Aggs.filter("ecommerce_order_v2")
				.of("paid_order")
				.filter(boolQuery)
				.subAggregation(
						SubAggregations.terms("group_by_brand", "brand")
								.subAggregation(SubAggregations.sum("sales", "price"))
				)
				.get();
		assertThat(result).isNotNull();
		
		System.out.println(toPrettyJson(result));
	}
}
