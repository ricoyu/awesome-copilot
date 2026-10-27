package com.awesomecopilot.search8x.builder.agg;

import co.elastic.clients.elasticsearch._types.aggregations.Aggregation;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import com.awesomecopilot.common.lang.context.ThreadContext;
import com.awesomecopilot.common.lang.utils.ReflectionUtils;
import com.awesomecopilot.search8x.ElasticUtils;
import com.awesomecopilot.search8x.builder.agg.sub.SubAggregation;
import com.awesomecopilot.search8x.builder.query.BaseQueryBuilder;
import com.awesomecopilot.search8x.constants.ElasticConstants;
import co.elastic.clients.elasticsearch.core.search.TotalHits;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import jakarta.json.stream.JsonGenerator;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import co.elastic.clients.elasticsearch._types.ErrorCause;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;

import java.io.StringWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * <p>
 * Copyright: (C), 2021-05-10 11:51
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public abstract class AbstractAggregationBuilder {
	
	protected static final Logger log = LoggerFactory.getLogger(AbstractAggregationBuilder.class);
	
	protected String[] indices;
	
	/**
	 * 聚合名字
	 */
	protected String name;
	
	/**
	 * 要对哪个字段聚合
	 */
	protected String field;
	
	/**
	 * 聚合返回的结果中是否要包含总命中数
	 */
	protected boolean fetchTotalHits = false;
	
	protected ElasticCompositeAggregationBuilder compositeAggregationBuilder;
	
	protected BaseQueryBuilder baseQueryBuilder;

	/**
	 * P1-1 修复：控制 track_total_hits 行为。
	 * <p>
	 * ES 8.x 默认 track_total_hits=10000（不是 true！），超出部分返回 relation="gte"。
	 * 聚合请求通常不需要精确总数，默认为 null（不下发，跟 ES 默认走）。
	 * 调用方可通过 {@link #trackTotalHits(boolean)} 或 {@link #trackTotalHits(long)} 显式设置。
	 */
	protected Boolean trackTotalHits;

	/**
	 * track_total_hits 的 long 形式（计数上限阈值）。与 trackTotalHits(Boolean) 互斥。
	 */
	protected Long trackTotalHitsThreshold;
	
	/**
	 * 添加的子聚合
	 */
	protected List<SubAggregation> subAggregations = new ArrayList<>();
	
	/**
	 * 从 ES 异常中提取详细错误信息(包括 root cause)
	 * <p>
	 * ES 8.x 的 ElasticsearchException.getMessage() 通常只返回 "all shards failed" 等笼统信息,
	 * 真正的错误原因(如字段类型不匹配、索引不存在等)嵌套在 error().rootCause() 中。
	 *
	 * @param e 异常
	 * @return 详细错误描述, 如果不是 ElasticsearchException 则返回普通异常消息
	 */
	protected static String extractEsErrorDetails(Exception e) {
		// 各调用点现已把 ElasticsearchException 包装进 ElasticsearchOperationException,
		// 要沿 cause 链找到底层的客户端异常再取 error 详情
		ElasticsearchException esException = null;
		for (Throwable cursor = e; cursor != null; cursor = cursor.getCause()) {
			if (cursor instanceof ElasticsearchException) {
				esException = (ElasticsearchException) cursor;
				break;
			}
		}
		if (esException != null) {
			ErrorCause errorCause = esException.error();
			if (errorCause != null) {
				List<ErrorCause> rootCauses = errorCause.rootCause();
				if (rootCauses != null && !rootCauses.isEmpty()) {
					StringBuilder sb = new StringBuilder();
					sb.append(esException.getMessage());
					sb.append(" | Root causes: ");
					for (int i = 0; i < rootCauses.size(); i++) {
						ErrorCause rc = rootCauses.get(i);
						if (i > 0) {
							sb.append("; ");
						}
						sb.append("[").append(rc.type()).append("] ").append(rc.reason());
					}
					return sb.toString();
				}
				// 没有 rootCause, 尝试 causedBy
				ErrorCause causedBy = errorCause.causedBy();
				if (causedBy != null) {
					return esException.getMessage() + " | Caused by: [" + causedBy.type() + "] " + causedBy.reason();
				}
				// 只有顶层 error
				return esException.getMessage() + " | [" + errorCause.type() + "] " + errorCause.reason();
			}
		}
		return e.getMessage();
	}

	protected void logDsl(SearchRequest request) {
		if (log.isDebugEnabled()) {
			try {
				StringWriter sw = new StringWriter();
				JacksonJsonpMapper mapper = new JacksonJsonpMapper();
				JsonGenerator generator = mapper.jsonProvider().createGenerator(sw);
				request.serialize(generator, mapper);
				generator.flush();
				log.debug("Aggregation DSL:\n{}", new JSONObject(sw.toString()).toString(2));
			} catch (Exception e) {
				log.debug("Aggregation DSL (raw): {}", request.toString());
			}
		}
	}
	
	protected AbstractAggregationBuilder setQuery(BaseQueryBuilder queryBuilder) {
		this.baseQueryBuilder = queryBuilder;
		return this;
	}
	
	protected SearchRequest.Builder searchRequestBuilder() {
		SearchRequest.Builder requestBuilder = new SearchRequest.Builder();
		for (String index : indices) {
			requestBuilder.index(index);
		}
		if (baseQueryBuilder != null) {
			var queryBuilder = (BaseQueryBuilder) baseQueryBuilder;
			var query = ReflectionUtils.invokeMethod("buildQuery", queryBuilder);
			if (query != null) {
				requestBuilder.query((co.elastic.clients.elasticsearch._types.query_dsl.Query) query);
			}
		}
		// P1-1 修复：下发 track_total_hits（聚合路径默认不下发，跟 ES 默认走；调用方可显式设置）
		if (trackTotalHitsThreshold != null) {
			final long threshold = trackTotalHitsThreshold;
			requestBuilder.trackTotalHits(t -> t.count((int) Math.min(threshold, Integer.MAX_VALUE)));
		} else if (trackTotalHits != null) {
			final boolean enabled = trackTotalHits;
			requestBuilder.trackTotalHits(t -> t.enabled(enabled));
		}
		return requestBuilder;
	}

	/**
	 * P1-1 修复：设置聚合请求的 track_total_hits。
	 * <p>
	 * ES 8.x 默认 track_total_hits=10000，超出部分返回 relation="gte"（总数只是下限）。
	 * 聚合路径默认不下发该参数（跟 ES 默认走），调用方显式传 {@code true} 可拿到精确总数。
	 *
	 * @param trackTotalHits true=精确计数; false=ES 完全不统计总数(响应无 hits.total)。想要"不下发参数、按 ES 默认 10000 阈值"请改用 {@link #trackTotalHits(long)} 或不设置
	 * @return this
	 */
	public AbstractAggregationBuilder trackTotalHits(boolean trackTotalHits) {
		this.trackTotalHits = trackTotalHits;
		this.trackTotalHitsThreshold = null;
		return this;
	}

	/**
	 * P1-1 修复：设置聚合请求的 track_total_hits 数值阈值。
	 *
	 * @param threshold 计数上限，超过后 ES 返回“≥ threshold”
	 * @return this
	 */
	public AbstractAggregationBuilder trackTotalHits(long threshold) {
		if (threshold < 0) {
			throw new IllegalArgumentException("track_total_hits threshold must be >= 0, got: " + threshold);
		}
		this.trackTotalHitsThreshold = threshold;
		this.trackTotalHits = null;
		return this;
	}
	
	protected void addTotalHitsToThreadLocal(SearchResponse<Map> searchResponse) {
		if (fetchTotalHits) {
			if (searchResponse.hits() != null && searchResponse.hits().total() != null) {
				TotalHits totalHits = searchResponse.hits().total();
				ThreadContext.put(ElasticConstants.TOTAL_HITS, totalHits.value());
			}
		} else {
			ThreadContext.remove(ElasticConstants.TOTAL_HITS);
		}
	}
	
	/**
	 * 递归构建子聚合Map
	 * <p>
	 * P1-9 修复：改用 LinkedHashMap 保证 DSL 输出顺序确定（与添加顺序一致）；
	 * 重名子聚合时抛 IllegalArgumentException，不再静默覆盖。
	 */
	protected Map<String, Aggregation> buildSubAggregationsMap(List<SubAggregation> subs) {
		if (subs == null || subs.isEmpty()) {
			return null;
		}
		Map<String, Aggregation> subAggsMap = new LinkedHashMap<>();
		for (SubAggregation sub : subs) {
			Aggregation subAgg = sub.build();
			if (subAgg != null) {
				if (subAggsMap.containsKey(sub.getName())) {
					throw new IllegalArgumentException(
							"duplicate sub-aggregation name: '" + sub.getName() + "'. " +
							"Each sub-aggregation under the same parent must have a unique name.");
				}
				subAggsMap.put(sub.getName(), subAgg);
			}
		}
		return subAggsMap.isEmpty() ? null : subAggsMap;
	}
}
