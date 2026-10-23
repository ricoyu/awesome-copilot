package com.awesomecopilot.search8x.support;

import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.aggregations.Aggregate;
import co.elastic.clients.elasticsearch._types.aggregations.AvgAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.Buckets;
import co.elastic.clients.elasticsearch._types.aggregations.CardinalityAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.CompositeBucket;
import co.elastic.clients.elasticsearch._types.aggregations.DoubleTermsBucket;
import co.elastic.clients.elasticsearch._types.aggregations.ExtendedStatsAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.LongRareTermsBucket;
import co.elastic.clients.elasticsearch._types.aggregations.LongTermsBucket;
import co.elastic.clients.elasticsearch._types.aggregations.MaxAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.MinAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.MultiTermsAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.MultiTermsBucket;
import co.elastic.clients.elasticsearch._types.aggregations.NestedAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.PercentilesAggregateBase;
import co.elastic.clients.elasticsearch._types.aggregations.SignificantLongTermsBucket;
import co.elastic.clients.elasticsearch._types.aggregations.SignificantStringTermsBucket;
import co.elastic.clients.elasticsearch._types.aggregations.SingleBucketAggregateBase;
import co.elastic.clients.elasticsearch._types.aggregations.StatsAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.StringRareTermsBucket;
import co.elastic.clients.elasticsearch._types.aggregations.StringStatsAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.StringTermsBucket;
import co.elastic.clients.elasticsearch._types.aggregations.SumAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.TopHitsAggregate;
import co.elastic.clients.elasticsearch._types.aggregations.ValueCountAggregate;
import co.elastic.clients.elasticsearch.core.search.Hit;
import co.elastic.clients.elasticsearch.core.search.HitsMetadata;
import co.elastic.clients.json.JsonData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ES 8.x 原生聚合结果解析器
 * <p>
 * 直接解析 ES 8.x Java Client 返回的聚合响应，不依赖 7.x API
 *
 * @author Rico Yu ricoyu520@gmail.com
 */
public final class AggResultSupport {
	
	private static final Logger log = LoggerFactory.getLogger(AggResultSupport.class);
	
	private AggResultSupport() {
	}
	
	/**
	 * 解析 Terms 聚合结果
	 * <p>
	 * 支持 StringTerms 和 LongTerms 两种类型
	 * 自动解包 Nested 聚合: 当顶层是 Nested 聚合时, 会递归进入内部查找 Terms 聚合
	 * <p>
	 * 每行带 {@code __agg__} 字段标识来源聚合名, 多个顶层 terms 聚合不会混在一起分不清
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @return 聚合结果列表，每个元素是一个桶的统计信息
	 */
	@SuppressWarnings("unchecked")
	public static <T> List<Map<String, T>> termsResult(Map<String, Aggregate> aggregations) {
		List<Map<String, Object>> aggResults = new ArrayList<>();
		
		if (aggregations == null || aggregations.isEmpty()) {
			return (List<Map<String, T>>) (List<?>) aggResults;
		}
		
		for (Map.Entry<String, Aggregate> entry : aggregations.entrySet()) {
			String aggName = entry.getKey();
			Aggregate aggregate = entry.getValue();
			if (aggregate == null) {
				continue;
			}
			
			// Nested 聚合自动解包, 继续往里找内部找桶
			if (aggregate.isNested()) {
				var nestedAgg = aggregate.nested();
				if (nestedAgg.aggregations() != null && !nestedAgg.aggregations().isEmpty()) {
					aggResults.addAll((List<Map<String, Object>>) (List<?>) termsResult(nestedAgg.aggregations()));
				}
				continue;
			}
			
			// 其余桶类结果统一按 kind 分派解析
			for (Map<String, Object> row : rowsFor(aggName, aggregate)) {
				row.put("__agg__", aggName);
				aggResults.add(row);
			}
		}
		
		return (List<Map<String, T>>) (List<?>) aggResults;
	}
	
	/**
	 * 解析单个 Terms 聚合结果
	 *
	 * @param aggregate ES 8.x 聚合对象
	 * @return 聚合结果列表
	 */
	@SuppressWarnings("unchecked")
	public static <T> List<Map<String, T>> termsResult(Aggregate aggregate) {
		List<Map<String, Object>> aggResults = new ArrayList<>();
		for (Map<String, Object> row : rowsFor("terms", aggregate)) {
			aggResults.add(row);
		}
		return (List<Map<String, T>>) (List<?>) aggResults;
	}
	
