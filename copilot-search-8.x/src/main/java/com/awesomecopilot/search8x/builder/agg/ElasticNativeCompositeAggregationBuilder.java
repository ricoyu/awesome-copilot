package com.awesomecopilot.search8x.builder.agg;

import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.Time;
import co.elastic.clients.elasticsearch._types.aggregations.Aggregate;
import co.elastic.clients.elasticsearch._types.aggregations.Aggregation;
import co.elastic.clients.elasticsearch._types.aggregations.CompositeAggregationSource;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import com.awesomecopilot.search8x.ElasticUtils;
import com.awesomecopilot.search8x.enums.CalendarInterval;
import com.awesomecopilot.search8x.exception.ElasticsearchOperationException;
import com.awesomecopilot.search8x.vo.CompositeResult;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ES 原生 composite 聚合入口(Aggs.compositeAgg), 与 {@link ElasticCompositeAggregationBuilder}
 * (一次请求挂多个聚合的组装器)不同: 这里产出的是 DSL 里的 "composite" 聚合本身,
 * 支持多源分组、after 游标续页, 响应透出 after_key: 官方推荐用它遍历全部分桶。
 * <p>
 * 注: 8.19 客户端的 CompositeAggregation 没有暴露子聚合入口, 所以本 builder 不提供 subAggregation。
 * <p>
 * 用法:
 * <pre>
 * CompositeResult page = ElasticUtils.Aggs.compositeAgg("orders")
 *         .size(100)
 *         .termsSource("province", "province")
 *         .dateHistogramSource("month", "pay_time", CalendarInterval.MONTH)
 *         .get();
 * // 续页: 把 page.getAfterKey() 传给下一次请求的 after(...)
 * </pre>
 */
public class ElasticNativeCompositeAggregationBuilder extends AbstractAggregationBuilder {

	/** 聚合在请求里的固定名称 */
	private static final String COMPOSITE_AGG_NAME = "composite";

	private Integer size;
	private Map<String, Object> after;
	/**
	 * 分组源清单, 每个源是一个只有一个 entry 的 Map(源名 -> 源定义), ES 要求就是这个形状。
	 * 源名的作用: 它既是结果行里这个源的分桶值挂在哪个 key 下, 也是 after_key 里游标的 key。
	 * 例: termsSource("province","province") + dateHistogramSource("month","pay_time",MONTH) 时,
	 * 行形状 = {"key":{"province":"江苏","month":1735689600000}, "doc_count":5, ...},
	 * after_key = {"province":"江苏","month":1735689600000}, 续页 after(它) 原样传回。
	 * 单源时行里的 key 就是值本身(如 "key":"江苏"), 多源才是上面这种按源名拆分的 Map。
	 */
	private final List<Map<String, CompositeAggregationSource>> sources = new ArrayList<>();

	public ElasticNativeCompositeAggregationBuilder(String... indices) {
		this.indices = indices;
		this.name = COMPOSITE_AGG_NAME;
	}

	/** 每页返回的桶数, 对应原生 composite.size(默认 10) */
	public ElasticNativeCompositeAggregationBuilder size(Integer size) {
		this.size = size;
		return this;
	}

	/**
	 * 续页游标, 对应原生 composite.after: 传上一页 {@link CompositeResult#getAfterKey()} 即可。
	 * key 是源名称, value 是上一页对应源的 key 值。
	 */
	public ElasticNativeCompositeAggregationBuilder after(Map<String, Object> after) {
		this.after = after;
		return this;
	}

	/**
	 * terms 分组源: 按 field 的分桶值分组, 源名(name)决定结果行和 after_key 里这个值挂的 key。
	 * 例: termsSource("province", "province") → 行里 {"province":"江苏"}, after_key 里 {"province":"江苏"}。
	 * name 和 field 允许不同(name 只是这一路的标签, 多源时用来区分)。
	 */
	public ElasticNativeCompositeAggregationBuilder termsSource(String name, String field) {
		sources.add(singleSource(name, CompositeAggregationSource.of(s -> s.terms(t -> t.field(field)))));
		return this;
	}

	/** terms 分组源, 指定正序/倒序(影响翻页顺序) */
	public ElasticNativeCompositeAggregationBuilder termsSource(String name, String field, boolean ascending) {
		final co.elastic.clients.elasticsearch._types.SortOrder order =
				ascending ? co.elastic.clients.elasticsearch._types.SortOrder.Asc
						: co.elastic.clients.elasticsearch._types.SortOrder.Desc;
		sources.add(singleSource(name, CompositeAggregationSource.of(s -> s.terms(t -> t.field(field).order(order)))));
		return this;
	}

