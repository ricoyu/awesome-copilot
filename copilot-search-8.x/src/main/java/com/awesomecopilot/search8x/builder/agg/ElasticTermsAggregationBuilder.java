package com.awesomecopilot.search8x.builder.agg;

import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.aggregations.Aggregate;
import co.elastic.clients.elasticsearch._types.aggregations.Aggregation;
import co.elastic.clients.elasticsearch._types.aggregations.TermsAggregationCollectMode;
import co.elastic.clients.elasticsearch._types.aggregations.TermsAggregationExecutionHint;
import co.elastic.clients.elasticsearch._types.aggregations.TermsInclude;
import co.elastic.clients.elasticsearch._types.aggregations.TermsExclude;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.util.NamedValue;
import com.awesomecopilot.common.lang.vo.Page;
import com.awesomecopilot.search8x.ElasticUtils;
import com.awesomecopilot.search8x.builder.agg.sub.ElasticBucketSortSubAggregation;
import com.awesomecopilot.search8x.builder.agg.sub.SubAggregation;
import com.awesomecopilot.search8x.builder.query.BaseQueryBuilder;
import com.awesomecopilot.search8x.enums.SortOrderEnum;
import com.awesomecopilot.search8x.support.SortSupport;
import com.awesomecopilot.search8x.support.AggResultSupport;
import com.awesomecopilot.search8x.vo.ElasticPage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.apache.commons.lang3.StringUtils.isNotBlank;
import com.awesomecopilot.search8x.exception.ElasticsearchOperationException;