	/**
	 * 解析 Range 家族聚合结果，支持 range / date_range / ip_range / geo_distance
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @param aggName      聚合名称
	 * @return Map<String, Object> 聚合结果，key 为范围标识，value 为文档数量
	 */
	@SuppressWarnings("unchecked")
	public static <T> Map<String, T> rangeResult(Map<String, Aggregate> aggregations, String aggName) {
		Map<String, T> result = new HashMap<>();
		
		if (aggregations == null || aggregations.isEmpty()) {
			return result;
		}
		
		Aggregate aggregate = aggregations.get(aggName);
		if (aggregate == null) {
			log.warn("Aggregation [{}] not found in response", aggName);
			return result;
		}
		
		// P1-16: 支持 range 家族: range / date_range / ip_range / geo_distance
		if (aggregate.isRange()) {
			for (var bucket : bucketsOf(aggregate.range().buckets())) {
				String key = (bucket.key() != null && !bucket.key().isEmpty()) ? bucket.key() : rangeBoundaryKey(bucket.from(), bucket.to());
				result.put(key, (T) Long.valueOf(bucket.docCount()));
			}
		} else if (aggregate.isDateRange()) {
			for (var bucket : bucketsOf(aggregate.dateRange().buckets())) {
				String key = (bucket.key() != null && !bucket.key().isEmpty()) ? bucket.key() : rangeBoundaryKey(bucket.from(), bucket.to());
				result.put(key, (T) Long.valueOf(bucket.docCount()));
			}
		} else if (aggregate.isIpRange()) {
			for (var bucket : bucketsOf(aggregate.ipRange().buckets())) {
				String key = (bucket.key() != null && !bucket.key().isEmpty()) ? bucket.key() : rangeBoundaryKey(bucket.from(), bucket.to());
				result.put(key, (T) Long.valueOf(bucket.docCount()));
			}
		} else if (aggregate.isGeoDistance()) {
			for (var bucket : bucketsOf(aggregate.geoDistance().buckets())) {
				String key = (bucket.key() != null && !bucket.key().isEmpty()) ? bucket.key() : rangeBoundaryKey(bucket.from(), bucket.to());
				result.put(key, (T) Long.valueOf(bucket.docCount()));
			}
		} else {
			throw new UnsupportedOperationException("聚合 [" + aggName + "] 的结果类型 [" + aggregate._kind()
					+ "] 不是 range 家族, 无法按 range 解析");
		}
		
		return result;
	}
	
	/**
	 * 用 from/to 边界生成范围键, null 边界显示为 "*"
	 */
	private static String rangeBoundaryKey(Object from, Object to) {
		String fromStr = (from != null) ? String.valueOf(from) : "*";
		String toStr = (to != null) ? String.valueOf(to) : "*";
		return fromStr + "-" + toStr;
	}
	
	/**
	 * 解析 Histogram 聚合结果
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @param aggName      聚合名称
	 * @return Map<String, Object> 聚合结果，key 为桶的 key（数值），value 为文档数量
	 */
	@SuppressWarnings("unchecked")
	public static <T> Map<String, T> histogramResult(Map<String, Aggregate> aggregations, String aggName) {
		Map<String, T> result = new HashMap<>();
		
		if (aggregations == null || aggregations.isEmpty()) {
			return result;
		}
		
		Aggregate aggregate = aggregations.get(aggName);
		if (aggregate == null) {
			log.warn("Aggregation [{}] not found in response", aggName);
			return result;
		}
		
		// 处理 Histogram 聚合
		if (aggregate.isHistogram()) {
			for (co.elastic.clients.elasticsearch._types.aggregations.HistogramBucket bucket : bucketsOf(aggregate.histogram().buckets())) {
				// Histogram bucket 的 key 是 double 类型
				Double key = bucket.key();
				long docCount = bucket.docCount();
				
				log.debug("Histogram Bucket [{}]: Key={}, DocCount={}",
						aggName, key, docCount);
				result.put(String.valueOf(key), (T) Long.valueOf(docCount));
			}
		} else {
			throw new UnsupportedOperationException("聚合 [" + aggName + "] 的结果类型 [" + aggregate._kind()
					+ "] 不是 histogram, 无法按 histogram 解析");
		}
		
		return result;
	}
	
	/**
	 * 解析 Date Histogram 聚合结果
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @param aggName      聚合名称
	 * @return Map<String, Object> 聚合结果，key 为桶的 key（日期字符串或时间戳），value 为文档数量
	 */
	@SuppressWarnings("unchecked")
	public static <T> Map<String, T> dateHistogramResult(Map<String, Aggregate> aggregations, String aggName) {
		Map<String, T> result = new HashMap<>();
		
		if (aggregations == null || aggregations.isEmpty()) {
			return result;
		}
		
		Aggregate aggregate = aggregations.get(aggName);
		if (aggregate == null) {
			log.warn("Aggregation [{}] not found in response", aggName);
			return result;
		}
		
		// 处理 Date Histogram 聚合
		if (aggregate.isDateHistogram()) {
			for (co.elastic.clients.elasticsearch._types.aggregations.DateHistogramBucket bucket : bucketsOf(aggregate.dateHistogram().buckets())) {
				// P1-18: 优先使用 key_as_string(请求里的 format 生效), 没有则用 epoch 毫秒
				String key = (bucket.keyAsString() != null && !bucket.keyAsString().isEmpty())
						? bucket.keyAsString() : String.valueOf(bucket.key());
				long docCount = bucket.docCount();
				log.debug("Date Histogram Bucket [{}]: Key={}, DocCount={}", aggName, key, docCount);
				result.put(key, (T) Long.valueOf(docCount));
			}
		} else if (aggregate.isAutoDateHistogram()) {
			// P1-36: auto_date_histogram 与 date_histogram 同用 DateHistogramBucket, 同样优先 keyAsString
			var adhb = aggregate.autoDateHistogram().buckets();
			if (adhb.isArray()) {
				for (var bucket : adhb.array()) {
					String key = (bucket.keyAsString() != null && !bucket.keyAsString().isEmpty())
							? bucket.keyAsString() : String.valueOf(bucket.key());
					long docCount = bucket.docCount();
					result.put(key, (T) Long.valueOf(docCount));
				}
			} else {
				for (var bucket : adhb.keyed().values()) {
					String key = (bucket.keyAsString() != null && !bucket.keyAsString().isEmpty())
							? bucket.keyAsString() : String.valueOf(bucket.key());
					long docCount = bucket.docCount();
					result.put(key, (T) Long.valueOf(docCount));
				}
			}
		} else {
			throw new UnsupportedOperationException("聚合 [" + aggName + "] 的结果类型 [" + aggregate._kind()
					+ "] 不是 date_histogram, 无法按 dateHistogram 解析");
		}
		
		return result;
	}
	
