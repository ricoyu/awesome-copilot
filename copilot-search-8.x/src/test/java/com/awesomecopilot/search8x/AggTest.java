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
import org.junit.jupiter.api.Disabled;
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

	@Disabled("P1-34: 依赖不存在的索引 [bank]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testBankAgeTerms() {
		List<Map<String, Object>> result = Aggs.terms("bank")
				.of("age_agg", "age")
				.size(20)
				//.sort("key:asc")
				.get();

		System.out.println(JacksonUtils.toPrettyJson(result));
	}


	@Disabled("P1-34: 依赖不存在的索引 [bank]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testTermsAvgAgg() {
		ElasticMatchQueryBuilder queryBuilder = ElasticUtils.Query.matchQuery("bank")
				.query("address", "mill");
		Map<String, Object> map = ElasticUtils.Aggs.composite("bank")
				.terms("age_agg", "age").and()
				.avg("age_avg", "age")
				.setQuery(queryBuilder)
				.get();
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
	@Disabled("P1-34: 依赖不存在的索引 [bank]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testAgeGenderSubAgg() {
		List<Map<String, Object>> result = ElasticUtils.Aggs.terms("bank")
				.of("age_term", "age")
				.subAggregation(SubAggregations.terms("gender_term", "gender.keyword"))
				.subAggregation(SubAggregations.avg("balance_avg", "balance"))
				.get();

		System.out.println(toPrettyJson(result));
	}

	@Disabled("P1-34: 依赖不存在的索引 [bank]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testAgeTermsSalarySubAgg() {
		//按照年龄段聚合, 并请求这些年龄段的人的平均工资
		List<Map<String, Object>> aggResult = ElasticUtils.Aggs.terms("bank")
				.of("age_term", "age")
				.subAggregation(SubAggregations.avg("salary_avg", "balance"))
				.get();

		System.out.println(toPrettyJson(aggResult));
	}

	@Disabled("P1-34: 依赖不存在的索引 [bank]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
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

		System.out.println(toPrettyJson(aggResult));
	}


	@Disabled("P1-34: 依赖不存在的索引 [employees]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testStatAgg() {
		StatsAggResult statsAggResult = ElasticUtils.Aggs.stats("employees")
				.of("stats_salary", "salary")
				.get();

		System.out.println(toPrettyJson(statsAggResult));
	}

	@Disabled("P1-34: 依赖不存在的索引 [employees]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testTermsAgg() {
		List<Map<String, Object>> results = ElasticUtils.Aggs.terms("employees")
				.of("jobs", "job.keyword")
				.size(20)
				.sort("key:asc")
				.get();

		System.out.println(toPrettyJson(results));
	}

	@Disabled("P1-34: 依赖不存在的索引 [kibana_sample_data_flights]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testAggOnDestContry() {
		List<Map<String, Object>> aggResults = ElasticUtils.Aggs.terms("kibana_sample_data_flights")
				.of("flight_dest", "DestCountry")
				.sort("count")
				.get();

		System.out.println(toPrettyJson(aggResults));
	}

	@Disabled("P1-34: 依赖不存在的索引 [kibana_sample_data_flights]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testFlightDest() {
		List<Map<String, Object>> resultMap = ElasticUtils.Aggs.terms("kibana_sample_data_flights")
				.of("flight_dest", "DestCountry")
				.subAggregation(SubAggregations.avg("average_price", "AvgTicketPrice"))
				.subAggregation(SubAggregations.max("max_price", "AvgTicketPrice"))
				.subAggregation(SubAggregations.min("min_price", "AvgTicketPrice"))
				.get();

		System.out.println(toPrettyJson(resultMap));
	}

	@Disabled("P1-34: 依赖不存在的索引 [employees]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testCardinalityAgg() {
		Long count = ElasticUtils.Aggs.cardinality("employees")
				.of("cardinality_agg", "job.keyword")
				.get();

		System.out.println(count);
	}

	@Disabled("P1-34: 依赖不存在的索引 [employees]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testMin() {
		Double minSalary = ElasticUtils.Aggs.min("employees")
				.of("min_salary", "salary")
				.get();
		log.info("Min Salary: {}", minSalary);
	}

	@Disabled("P1-34: 依赖不存在的索引 [employees]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testMax() {
		Double maxSalary = ElasticUtils.Aggs.max("employees")
				.of("max_salary", "salary")
				.get();
		log.info("Max Salary: {}", maxSalary);
	}

	@Disabled("P1-34: 依赖不存在的索引 [employees]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testAvg() {
		Double avgSalary = ElasticUtils.Aggs.avg("employees")
				.of("avg_salary", "salary")
				.get();
		log.info("Avg Salary: {}", avgSalary);
	}

	@Disabled("P1-34: 依赖不存在的索引 [ratings]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testAvgNotAccurate() {
		Double avgRating = ElasticUtils.Aggs.avg("ratings")
				.of("rating_avg", "rating")
				.get();
		System.out.println(avgRating);
	}

	@Disabled("P1-34: 依赖不存在的索引 [employees]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testSum() {
		Double sum = ElasticUtils.Aggs.sum("employees")
				.of("sum_agg", "age")
				.get();
		System.out.println(sum);
	}

	@Disabled("P1-34: 依赖不存在的索引 [employees]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testComposite() {
		Map<String, Object> result = ElasticUtils.Aggs.composite("employees")
				.min("min_salary", "salary")
				.max("max_salary", "salary")
				.avg("avg_salary", "salary")
				//.terms("term_agg", "age").and()
				.get();

		System.out.println(toPrettyJson(result));
	}

	@Disabled("P1-34: 依赖不存在的索引 [employees]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testTopHitsAgg() {
		List<Map<String, Object>> result = ElasticUtils.Aggs.terms("employees")
				.of("jobs_agg", "job.keyword")
				.subAggregation(SubAggregations.topHits("old_employee")
						.sort("age:desc")
						.size(3))
				.get();

		System.out.println(toPrettyJson(result));
	}

	@Disabled("P1-34: 依赖不存在的索引 [employees]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testRangeAgg() {
		Map<String, List<RangeAggResult>> map = ElasticUtils.Aggs.range("employees")
				.of("salary_range", "salary")
				.addRange(10000, 20000)
				.addUnboundedTo(10000)
				.addUnboundedFrom(">20000", 20000)
				.get();

		System.out.println(toPrettyJson(map));
	}

	@Disabled("P1-34: 依赖不存在的索引 [employees]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testNestAgg() {
		List<Map<String, Object>> result = ElasticUtils.Aggs.terms("employees")
				.of("job_term", "job.keyword")
				.subAggregation(SubAggregations.stats("salary_stats", "salary"))
				.get();

		System.out.println(toPrettyJson(result));
	}

	@Disabled("P1-34: 依赖不存在的索引 [employees]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testQueryThenAgg() {
		var rangeQueryBuilder = ElasticUtils.Query.range("employees").field("age").gt(20);
		List<Map<String, Object>> aggResults = ElasticUtils.Aggs.terms("employees")
				.of("jobs", "job.keyword")
				.setQuery(rangeQueryBuilder)
				.get();

		System.out.println(toPrettyJson(aggResults));
	}

	@Disabled("P1-34: 依赖不存在的索引 [event_2021-07-05]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testQueryThenComposite() {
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

		System.out.println(toJson(stringObjectMap));
	}

	@Disabled("P1-34: 依赖不存在的索引 [event_*]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testMultiTerms() {
		List<Map<String, Object>> results = ElasticUtils.Aggs.multiTerms("event_*")
				.of("multi_terms_agg", "src_ip", "src_port")
				.get();

		results.forEach(result -> System.out.println(toPrettyJson(result)));
	}

	@Disabled("P1-34: 依赖不存在的索引 [event_*]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testMultiTermsBucketSort() {
		List<Map<String, Object>> results = ElasticUtils.Aggs.multiTerms("event_*")
				.of("multi_terms_agg", "src_ip", "src_port")
				.get();

		ElasticPage page = ElasticUtils.Aggs.multiTerms("event_*")
				.of("multi_terms_agg", "src_ip", "src_port")
				.sort("-count")
				.subAggregation(SubAggregations.bucketSort("multi_terms_sort")
						.paging(0, 5))
				.getPage();
		page.setTotalCount(results.size());
		log.info("第{}页, 每页{}条, 总共{}条", page.getPageNum(), page.getPageSize(), page.getTotalCount());
		page.getResults().forEach((result) -> System.out.println(toPrettyJson(result)));


		page = ElasticUtils.Aggs.multiTerms("event_*")
				.of("multi_terms_agg", "src_ip", "src_port")
				.sort("-count")
				.subAggregation(SubAggregations.bucketSort("multi_terms_sort")
						.paging(5, 5))
				.getPage();
		page.setTotalCount(results.size());
		log.info("第{}页, 每页{}条, 总共{}条", page.getPageNum(), page.getPageSize(), page.getTotalCount());
		page.getResults().forEach((result) -> System.out.println(toPrettyJson(result)));
	}

	@Disabled("P1-34: 依赖不存在的索引 [event_*]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testTerms() {
		List<Map<String, Object>> maps = ElasticUtils.Aggs.terms("event_*")
				.of("src_ip_term", "src_ip")
				.sort("count")
				.get();

		System.out.println(toJson(maps));
	}

	@Disabled("P1-34: 依赖不存在的索引 [netlog_2021-07-16]，通配索引无匹配时 ES 返回空不报错，测试无断言等于没验")
	@Test
	public void testTermsPage() {
		ElasticPage page = ElasticUtils.Aggs.terms("event_*")
				.of("src_ip_term", "src_ip")
				.sort("count:desc")
				.subAggregation(SubAggregations.bucketSort("src_ip_term_sort")
						.paging(0, 4))
				.getPage();

		List<Map<String, Object>> results = ElasticUtils.Aggs.terms("netlog_2021-07-16")
				.of("src_ip_term", "src_ip")
				.get();
		page.setTotalCount(results.size());
		log.info("第{}页, 每页{}条, 总共{}条", page.getPageNum(), page.getPageSize(), page.getTotalCount());
		page.getResults().forEach((result) -> System.out.println(toPrettyJson(result)));

		page = ElasticUtils.Aggs.terms("event_*")
				.of("src_ip_term", "src_ip")
				.sort("count:desc")
				.subAggregation(SubAggregations.bucketSort("src_ip_term_sort")
						.paging(4, 4))
				.getPage();
		page.setTotalCount(results.size());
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
