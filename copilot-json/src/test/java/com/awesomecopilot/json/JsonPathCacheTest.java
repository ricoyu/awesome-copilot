package com.awesomecopilot.json;

import com.awesomecopilot.json.jsonpath.context.JsonPathCache;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * JsonPathCache 缓存策略回归测试。
 * <p>
 * M16 修复(2026-10-18): 旧实现 indexOf('(')>=0 一刀切把所有含 '(' 的路径都排除出缓存,
 * 过滤器谓词 [?(@...)] 必含 '(' 但走 FilterToken/ComparisonPredicate, 不存在
 * FunctionPathToken 的共享参数并发问题, 应该正常进缓存。
 * <p>
 * 本测试锁定:
 * 1) 过滤器路径(含 '[?')的编译产物被缓存(同一实例返回);
 * 2) 函数路径(含 '(' 但不含 '[?')的编译产物不缓存(每次新建实例);
 * 3) 普通路径正常缓存。
 */
public class JsonPathCacheTest {

    @BeforeEach
    void clearCache() {
        JsonPathCache.clear();
    }

    /**
     * 过滤器路径(含 '[?')必须被缓存: 两次 compiled 同一 key 返回同一实例。
     * M16 修复前这些路径被 indexOf('(')>=0 连坐豁免, 每次新建实例。
     */
    @Test
    public void filterPredicatePathsAreCached() {
        String filterPath = "$.users[?(@.age>18)]";

        JsonPath first = JsonPathCache.compiled(filterPath);
        JsonPath second = JsonPathCache.compiled(filterPath);

        // 同一实例 = 缓存命中(不是每次 compile 新建)
        assertThat(first).isSameAs(second);
    }

    /**
     * 不同过滤器路径各自进缓存。
     */
    @Test
    public void multipleFilterPathsEachCached() {
        String path1 = "$.users[?(@.age>18)]";
        String path2 = "$.items[?(@.price<100)]";

        JsonPath a1 = JsonPathCache.compiled(path1);
        JsonPath a2 = JsonPathCache.compiled(path1);
        JsonPath b1 = JsonPathCache.compiled(path2);
        JsonPath b2 = JsonPathCache.compiled(path2);

        assertThat(a1).isSameAs(a2);
        assertThat(b1).isSameAs(b2);
        assertThat(a1).isNotSameAs(b1);
    }

    /**
     * 函数路径(含 '(' 但不含 '[?')不缓存: 每次 compiled 返回新实例。
     * 这是 FunctionPathToken 并发缺陷的规避措施, 保留原设计。
     */
    @Test
    public void functionPathsAreNotCached() {
        String functionPath = "$.nums.sum()";

        JsonPath first = JsonPathCache.compiled(functionPath);
        JsonPath second = JsonPathCache.compiled(functionPath);

        // 不同实例 = 每次重新 compile(不进缓存)
        assertThat(first).isNotSameAs(second);
    }

    /**
     * 普通路径(无括号)正常缓存——基线验证。
     */
    @Test
    public void normalPathsAreCached() {
        String normalPath = "$.store.book[0].title";

        JsonPath first = JsonPathCache.compiled(normalPath);
        JsonPath second = JsonPathCache.compiled(normalPath);

        assertThat(first).isSameAs(second);
    }

    /**
     * 混合路径: 过滤器 + 函数(同时含 '[?' 和 '(')——按修复后逻辑, 含 '[?' 即走缓存。
     * 注: 这种路径实际很少见; 若函数 token 的并发问题出现在混合路径上, 需要重新评估策略。
     */
    @Test
    public void mixedFilterAndFunctionPathIsCached() {
        String mixedPath = "$.users[?(@.age>18)].sum()";

        JsonPath first = JsonPathCache.compiled(mixedPath);
        JsonPath second = JsonPathCache.compiled(mixedPath);

        // 含 '[?' → 走缓存(当前策略: 过滤器优先)
        assertThat(first).isSameAs(second);
    }

    /**
     * 缓存大小验证: 过滤器路径进缓存后 size 增加, 函数路径不进缓存 size 不变。
     */
    @Test
    public void cacheSizeReflectsFilterPathsOnly() {
        long sizeBefore = JsonPathCache.size();

        // 过滤器路径 → 进缓存
        JsonPathCache.compiled("$.users[?(@.age>18)]");
        long sizeAfterFilter = JsonPathCache.size();
        assertThat(sizeAfterFilter).isGreaterThan(sizeBefore);

        // 函数路径 → 不进缓存
        JsonPathCache.compiled("$.nums.sum()");
        long sizeAfterFunction = JsonPathCache.size();
        assertThat(sizeAfterFunction).isEqualTo(sizeAfterFilter);
    }
}