	/**
	 * 解析 Min 聚合结果
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @param aggName      聚合名称
	 * @return Double 最小值；ES 客户端在无匹配文档时返回 0.0（基本类型 double 装箱），
	 * 调用方需配合 value_count 聚合判断是否真正有数据
	 */
	public static Double minResult(Map<String, Aggregate> aggregations, String aggName) {
		if (aggregations == null || aggregations.isEmpty()) {
			return null;
		}
		
		Aggregate aggregate = aggregations.get(aggName);
		if (aggregate == null) {
			log.warn("Aggregation [{}] not found in response", aggName);
			return null;
		}
		
		// 处理 Min 聚合
		if (aggregate.isMin()) {
			MinAggregate minAggregate = aggregate.min();
			Double value = minAggregate.value();
			
			log.debug("Min Aggregation [{}]: Value={}", aggName, value);
			return value;
		} else {
			log.warn("Aggregation [{}] is not a Min aggregation, type: {}", aggName, aggregate._kind());
			return null;
		}
	}
	
	/**
	 * 解析 Max 聚合结果
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @param aggName      聚合名称
	 * @return Double 最大值；ES 客户端在无匹配文档时返回 0.0（基本类型 double 装箱），
	 * 调用方需配合 value_count 聚合判断是否真正有数据
	 */
	public static Double maxResult(Map<String, Aggregate> aggregations, String aggName) {
		if (aggregations == null || aggregations.isEmpty()) {
			return null;
		}
		
		Aggregate aggregate = aggregations.get(aggName);
		if (aggregate == null) {
			log.warn("Aggregation [{}] not found in response", aggName);
			return null;
		}
		
		// 处理 Max 聚合
		if (aggregate.isMax()) {
			MaxAggregate maxAggregate = aggregate.max();
			Double value = maxAggregate.value();
			
			log.debug("Max Aggregation [{}]: Value={}", aggName, value);
			return value;
		} else {
			log.warn("Aggregation [{}] is not a Max aggregation, type: {}", aggName, aggregate._kind());
			return null;
		}
	}
	
	/**
	 * 解析 Avg 聚合结果
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @param aggName      聚合名称
	 * @return Double 平均值；ES 客户端在无匹配文档时返回 0.0（基本类型 double 装箱），
	 * 调用方需配合 value_count 聚合判断是否真正有数据
	 */
	public static Double avgResult(Map<String, Aggregate> aggregations, String aggName) {
		if (aggregations == null || aggregations.isEmpty()) {
			return null;
		}
		
		Aggregate aggregate = aggregations.get(aggName);
		if (aggregate == null) {
			log.warn("Aggregation [{}] not found in response", aggName);
			return null;
		}
		
		// 处理 Avg 聚合
		if (aggregate.isAvg()) {
			AvgAggregate avgAggregate = aggregate.avg();
			Double value = avgAggregate.value();
			
			log.debug("Avg Aggregation [{}]: Value={}", aggName, value);
			return value;
		} else {
			log.warn("Aggregation [{}] is not an Avg aggregation, type: {}", aggName, aggregate._kind());
			return null;
		}
	}
	
	/**
	 * 解析 Sum 聚合结果
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @param aggName      聚合名称
	 * @return Double 总和值；ES 客户端在无匹配文档时返回 0.0（基本类型 double 装箱），
	 * 调用方需配合 value_count 聚合判断是否真正有数据
	 */
	public static Double sumResult(Map<String, Aggregate> aggregations, String aggName) {
		if (aggregations == null || aggregations.isEmpty()) {
			return null;
		}
		
		Aggregate aggregate = aggregations.get(aggName);
		if (aggregate == null) {
			log.warn("Aggregation [{}] not found in response", aggName);
			return null;
		}
		
		// 处理 Sum 聚合
		if (aggregate.isSum()) {
			SumAggregate sumAggregate = aggregate.sum();
			Double value = sumAggregate.value();
			
			log.debug("Sum Aggregation [{}]: Value={}", aggName, value);
			return value;
		} else {
			log.warn("Aggregation [{}] is not a Sum aggregation, type: {}", aggName, aggregate._kind());
			return null;
		}
	}
	
