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

    private String fuzziness;
    private String fuzzyRewrite;
    private Integer prefixLength;
    private Integer maxExpansions;
    private Boolean transpositions;
    private Boolean autoGenerateSynonymsPhraseQuery;
    private Integer slop;
    private String zeroTermsQuery;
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

    /** 模糊容错, 对应原生 multi_match.fuzziness(如 "AUTO"、"1"、"2"), 仅 best_fields/most_fields 生效 */
    public ElasticMultiMatchQueryBuilder fuzziness(String fuzziness) {
        this.fuzziness = fuzziness;
        return this;
    }

    /** 模糊重写策略, 对应原生 fuzzy_rewrite(如 "constant_score"、"top_terms_20") */
    public ElasticMultiMatchQueryBuilder fuzzyRewrite(String fuzzyRewrite) {
        this.fuzzyRewrite = fuzzyRewrite;
        return this;
    }

    /** 模糊匹配前缀精确长度, 对应原生 prefix_length */
    public ElasticMultiMatchQueryBuilder prefixLength(Integer prefixLength) {
        this.prefixLength = prefixLength;
        return this;
    }

    /** 模糊扩展词项上限, 对应原生 max_expansions */
    public ElasticMultiMatchQueryBuilder maxExpansions(Integer maxExpansions) {
        this.maxExpansions = maxExpansions;
        return this;
    }

    /** 是否允许字符转置模糊(如 abc<->acb), 对应原生 transpositions */
    public ElasticMultiMatchQueryBuilder transpositions(Boolean transpositions) {
        this.transpositions = transpositions;
        return this;
    }

    /** 是否自动为同义词生成 phrase 查询, 对应原生 auto_generate_synonyms_phrase_query */
    public ElasticMultiMatchQueryBuilder autoGenerateSynonymsPhraseQuery(Boolean autoGenerateSynonymsPhraseQuery) {
        this.autoGenerateSynonymsPhraseQuery = autoGenerateSynonymsPhraseQuery;
        return this;
    }

    /** phrase/cross_fields 类型的 slop, 对应原生 slop */
    public ElasticMultiMatchQueryBuilder slop(Integer slop) {
        this.slop = slop;
        return this;
    }

    /** 所有词被停用词过滤后的行为, 只接受 "none"/"all", 对应原生 zero_terms_query */
    public ElasticMultiMatchQueryBuilder zeroTermsQuery(String zeroTermsQuery) {
        this.zeroTermsQuery = zeroTermsQuery;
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
            if (fuzziness != null) {
                mm.fuzziness(fuzziness);
            }
            if (fuzzyRewrite != null) {
                mm.fuzzyRewrite(fuzzyRewrite);
            }
            if (prefixLength != null) {
                mm.prefixLength(prefixLength);
            }
            if (maxExpansions != null) {
                mm.maxExpansions(maxExpansions);
            }
            if (transpositions != null) {
                mm.fuzzyTranspositions(transpositions);
            }
            if (autoGenerateSynonymsPhraseQuery != null) {
                mm.autoGenerateSynonymsPhraseQuery(autoGenerateSynonymsPhraseQuery);
            }
            if (slop != null) {
                mm.slop(slop);
            }
            if (zeroTermsQuery != null) {
                mm.zeroTermsQuery(toZeroTermsQuery(zeroTermsQuery));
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
