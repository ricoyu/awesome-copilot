package com.awesomecopilot.search8x;

import com.awesomecopilot.search8x.ElasticUtils.Aggs;
import com.awesomecopilot.search8x.builder.agg.sub.SubAggregations;
import com.awesomecopilot.search8x.builder.query.ElasticRangeQueryBuilder;
import com.awesomecopilot.search8x.enums.CalendarInterval;
import com.awesomecopilot.search8x.enums.FixedInterval;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static com.awesomecopilot.json.jackson.JacksonUtils.toJson;
import static com.awesomecopilot.json.jackson.JacksonUtils.toPrettyJson;
import static com.awesomecopilot.search8x.builder.agg.sub.SubAggregations.avg;
import static com.awesomecopilot.search8x.builder.agg.sub.SubAggregations.dateHistogram;

/**
 * <p>
 * Copyright: (C), 2021-05-10 10:42
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
@Slf4j
public class ElasticAggsTest {

	/**
	 * 统计每种颜色的汽车数量
	 */
	@Test
	public void testAgg() {
		List<Map<String, Object>> aggResults1 = Aggs.terms("kibana_sample_data_flights")
				.of("dest-country", "DestCountry")
				//.sort("count")
				.get();
		// 目的地国家多于默认 size, 返回 10 桶, 最大桶是 IT 2363
		assertThat(aggResults1).hasSize(10);
		assertThat(((Number) aggResults1.get(0).get("doc_count")).longValue())
				.isGreaterThanOrEqualTo(((Number) aggResults1.get(1).get("doc_count")).longValue());
		System.out.println(toPrettyJson(aggResults1));
	}

	@Test
	public void testHistogramAgg() {
		// ecommerce_order 200 单价格分布: 0~14000 按 2000 步长固定 8 桶 [106,74,18,2,0,0,0,0]
		List<Map<String, Object>> resultMap = Aggs.histogram("ecommerce_order")
				.of("price_histogram", "price")
				.interval(2000)
				.extendedBounds(0L, 14000L)
				.get();

		assertThat(resultMap).hasSize(8);
		assertThat(((Number) resultMap.get(0).get("doc_count")).longValue()).isEqualTo(106);
		assertThat(((Number) resultMap.get(7).get("doc_count")).longValue()).isZero();
		System.out.println(toPrettyJson(resultMap));
	}

	@Test
	public void testHistogramAggWithMinDocCountAndExtendedBounds() {
		AggFixtures.ensureEvent20210707();
		//long min = 1625642342501L - 5 * 60 * 60 * 1000L;
		long min = 1625642342501L;
		long max = 1625642350168L;

		log.info("Min {}", new Date(min));
		log.info("Max {}", new Date(max));

		ElasticRangeQueryBuilder rangeQueryBuilder = ElasticUtils.Query.range("event_2021-07-07")
				.field("create_time")
				.gte(min)
				.lte(max);

		List<Map<String, Object>> resultMap = Aggs.histogram("event_2021-07-07")
				.of("event_count_agg", "create_time")
				.setQuery(rangeQueryBuilder)
				.interval(2000)
				.minDocCount(0)
				//.extendedBounds(min - 10 * 1000, max)
				.get();

		// 夹具 10 条落在 8 秒窗内, interval 2000ms 对齐出 5 桶
		assertThat(resultMap).hasSize(5);
		long total = resultMap.stream().mapToLong(r -> ((Number) r.get("doc_count")).longValue()).sum();
		assertThat(total).isEqualTo(10);
		log.info(toPrettyJson(resultMap));
	}

	@Test
	public void testDateHistogramAggWithMinDocCountAndExtendedBounds() {
		AggFixtures.ensureEvent20210707();
		//long min = 1625642342501L - 5 * 60 * 60 * 1000L;
		long min = 1625642342501L;
		long max = 1625642350168L;

		log.info("Min {}", new Date(min));
		log.info("Max {}", new Date(max));

		ElasticRangeQueryBuilder rangeQueryBuilder = ElasticUtils.Query.range("event_2021-07-07")
				.field("create_time")
				.gte(min)
				.lte(max);

		List<Map<String, Object>> resultMap = Aggs.dateHistogram("event_2021-07-07")
				.of("event_count_agg", "create_time")
				.setQuery(rangeQueryBuilder)
				.calendarInterval(CalendarInterval.MINUTE)
				.minDocCount(0)
				//.extendedBounds(min - 10 * 1000, max)
				.get();

		// 夹具时间窗 07:19:02~07:19:10 在同一分钟内 => 固定 1 桶 10 条
		assertThat(resultMap).hasSize(1);
		assertThat(((Number) resultMap.get(0).get("doc_count")).longValue()).isEqualTo(10);
		log.info(toPrettyJson(resultMap));
	}

	@Test
	public void testSubAgg() {
		AggFixtures.ensureEvent20210802();
		List<Map<String, Object>> resultMap = Aggs.terms("event_2021-08-02")
				.of("event_engine_agg", "event_engine")
				.subAggregation(SubAggregations.histogram("create_time_agg", "create_time")
						.interval(1000)
						.minDocCount(0)
						.extendedBounds(1627874204597L, 1627874204597L))
				.get();

		// 夹具 syslog/firewall 各 4 条
		assertThat(resultMap).hasSize(2);
		resultMap.forEach(bucket -> assertThat(((Number) bucket.get("doc_count")).longValue()).isEqualTo(4));
		log.info(toPrettyJson(resultMap));
	}

	@Test
	public void testSubDateAgg() {
		AggFixtures.ensureEvent20210802();
		List<Map<String, Object>> resultMap = Aggs.terms("event_2021-08-02")
				.of("event_engine_agg", "event_engine")
				.subAggregation(dateHistogram("create_time_agg", "create_time")
						.calendarInterval(CalendarInterval.MINUTE)
						.minDocCount(0)
						.extendedBounds(1627874204597L, 1627874204597L))
				.get();

		// 夹具数据全在同一分钟内: syslog/firewall 两桶, 各带 create_time_agg 子结构
		assertThat(resultMap).hasSize(2);
		resultMap.forEach(bucket -> assertThat(bucket.get("create_time_agg")).isNotNull());
		log.info(toPrettyJson(resultMap));
	}

	@Test
	public void testDateHistogramSubAvgAgg() {
		AggFixtures.ensureEvent20210802();
		List<Map<String, Object>> resultMap = Aggs.dateHistogram("event_2021-08-02")
				.of("date_his_agg", "create_time")
				.fixedInterval(5, FixedInterval.MINUTES)
				.subAggregation(avg("event_count_avg", "event_count"))
				.get();

		// 8 条全在同一个 5 分钟桶; event_count=1..8, avg 恒为 4.5
		assertThat(resultMap).hasSize(1);
		assertThat(((Number) resultMap.get(0).get("doc_count")).longValue()).isEqualTo(8);
		assertThat(((Number) resultMap.get(0).get("event_count_avg")).doubleValue()).isCloseTo(4.5, org.assertj.core.data.Offset.offset(0.0001));
		System.out.println(toJson(resultMap));
	}

	@Test
	public void testTermsThenDateHistogramThenAvg() {
		AggFixtures.ensureFlow20210818();
		List<Map<String, Object>> results = Aggs.terms("flow_2021-08-18")
				.of("tags_agg", "tags")
				.subAggregation(dateHistogram("time_agg", "timestamp")
					.fixedInterval(5, FixedInterval.DAYS)
					.avgSubAggregation("in_bytes_avg", "in_bytes"))
				.get();

		// web 5 条 in_bytes 0/2000/4000/6000/8000 avg=4000; mail 1000..9000 avg=5000
		assertThat(results).hasSize(2);
		Map<String, Object> web = results.stream().filter(r -> "web".equals(r.get("key"))).findFirst().orElseThrow();
		Map<String, Object> mail = results.stream().filter(r -> "mail".equals(r.get("key"))).findFirst().orElseThrow();
		// 子桶列表平铺在行里: time_agg 是 List<Map>, 取第一个时间桶
		Map<String, Object> webTimeBucket = firstBucket(web.get("time_agg"));
		Map<String, Object> mailTimeBucket = firstBucket(mail.get("time_agg"));
		assertThat(((Number) webTimeBucket.get("in_bytes_avg")).doubleValue())
				.isCloseTo(4000.0, org.assertj.core.data.Offset.offset(0.01));
		assertThat(((Number) mailTimeBucket.get("in_bytes_avg")).doubleValue())
				.isCloseTo(5000.0, org.assertj.core.data.Offset.offset(0.01));
		System.out.println(toPrettyJson(results));
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> firstBucket(Object value) {
		if (value instanceof List) {
			List<Map<String, Object>> list = (List<Map<String, Object>>) value;
			return list.get(0);
		}
		return (Map<String, Object>) value;
	}

	@Test
	public void testElasticTopHitsSubAggregation() {
		AggFixtures.ensureFlow20210818();
		List<Map<String, Object>> resultMap = Aggs.terms("flow_*")
				.of("agg_data", "tags")
				.subAggregation(SubAggregations.topHits("top_hits")
						.sort("-timestamp")
						.size(2)
						.includeSources("tags", "status", "in_bytes", "speed", "type"))
				.get();

		// 两个 tag 桶, 每桶 topHits 2 条
		assertThat(resultMap).hasSize(2);
		resultMap.forEach(bucket -> assertThat(bucket.get("top_hits")).isNotNull());
		log.info(toPrettyJson(resultMap));
	}

	/**
	 * POST kibana_sample_data_flights/_search
	 * {
	 *   "size": 0,
	 *   "aggs": {
	 *     "flight_dest": {
	 *       "terms": {
	 *         "field": "DestCountry",
	 *         "size": 2
	 *       },
	 *       "aggs": {
	 *         "average_price": {
	 *           "avg": {
	 *             "field": "AvgTicketPrice"
	 *           }
	 *         },
	 *         "weather": {
	 *           "terms": {
	 *             "field": "DestWeather"
	 *           }
	 *         }
	 *       }
	 *     }
	 *   }
	 * }
	 */
	@Test
	public void testDestCountrythenAvgThenWeather() {
		List<Map<String, Object>> resultMap = Aggs.terms("kibana_sample_data_flights")
				.of("flight_dest", "DestCountry").size(2)
				.subAggregation(avg("average_price", "AvgTicketPrice"))
				.subAggregation(SubAggregations.terms("weather", "DestWeather"))
				.get();
		assertThat(resultMap).hasSize(2);
		assertThat(resultMap.get(0).get("key")).isEqualTo("IT");
		assertThat(resultMap.get(0).get("average_price")).isNotNull();
		assertThat(resultMap.get(0).get("weather")).isNotNull();
		System.out.println(toPrettyJson(resultMap));
	}

	@Test
	public void testDestCountrythenStatsThenWeather() {
		List<Map<String, Object>> resultMap = Aggs.terms("kibana_sample_data_flights")
				.of("flight_dest", "DestCountry").size(2)
				.subAggregation(SubAggregations.stats("state_price", "AvgTicketPrice"))
				.subAggregation(SubAggregations.terms("weather", "DestWeather").size(5))
				.get();
		assertThat(resultMap).hasSize(2);
		// stats 子聚合在行结构里平铺为 count/min/max/avg/sum
		assertThat(resultMap.get(0).get("state_price")).isNotNull();
		System.out.println(toPrettyJson(resultMap));
	}

	@Test
	public void testSubAgg2() {
		List<Map<String, Object>> aggResult = Aggs.terms("kibana_sample_data_flights")
				.of("flight_dest", "DestCountry")
				.size(2)
				.subAggregation(avg("average_price", "AvgTicketPrice"))
				.subAggregation(SubAggregations.terms("weather", "DestWeather").size(5))
				.get();

		assertThat(aggResult).hasSize(2);
		assertThat(aggResult.get(0).get("average_price")).isNotNull();
		System.out.println(toPrettyJson(aggResult));
	}

	/**
	 * POST kibana_sample_data_flights/_search
	 * {
	 *   "size": 0,
	 *   "aggs": {
	 *     "flight_dest": {
	 *       "terms": {
	 *         "field": "DestCountry",
	 *         "size": 3
	 *       },
	 *       "aggs": {
	 *         "average_price": {
	 *           "avg": {
	 *             "field": "AvgTicketPrice"
	 *           }
	 *         },
	 *         "max_price":{
	 *           "max": {
	 *             "field": "AvgTicketPrice"
	 *           }
	 *         },
	 *         "min_price":{
	 *           "min": {
	 *             "field": "AvgTicketPrice"
	 *           }
	 *         }
	 *       }
	 *     }
	 *   }
	 * }
	 */
	@Test
	public void testSubAgg3() {
		List<Map<String, Object>> results = Aggs.terms("kibana_sample_data_flights").of("flight_dest", "DestCountry").size(3)
				.subAggregation(avg("average_price", "AvgTicketPrice"))
				.subAggregation(SubAggregations.max("max_price", "AvgTicketPrice"))
				.subAggregation(SubAggregations.min("min_price", "AvgTicketPrice"))
				.get();

		assertThat(results).hasSize(3);
		results.forEach(bucket -> {
			double min = ((Number) bucket.get("min_price")).doubleValue();
			double max = ((Number) bucket.get("max_price")).doubleValue();
			double avg = ((Number) bucket.get("average_price")).doubleValue();
			assertThat(avg).isBetween(min, max);
		});
		System.out.println(toPrettyJson(results));
	}

	/**
	 * POST kibana_sample_data_flights/_search
	 * {
	 *   "size": 0,
	 *   "aggs": {
	 *     "flight_dest": {
	 *       "terms": {
	 *         "field": "DestCountry",
	 *         "size": 2
	 *       },
	 *       "aggs": {
	 *         "average_price": {
	 *           "avg": {
	 *             "field": "AvgTicketPrice"
	 *           }
	 *         },
	 *         "weather": {
	 *           "terms": {
	 *             "field": "DestWeather",
	 *             "size": 5
	 *           }
	 *         }
	 *       }
	 *     }
	 *   }
	 * }
	 */
	@Test
	public void testBucketMixMetric() {
		List<Map<String, Object>> results = Aggs.terms("kibana_sample_data_flights")
				.of("flight_dest", "DestCountry").size(2)
				.subAggregation(avg("average_price", "AvgTicketPrice"))
				.subAggregation(SubAggregations.terms("weather", "DestWeather").size(5))
				.get();
		assertThat(results).hasSize(2);
		assertThat(results.get(0).get("weather")).isNotNull();
		System.out.println(toPrettyJson(results));
	}

	@Test
	public void testRangeAgg() {
		// products 无 price 字段, 改用 ecommerce_order: <1000 / 1000~5000 / >5000 三桶共 200 单
		List<Map<String, Object>> resultMap = Aggs.range("ecommerce_order")
				.of("price_ranges", "price")
				.addUnboundedTo(1000)
				.addRange(1000, 5000)
				.addUnboundedFrom(5000)
				.get();

		assertThat(resultMap).hasSize(3);
		long total = resultMap.stream().mapToLong(r -> ((Number) r.get("doc_count")).longValue()).sum();
		assertThat(total).isEqualTo(200);
		System.out.println(toPrettyJson(resultMap));
	}
}