	/**
	 * 解析 Stats 聚合结果
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @param aggName      聚合名称
	 * @return StatsAggResult 包含 count, min, max, avg, sum 的结果对象；当 count == 0 时 min/max/avg/sum 为 null
	 */
	public static StatsAggResult statsResult(Map<String, Aggregate> aggregations, String aggName) {
		if (aggregations == null || aggregations.isEmpty()) {
			return null;
		}
		
		Aggregate aggregate = aggregations.get(aggName);
		if (aggregate == null) {
			log.warn("Aggregation [{}] not found in response", aggName);
			return null;
		}
		
		// 处理 Stats 聚合
		if (aggregate.isStats()) {
			StatsAggregate statsAggregate = aggregate.stats();
			
			long count = statsAggregate.count();
			
			// count == 0 表示无匹配文档，ES 客户端将 min/max/avg/sum 填充为 0.0（基本类型 double），
			// 此处统一返回 null 以区分“无数据”和“真实值为 0”的语义
			if (count == 0) {
				log.debug("Stats Aggregation [{}]: Count=0, no data — metric fields set to null", aggName);
				return StatsAggResult.builder()
						.name(aggName)
						.count(0L)
						.build();
			}
			
			Double min = statsAggregate.min();
			Double max = statsAggregate.max();
			Double avg = statsAggregate.avg();
			Double sum = statsAggregate.sum();
			
			log.debug("Stats Aggregation [{}]: Count={}, Min={}, Max={}, Avg={}, Sum={}",
					aggName, count, min, max, avg, sum);
			
			return StatsAggResult.builder()
					.name(aggName)
					.count(count)
					.min(min)
					.max(max)
					.avg(avg)
					.sum(sum)
					.build();
		} else {
			log.warn("Aggregation [{}] is not a Stats aggregation, type: {}", aggName, aggregate._kind());
			return null;
		}
	}
	
	/**
	 * 解析 Extended Stats 聚合结果
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @param aggName      聚合名称
	 * @return ExtendedStatsAggResult 包含扩展统计信息；当 count == 0 时 min/max/avg/sum 等指标字段为 null
	 */
	public static ExtendedStatsAggResult extendedStatsResult(Map<String, Aggregate> aggregations, String aggName) {
		if (aggregations == null || aggregations.isEmpty()) {
			return null;
		}
		
		Aggregate aggregate = aggregations.get(aggName);
		if (aggregate == null) {
			log.warn("Aggregation [{}] not found in response", aggName);
			return null;
		}
		
		// 处理 Extended Stats 聚合
		if (aggregate.isExtendedStats()) {
			ExtendedStatsAggregate extStats = aggregate.extendedStats();
			
			long count = extStats.count();
			
			// count == 0 表示无匹配文档，ES 客户端将各指标填充为 0.0（基本类型 double），
			// 此处统一返回 null 以区分“无数据”和“真实值为 0”的语义
			if (count == 0) {
				log.debug("Extended Stats Aggregation [{}]: Count=0, no data — metric fields set to null", aggName);
				return ExtendedStatsAggResult.builder()
						.name(aggName)
						.count(0L)
						.build();
			}
			
			Double min = extStats.min();
			Double max = extStats.max();
			Double avg = extStats.avg();
			Double sum = extStats.sum();
			Double sumOfSquares = extStats.sumOfSquares();
			Double variance = extStats.variance();
			Double variancePopulation = extStats.variancePopulation();
			Double varianceSampling = extStats.varianceSampling();
			Double stdDeviation = extStats.stdDeviation();
			Double stdDeviationPopulation = extStats.stdDeviationPopulation();
			Double stdDeviationSampling = extStats.stdDeviationSampling();
			
			Double upper = null;
			Double lower = null;
			Double upperPopulation = null;
			Double lowerPopulation = null;
			Double upperSampling = null;
			Double lowerSampling = null;
			if (extStats.stdDeviationBounds() != null) {
				upper = extStats.stdDeviationBounds().upper();
				lower = extStats.stdDeviationBounds().lower();
				upperPopulation = extStats.stdDeviationBounds().upperPopulation();
				lowerPopulation = extStats.stdDeviationBounds().lowerPopulation();
				upperSampling = extStats.stdDeviationBounds().upperSampling();
				lowerSampling = extStats.stdDeviationBounds().lowerSampling();
			}
			
			log.debug("Extended Stats Aggregation [{}]: Count={}, Min={}, Max={}, Avg={}, Sum={}, SumOfSquares={}, Variance={}, StdDeviation={}",
					aggName, count, min, max, avg, sum, sumOfSquares, variance, stdDeviation);
			
			return ExtendedStatsAggResult.builder()
					.name(aggName)
					.count(count)
					.min(min)
					.max(max)
					.avg(avg)
					.sum(sum)
					.sumOfSquares(sumOfSquares)
					.variance(variance)
					.variancePopulation(variancePopulation)
					.varianceSampling(varianceSampling)
					.stdDeviation(stdDeviation)
					.stdDeviationPopulation(stdDeviationPopulation)
					.stdDeviationSampling(stdDeviationSampling)
					.stdDeviationBoundsUpper(upper)
					.stdDeviationBoundsLower(lower)
					.stdDeviationBoundsUpperPopulation(upperPopulation)
					.stdDeviationBoundsLowerPopulation(lowerPopulation)
					.stdDeviationBoundsUpperSampling(upperSampling)
					.stdDeviationBoundsLowerSampling(lowerSampling)
					.build();
		} else {
			log.warn("Aggregation [{}] is not an Extended Stats aggregation, type: {}", aggName, aggregate._kind());
			return null;
		}
	}
	
