package com.awesomecopilot.search8x.builder.query;

import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import com.awesomecopilot.search8x.enums.BoolQueryType;
import co.elastic.clients.elasticsearch._types.query_dsl.ChildScoreMode;

import java.util.ArrayList;
import java.util.List;

import static com.awesomecopilot.search8x.enums.BoolQueryType.*;

/**
 * Bool Query Builder for ES 8.x
 * <p>
 * 布尔/组合 查询, 支持链式调用:
 * <pre>
 * ElasticUtils.Query.bool("index")
 *     .term("field1", "value1").must()
 *     .match("field2", "value2").should()
 *     .range("field3").gte(10).lte(20).filter()
 *     .queryForList();
 * </pre>
 * <p>
 * nested 分组规则: nestedPath(path) 给它之后的子句打上该 path 标签;
 * 连续同 path 的子句合并进一个 nested(path){bool{...}} 包装; 调 nestedPath(null) 回到顶层。
 * 若全部子句同属一个 path, 则整体就是一个 nested 包装(与单组老用法一致)。
 *
 * @author Rico Yu ricoyu520@gmail.com
 */
public class ElasticBoolQueryBuilder extends BaseQueryBuilder {

    /**
     * 当前 nested 分组路径: 此后添加的子句都带这个标签; null 表示顶层
     */
    private String currentNestedPath;
    private Object minimumShouldMatch;
    private List<Node> queries = new ArrayList<>();

    private static class Node {
        BoolQueryType type;
        Query query;
        /** 该子句所属的 nested path; null = 顶层 */
        String path;

        Node(BoolQueryType type, Query query, String path) {
            this.type = type;
            this.query = query;
            this.path = path;
        }
    }

    public ElasticBoolQueryBuilder(String... indices) {
        super(indices);
    }

    /**
     * 给后续添加的子句指定 nested 分组路径; 传 null 回到顶层。
     * 在任何子句之前调用且之后只设置一组 => 整个 bool 包装为该 path 的 nested。
     */
    public ElasticBoolQueryBuilder nestedPath(String path) {
        this.currentNestedPath = path;
        return this;
    }

    /**
     * 添加 must 条件
     */
    public ElasticBoolQueryBuilder must(Query query) {
        this.queries.add(new Node(MUST, query, currentNestedPath));
        return this;
    }

    /**
     * 添加 must_not 条件
     */
    public ElasticBoolQueryBuilder mustNot(Query query) {
        this.queries.add(new Node(MUST_NOT, query, currentNestedPath));
        return this;
    }

    /**
     * 添加 should 条件
     */
    public ElasticBoolQueryBuilder should(Query query) {
        this.queries.add(new Node(SHOULD, query, currentNestedPath));
        return this;
    }

    /**
     * 添加 filter 条件
     */
    public ElasticBoolQueryBuilder filter(Query query) {
        this.queries.add(new Node(FILTER, query, currentNestedPath));
        return this;
    }

    /**
     * 创建 term 查询并返回 BoolTermQuery 接口
     */
    public BoolTermQuery term(String field, Object value) {
        ElasticTermQueryBuilder termBuilder = new ElasticTermQueryBuilder();
        termBuilder.query(field, value);
        termBuilder.setBoolQueryBuilder(this);
        return termBuilder;
    }

    /**
     * 创建 terms 查询(集合摊平与值类型分派由 ElasticTermsQueryBuilder 统一处理)
     */
    public com.awesomecopilot.search8x.builder.query.BoolQuery terms(String field, Object... values) {
        ElasticTermsQueryBuilder termsBuilder = new ElasticTermsQueryBuilder();
        termsBuilder.query(field, values);
        termsBuilder.setBoolQueryBuilder(this);
        return termsBuilder;
    }

    /**
     * 创建 match 查询并返回 BoolMatchQuery 接口
     */
    public BoolMatchQuery match(String field, String value) {
        ElasticMatchQueryBuilder matchBuilder = new ElasticMatchQueryBuilder();
        matchBuilder.query(field, value);
        matchBuilder.setBoolQueryBuilder(this);
        return matchBuilder;
    }

    /**
     * 创建 range 查询并返回 BoolRangeQuery 接口
     */
    public BoolRangeQuery range(String field) {
        ElasticRangeQueryBuilder rangeBuilder = new ElasticRangeQueryBuilder();
        rangeBuilder.field(field);
        rangeBuilder.setBoolQueryBuilder(this);
        return rangeBuilder;
    }

    /**
     * 创建 exists 查询
     */
    public com.awesomecopilot.search8x.builder.query.BoolQuery exists(String field) {
        ElasticExistsQueryBuilder existsBuilder = new ElasticExistsQueryBuilder();
        existsBuilder.field(field);
        existsBuilder.setBoolQueryBuilder(this);
        return existsBuilder;
    }

