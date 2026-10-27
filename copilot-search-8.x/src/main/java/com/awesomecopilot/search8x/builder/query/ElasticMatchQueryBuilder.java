package com.awesomecopilot.search8x.builder.query;

import co.elastic.clients.elasticsearch._types.query_dsl.Operator;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch._types.query_dsl.ChildScoreMode;

import static org.apache.commons.lang3.StringUtils.isNotBlank;

/**
 * Match Query Builder for ES 8.x
 * <p>
 * Match Query是会对搜索的内容做分词后再去ES中查询的
 *
 * @author Rico Yu ricoyu520@gmail.com
 */
public class ElasticMatchQueryBuilder extends BaseQueryBuilder implements BoolMatchQuery {

    private String nestedPath;
    private Operator operator;
    private Object minimumShouldMatch;
    private String analyzer;
    private String fuzziness;
    private Boolean lenient;
    private String zeroTermsQuery;
    private ElasticBoolQueryBuilder boolQueryBuilder;

    public ElasticMatchQueryBuilder(String... indices) {
        super(indices);
    }

    public ElasticMatchQueryBuilder nestedPath(String path) {
        this.nestedPath = path;
        return this;
    }

    @Override
    public ElasticMatchQueryBuilder query(String field, Object value) {
        this.field = field;
        this.value = value;
        return this;
    }

    @Override
    public ElasticMatchQueryBuilder operator(Operator operator) {
        this.operator = operator;
        return this;
    }

    @Override
    public ElasticMatchQueryBuilder minimumShouldMatch(int minimumShouldMatch) {
        this.minimumShouldMatch = minimumShouldMatch;
        return this;
    }

    @Override
    public ElasticMatchQueryBuilder minimumShouldMatch(String minimumShouldMatch) {
        this.minimumShouldMatch = minimumShouldMatch;
        return this;
    }

    public ElasticMatchQueryBuilder boost(float boost) {
        this.boost = boost;
        return this;
    }

    /**
     * 指定分词器(analyzer), 对应原生 match.analyzer。
     */
    public ElasticMatchQueryBuilder analyzer(String analyzer) {
        this.analyzer = analyzer;
        return this;
    }

    /**
     * 模糊容错, 对应原生 match.fuzziness(如 "AUTO"、"1")。
     */
    public ElasticMatchQueryBuilder fuzziness(String fuzziness) {
        this.fuzziness = fuzziness;
        return this;
    }

    /**
     * 类型不宽容错(字段类型与查询值不匹配时忽略该子句而非报错), 对应原生 match.lenient。
     */
    public ElasticMatchQueryBuilder lenient(boolean lenient) {
        this.lenient = lenient;
        return this;
    }

    /**
     * 分词后所有 term 都被停用词表过滤掉时的行为, 对应原生 match.zero_terms_query("none"|"all")。
     */
    public ElasticMatchQueryBuilder zeroTermsQuery(String zeroTermsQuery) {
        this.zeroTermsQuery = zeroTermsQuery;
        return this;
    }

    public ElasticMatchQueryBuilder constantScore(boolean constantScore) {
        this.constantScore = constantScore;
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
        // P1-6 修复：field 为空时不再退化成 match_all 全索引查询（数据面越权风险 + 慢查询），
        // 而是直接抛异常，让调用方在栈顶就能看到参数缺失的原因。
        if (!isNotBlank(field)) {
            throw new IllegalStateException(
                    "match query requires a non-blank field name. " +
                    "Use .query(\"field\", value) before executing. " +
                    "If you intended to match all documents, use ElasticUtils.Query.matchAllQuery() explicitly.");
        }
        Query query = Query.of(q -> q.match(m -> {
            m.field(field).query(value.toString());
            if (operator != null) {
                m.operator(operator);
            }
            if (minimumShouldMatch != null) {
                m.minimumShouldMatch(minimumShouldMatch.toString());
            }
            if (analyzer != null) {
                m.analyzer(analyzer);
            }
            if (fuzziness != null) {
                m.fuzziness(fuzziness);
            }
            if (lenient != null) {
                m.lenient(lenient);
            }
            if (zeroTermsQuery != null) {
                // 原生取值只有 none/all 两种, 其余字符串是调用方笔误
                if ("all".equalsIgnoreCase(zeroTermsQuery)) {
                    m.zeroTermsQuery(co.elastic.clients.elasticsearch._types.query_dsl.ZeroTermsQuery.All);
                } else if ("none".equalsIgnoreCase(zeroTermsQuery)) {
                    m.zeroTermsQuery(co.elastic.clients.elasticsearch._types.query_dsl.ZeroTermsQuery.None);
                } else {
                    throw new IllegalArgumentException("zero_terms_query only accepts \"none\" or \"all\", got: " + zeroTermsQuery);
                }
            }
            if (boost != 1f) {
                m.boost(boost);
            }
            return m;
        }));

        if (isNotBlank(nestedPath)) {
            final Query innerQuery = query;
            query = Query.of(q -> q.nested(n -> n.path(nestedPath).query(innerQuery).scoreMode(ChildScoreMode.Avg)));
        }
        return query;
    }
}