	/**
	 * 解析 Cardinality 聚合结果
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @param aggName      聚合名称
	 * @return Long 去重后的唯一值数量
	 */
	public static Long cardinalityResult(Map<String, Aggregate> aggregations, String aggName) {
		if (aggregations == null || aggregations.isEmpty()) {
			return null;
		}
		
		Aggregate aggregate = aggregations.get(aggName);
		if (aggregate == null) {
			log.warn("Aggregation [{}] not found in response", aggName);
			return null;
		}
		
		// 处理 Cardinality 聚合
		if (aggregate.isCardinality()) {
			CardinalityAggregate cardinalityAggregate = aggregate.cardinality();
			Long value = cardinalityAggregate.value();
			
			log.debug("Cardinality Aggregation [{}]: Value={}", aggName, value);
			return value;
		} else {
			log.warn("Aggregation [{}] is not a Cardinality aggregation, type: {}", aggName, aggregate._kind());
			return null;
		}
	}
	
	/**
	 * 解析 Value Count 聚合结果
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @param aggName      聚合名称
	 * @return ValueCountAggResult 包含聚合名称和非空值数量（不做去重）
	 */
	public static ValueCountAggResult valueCountResult(Map<String, Aggregate> aggregations, String aggName) {
		if (aggregations == null || aggregations.isEmpty()) {
			return null;
		}
		
		Aggregate aggregate = aggregations.get(aggName);
		if (aggregate == null) {
			log.warn("Aggregation [{}] not found in response", aggName);
			return null;
		}
		
		// 处理 Value Count 聚合
		if (aggregate.isValueCount()) {
			ValueCountAggregate valueCountAggregate = aggregate.valueCount();
			long value = (long) valueCountAggregate.value();
			
			log.debug("Value Count Aggregation [{}]: Value={}", aggName, value);
			return ValueCountAggResult.builder()
					.name(aggName)
					.value(value)
					.build();
		} else {
			log.warn("Aggregation [{}] is not a Value Count aggregation, type: {}", aggName, aggregate._kind());
			return null;
		}
	}
	
	/**
	 * 解析 Composite 聚合结果（多个子聚合的组合）
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @return Map<String, Object> 包含所有子聚合结果的 Map
	 */
	@SuppressWarnings("unchecked")
	public static <T> Map<String, T> compositeResult(Map<String, Aggregate> aggregations) {
		Map<String, Object> result = new HashMap<>();
		
		if (aggregations == null || aggregations.isEmpty()) {
			return (Map<String, T>) (Map<?, ?>) result;
		}
		
		// 遍历所有聚合，根据类型分别解析
		for (Map.Entry<String, Aggregate> entry : aggregations.entrySet()) {
			String aggName = entry.getKey();
			Aggregate aggregate = entry.getValue();
			
			if (aggregate == null) {
				continue;
			}
			
			// 根据聚合类型调用相应的解析方法
			if (aggregate.isStats()) {
				result.put(aggName, statsResult(aggregations, aggName));
			} else if (aggregate.isExtendedStats()) {
				result.put(aggName, extendedStatsResult(aggregations, aggName));
			} else if (aggregate.isCardinality()) {
				result.put(aggName, cardinalityResult(aggregations, aggName));
			} else if (aggregate.isValueCount()) {
				ValueCountAggResult valueCountAggResult = valueCountResult(aggregations, aggName);
				result.put(aggName, Long.valueOf(valueCountAggResult.getValue()));
			} else if (aggregate.isSum()) {
				result.put(aggName, sumResult(aggregations, aggName));
			} else if (aggregate.isAvg()) {
				result.put(aggName, avgResult(aggregations, aggName));
			} else if (aggregate.isMin()) {
				result.put(aggName, minResult(aggregations, aggName));
			} else if (aggregate.isMax()) {
				result.put(aggName, maxResult(aggregations, aggName));
			} else if (isBucketKind(aggregate)) {
				result.put(aggName, termsResult(aggregate));
			} else {
				throw new UnsupportedOperationException("聚合 [" + aggName + "] 的结果类型 [" + aggregate._kind()
						+ "] 解析层还没有分支, 已支持的桶类型: " + SUPPORTED_BUCKET_KINDS);
			}
		}
		
		return (Map<String, T>) (Map<?, ?>) result;
	}
	