    /**
     * 创建 match_all 查询并返回 BoolQuery 接口
     */
    public com.awesomecopilot.search8x.builder.query.BoolQuery matchAll() {
        ElasticMatchAllQueryBuilder matchAllBuilder = new ElasticMatchAllQueryBuilder();
        matchAllBuilder.setBoolQueryBuilder(this);
        return matchAllBuilder;
    }

    /**
     * 创建 multi_match 查询并返回 BoolMultiMatchQuery 接口
     * <p>
     * multi_match 查询用于在多个字段中搜索相同的文本，支持多种匹配类型（best_fields, most_fields, cross_fields, phrase 等）
     *
     * @param queryText 要搜索的文本
     * @param fields 要搜索的字段列表，可以带权重（如 "goods_name^3", "goods_desc^1"）
     * @return BoolMultiMatchQuery 接口，支持继续添加布尔查询条件
     */
    public BoolMultiMatchQuery multiMatch(String queryText, String... fields) {
        ElasticMultiMatchQueryBuilder multiMatchBuilder = new ElasticMultiMatchQueryBuilder();
        multiMatchBuilder.query(queryText, fields);
        multiMatchBuilder.setBoolQueryBuilder(this);
        return multiMatchBuilder;
    }

    public ElasticBoolQueryBuilder minimumShouldMatch(int minimumShouldMatch) {
        this.minimumShouldMatch = minimumShouldMatch;
        return this;
    }

    public ElasticBoolQueryBuilder minimumShouldMatch(String minimumShouldMatch) {
        this.minimumShouldMatch = minimumShouldMatch;
        return this;
    }

    public ElasticBoolQueryBuilder boost(float boost) {
        this.boost = boost;
        return this;
    }

    public ElasticBoolQueryBuilder includeSources(String... fields) {
        this.includeSource = fields;
        return this;
    }

    public ElasticBoolQueryBuilder excludeSources(String... fields) {
        this.excludeSource = fields;
        return this;
    }

    @Override
    protected Query buildQuery() {
        String solePath = solePathOfAllClauses();
        if (solePath != null) {
            // 全部子句同属一个 path: 整体包装为该 path 的 nested{bool}, minimumShouldMatch/boost 落在这个 bool 上
            final String path = solePath;
            Query inner = buildBool(queries, true);
            return Query.of(q -> q.nested(n -> n.path(path).query(inner).scoreMode(ChildScoreMode.Avg)));
        }

        // 混合分组: 连续同 path 子句合并为一个 nested 组挂进外层 bool; 无 path 子句直接进外层
        return Query.of(q -> q.bool(outerBool -> {
            int i = 0;
            while (i < queries.size()) {
                Node node = queries.get(i);
                if (node.path == null) {
                    addClause(outerBool, node);
                    i++;
                    continue;
                }
                int j = i;
                while (j < queries.size() && node.path.equals(queries.get(j).path)) {
                    j++;
                }
                final String groupPath = node.path;
                Query groupBool = buildBool(queries.subList(i, j), false);
                outerBool.must(Query.of(q2 -> q2.nested(n -> n
                        .path(groupPath).query(groupBool).scoreMode(ChildScoreMode.Avg))));
                i = j;
            }
            // 用户设在 bool 上的 minimumShouldMatch/boost 属于外层(顶层 should 的语义), 不再被分组逻辑挪进内层
            if (minimumShouldMatch != null) {
                outerBool.minimumShouldMatch(minimumShouldMatch.toString());
            }
            if (boost != 1f) {
                outerBool.boost(boost);
            }
            return outerBool;
        }));
    }

    /**
     * 全部子句同属一个非空 path 时返回该 path, 否则返回 null(含空子句列表)
     */
    private String solePathOfAllClauses() {
        if (queries.isEmpty()) {
            return null;
        }
        String path = queries.get(0).path;
        if (path == null) {
            return null;
        }
        for (Node node : queries) {
            if (!path.equals(node.path)) {
                return null;
            }
        }
        return path;
    }

    private Query buildBool(List<Node> nodes, boolean carryOptions) {
        return Query.of(q -> q.bool(b -> {
            for (Node node : nodes) {
                addClause(b, node);
            }
            if (carryOptions) {
                if (minimumShouldMatch != null) {
                    b.minimumShouldMatch(minimumShouldMatch.toString());
                }
                if (boost != 1f) {
                    b.boost(boost);
                }
            }
            return b;
        }));
    }

    /**
     * 将查询节点添加到 bool 查询的对应子句中
     */
    private void addClause(co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery.Builder boolBuilder, Node node) {
        if (node.type == MUST) {
            boolBuilder.must(node.query);
        } else if (node.type == MUST_NOT) {
            boolBuilder.mustNot(node.query);
        } else if (node.type == SHOULD) {
            boolBuilder.should(node.query);
        } else if (node.type == FILTER) {
            boolBuilder.filter(node.query);
        }
    }
}