	/** date_histogram 分组源(日历间隔), 对应原生 composite sources 里的 date_histogram */
	public ElasticNativeCompositeAggregationBuilder dateHistogramSource(String name, String field, CalendarInterval interval) {
		// composite 的 date_histogram 源间隔是 Time 类型, 取封装枚举的小写名(month/day/...)与 ES 原生取值一致
		final String intervalName = interval.name().toLowerCase();
		sources.add(singleSource(name, CompositeAggregationSource.of(
				s -> s.dateHistogram(d -> d.field(field).calendarInterval(Time.of(ti -> ti.time(intervalName)))))));
		return this;
	}

	/** histogram 分组源(固定间隔), 对应原生 composite sources 里的 histogram */
	public ElasticNativeCompositeAggregationBuilder histogramSource(String name, String field, double interval) {
		sources.add(singleSource(name, CompositeAggregationSource.of(
				s -> s.histogram(h -> h.field(field).interval(interval)))));
		return this;
	}

	private Map<String, CompositeAggregationSource> singleSource(String name, CompositeAggregationSource source) {
		Map<String, CompositeAggregationSource> m = new LinkedHashMap<>();
		m.put(name, source);
		return m;
	}

	public Aggregation build() {
		final List<Map<String, CompositeAggregationSource>> srcs = new ArrayList<>(sources);
		final Integer aggSize = size;
		final Map<String, FieldValue> afterValues = (after == null) ? null : toFieldValues(after);
		return Aggregation.of(a -> a.composite(c -> {
			c.sources(srcs);
			if (aggSize != null) {
				c.size(aggSize);
			}
			if (afterValues != null) {
				c.after(afterValues);
			}
			return c;
		}));
	}

	private Map<String, FieldValue> toFieldValues(Map<String, Object> map) {
		Map<String, FieldValue> out = new LinkedHashMap<>();
		map.forEach((k, v) -> out.put(k, toFieldValue(v)));
		return out;
	}

	/**
	 * after_key 回传值的类型分派: 保持与上一页一致的类型, 避免把字符串形式的数字当文本源的值传回
	 */
	private FieldValue toFieldValue(Object v) {
		if (v == null) {
			return FieldValue.NULL;
		}
		if (v instanceof String) {
			return FieldValue.of((String) v);
		}
		if (v instanceof Boolean) {
			return FieldValue.of(((Boolean) v).booleanValue());
		}
		if (v instanceof Integer || v instanceof Long || v instanceof Short || v instanceof Byte) {
			return FieldValue.of(((Number) v).longValue());
		}
		if (v instanceof Number) {
			return FieldValue.of(((Number) v).doubleValue());
		}
		// 其余类型(Map/List 等嵌套结构)交给 JsonData 承载
		return FieldValue.of(co.elastic.clients.json.JsonData.of(v));
	}

	public CompositeResult get() {
		if (sources.isEmpty()) {
			throw new IllegalArgumentException("composite 聚合至少要有一个分组源(termsSource/dateHistogramSource/histogramSource)");
		}
		Aggregation aggregation = build();
		SearchRequest.Builder builder = searchRequestBuilder();
		builder.aggregations(COMPOSITE_AGG_NAME, aggregation).size(0);
		SearchRequest request = builder.build();
		logDsl(request);

		SearchResponse<Map> searchResponse = null;
		try {
			searchResponse = ElasticUtils.QUERY_CLIENT.search(request, Map.class);
		} catch (Exception e) {
			String errorDetail = extractEsErrorDetails(e);
			log.error("Composite aggregation failed: {}", errorDetail, e);
			throw new ElasticsearchOperationException(errorDetail, e);
		}
		addTotalHitsToThreadLocal(searchResponse);
		Aggregate aggregate = searchResponse.aggregations().get(COMPOSITE_AGG_NAME);
		if (aggregate == null || !aggregate.isComposite()) {
			return new CompositeResult(new ArrayList<>(), null);
		}
		return com.awesomecopilot.search8x.support.AggResultSupport.compositePageResult(COMPOSITE_AGG_NAME, aggregate);
	}
}