	/**
	 * 解析子聚合结果（通用方法）
	 *
	 * @param subAggregations 子聚合 Map (name -> Aggregate)
	 * @return 包含所有子聚合结果的 Map
	 */
	@SuppressWarnings("unchecked")
	public static Map<String, Object> parseSubAggregations(Map<String, Aggregate> subAggregations) {
		Map<String, Object> result = new HashMap<>();
		
		if (subAggregations == null || subAggregations.isEmpty()) {
			return result;
		}
		
		// 遍历所有子聚合，根据类型分别解析
		for (Map.Entry<String, Aggregate> entry : subAggregations.entrySet()) {
			String aggName = entry.getKey();
			Aggregate aggregate = entry.getValue();
			
			if (aggregate == null) {
				continue;
			}
			
			// 根据聚合类型调用相应的解析方法
			if (aggregate.isStats()) {
				result.put(aggName, statsResult(subAggregations, aggName));
			} else if (aggregate.isExtendedStats()) {
				result.put(aggName, extendedStatsResult(subAggregations, aggName));
			} else if (aggregate.isCardinality()) {
				result.put(aggName, cardinalityResult(subAggregations, aggName));
			} else if (aggregate.isValueCount()) {
				result.put(aggName, valueCountResult(subAggregations, aggName));
			} else if (aggregate.isSum()) {
				result.put(aggName, sumResult(subAggregations, aggName));
			} else if (aggregate.isAvg()) {
				result.put(aggName, avgResult(subAggregations, aggName));
			} else if (aggregate.isMin()) {
				result.put(aggName, minResult(subAggregations, aggName));
			} else if (aggregate.isMax()) {
				result.put(aggName, maxResult(subAggregations, aggName));
			} else if (isBucketKind(aggregate)) {
				result.put(aggName, rowsFor(aggName, aggregate));
			} else if (aggregate.isRange() || aggregate.isDateRange() || aggregate.isIpRange() || aggregate.isGeoDistance()) {
				result.put(aggName, rangeResult(subAggregations, aggName));
			} else if (aggregate.isHistogram()) {
				result.put(aggName, histogramResult(subAggregations, aggName));
			} else if (aggregate.isDateHistogram() || aggregate.isAutoDateHistogram()) {
				result.put(aggName, dateHistogramResult(subAggregations, aggName));
			} else if (aggregate.isTopHits()) {
				result.put(aggName, topHitsRows(aggregate.topHits()));
			}
			// P1-17: 单桶聚合(global/sampler/missing/filter/nested)展开子聚合
			else if (aggregate.isGlobal()) {
				result.put(aggName, singleBucketRow(aggName, aggregate.global()));
			} else if (aggregate.isSampler()) {
				result.put(aggName, singleBucketRow(aggName, aggregate.sampler()));
			} else if (aggregate.isMissing()) {
				result.put(aggName, singleBucketRow(aggName, aggregate.missing()));
			} else if (aggregate.isFilter()) {
				result.put(aggName, singleBucketRow(aggName, aggregate.filter()));
			} else if (aggregate.isNested()) {
				NestedAggregate nested = aggregate.nested();
				Map<String, Object> row = new LinkedHashMap<>();
				row.put("doc_count", nested.docCount());
				if (nested.aggregations() != null && !nested.aggregations().isEmpty()) {
					row.putAll(parseSubAggregations(nested.aggregations()));
				}
				result.put(aggName, row);
			}
			// P1-17: percentiles / percentile_ranks
			else if (aggregate.isTdigestPercentiles() || aggregate.isHdrPercentiles()
					|| aggregate.isTdigestPercentileRanks() || aggregate.isHdrPercentileRanks()) {
				result.put(aggName, percentilesMap(aggregate));
			}
			// P1-17: string_stats
			else if (aggregate.isStringStats()) {
				result.put(aggName, stringStatsMap(aggregate.stringStats()));
			}
			// P1-17: filters 多过滤条件聚合
			else if (aggregate.isFilters()) {
				result.put(aggName, rowsFor(aggName, aggregate));
			}
			// P1-17: geotile_grid
			else if (aggregate.isGeotileGrid()) {
				result.put(aggName, rowsFor(aggName, aggregate));
			} else {
				throw new UnsupportedOperationException("子聚合 [" + aggName + "] 的结果类型 [" + aggregate._kind()
						+ "] 解析层还没有分支, 已支持的桶类型: " + SUPPORTED_BUCKET_KINDS);
			}
		}
		
		return result;
	}
	
	/**
	 * 解析 Filter 聚合结果
	 * <p>
	 * Filter 聚合返回单个桶, 包含 doc_count 和子聚合结果
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @param aggName      聚合名称
	 * @return Map 包含 doc_count 和所有子聚合结果
	 */
	@SuppressWarnings("unchecked")
	public static Map<String, Object> filterResult(Map<String, Aggregate> aggregations, String aggName) {
		Map<String, Object> result = new HashMap<>();
		
		if (aggregations == null || aggregations.isEmpty()) {
			return result;
		}
		
		Aggregate aggregate = aggregations.get(aggName);
		if (aggregate == null) {
			log.warn("Filter aggregation [{}] not found in response", aggName);
			return result;
		}
		
		if (aggregate.isFilter()) {
			var filterAgg = aggregate.filter();
			result.put("doc_count", filterAgg.docCount());
			
			// 解析子聚合并平铺到顶层
			if (filterAgg.aggregations() != null && !filterAgg.aggregations().isEmpty()) {
				Map<String, Object> subAggResults = parseSubAggregations(filterAgg.aggregations());
				result.putAll(subAggResults);
			}
		} else {
			log.warn("Aggregation [{}] is not a filter aggregation, type: {}", aggName, aggregate._kind());
		}
		
		return result;
	}
	
	/**
	 * 获取 Terms 聚合的总桶数
	 *
	 * @param aggregations ES 8.x 聚合 Map (name -> Aggregate)
	 * @return 总桶数
	 */
	public static Integer termsTotalBuckets(Map<String, Aggregate> aggregations) {
		if (aggregations == null || aggregations.isEmpty()) {
			return 0;
		}
		
		for (Map.Entry<String, Aggregate> entry : aggregations.entrySet()) {
			Aggregate aggregate = entry.getValue();
			
			if (aggregate == null) {
				continue;
			}
			
			if (isBucketKind(aggregate)) {
				return rowsFor(entry.getKey(), aggregate).size();
			}
		}
		
		return 0;
	}
	
