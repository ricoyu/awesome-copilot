package com.awesomecopilot.search8x.builder.query;

import co.elastic.clients.elasticsearch._types.query_dsl.Operator;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch._types.query_dsl.TextQueryType;
import co.elastic.clients.elasticsearch._types.query_dsl.ChildScoreMode;

import java.util.Arrays;

import static org.apache.commons.lang3.StringUtils.isNotBlank;

/**
 * Multi Match Query Builder for ES 8.x
 * <p>
 * Multi Match Query 跨字段搜索
 *
 * @author Rico Yu ricoyu520@gmail.com
 */
public class ElasticMultiMatchQueryBuilder extends BaseQueryBuilder implements BoolMultiMatchQuery {

    private String nestedPath;
    private String[] fields;
    private TextQueryType type;
    private Double tieBreaker;
    private Operator operator;
    private Object minimumShouldMatch;
    private String analyzer;
    private Boolean lenient;
    private ElasticBoolQueryBuilder boolQueryBuilder;

    public ElasticMultiMatchQueryBuilder(String... indices) {
        super(indices);
    }

    public ElasticMultiMatchQueryBuilder query(String queryText, String... fields) {
        this.value = queryText;
        this.fields = fields;
        return this;
    }

    public ElasticMultiMatchQueryBuilder nestedPath(String path) {
        this.nestedPath = path;
        return this;
    }

    public ElasticMultiMatchQueryBuilder type(TextQueryType type) {
        this.type = type;
        return this;
    }

    public ElasticMultiMatchQueryBuilder tieBreaker(double tieBreaker) {
        this.tieBreaker = tieBreaker;
        return this;
    }

    public ElasticMultiMatchQueryBuilder operator(Operator operator) {
        this.operator = operator;
        return this;
    }

    /**
     * 指定分词器, 对应原生 multi_match.analyzer。
     */
    public ElasticMultiMatchQueryBuilder analyzer(String analyzer) {
        this.analyzer = analyzer;
        return this;
    }

    /**
     * 类型不宽容错, 对应原生 multi_match.lenient。
     */
    public ElasticMultiMatchQueryBuilder lenient(boolean lenient) {
        this.lenient = lenient;
        return this;
    }

    public ElasticMultiMatchQueryBuilder minimumShouldMatch(String minimumShouldMatch) {
        this.minimumShouldMatch = minimumShouldMatch;
        return this;
    }

    public ElasticMultiMatchQueryBuilder minimumShouldMatch(int minimumShouldMatch) {
        this.minimumShouldMatch = minimumShouldMatch;
        return this;
    }

    @Override
    public ElasticMultiMatchQueryBuilder boost(float boost) {
        this.boost = boost;
        return this;
    }

    public ElasticMultiMatchQueryBuilder includeSources(String... fields) {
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
        Query query = Query.of(q -> q.multiMatch(mm -> {
            mm.query(value.toString());
            if (fields != null && fields.length > 0) {
                mm.fields(Arrays.asList(fields));
            }
            if (type != null) {
                mm.type(type);
            }
            if (tieBreaker != null) {
                mm.tieBreaker(tieBreaker);
            }
            if (analyzer != null) {
                mm.analyzer(analyzer);
            }
            if (lenient != null) {
                mm.lenient(lenient);
            }
            if (operator != null) {
                mm.operator(operator);
            }
            if (minimumShouldMatch != null) {
                mm.minimumShouldMatch(minimumShouldMatch.toString());
            }
            if (boost != 1f) {
                mm.boost(boost);
            }
            return mm;
        }));

        if (isNotBlank(nestedPath)) {
            final Query innerQuery = query;
            query = Query.of(q -> q.nested(n -> n.path(nestedPath).query(innerQuery).scoreMode(ChildScoreMode.Avg)));
        }
        return query;
    }
}
