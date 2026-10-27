package com.awesomecopilot.search8x.builder.agg;

import co.elastic.clients.elasticsearch._types.aggregations.Aggregation;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import com.awesomecopilot.search8x.ElasticUtils;
import com.awesomecopilot.search8x.builder.query.BaseQueryBuilder;
import com.awesomecopilot.search8x.support.AggResultSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import com.awesomecopilot.search8x.exception.ElasticsearchOperationException;

/**
 *  
 * <p>
 * Copyright: Copyright (c) 2021-06-21 20:46
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class ElasticSumAggregationBuilder extends AbstractAggregationBuilder implements ElasticAggregationBuilder {
	
	private static final Logger log = LoggerFactory.getLogger(ElasticSumAggregationBuilder.class);
	
	private ElasticSumAggregationBuilder(String[] indices) {
		this.indices = indices;
	}
	
	public static ElasticSumAggregationBuilder instance(String... indices) {
		if (indices == null || indices.length == 0) {
			throw new IllegalArgumentException("indices cannot be null!");
		}
		return new ElasticSumAggregationBuilder(indices);
	}
	
	
	/**
	 * 给聚合起个名字, 后续获取聚合数据时需要
	 *
	 * @param name
	 * @return ElasticSumAggregationBuilder
	 */
	@Override
	public ElasticSumAggregationBuilder of(String name, String field) {
		this.name = name;
		this.field = field;
		return this;
	}
	
	/**
	 * 聚合返回的结果中是否要包含总命中数 
	 * @param fetchTotalHits
	 * @return ElasticSumAggregationBuilder
	 */
	public ElasticSumAggregationBuilder fetchTotalHits(boolean fetchTotalHits) {
		this.fetchTotalHits = fetchTotalHits;
		return this;
	}
	
	@Override
	public Aggregation build() {
		return Aggregation.of(a -> a.sum(s -> s.field(field)));
	}
	
	@Override
	public ElasticSumAggregationBuilder setQuery(BaseQueryBuilder queryBuilder) {
		super.setQuery(queryBuilder);
		return this;
	}
	
	public Double get() {
		Aggregation aggregation = build();
		
		SearchRequest.Builder builder = searchRequestBuilder();
		// 捎带同字段的 value_count: 客户端 metric 的 value 是原始 double, 没数据时是 0.0 与真实值 0 无法区分,
		// 用命中数判定, count=0 返回 null
		final String countAggName = name + "__vc";
		final String countField = field;
		builder.aggregations(name, aggregation)
				.aggregations(countAggName, a -> a.valueCount(v -> v.field(countField)))
				.size(0);
		SearchRequest request = builder.build();
		logDsl(request);
		
		SearchResponse<Map> searchResponse = null;
		try {
			searchResponse = ElasticUtils.QUERY_CLIENT.search(request, Map.class);
		} catch (Exception e) {
			String errorDetail = extractEsErrorDetails(e);
			log.error("Sum aggregation failed: {}", errorDetail, e);
			throw new ElasticsearchOperationException(errorDetail, e);
		}
		addTotalHitsToThreadLocal(searchResponse);
		Map<String, co.elastic.clients.elasticsearch._types.aggregations.Aggregate> aggregations = searchResponse.aggregations();
		
		co.elastic.clients.elasticsearch._types.aggregations.Aggregate countAgg = aggregations.get(countAggName);
		if (countAgg != null && countAgg.isValueCount() && countAgg.valueCount().value() == 0L) {
			return null;
		}
		return AggResultSupport.sumResult(aggregations, name);
	}
}