	/**
	 * multi_terms 桶解析: key 保持成 List<String>(每个分组字段一项), 另附 key_as_string,
	 * 子聚合按已有约定平铺进同一行
	 */
	private static <T> List<Map<String, T>> multiTermsRows(MultiTermsAggregate multiTerms) {
		List<Map<String, T>> rows = new ArrayList<>();
		Buckets<MultiTermsBucket> buckets = multiTerms.buckets();
		if (buckets == null || !buckets.isArray()) {
			return rows;
		}
		for (MultiTermsBucket bucket : buckets.array()) {
			Map<String, T> result = new HashMap<>();
			List<String> keys = new ArrayList<>();
			for (FieldValue value : bucket.key()) {
				keys.add(value.isString() ? value.stringValue() : String.valueOf(value._get()));
			}
			result.put("key", (T) keys);
			if (bucket.keyAsString() != null) {
				result.put("key_as_string", (T) bucket.keyAsString());
			}
			result.put("doc_count", (T) Long.valueOf(bucket.docCount()));
			if (bucket.aggregations() != null && !bucket.aggregations().isEmpty()) {
				Map<String, Object> subAggMap = parseSubAggregations(bucket.aggregations());
				for (Map.Entry<String, Object> entry : subAggMap.entrySet()) {
					result.put(entry.getKey(), (T) entry.getValue());
				}
			}
			rows.add(result);
		}
		return rows;
	}
	
	/**
	 * 解析层已支持的桶类结果类型。名单之外的 kind 一律抛异常点名,
	 * 不再像之前那样返回空集合让调用方以为"没有数据"
	 */
	private static final java.util.EnumSet<Aggregate.Kind> SUPPORTED_BUCKET_KINDS = java.util.EnumSet.of(
			Aggregate.Kind.Sterms, Aggregate.Kind.Lterms, Aggregate.Kind.Dterms, Aggregate.Kind.MultiTerms,
			Aggregate.Kind.Composite, Aggregate.Kind.Sigsterms, Aggregate.Kind.Siglterms,
			Aggregate.Kind.Srareterms, Aggregate.Kind.Lrareterms);
	
	private static boolean isBucketKind(Aggregate aggregate) {
		return aggregate != null && SUPPORTED_BUCKET_KINDS.contains(aggregate._kind());
	}
	
	/**
	 * 按结果类型把桶解析成行: key、doc_count, 子聚合平铺到同一行
	 */
	private static List<Map<String, Object>> rowsFor(String aggName, Aggregate aggregate) {
		List<Map<String, Object>> rows = new ArrayList<>();
		if (aggregate == null) {
			return rows;
		}
		switch (aggregate._kind()) {
			case Sterms:
				for (StringTermsBucket bucket : bucketsOf(aggregate.sterms().buckets())) {
					rows.add(bucketRow(safeKeyString(bucket.key()), bucket.docCount(), bucket.aggregations()));
				}
				// P1-21: terms 截断告警, sum_other_doc_count > 0 表示有桶被 ES 截断未返回
				try {
					long otherCount = aggregate.sterms().sumOtherDocCount();
					if (otherCount > 0) {
						log.warn("聚合 [{}] 有 {} 条文档被 sum_other_doc_count 截断未返回, 考虑增大 size 参数", aggName, otherCount);
					}
				} catch (Exception ignored) {
					// ES 客户端版本可能不支持此方法, 忽略
				}
				return rows;
			case Lterms:
				for (LongTermsBucket bucket : bucketsOf(aggregate.lterms().buckets())) {
					rows.add(bucketRow(bucket.keyAsString(), bucket.docCount(), bucket.aggregations()));
				}
				return rows;
			case Dterms:
				for (DoubleTermsBucket bucket : bucketsOf(aggregate.dterms().buckets())) {
					rows.add(bucketRow(bucket.keyAsString(), bucket.docCount(), bucket.aggregations()));
				}
				return rows;
			case Sigsterms:
				for (SignificantStringTermsBucket bucket : bucketsOf(aggregate.sigsterms().buckets())) {
					rows.add(bucketRow(bucket.key(), bucket.docCount(), bucket.aggregations()));
				}
				return rows;
			case Siglterms:
				for (SignificantLongTermsBucket bucket : bucketsOf(aggregate.siglterms().buckets())) {
					rows.add(bucketRow(bucket.keyAsString(), bucket.docCount(), bucket.aggregations()));
				}
				return rows;
			case Srareterms:
				for (StringRareTermsBucket bucket : bucketsOf(aggregate.srareterms().buckets())) {
					rows.add(bucketRow(bucket.key(), bucket.docCount(), bucket.aggregations()));
				}
				return rows;
			case Lrareterms:
				for (LongRareTermsBucket bucket : bucketsOf(aggregate.lrareterms().buckets())) {
					rows.add(bucketRow(bucket.keyAsString(), bucket.docCount(), bucket.aggregations()));
				}
				return rows;
			case MultiTerms:
				return multiTermsRows(aggregate.multiTerms());
			case Composite:
				for (CompositeBucket bucket : bucketsOf(aggregate.composite().buckets())) {
					rows.add(bucketRow(compositeKey(bucket.key()), bucket.docCount(), bucket.aggregations()));
				}
				return rows;
			default:
				throw new UnsupportedOperationException("聚合 [" + aggName + "] 的结果类型 [" + aggregate._kind()
						+ "] 解析层还没有分支, 已支持的桶类型: " + SUPPORTED_BUCKET_KINDS);
		}
	}
	
