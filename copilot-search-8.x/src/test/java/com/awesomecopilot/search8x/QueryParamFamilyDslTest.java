package com.awesomecopilot.search8x;

import com.awesomecopilot.search8x.builder.query.BaseQueryBuilder;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 查询参数族补齐的离线 DSL 回归测试(用户 2026-10-27 拍板):
 * multi_match 模糊匹配族、match_phrase / match_phrase_prefix 的 analyzer 与 zero_terms_query。
 * uri_query 不在范围: elasticsearch-java 8.x 类型化 API 已移除 UriQuery,
 * 封装层维持官方迁移方案(映射 query_string)。
 */
class QueryParamFamilyDslTest {

	private String queryDsl(BaseQueryBuilder builder) throws Exception {
		Method buildQuery = BaseQueryBuilder.class.getDeclaredMethod("buildQuery");
		buildQuery.setAccessible(true);
		return buildQuery.invoke(builder).toString();
	}

	// ─────────── multi_match 模糊族 ───────────

	@Test
	void testMultiMatchFuzzyFamilyEmitted() throws Exception {
		String dsl = queryDsl(ElasticUtils.Query.multiMatch("idx")
				.query("iphne", "title", "desc")
				.fuzziness("AUTO")
				.fuzzyRewrite("constant_score")
				.prefixLength(1)
				.maxExpansions(30)
				.transpositions(false)
				.autoGenerateSynonymsPhraseQuery(false));
		assertThat(dsl)
				.contains("fuzziness").contains("AUTO")
				.contains("fuzzy_rewrite").contains("constant_score")
				.contains("prefix_length").contains("1")
				.contains("max_expansions").contains("30")
				.contains("transpositions").contains("false")
				.contains("auto_generate_synonyms_phrase_query");
	}

	@Test
	void testMultiMatchSlopAndZeroTerms() throws Exception {
		String dsl = queryDsl(ElasticUtils.Query.multiMatch("idx")
				.query("x", "title")
				.slop(2)
				.zeroTermsQuery("all"));
		assertThat(dsl).contains("slop").contains("zero_terms_query").contains("all");
	}

	@Test
	void testMultiMatchRejectsBadZeroTermsQuery() {
		assertThatThrownBy(() -> queryDsl(ElasticUtils.Query.multiMatch("idx")
				.query("x", "title").zeroTermsQuery("bogus")))
				.hasRootCauseInstanceOf(IllegalArgumentException.class);
	}

	// ─────────── match_phrase ───────────

	@Test
	void testMatchPhraseAnalyzerAndZeroTerms() throws Exception {
		String dsl = queryDsl(ElasticUtils.Query.matchPhraseQuery("idx")
				.query("title", "mastering elasticsearch")
				.analyzer("ik_smart")
				.zeroTermsQuery("none"));
		assertThat(dsl).contains("analyzer").contains("ik_smart")
				.contains("zero_terms_query").contains("none");
	}

	// ─────────── match_phrase_prefix ───────────

	@Test
	void testMatchPhrasePrefixAnalyzerSlopZeroTerms() throws Exception {
		String dsl = queryDsl(ElasticUtils.Query.matchPhrasePrefixQuery("idx")
				.query("title", "elasti")
				.analyzer("standard")
				.slop(1)
				.zeroTermsQuery("all"));
		assertThat(dsl).contains("analyzer").contains("standard")
				.contains("slop").contains("zero_terms_query").contains("all");
	}

	// ─────────── bool 子链可达新参数 ───────────

	@Test
	void testBoolSubChainExposesFuzziness() throws Exception {
		String dsl = queryDsl(ElasticUtils.Query.bool("idx")
				.multiMatch("iphone", "title^2", "desc").fuzziness("AUTO").should()
				.minimumShouldMatch(1));
		assertThat(dsl).contains("fuzziness").contains("AUTO");
	}

	// ─────────── 既有 match 的 zeroTermsQuery 行为不回退 ───────────

	@Test
	void testMatchZeroTermsStillWorks() throws Exception {
		String dsl = queryDsl(ElasticUtils.Query.matchQuery("idx")
				.query("title", "x").zeroTermsQuery("all"));
		assertThat(dsl).contains("zero_terms_query");
	}
}
