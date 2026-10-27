package com.awesomecopilot.search8x.builder.query;

import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch._types.query_dsl.ChildScoreMode;

import static org.apache.commons.lang3.StringUtils.isNotBlank;

/**
 * Range Query Builder for ES 8.x
 *
 * @author Rico Yu ricoyu520@gmail.com
 */
public class ElasticRangeQueryBuilder extends BaseQueryBuilder implements BoolRangeQuery {

    private String nestedPath;
    private Object gte;
    private Object lte;
    private Object gt;
    private Object lt;
    private String format;
    private String timeZone;
    private Float boost;
    private ElasticBoolQueryBuilder boolQueryBuilder;

    public ElasticRangeQueryBuilder() {
    }

    public ElasticRangeQueryBuilder(String... indices) {
        super(indices);
    }

    public ElasticRangeQueryBuilder nestedPath(String path) {
        this.nestedPath = path;
        return this;
    }

    @Override
    public ElasticRangeQueryBuilder field(String field) {
        this.field = field;
        return this;
    }

    @Override
    public ElasticRangeQueryBuilder gte(Object gte) {
        this.gte = gte;
        return this;
    }

    @Override
    public ElasticRangeQueryBuilder lte(Object lte) {
        this.lte = lte;
        return this;
    }

    @Override
    public ElasticRangeQueryBuilder gt(Object gt) {
        this.gt = gt;
        return this;
    }

    @Override
    public ElasticRangeQueryBuilder lt(Object lt) {
        this.lt = lt;
        return this;
    }

    /**
     * 边界值的日期格式, 对应原生 range.format(数值字段无此参数, ES 会忽略)。
     */
    public ElasticRangeQueryBuilder format(String format) {
        this.format = format;
        return this;
    }

    /**
     * 按哪个时区解释字符串边界, 对应原生 range.time_zone。
     */
    public ElasticRangeQueryBuilder timeZone(String timeZone) {
        this.timeZone = timeZone;
        return this;
    }

    /**
     * 该子句的权重, 对应原生 range.boost。
     */
    public ElasticRangeQueryBuilder boost(float boost) {
        this.boost = boost;
        return this;
    }

    public ElasticRangeQueryBuilder constantScore(boolean constantScore) {
        this.constantScore = constantScore;
        return this;
    }

    public ElasticRangeQueryBuilder includeSources(String... fields) {
        this.includeSource = fields;
        return this;
    }

    @Override
    public ElasticBoolQueryBuilder must() {
        return attachClause(ElasticBoolQueryBuilder::must, boolQueryBuilder);
    }

    @Override
    public ElasticBoolQueryBuilder mustNot() {
        return attachClause(ElasticBoolQueryBuilder::mustNot, boolQueryBuilder);
    }

    @Override
    public ElasticBoolQueryBuilder should() {
        return attachClause(ElasticBoolQueryBuilder::should, boolQueryBuilder);
    }

    @Override
    public ElasticBoolQueryBuilder filter() {
        return attachClause(ElasticBoolQueryBuilder::filter, boolQueryBuilder);
    }

    void setBoolQueryBuilder(ElasticBoolQueryBuilder boolQueryBuilder) {
        this.boolQueryBuilder = boolQueryBuilder;
    }

    /**
     * 边界是否全是整数型 Number(Long/Integer/Short/Byte/BigInteger)。
     * 出现 Float/Double 时返回 false, 边界保持浮点语义走 number 分支。
     */
    private static boolean isAllIntegral(Object... boundaries) {
        boolean seen = false;
        for (Object b : boundaries) {
            if (b == null) {
                continue;
            }
            if (!(b instanceof Long || b instanceof Integer || b instanceof Short || b instanceof Byte
                    || b instanceof java.math.BigInteger)) {
                return false;
            }
            seen = true;
        }
        return seen;
    }