	/**
	 * 桶有两种形态(array 与 keyed), 只认 array 会让 keyed 结果解析成空列表
	 */
	private static <B> List<B> bucketsOf(Buckets<B> buckets) {
		if (buckets == null) {
			return new ArrayList<>();
		}
		if (buckets.isArray()) {
			return buckets.array();
		}
		return new ArrayList<>(buckets.keyed().values());
	}
	
	private static Map<String, Object> bucketRow(Object key, long docCount, Map<String, Aggregate> subAggregations) {
		Map<String, Object> row = new LinkedHashMap<>();
		row.put("key", key);
		row.put("doc_count", docCount);
		if (subAggregations != null && !subAggregations.isEmpty()) {
			row.putAll(parseSubAggregations(subAggregations));
		}
		return row;
	}
	
	/**
	 * composite 的 key 是「源字段名 -> 值」: 单源字段直接给值, 多源字段给一个 Map
	 */
	private static Object compositeKey(Map<String, FieldValue> key) {
		if (key == null || key.isEmpty()) {
			return null;
		}
		if (key.size() == 1) {
			return fieldToString(key.values().iterator().next());
		}
		Map<String, Object> parts = new LinkedHashMap<>();
		for (Map.Entry<String, FieldValue> entry : key.entrySet()) {
			parts.put(entry.getKey(), fieldToString(entry.getValue()));
		}
		return parts;
	}
	
	private static String fieldToString(FieldValue value) {
		if (value == null) {
			return null;
		}
		return value.isString() ? value.stringValue() : String.valueOf(value._get());
	}
	
	/**
	 * P1-19: 安全提取 FieldValue 为字符串, 避免数值/布尔/null key 调 stringValue() 抛 IllegalStateException
	 */
	private static String safeKeyString(FieldValue value) {
		if (value == null || value.isNull()) {
			return null;
		}
		if (value.isString()) {
			return value.stringValue();
		}
		return String.valueOf(value._get());
	}
	
	/**
	 * P1-17: 单桶聚合(global/sampler/missing/filter)解析: doc_count + 子聚合平铺
	 */
	private static Map<String, Object> singleBucketRow(String aggName, SingleBucketAggregateBase singleBucket) {
		Map<String, Object> row = new LinkedHashMap<>();
		row.put("doc_count", singleBucket.docCount());
		if (singleBucket.aggregations() != null && !singleBucket.aggregations().isEmpty()) {
			row.putAll(parseSubAggregations(singleBucket.aggregations()));
		}
		return row;
	}
	
	/**
	 * P1-17: percentiles / percentile_ranks 解析: 返回 Map<百分位名, 值>
	 */
	private static Map<String, Object> percentilesMap(Aggregate aggregate) {
		Map<String, Object> map = new LinkedHashMap<>();
		PercentilesAggregateBase base;
		if (aggregate.isTdigestPercentiles()) {
			base = aggregate.tdigestPercentiles();
		} else if (aggregate.isHdrPercentiles()) {
			base = aggregate.hdrPercentiles();
		} else if (aggregate.isTdigestPercentileRanks()) {
			base = aggregate.tdigestPercentileRanks();
		} else {
			base = aggregate.hdrPercentileRanks();
		}
		co.elastic.clients.elasticsearch._types.aggregations.Percentiles p = base.values();
		if (p.isArray()) {
			for (var item : p.array()) {
				map.put(String.valueOf(item.key()), item.value());
			}
		} else if (p.isKeyed()) {
			for (var entry : p.keyed().entrySet()) {
				map.put(entry.getKey(), entry.getValue());
			}
		}
		return map;
	}
	
	/**
	 * P1-17: string_stats 解析
	 */
	private static Map<String, Object> stringStatsMap(StringStatsAggregate agg) {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("count", agg.count());
		map.put("min_length", agg.minLength());
		map.put("max_length", agg.maxLength());
		map.put("avg_length", agg.avgLength());
		map.put("entropy", agg.entropy());
		return map;
	}
	
	/**
	 * top_hits 还原成真实命中文档: _index/_id 必有, _score/_source/sort 有则写
	 */
	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> topHitsRows(TopHitsAggregate topHits) {
		List<Map<String, Object>> rows = new ArrayList<>();
		HitsMetadata<JsonData> hits = topHits == null ? null : topHits.hits();
		if (hits == null || hits.hits() == null) {
			return rows;
		}
		for (Hit<JsonData> hit : hits.hits()) {
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("_index", hit.index());
			row.put("_id", hit.id());
			if (hit.score() != null) {
				row.put("_score", hit.score());
			}
			JsonData source = hit.source();
			if (source != null) {
				Map<String, Object> asMap = (Map<String, Object>) source.to(Map.class);
				row.put("_source", asMap);
			}
			if (hit.sort() != null && !hit.sort().isEmpty()) {
				List<Object> sortValues = new ArrayList<>();
				for (FieldValue value : hit.sort()) {
					sortValues.add(value == null ? null : value._get());
				}
				row.put("sort", sortValues);
			}
			rows.add(row);
		}
		return rows;
	}
	
}
