package com.awesomecopilot.search8x.builder.query;

import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.query_dsl.ChildScoreMode;

import java.util.ArrayList;
import java.util.List;

import static org.apache.commons.lang3.StringUtils.isNotBlank;

/**
 * Terms Query Builder for ES 8.x
 * <p>
 * Terms查询用于匹配多个精确值中的任意一个, 相当于 SQL 中的 IN 操作
 *
 * @author Rico Yu ricoyu520@gmail.com
 */
public class ElasticTermsQueryBuilder extends BaseQueryBuilder implements BoolQuery {

    private String nestedPath;
    private Object[] values;
    private ElasticBoolQueryBuilder boolQueryBuilder;

    public ElasticTermsQueryBuilder(String... indices) {
        super(indices);
    }

    public ElasticTermsQueryBuilder() {
    }

    public ElasticTermsQueryBuilder query(String field, Object... values) {
        this.field = field;
        this.values = values;
        return this;
    }

    public ElasticTermsQueryBuilder nestedPath(String path) {
        this.nestedPath = path;
        return this;
    }

    public ElasticTermsQueryBuilder includeSources(String... fields) {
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

    @Override
    protected Query buildQuery() {
        // 摊平: vararg 元素本身可能是 List/Set(混合传入), 必须展成逐个值,
        // 否则整体 toString 成 "[1, 2]" 这样的字符串当 term, 不报错但永远 0 命中
        List<Object> flat = new ArrayList<>();
        if (values != null) {
            for (Object v : values) {
                if (v instanceof java.util.Collection) {
                    flat.addAll((java.util.Collection<?>) v);
                } else {
                    flat.add(v);
                }
            }
        }
        if (flat.isEmpty()) {
            throw new IllegalArgumentException("terms query on field [" + field + "] requires at least one value");
        }
        List<FieldValue> fieldValues = new ArrayList<>();
        for (Object v : flat) {
            fieldValues.add(toFieldValue(v));
        }

        co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery boolQuery =
                co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery.of(b -> b
                        .should(s -> s.terms(tq -> tq.field(field).terms(tv -> tv.value(fieldValues))))
                );

        Query bool = Query.of(q -> q.bool(boolQuery));
        // nestedPath 设置后整个 bool 包进 nested 包装, 否则 nested 子字段直接查是 0 命中
        final String path = this.nestedPath;
        if (isNotBlank(path)) {
            return Query.of(q -> q.nested(n -> n.path(path).query(bool).scoreMode(ChildScoreMode.Avg)));
        }
        return bool;
    }
}