    @Override
    protected Query buildQuery() {
        // P1-7 修复：分支条件改为“所有非空边界都是 Number”才走数值分支，
        // “所有非空边界都不是 Number”走 untyped，混合入参抛带字段名的 IAE。
        boolean allNull = (gte == null && lte == null && gt == null && lt == null);
        if (allNull) {
            // 无任何边界的 range 会被 ES 当作无限制条件接受并匹配全部文档, 属调用方漏传参数的笔误, 当场拦下
            throw new IllegalArgumentException(
                    "range query on field [" + field + "] requires at least one boundary (gte/gt/lte/lt). " +
                    "An empty range would match all documents in Elasticsearch.");
        }
        boolean allNumber = !allNull
                && (gte == null || gte instanceof Number)
                && (lte == null || lte instanceof Number)
                && (gt == null || gt instanceof Number)
                && (lt == null || lt instanceof Number);
        boolean allNonNumber = !allNull
                && (gte == null || !(gte instanceof Number))
                && (lte == null || !(lte instanceof Number))
                && (gt == null || !(gt instanceof Number))
                && (lt == null || !(lt instanceof Number));

        // 既不是全 Number 也不是全非 Number（且不全为 null）→ 混合类型
        if (!allNull && !allNumber && !allNonNumber) {
            // 找出第一个非 Number 的边界用于报错
            Object offender = null;
            String offenderName = null;
            if (gte != null && !(gte instanceof Number)) { offender = gte; offenderName = "gte"; }
            else if (gt != null && !(gt instanceof Number)) { offender = gt; offenderName = "gt"; }
            else if (lte != null && !(lte instanceof Number)) { offender = lte; offenderName = "lte"; }
            else if (lt != null && !(lt instanceof Number)) { offender = lt; offenderName = "lt"; }
            throw new IllegalArgumentException(
                    "range query on field '" + field + "' has mixed boundary types: " +
                    offenderName + "=" + (offender == null ? "null" : offender.getClass().getSimpleName()) +
                    ". All non-null boundaries must be the same type (all Number or all non-Number).");
        }

        Query query = Query.of(q -> q.range(r -> {
            if (allNumber && isAllIntegral(gte, gt, lte, lt)) {
                // 整数边界走 untyped 并保留原始数值形态: number 分支会把边界转成 double,
                // 大位 Long(如 epoch 毫秒 1625414400000)序列化出 1.6254144E12 科学计数法,
                // date 字段按 epoch_millis 解析会直接拒绝。untyped+JsonData 保持整数写法,
                // 数值字段上 ES 同样正常解释。
                r.untyped(u -> {
                    u.field(field);
                    if (gte != null) u.gte(co.elastic.clients.json.JsonData.of(gte));
                    if (gt != null) u.gt(co.elastic.clients.json.JsonData.of(gt));
                    if (lte != null) u.lte(co.elastic.clients.json.JsonData.of(lte));
                    if (lt != null) u.lt(co.elastic.clients.json.JsonData.of(lt));
                    if (format != null) u.format(format);
                    if (timeZone != null) u.timeZone(timeZone);
                    if (boost != null) {
                        u.boost(boost);
                    }
                    return u;
                });
            } else if (allNumber) {
                r.number(n -> {
                    n.field(field);
                    if (gte != null) n.gte(((Number) gte).doubleValue());
                    if (gt != null) n.gt(((Number) gt).doubleValue());
                    if (lte != null) n.lte(((Number) lte).doubleValue());
                    if (lt != null) n.lt(((Number) lt).doubleValue());
                    if (boost != null) {
                        n.boost(boost);
                    }
                    return n;
                });
            } else {
                r.untyped(u -> {
                    u.field(field);
                    if (gte != null) u.gte(co.elastic.clients.json.JsonData.of(gte));
                    if (gt != null) u.gt(co.elastic.clients.json.JsonData.of(gt));
                    if (lte != null) u.lte(co.elastic.clients.json.JsonData.of(lte));
                    if (lt != null) u.lt(co.elastic.clients.json.JsonData.of(lt));
                    if (format != null) u.format(format);
                    if (timeZone != null) u.timeZone(timeZone);
                    if (boost != null) {
                        u.boost(boost);
                    }
                    return u;
                });
            }
            return r;
        }));

        if (isNotBlank(nestedPath)) {
            final Query innerQuery = query;
            query = Query.of(q -> q.nested(n -> n.path(nestedPath).query(innerQuery).scoreMode(ChildScoreMode.Avg)));
        }
        return query;
    }
}
