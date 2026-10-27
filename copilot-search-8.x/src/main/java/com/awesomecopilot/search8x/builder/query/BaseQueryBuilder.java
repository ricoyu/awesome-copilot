package com.awesomecopilot.search8x.builder.query;

import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.query_dsl.FunctionScore;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import co.elastic.clients.json.JsonData;
import co.elastic.clients.elasticsearch.core.search.Highlight;
import co.elastic.clients.elasticsearch.core.search.HighlightField;
import co.elastic.clients.elasticsearch.core.search.TotalHits;
import co.elastic.clients.elasticsearch.core.search.TotalHitsRelation;
import com.awesomecopilot.json.jackson.JacksonUtils;
import com.awesomecopilot.search8x.ElasticUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import com.awesomecopilot.search8x.exception.ElasticsearchOperationException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static co.elastic.clients.elasticsearch._types.query_dsl.FunctionBoostMode.*;
import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static org.apache.commons.lang3.StringUtils.isNotBlank;

/**
 * ES 8.x 查询构建器基类
 * <p>
 * 提供公共的查询功能: 分页, 排序, source过滤, 结果转换等
 *
 * <p>
 * 线程安全与累积语义：builder 是可变的链式对象，不是线程安全的，不要跨线程共享同一个实例；
 * 多次 sort()/highlightFields()/addScoreFunction() 为追加，includeSources()/excludeSources()/
 * boost()/searchAfter() 等为替换(以最后一次为准)。
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public abstract class BaseQueryBuilder {

    private static final Logger log = LoggerFactory.getLogger(BaseQueryBuilder.class);

    /**
     * 要查询的索引
     */
    protected String[] indices;

    /**
     * 要查询的字段
     */
    protected String field;

    /**
     * 要查询的值
     */
    protected Object value;

    /**
     * 是否要获取_source
     */
    protected boolean fetchSource = true;

    /**
     * 设置 _source 属性, 即指定要返回哪些字段
     */
    protected String[] includeSource;

    /**
     * 指定查询要排除哪些字段
     */
    protected String[] excludeSource;

    /**
     * 分页相关, 起始位置
     */
    protected Integer from;

    /**
     * 分页相关, 每页大小
     */
    protected Integer size;

    /**
     * 排序: 每个元素格式为 "field:asc" 或 "field:desc"
     */
    protected List<String> sortClauses = new ArrayList<>();

    /**
     * 提升或者降低查询的权重
     */
    protected float boost = 1f;

    /**
     * 查询返回的结果类型
     */
    protected Class resultType;

    /**
     * 是否要将Query转为constant_score query, 以避免算分, 提高查询性能
     */
    protected boolean constantScore = false;

    /**
     * 避免深度分页, search_after
     */
    protected Object[] searchAfter;

    /**
     * 外部传入的Query对象
     * <p>
     * 允许用户直接传入已构建好的Query对象, 而不是通过子类实现buildQuery()
     */
    protected Query externalQuery;

    /**
     * Function Score Query 的 score functions
     * <p>
     * 用于在查询结束后对每个匹配的文档进行重新算分
     */
    protected List<FunctionScore> scoreFunctions = new ArrayList<>();

    /**
     * Function Score Query 的 boost_mode
     * <p>
     * 默认值: multiply (算分与函数值的乘积)
     */
    protected String boostMode = "multiply";

    /**
     * 高亮字段列表
     */
    protected List<String> highlightFieldNames = new ArrayList<>();

    /**
     * 控制 track_total_hits 行为。
     * <p>
     * 默认为 null: 不下发该参数, 与 ES 原生默认一致(数到 10000 停, 超出返回 relation="gte")。
     * 显式 trackTotalHits(true) 拿精确总数(大索引有全量计数成本), trackTotalHits(false) 完全不统计,
     * trackTotalHits(long) 自定义阈值。
     */
    protected Boolean trackTotalHits;

    /**
     * track_total_hits 的 long 形式（计数上限阈值）。
     * 与 trackTotalHits(Boolean) 互斥，后设置的覆盖先设置的。
     */
    protected Long trackTotalHitsThreshold;

    /**
     * 高亮前缀标签, 如 "<em style='color:red'>"
     */
    protected String highlightPreTag;

    /**
     * 高亮后缀标签, 如 "</em>"
     */
    protected String highlightPostTag;

    /**
     * 子类实现此方法来构建ES 8.x Query对象
     *
     * @return Query
     */
    protected abstract Query buildQuery();

    protected BaseQueryBuilder() {
    }

    protected BaseQueryBuilder(String... indices) {
        if (indices != null) {
            this.indices = indices;
        }
    }

    /**
     * 设置分页属性
     */
    public <T extends BaseQueryBuilder> T paging(Integer from, Integer size) {
        this.from = from;
        this.size = size;
        return (T) this;
    }

    /**
     * 设置每页大小
     */
    public <T extends BaseQueryBuilder> T size(int size) {
        this.size = size;
        return (T) this;
    }

    /**
     * 设置起始位置
     */
    public <T extends BaseQueryBuilder> T from(int from) {
        this.from = from;
        return (T) this;
    }

    /**
     * 添加排序规则
     * sort格式: 字段1:asc,字段2:desc,字段3
     */
    public <T extends BaseQueryBuilder> T sort(String sort) {
        if (isNotBlank(sort)) {
            String[] parts = sort.split(",");
            for (String part : parts) {
                String trimmed = part.trim();
                if (isNotBlank(trimmed)) {
                    sortClauses.add(trimmed);
                }
            }
        }
        return (T) this;
    }

    /**
     * 是否要获取_source
     */
    public <T extends BaseQueryBuilder> T fetchSource(boolean fetchSource) {
        this.fetchSource = fetchSource;
        return (T) this;
    }

    /**
     * 控制返回自己想要的字段
     */
    public <T extends BaseQueryBuilder> T includeSources(String... fields) {
        this.includeSource = fields;
        return (T) this;
    }

    /**
     * 控制要排除哪些返回的字段
     */
    public <T extends BaseQueryBuilder> T excludeSources(String... fields) {
        this.excludeSource = fields;
        return (T) this;
    }

    /**
     * 设置结果类型
     */
    public <T extends BaseQueryBuilder> T resultType(Class resultType) {
        this.resultType = resultType;
        return (T) this;
    }

    /**
     * 避免深度分页, search_after
     */
    public <T extends BaseQueryBuilder> T searchAfter(Object[] searchAfter) {
        this.searchAfter = searchAfter;
        return (T) this;
    }

    /**
     * 是否要将Query转为constant_score query, 以避免算分, 提高查询性能
     * <p>
     * 即便是对Keyword 进行 Term 查询, 同样会被算分
     * 可以将查询转为 Filtering, 取消相关性算分的环节, 以提升性能
     * filter可以有效利用缓存
     *
     * @param constantScore 是否启用constant_score
     * @return T
     */
    public <T extends BaseQueryBuilder> T constantScore(boolean constantScore) {
        this.constantScore = constantScore;
        return (T) this;
    }

    /**
     * 设置高亮字段
     * <p>
     * 对应 Query DSL:
     * <pre>
     * "highlight": {
     *     "fields": {
     *         "goods_name": {},
     *         "goods_desc": {}
     *     }
     * }
     * </pre>
     *
     * @param fields 需要高亮的字段名
     * @return T
     */
    public <T extends BaseQueryBuilder> T highlightFields(String... fields) {
        if (fields != null && fields.length > 0) {
            Collections.addAll(this.highlightFieldNames, fields);
        }
        return (T) this;
    }

    /**
     * 设置高亮标签
     * <p>
     * 对应 Query DSL:
     * <pre>
     * "highlight": {
     *     "pre_tags": ["&lt;em style='color:red'&gt;"],
     *     "post_tags": ["&lt;/em&gt;"]
     * }
     * </pre>
     *
     * @param preTag  高亮前缀标签
     * @param postTag 高亮后缀标签
     * @return T
     */
    public <T extends BaseQueryBuilder> T highlightTags(String preTag, String postTag) {
        this.highlightPreTag = preTag;
        this.highlightPostTag = postTag;
        return (T) this;
    }

    /**
     * P1-1 修复：控制是否精确统计命中总数（track_total_hits）。
     * <p>
     * ES 8.x 默认 track_total_hits=10000，超过 1 万条的索引
     * {@code queryForCount()} 与 {@code ElasticPage.totalCount} 会被截断为 10000，
     * 且 {@code totalHits.relation} 变为 "gte"（表示“总数 ≥ 该值”）。
     * <p>
     * 默认不下发该参数（与 ES 原生一致：数到 10000 停）；传 {@code true} 每次都精确计数，
     * 传 {@code false} 完全不统计，或改用 {@link #trackTotalHits(long)} 设阈值。
     *
     * @param trackTotalHits true=精确计数; false=ES 完全不统计总数(响应无 hits.total, queryForCount 返回 0 并打 WARN, 分页字段不回填)。不调用本方法即为默认形态: 不下发参数, 由 ES 数到 10000 停; 想要自定义阈值请改用 {@link #trackTotalHits(long)}
     * @return T
     */
    public <T extends BaseQueryBuilder> T trackTotalHits(boolean trackTotalHits) {
        this.trackTotalHits = trackTotalHits;
        this.trackTotalHitsThreshold = null; // 互斥，后设覆盖
        return (T) this;
    }

    /**
     * P1-1 修复：设置 track_total_hits 的数值阈值。
     * <p>
     * ES 会在计数达到该阈值后停止精确统计，返回 relation="gte"。
     * 适合大索引上“只需要知道是否超过 N 条”的场景（如“超过 50000 条就提示用户缩小范围”）。
     *
     * @param threshold 计数上限，超过后 ES 返回“≥ threshold”
     * @return T
     */
    public <T extends BaseQueryBuilder> T trackTotalHits(long threshold) {
        if (threshold < 0) {
            throw new IllegalArgumentException("track_total_hits threshold must be >= 0, got: " + threshold);
        }
        // 客户端参数是 int, 原先 Math.min 会静默把超界值改成 2147483647; 显式报错更诚实
        if (threshold > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("track_total_hits threshold exceeds int range: " + threshold + "; use scroll/search_after for large result sets");
        }
        this.trackTotalHitsThreshold = threshold;
        this.trackTotalHits = null; // 互斥，后设覆盖
        return (T) this;
    }

    /**
     * 设置外部传入的Query对象
     * <p>
     * 允许用户直接传入已构建好的Query对象, 而不是通过子类实现buildQuery()
     * 这种方式可以复用已有的Query构建逻辑
     *
     * @param query ES 8.x Query对象
     * @return T
     */
    public <T extends BaseQueryBuilder> T queryBuilder(Query query) {
        this.externalQuery = query;
        return (T) this;
    }

    /**
     * 设置外部传入的QueryBuilder对象
     * <p>
     * 允许用户传入另一个QueryBuilder实例, 会自动调用其buildQuery()获取底层Query对象
     * 这种方式可以组合多个查询构建器
     *
     * @param builder 另一个QueryBuilder实例
     * @return T
     */
    public <T extends BaseQueryBuilder> T queryBuilder(BaseQueryBuilder builder) {
        if (builder != null) {
            this.externalQuery = builder.buildQuery();
        }
        return (T) this;
    }

    /**
     * 添加 Function Score Query 的 score function
     * <p>
     * 用于在查询结束后对每个匹配的文档进行重新算分
     *
     * @param scoreFunction ES 8.x FunctionScore
     * @return T
     */
    public <T extends BaseQueryBuilder> T addScoreFunction(FunctionScore scoreFunction) {
        if (scoreFunction != null) {
            this.scoreFunctions.add(scoreFunction);
        }
        return (T) this;
    }

    /**
     * 设置 Function Score Query 的 boost_mode
     * <p>
     * 可用的值: multiply(默认), sum, min, max, replace
     *
     * @param boostMode boost模式
     * @return T
     */
    public <T extends BaseQueryBuilder> T boostMode(String boostMode) {
        // 非法值下发后要么被 function_score 静默按 Multiply 处理要么服务端拒, 入口直接拦
        if (boostMode != null && !boostMode.isEmpty()) {
            String lower = boostMode.toLowerCase();
            if (!asList("multiply", "sum", "min", "max", "replace").contains(lower)) {
                throw new IllegalArgumentException("Unknown boostMode: " + boostMode + ", expected one of multiply/sum/min/max/replace");
            }
            this.boostMode = lower;
        }
        return (T) this;
    }

    /**
     * P1-12 修复：统一三个出口的 source 增强逻辑（注入 _id + 合并高亮）。
     * <p>
     * 修复前：只有 queryForList 做了 source.put("_id", hit.id()) 和 mergeHighlight，
     * queryForOne 和 queryForPage 都没做，导致同一 builder 三个出口行为不一致：
     * highlightFields 参数在分页/单条查询里白花算分但结果不回填；
     * 依赖 _id 的 POJO 在分页/单条查询里拿不到 id。
     * 修复后：三个出口统一调本方法，保证 _id 和高亮在所有路径都生效。
     */
    protected Map<String, Object> enrichSource(Hit<Map> hit) {
        Map<String, Object> source = hit.source();
        if (source == null) {
            // fetchSource(false)/_source 关闭时命中仍然有效, 只丢 _source 不能丢整条命中;
            // 给只带元数据的壳, 调用方至少拿得到 _id
            source = new LinkedHashMap<>();
        }
        source.put("_id", hit.id());
        mergeHighlight(source, hit);
        return source;
    }

    /**
     * P1-12 修复：统一三个出口的类型转换逻辑。
     */
    @SuppressWarnings("unchecked")
    protected <T> T convertSource(Map<String, Object> source) {
        if (resultType == null || resultType == Object.class || resultType == String.class) {
            return (T) JacksonUtils.toJson(source);
        }
        return (T) JacksonUtils.mapToPojo(source, resultType);
    }

    /**
     * 执行查询, 返回结果列表, 如果设置了高亮字段则将高亮片段合并进 source
     */
    public <T> List<T> queryForList() {
        SearchResponse<Map> response = doSearch();
        List<Hit<Map>> hits = response.hits().hits();

        if (hits.isEmpty()) {
            return emptyList();
        }

        List<T> results = new ArrayList<>();
        for (Hit<Map> hit : hits) {
            results.add(convertSource(enrichSource(hit)));
        }
        return results;
    }

    /**
     * 执行查询, 返回一条记录
     */
    public <T> T queryForOne() {
        SearchResponse<Map> response = doSearch();
        List<Hit<Map>> hits = response.hits().hits();

        if (hits.isEmpty()) {
            return null;
        }

        Hit<Map> hit = hits.get(0);
        // enrichSource 不再返回 null(有命中就有壳), 旧的判空 return null 分支已删
        Map<String, Object> source = enrichSource(hit);

        if (resultType != null && resultType == Map.class) {
            return (T) source;
        }

        return convertSource(source);
    }

    /**
     * 执行查询, 返回一条记录（与queryForOne相同）
     */
    public <T> T queryForObject() {
        return queryForOne();
    }

    /**
     * 返回查询到的记录数
     * <p>
     * P1-1 修复：默认下发 track_total_hits=true，不再被 ES 默认的 10000 上限截断。
     * 若 ES 返回 relation="gte"（说明调用方主动设了阈值或关闭了精确计数），
     * 本方法打 WARN 提示调用方当前数字只是下限。
     */
    public long queryForCount() {
        SearchResponse<Map> response = doSearch();
        TotalHits totalHits = response.hits().total();
        if (totalHits == null) {
            log.warn("queryForCount: 响应里没有 hits.total(通常是 trackTotalHits(false) 所致), 无法得知总数, 返回 0");
            return 0L;
        }
        if (totalHits.relation() == TotalHitsRelation.Gte) {
            log.warn("queryForCount: ES 返回 totalHits.relation=gte，当前值 {} 只是下限（真实总数 ≥ 该值）。" +
                    "如需精确值请调用 .trackTotalHits(true)", totalHits.value());
        }
        return totalHits.value();
    }

    /**
     * 执行查询, 返回分页结果
     * <p>
     * P1-1 修复：零命中时仍回填 totalCount 与 totalHitsRelation（不再提前 return 丢掉 total）；
     * 总数超过 track_total_hits 阈值时 relation="gte" 会写进 {@code page.totalHitsRelation}，
     * 调用方可据此判断“总数是否为下限”。
     */
    public <T> com.awesomecopilot.search8x.vo.ElasticPage<T> queryForPage() {
        SearchResponse<Map> response = doSearch();
        TotalHits totalHits = response.hits().total();
        List<Hit<Map>> hits = response.hits().hits();

        com.awesomecopilot.search8x.vo.ElasticPage<T> page = new com.awesomecopilot.search8x.vo.ElasticPage<>();

        // P1-1: 零命中也要回填总数与 relation，不再提前 return 丢掉 total
        if (hits.isEmpty()) {
            page.setResults(emptyList());
            page.setSort(new Object[0]);
            if (totalHits != null) {
                // P1-2: 先回填 pageSize，setTotalCount 内部的 updatePagingStatus() 才能用正确的 pageSize 算 totalPages
                if (this.size != null) {
                    page.setPageSize(this.size);
                }
                page.setTotalCount((int) totalHits.value());
                // P1-2: 从 from/size 反推 pageNum（ES 的 from 是 0-based offset，Page 的 pageNum 是 1-based）
                if (this.from != null && this.size != null && this.size > 0) {
                    page.setPageNum(this.from / this.size + 1);
                }
                page.setTotalHitsRelation(totalHits.relation() != null ? totalHits.relation().jsonValue() : null);
            } else {
                log.warn("queryForPage: 响应里没有 hits.total(通常是 trackTotalHits(false) 所致), totalCount/pageSize/pageNum 不回填");
            }
            return page;
        }

        List<T> results = new ArrayList<>();
        for (Hit<Map> hit : hits) {
            results.add(convertSource(enrichSource(hit)));
        }

        // 取最后一个hit的sort值, 提取FieldValue内部的原始值
        Object[] sortValues = null;
        Hit<Map> lastHit = hits.get(hits.size() - 1);
        if (lastHit.sort() != null && !lastHit.sort().isEmpty()) {
            sortValues = lastHit.sort().stream()
                    .map(fv -> fv == null ? null : fv._get())
                    .toArray();
        }

        page.setResults(results);
        page.setSort(sortValues);
        if (totalHits != null) {
            // P1-2: 先回填 pageSize，setTotalCount 内部的 updatePagingStatus() 才能用正确的 pageSize 算 totalPages
            if (this.size != null) {
                page.setPageSize(this.size);
            }
            // P1-1: (int) 窄化在总数 > Integer.MAX_VALUE 时会溢出，用饱和处理
            long total = totalHits.value();
            page.setTotalCount(total > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) total);
            page.setTotalHitsRelation(totalHits.relation() != null ? totalHits.relation().jsonValue() : null);
            // P1-2: 从 from/size 反推 pageNum（ES 的 from 是 0-based offset，Page 的 pageNum 是 1-based）
            if (this.from != null && this.size != null && this.size > 0) {
                page.setPageNum(this.from / this.size + 1);
            }
            if (totalHits.relation() == TotalHitsRelation.Gte) {
                log.warn("queryForPage: ES 返回 totalHits.relation=gte，totalCount={} 只是下限。" +
                        "如需精确总数请调用 .trackTotalHits(true)", page.getTotalCount());
            }
        } else {
            log.warn("queryForPage: 响应里没有 hits.total(通常是 trackTotalHits(false) 所致), totalCount/pageSize/pageNum 不回填");
        }
        return page;
    }

    /**
     * 执行入口守卫: 没有索引时拒绝执行。否则请求会退化成 POST /_search,
     * 对集群全部索引(含 .kibana/.security 这类系统索引)发起查询。
     * 跨全部业务索引请显式传 "*"。
     */
    protected void checkIndices() {
        if (indices == null || indices.length == 0) {
            throw new IllegalStateException("No index specified for this search; this builder was likely created through a bool-less/index-less entry point (e.g. Query.termQuery(field, value)). Pass an index name, or use \"*\" explicitly for a cross-index search.");
        }
    }

    /**
     * bool 子句提交(must/should/mustNot/filter): 独立实例没有父 bool 上下文时给指点, 不打裸 NPE
     */
    protected final ElasticBoolQueryBuilder attachClause(
            java.util.function.BiConsumer<ElasticBoolQueryBuilder, Query> attach,
            ElasticBoolQueryBuilder holder) {
        if (holder == null) {
            throw new IllegalStateException("No parent bool context: this clause builder was created stand-alone (outside of Query.bool(...)). Compose clauses via ElasticUtils.Query.bool(\"index\").term(...).must() so the clause is attached to the bool query.");
        }
        attach.accept(holder, buildQuery());
        return holder;
    }

    /**
     * zero_terms_query 原生取值只有 none/all 两种, 其余字符串按调用方笔误处理;
     * match / multi_match / match_phrase / match_phrase_prefix 共用
     */
    protected static co.elastic.clients.elasticsearch._types.query_dsl.ZeroTermsQuery toZeroTermsQuery(String v) {
        if ("all".equalsIgnoreCase(v)) {
            return co.elastic.clients.elasticsearch._types.query_dsl.ZeroTermsQuery.All;
        }
        if ("none".equalsIgnoreCase(v)) {
            return co.elastic.clients.elasticsearch._types.query_dsl.ZeroTermsQuery.None;
        }
        throw new IllegalArgumentException("zero_terms_query only accepts \"none\" or \"all\", got: " + v);
    }

    /**
     * 把查询/翻页游标值转成保留原生 JSON 类型的 FieldValue:
     * 整数值保持整数形态(不走 double, 避免大数被序列化成科学计数法后服务端拒收/精度截断),
     * BigDecimal/日期字符串等交给 JsonData 原样透传, 不经过 toString
     */
    protected static FieldValue toFieldValue(Object v) {
        if (v == null) {
            return FieldValue.NULL;
        }
        if (v instanceof FieldValue) {
            return (FieldValue) v;
        }
        if (v instanceof String) {
            return FieldValue.of((String) v);
        }
        if (v instanceof Boolean) {
            return FieldValue.of((Boolean) v);
        }
        if (v instanceof Integer || v instanceof Long || v instanceof Short || v instanceof Byte) {
            return FieldValue.of(((Number) v).longValue());
        }
        if (v instanceof Float || v instanceof Double) {
            return FieldValue.of(((Number) v).doubleValue());
        }
        return FieldValue.of(JsonData.of(v));
    }

    /**
     * 执行Search
     */
    protected SearchResponse<Map> doSearch() {
        checkIndices();
        Query query = resolveQuery();

        try {
            SearchRequest.Builder requestBuilder = new SearchRequest.Builder();
            applyCommonOptions(requestBuilder, query);

            SearchRequest request = requestBuilder.build();

            if (log.isDebugEnabled()) {
                log.debug("Query DSL:\n{}", request.toString());
            }

            return ElasticUtils.QUERY_CLIENT.search(request, Map.class);
        } catch (IOException | ElasticsearchException e) {
            throw new ElasticsearchOperationException("Search failed", e);
        }
    }

    /**
     * P1-4 修复：解析最终 Query（externalQuery 优先，否则 buildQuery()，再套 constant_score / function_score）。
     * 供 doSearch() 与子类（如 scroll 初始查询）复用。
     */
    protected Query resolveQuery() {
        Query query = this.externalQuery != null ? this.externalQuery : buildQuery();

        if (this.constantScore && query != null) {
            final Query innerQuery = query;
            query = Query.of(q -> q.constantScore(cs -> cs.filter(innerQuery)));
        }

        if (!this.scoreFunctions.isEmpty() && query != null) {
            final Query innerQuery = query;
            final List<FunctionScore> functions = this.scoreFunctions;
            final String mode = this.boostMode;

            query = Query.of(q -> q.functionScore(fs -> {
                fs.query(innerQuery);
                for (FunctionScore func : functions) {
                    fs.functions(func);
                }
                switch (mode) {
                    case "sum":
                        fs.boostMode(Sum);
                        break;
                    case "min":
                        fs.boostMode(Min);
                        break;
                    case "max":
                        fs.boostMode(Max);
                        break;
                    case "replace":
                        fs.boostMode(Replace);
                        break;
                    default:
                        fs.boostMode(Multiply);
                        break;
                }
                return fs;
            }));
        }
        return query;
    }

    /**
     * P1-4 修复：将基类所有公共查询选项装配到 SearchRequest.Builder 上。
     * <p>
     * 覆盖：index / query / from / size / sort / search_after / _source filtering /
     * highlight / track_total_hits。
     * 供 {@link #doSearch()} 与子类（如 scroll 初始查询）复用，避免子类自建
     * SearchRequest.Builder 时漏掉基类能力（sort、highlight、fetchSource(false) 等）。
     */
    protected void applyCommonOptions(SearchRequest.Builder requestBuilder, Query query) {
        // P1-5 修复：本地预校验分页参数，在发到 ES 之前拦住非法值，
        // 避免 ES 报 search_phase_execution_exception 时缺少业务上下文。
        if (from != null && from < 0) {
            throw new IllegalArgumentException("from must be >= 0, got: " + from);
        }
        if (size != null && size < 0) {
            throw new IllegalArgumentException("size must be >= 0, got: " + size);
        }
        long window = 10000L;
        String configuredWindow = System.getProperty("elastic.search.max.result.window");
        if (configuredWindow != null && !configuredWindow.trim().isEmpty()) {
            try {
                long parsed = Long.parseLong(configuredWindow.trim());
                if (parsed > 0) {
                    window = parsed;
                }
            } catch (NumberFormatException ignored) {
                // 配置值不是正数时按默认 10000 处理
            }
        }
        // size 未设时 ES 按默认 size=10 返回, 窗口校验要把它计入
        long effectiveSize = (size != null) ? size : 10L;
        if (from != null
                && (long) from + effectiveSize > window
                && (searchAfter == null || searchAfter.length == 0)) {
            throw new IllegalArgumentException(
                    "from + size = " + ((long) from + effectiveSize) + " exceeds max_result_window (" + window + "). " +
                    "Use search_after for deep pagination: .sort(\"field:order\").searchAfter(values).");
        }
        // search_after 与 from 互斥是 ES 服务端硬性要求(from 非 0 直接 400), 本地先拦, 报错比服务端指路
        if (searchAfter != null && searchAfter.length > 0 && from != null && from > 0) {
            throw new IllegalArgumentException("ES rejects combining search_after with a non-zero from; drop .paging()/from and page purely by the sort cursor returned in the previous page");
        }
        // 设置索引
        if (indices != null && indices.length > 0) {
            List<String> indexList = new ArrayList<>();
            for (String index : indices) {
                indexList.add(index);
            }
            requestBuilder.index(indexList);
        }

        // 设置查询
        if (query != null) {
            requestBuilder.query(query);
        }

        // 分页
        if (from != null) {
            requestBuilder.from(from);
        }
        if (size != null) {
            requestBuilder.size(size);
        }

        // 排序
        if (!sortClauses.isEmpty()) {
            for (String sortClause : sortClauses) {
                String[] parts = sortClause.split(":");
                String fieldName = parts[0].trim();
                SortOrder order = SortOrder.Asc;
                if (parts.length > 1) {
                    String direction = parts[1].trim();
                    if ("desc".equalsIgnoreCase(direction)) {
                        order = SortOrder.Desc;
                    } else if (!"asc".equalsIgnoreCase(direction)) {
                        // 不认识的写法静默按升序会让结果排序与调用方预期不符且无从发现, 当场点名报错
                        throw new IllegalArgumentException("Unrecognized sort direction in clause [" + sortClause
                                + "]. Only asc/desc are supported, e.g. \"price:asc\", \"qty:desc\".");
                    }
                }
                final SortOrder sortOrder = order;
                requestBuilder.sort(s -> s.field(f -> f.field(fieldName).order(sortOrder)));
            }
        }

        // search_after
        if (searchAfter != null && searchAfter.length > 0) {
            if (sortClauses.isEmpty()) {
                throw new IllegalArgumentException("search_after requires at least one sort clause. " +
                        "Please add .sort(\"field:order\") before calling queryForPage().");
            }
            List<FieldValue> sortValues = new ArrayList<>();
            for (Object sv : searchAfter) {
                sortValues.add(toFieldValue(sv));
            }
            requestBuilder.searchAfter(sortValues);
        }

        // ES 中 excludes 优先级高于 includes，同名字段会被排除，如果同时设置最终 _source 为空, 与Query DSL语义保持一致
        if ((includeSource != null && includeSource.length > 0)
                || (excludeSource != null && excludeSource.length > 0)) {
            requestBuilder.source(src -> src.filter(f -> {
                if (includeSource != null && includeSource.length > 0) {
                    f.includes(asList(includeSource));
                }
                if (excludeSource != null && excludeSource.length > 0) {
                    f.excludes(asList(excludeSource));
                }
                return f;
            }));
        } else if (!fetchSource) {
            // fetchSource(false) => 原生 {"_source":false}; 原先下发空 includes 数组会让 ES 回每命中一个空 {}
            requestBuilder.source(src -> src.fetch(false));
        }

        // highlight
        if (!highlightFieldNames.isEmpty()) {
            final String preTag = highlightPreTag;
            final String postTag = highlightPostTag;
            requestBuilder.highlight(Highlight.of(h -> {
                for (String fieldName : highlightFieldNames) {
                    h.fields(fieldName, HighlightField.of(hf -> hf));
                }
                if (preTag != null) {
                    h.preTags(preTag);
                }
                if (postTag != null) {
                    h.postTags(postTag);
                }
                return h;
            }));
        }

        // track_total_hits：默认不下发(与 ES 原生一致, 数到 10000 停)；只有显式设置过才发
        if (trackTotalHitsThreshold != null) {
            final long threshold = trackTotalHitsThreshold;
            requestBuilder.trackTotalHits(t -> t.count((int) threshold));
        } else if (trackTotalHits != null) {
            final boolean enabled = trackTotalHits;
            requestBuilder.trackTotalHits(t -> t.enabled(enabled));
        }
    }

    /**
     * 将 Hit 中的高亮片段合并到 source Map 中
     * <p>
     * 高亮结果以 "_highlight" 为 key 存入 source, 值为 Map&lt;String, String&gt;,
     * 其中 key 是字段名, value 是拼接后的高亮片段
     */
    private void mergeHighlight(Map<String, Object> source, Hit<Map> hit) {
        Map<String, List<String>> highlight = hit.highlight();
        if (highlight == null || highlight.isEmpty()) {
            return;
        }
        Map<String, String> highlightMap = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : highlight.entrySet()) {
            highlightMap.put(entry.getKey(), String.join("", entry.getValue()));
        }
        source.put("_highlight", highlightMap);
    }

}