/**
 * Terms 聚合, 这是 Bucket Aggregation
 * <p>
 * Copyright: (C), 2021-05-10 11:34
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class ElasticTermsAggregationBuilder extends AbstractAggregationBuilder implements TermAggregationBuilder, SubAggregatable, Compositable {
	
	private static final Logger log = LoggerFactory.getLogger(ElasticTermsAggregationBuilder.class);

	/**
	 * 嵌套聚合名称
	 */
	private String nestedAggName;
	/**
	 * 嵌套查询的字段
	 */
	private String nestedPath;

	/**
	 * 这个是限制返回桶的数量, 如果总共有10个桶, 但是size设为5, 那么聚合结果中只会返回前5个桶
	 */
	private Integer size;
	
	/**
	 * 帮助解决Terms不准的问题<br/>
	 * Terms 聚合分析不准的原因, 数据分散在多个不同的分片上, Coordinating Node 无法获取数据全貌<br/>
	 * 解决方案 1: 当数据量不大时, 设置Primary Shard为1; 实现准确性<br/>
	 * 方案 2: 在分布式数据上, 设置shard_size参数, 提高精确度<br/>
	 * 原理: 每次从Shard上额外多获取数据, 提升准确率
	 */
	private Integer shardSize;
	
	/**
	 * 聚合分页的时候计算分页信息
	 */
	private Page page;
	
	/**
	 * 要对聚合的KEY或者COUNT排序
	 */
	protected List<SortOrderEnum> sortOrderEnums = new ArrayList<>();

	// ─────────── P1-11 修复：补齐 terms 聚合常用参数面 ───────────

	/**
	 * min_doc_count: 过滤掉文档数少于该值的桶。默认不过滤（ES 默认 1）。
	 */
	private Integer minDocCount;

	/**
	 * missing: 字段缺失值填充。默认不填充（缺失字段的文档不进任何桶）。
	 */
	private FieldValue missing;

	/**
	 * include 正则：只保留匹配的桶。
	 */
	private String includePattern;
	/**
	 * include 精确值列表(与 includePattern 互斥, 对应原生 include: ["a","b"] 写法)
	 */
	private List<String> includeValues;
	/**
	 * exclude 精确值列表(与 excludePattern 互斥)
	 */
	private List<String> excludeValues;

	/**
	 * exclude 正则：排除匹配的桶。
	 */
	private String excludePattern;

	/**
	 * execution_hint: 执行策略。
	 */
	private TermsAggregationExecutionHint executionHint;

	/**
	 * collect_mode: 收集模式。
	 */
	private TermsAggregationCollectMode collectMode;
	
	private ElasticTermsAggregationBuilder(String[] indices) {
		this.indices = indices;
	}
	
	public static ElasticTermsAggregationBuilder instance(String... indices) {
		if (indices == null || indices.length == 0) {
			throw new IllegalArgumentException("indices cannot be null!");
		}
		return new ElasticTermsAggregationBuilder(indices);
	}
	
	@Override
	public ElasticTermsAggregationBuilder setQuery(BaseQueryBuilder queryBuilder) {
		super.setQuery(queryBuilder);
		return this;
	}
	
	/**
	 * 设置聚合名称和聚合字段
	 * <p>
	 * 聚合名称用于在结果中标识该聚合，聚合字段指定要对哪个字段进行分组统计
	 *
	 * @param name  聚合名称
	 * @param field 要聚合的字段名
	 * @return ElasticTermsAggregationBuilder
	 */
	@Override
	public ElasticTermsAggregationBuilder of(String name, String field) {
		this.name = name;
		this.field = field;
		return this;
	}
	
	/**
	 * 这个是限制返回桶的数量, 如果总共有10个桶, 但是size设为5, 那么聚合结果中只会返回前5个桶
	 *
	 * @param size
	 * @return ElasticTermsAggregationBuilder
	 */
	public ElasticTermsAggregationBuilder size(Integer size) {
		this.size = size;
		return this;
	}
	
	/**
	 * 帮助解决Terms不准的问题<br/>
	 * Terms 聚合分析不准的原因, 数据分散在多个不同的分片上, Coordinating Node 无法获取数据全貌<br/>
	 * 解决方案 1: 当数据量不大时, 设置Primary Shard为1; 实现准确性<br/>
	 * 方案 2: 在分布式数据上, 设置shard_size参数, 提高精确度<br/>
	 * 原理: 每次从Shard上额外多获取数据, 提升准确率
	 *
	 * @param shardSize
	 * @return ElasticTermsAggregationBuilder
	 */
	public ElasticTermsAggregationBuilder shardSize(Integer shardSize) {
		this.shardSize = shardSize;
		return this;
	}

	/**
	 * 设置嵌套聚合字段
	 * @param nestedAggName
	 * @param nestedPath
	 * @return
	 */
	public ElasticTermsAggregationBuilder nestedPath(String nestedAggName, String nestedPath) {
		this.nestedAggName = nestedAggName;
		this.nestedPath = nestedPath;
		return this;
	}
	
	/**
	 * 聚合返回的结果中是否要包含总命中数
	 *
	 * @param fetchTotalHits
	 * @return ElasticTermsAggregationBuilder
	 */
	public ElasticTermsAggregationBuilder fetchTotalHits(boolean fetchTotalHits) {
		this.fetchTotalHits = fetchTotalHits;
		return this;
	}

	// ─────────── P1-11 修复：补齐 terms 聚合常用参数入口 ───────────

	/**
	 * min_doc_count: 过滤掉文档数少于该值的桶。
	 * <p>
	 * 设 0 可返回空桶（与 date_histogram 的 minDocCount 语义一致）。
	 *
	 * @param minDocCount 最小文档数
	 * @return ElasticTermsAggregationBuilder
	 */
	public ElasticTermsAggregationBuilder minDocCount(int minDocCount) {
		this.minDocCount = minDocCount;
		return this;
	}

	/**
	 * missing: 字段缺失时用什么值填充。默认不填充（缺失字段的文档不进任何桶）。
	 *
	 * @param missing 缺失值（用 FieldValue.of(...) 构造）
	 * @return ElasticTermsAggregationBuilder
	 */
	public ElasticTermsAggregationBuilder missing(FieldValue missing) {
		this.missing = missing;
		return this;
	}

	/**
	 * missing: 字符串缺失值快捷入口。
	 *
	 * @param missing 缺失字符串
	 * @return ElasticTermsAggregationBuilder
	 */
	public ElasticTermsAggregationBuilder missing(String missing) {
		this.missing = FieldValue.of(missing);
		return this;
	}

	/**
	 * missing: 数值缺失值快捷入口。
	 *
	 * @param missing 缺失数值
	 * @return ElasticTermsAggregationBuilder
	 */
	public ElasticTermsAggregationBuilder missing(long missing) {
		this.missing = FieldValue.of(missing);
		return this;
	}

	/**
	 * include 正则：只保留匹配的桶。
	 *
	 * @param pattern 正则表达式
	 * @return ElasticTermsAggregationBuilder
	 */
	public ElasticTermsAggregationBuilder include(List<String> values) {
		this.includeValues = values;
		return this;
	}
	
	/**
	 * exclude 精确值列表：只排除列出的桶值。
	 *
	 * @param values 值列表
	 * @return ElasticTermsAggregationBuilder
	 */
	public ElasticTermsAggregationBuilder exclude(List<String> values) {
		this.excludeValues = values;
		return this;
	}
	
	public ElasticTermsAggregationBuilder include(String pattern) {
		this.includePattern = pattern;
		return this;
	}

	/**
	 * exclude 正则：排除匹配的桶。
	 *
	 * @param pattern 正则表达式
	 * @return ElasticTermsAggregationBuilder
	 */
	public ElasticTermsAggregationBuilder exclude(String pattern) {
		this.excludePattern = pattern;
		return this;
	}

	/**
	 * execution_hint: 执行策略。
	 *
	 * @param hint 执行策略枚举
	 * @return ElasticTermsAggregationBuilder
	 */
	public ElasticTermsAggregationBuilder executionHint(TermsAggregationExecutionHint hint) {
		this.executionHint = hint;
		return this;
	}

	/**
	 * collect_mode: 收集模式。
	 *
	 * @param mode 收集模式枚举
	 * @return ElasticTermsAggregationBuilder
	 */
	public ElasticTermsAggregationBuilder collectMode(TermsAggregationCollectMode mode) {
		this.collectMode = mode;
		return this;
	}
	
	@Override
	public Aggregation build() {
		Map<String, Aggregation> subAggsMap = buildSubAggregationsMap(subAggregations);
		Aggregation termsAgg = Aggregation.of(a -> {
			var cb = a.terms(t -> {
				t.field(field);
				// bucket_sort 翻页要求父 terms 至少返回 from+size 个桶:
				// 调用方把 size 设得比翻页窗口小会导致深页永远为空且不报错, 这里自动抬升
				int effectiveSize = (size != null) ? size : 10;
				if (page != null && page.getPageSize() > 0 && page.getPageNum() > 0) {
					int needed = (page.getPageNum() - 1) * page.getPageSize() + page.getPageSize();
					if (needed > effectiveSize) {
						effectiveSize = needed;
					}
				}
				t.size(effectiveSize);
				if (shardSize != null) {
					t.shardSize(shardSize);
				}
				if (!sortOrderEnums.isEmpty()) {
					List<NamedValue<SortOrder>> order =
							sortOrderEnums.stream().map(SortOrderEnum::toBucketOrder).collect(Collectors.toList());
					t.order(order);
				}
				// P1-11 修复：下发新增的 terms 参数
				if (minDocCount != null) {
					t.minDocCount(minDocCount);
				}
				if (missing != null) {
					t.missing(missing);
				}
				if (includeValues != null && includePattern != null) {
					throw new IllegalArgumentException("terms include 只能设置一种形态(精确值列表或正则), 聚合: " + name);
				}
				if (excludeValues != null && excludePattern != null) {
					throw new IllegalArgumentException("terms exclude 只能设置一种形态(精确值列表或正则), 聚合: " + name);
				}
				if (includeValues != null) {
					final List<String> iv = includeValues;
					t.include(TermsInclude.of(i -> i.terms(iv)));
				} else if (includePattern != null) {
					final String pattern = includePattern;
					t.include(TermsInclude.of(i -> i.regexp(pattern)));
				}
				if (excludeValues != null) {
					final List<String> ev = excludeValues;
					t.exclude(TermsExclude.of(e -> e.terms(ev)));
				} else if (excludePattern != null) {
					final String pattern = excludePattern;
					t.exclude(TermsExclude.of(e -> e.regexp(pattern)));
				}
				if (executionHint != null) {
					t.executionHint(executionHint);
				}
				if (collectMode != null) {
					t.collectMode(collectMode);
				}
				return t;
			});
			if (subAggsMap != null) {
				cb.aggregations(subAggsMap);
			}
			return a;
		});
		
		if (isNotBlank(nestedPath)) {
			return Aggregation.of(a -> a.nested(n -> n.path(nestedPath))
					.aggregations(nestedAggName, termsAgg));
		}
		return termsAgg;
	}
	
	@Override
	public ElasticCompositeAggregationBuilder and() {
		// 使用 this.name 作为聚合名称
		compositeAggregationBuilder.add(this.name, build());
		return compositeAggregationBuilder;
	}
	
	/**
	 * 执行聚合查询并返回结果
	 * <p>
	 * 执行 Terms 聚合查询，返回每个桶的统计结果<br/>
	 * 结果格式为 List&lt;Map&lt;String, T&gt;&gt;，每个 Map 代表一个桶，包含 key 和 doc_count 等信息
	 *
	 * @param <T> 结果值的类型
	 * @return 聚合结果列表，每个元素是一个桶的统计信息
	 */
	@SuppressWarnings("unchecked")
	public <T> List<Map<String, T>> get() {
		Aggregation aggregation = build();
		
		SearchRequest.Builder builder = searchRequestBuilder();
		builder.aggregations(name, aggregation).size(0);
		SearchRequest request = builder.build();
		logDsl(request);
		
		SearchResponse<Map> searchResponse = null;
		try {
			searchResponse = ElasticUtils.QUERY_CLIENT.search(request, Map.class);
		} catch (Exception e) {
			String errorDetail = extractEsErrorDetails(e);
			log.error("Terms aggregation failed: {}", errorDetail, e);
			throw new ElasticsearchOperationException(errorDetail, e);
		}
		addTotalHitsToThreadLocal(searchResponse);
		Map<String, Aggregate> aggregations = searchResponse.aggregations();
		
		return (List<Map<String, T>>) (List<?>) AggResultSupport.termsResult(aggregations);
	}
	

	/**
	 * 执行聚合查询并返回分页结果
	 * <p>
	 * 执行 Terms 聚合查询，返回分页格式的结果<br/>
	 * 需要先通过 subAggregation() 方法添加 bucket_sort 子聚合来实现分页
	 * <p>
	 * 使用示例：
	 * <pre>
	 * ElasticPage page = ElasticUtils.Aggs.terms("index")
	 *     .of("agg_name", "field")
	 *     .subAggregation(bucketSort(0, 10))
	 *     .getPage();
	 * </pre>
	 *
	 * <p>
	 * totalCount 的口径(捎带一个同字段 cardinality 聚合回填, 不是精确桶数):
	 * <ul>
	 *   <li>cardinality 是 HyperLogLog 近似, 基数小(几千以内)时精确, 大基数有低百分比误差</li>
	 *   <li>include/exclude 生效时 cardinality 不感知这层过滤, totalCount 会偏大(大于实际可翻桶数)</li>
	 *   <li>setQuery 的过滤条件 cardinality 同样吃到, 与桶行一致</li>
	 * </ul>
	 * 另: 带 bucket_sort 翻页时父聚合 size 会被自动抬升到 pageNum*pageSize, 无需手工设置。
	 *
	 * @return ElasticPage 分页结果对象，包含当前页数据和分页信息
	 */
	public ElasticPage getPage() {
		Aggregation aggregation = build();
		
		SearchRequest.Builder builder = searchRequestBuilder();
		// terms 响应本身没有总桶数字段, 捎带一个 cardinality 子聚合来回填 totalCount(近似值, 小基数精确)
		final String totalAggName = name + "__bucket_total";
		final String cardField = field;
		builder.aggregations(name, aggregation)
				.aggregations(totalAggName, a -> a.cardinality(c -> c.field(cardField)))
				.size(0);
		SearchRequest request = builder.build();
		logDsl(request);
		
		SearchResponse<Map> searchResponse = null;
		try {
			searchResponse = ElasticUtils.QUERY_CLIENT.search(request, Map.class);
		} catch (Exception e) {
			String errorDetail = extractEsErrorDetails(e);
			log.error("Terms aggregation getPage failed: {}", errorDetail, e);
			throw new ElasticsearchOperationException(errorDetail, e);
		}
		addTotalHitsToThreadLocal(searchResponse);
		Map<String, Aggregate> aggregations = searchResponse.aggregations();
		
		// 捎带的桶总数 cardinality 不是桶聚合, 要在解析桶行之前摘出去(响应返回的 map 不可变, 先复制)
		Map<String, Aggregate> bucketAggs = new java.util.LinkedHashMap<>(aggregations);
		co.elastic.clients.elasticsearch._types.aggregations.Aggregate totalAgg = bucketAggs.remove(totalAggName);
		List<Map<String, Object>> results = AggResultSupport.termsResult(bucketAggs);
		
		ElasticPage elasticPage = ElasticPage.<Map<String, Object>>builder()
				.results(results)
				.build();
		if (totalAgg != null && totalAgg.isCardinality()) {
			long buckets = totalAgg.cardinality().value();
			elasticPage.setTotalCount(buckets > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) buckets);
		}
		elasticPage.setPageSize(page.getPageSize());
		elasticPage.setPageNum(page.getPageNum());
		return elasticPage;
	}
	
	/**
	 * 添加子聚合
	 * <p>
	 * 在当前 Terms 聚合的基础上添加子聚合，可以实现多层嵌套聚合<br/>
	 * 例如：在按类别聚合的基础上，再按日期进行子聚合
	 * <p>
	 * 支持的子聚合类型包括：
	 * <ul>
	 * <li/>Metric 聚合 - sum, avg, min, max, stats 等
	 * <li/>Bucket 聚合 - terms, date_histogram, histogram 等
	 * <li/>Pipeline 聚合 - bucket_sort, bucket_selector 等
	 * </ul>
	 *
	 * @param subAggregation 子聚合对象
	 * @return ElasticTermsAggregationBuilder
	 */
	@Override
	public ElasticTermsAggregationBuilder subAggregation(SubAggregation subAggregation) {
		if (subAggregation instanceof ElasticBucketSortSubAggregation) {
			this.page = ((ElasticBucketSortSubAggregation)subAggregation).toPage();
		}
		subAggregations.add(subAggregation);
		return this;
	}
	
	/**
	 * 添加排序规则
	 * <p>
	 * 对聚合结果进行排序，可以按照 key（桶的键值）或 count（文档数量）排序<br/>
	 * 排序格式：字段1:asc,字段2:desc
	 * <p>
	 * 常用排序：
	 * <ul>
	 * <li/>_key:asc - 按桶的键值升序排序
	 * <li/>_count:desc - 按文档数量降序排序（默认）
	 * <li/>子聚合名:asc - 按子聚合的结果排序
	 * </ul>
	 *
	 * @param sort 排序规则字符串
	 * @return ElasticTermsAggregationBuilder
	 */
	public ElasticTermsAggregationBuilder sort(String sort) {
		List<SortOrderEnum> sortOrderEnums = SortSupport.sort(sort);
		this.sortOrderEnums.addAll(sortOrderEnums);
		return this;
	}
}
