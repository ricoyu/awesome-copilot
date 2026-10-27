package com.awesomecopilot.search8x;

import co.elastic.clients.elasticsearch.core.SearchRequest;
import com.awesomecopilot.search8x.builder.query.BaseQueryBuilder;
import com.awesomecopilot.search8x.builder.query.ElasticBoolQueryBuilder;
import com.awesomecopilot.search8x.builder.query.ElasticTermQueryBuilder;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 第三轮评审(查询侧)确认缺陷的离线 DSL 回归测试:
 * nested 分组、search_after 类型与 from 互斥、terms 集合摊平、boost 透传、
 * fetchSource(false)、highlight 单标签、boostMode/trackTotalHits 入参守卫。
 */
class QueryP2FixesDslTest {

	private String queryDsl(BaseQueryBuilder builder) throws Exception {
		Method buildQuery = BaseQueryBuilder.class.getDeclaredMethod("buildQuery");
		buildQuery.setAccessible(true);
		return buildQuery.invoke(builder).toString();
	}

	/** 走公共装配(applyCommonOptions)后的完整请求 DSL */
	private String requestDsl(BaseQueryBuilder builder) throws Exception {
		Method resolveQuery = BaseQueryBuilder.class.getDeclaredMethod("resolveQuery");
		resolveQuery.setAccessible(true);
		Object query = resolveQuery.invoke(builder);
		Method apply = BaseQueryBuilder.class.getDeclaredMethod(
				"applyCommonOptions", SearchRequest.Builder.class,
				Class.forName("co.elastic.clients.elasticsearch._types.query_dsl.Query"));
		apply.setAccessible(true);
		SearchRequest.Builder rb = new SearchRequest.Builder();
		apply.invoke(builder, rb, query);
		return rb.build().toString();
	}

	// ─────────── bool nested 分组 ───────────

	@Test
	void testTwoNestedGroupsKeepTheirOwnPaths() throws Exception {
		String dsl = queryDsl(ElasticUtils.Query.bool("idx")
				.term("shopId", "s1").must()
				.nestedPath("specs").term("specs.color", "红").must()
				.nestedPath("tags").term("tags.name", "急送").must());
		// 两组各归各的 nested, 而不是合并挂到最后一个 path
		assertThat(dsl).contains("\"path\":\"specs\"").contains("\"path\":\"tags\"");
		// specs 组的子句必须留在 specs 的 nested 里面(顺序断言: path=specs 出现在该子句之前且中间没有 path=tags)
		assertThat(dsl.indexOf("\"path\":\"specs\"")).isLessThan(dsl.indexOf("\"path\":\"tags\""));
		// 顶层 term(shopId) 在所有 nested 之外
		assertThat(dsl.indexOf("\"shopId\"")).isLessThan(dsl.indexOf("\"path\":\"specs\""));
	}

	@Test
	void testWholeQueryNestedStillWrapsAll() throws Exception {
		// 老用法回归: 第一条子句前设置 nestedPath => 全部子句包在该 path 的 nested 里
		String dsl = queryDsl(ElasticUtils.Query.bool("idx")
				.nestedPath("specs").term("specs.color", "红").must());
		assertThat(dsl).contains("\"nested\":{\"path\":\"specs\"");
		assertThat(dsl).doesNotContain("\"path\":\"tags\"");
	}

	@Test
	void testMinimumShouldMatchStaysOnOuterWhenMixed() throws Exception {
		String dsl = queryDsl(ElasticUtils.Query.bool("idx")
				.match("a", "x").should()
				.nestedPath("specs").match("specs.k", "y").must()
				.minimumShouldMatch(1));
		// 外层 bool 的 should 必须有 minimum_should_match(上一版被挪进 nested 内层, 顶层 should 变成纯加分)
		assertThat(dsl).contains("minimum_should_match");
		// 结构判定: minimum_should_match 出现在 nested 包装的对象之外 —— 用 Jackson 解析最稳
		com.fasterxml.jackson.databind.JsonNode root =
				new com.fasterxml.jackson.databind.ObjectMapper().readTree(
						dsl.replace("Query: ", ""));
		com.fasterxml.jackson.databind.JsonNode outer = root.get("bool");
		assertThat(outer.has("minimum_should_match")).isTrue();
		assertThat(outer.get("should").get(0).has("match")).isTrue();
		// nested 组内不得再带 minimum_should_match
		com.fasterxml.jackson.databind.JsonNode nested = outer.get("must").get(0).get("nested");
		assertThat(nested.get("path").asText()).isEqualTo("specs");
		assertThat(nested.get("query").get("bool").has("minimum_should_match")).isFalse();
	}

	// ─────────── boost 透传 ───────────

	@Test
	void testBoolBoostEmitted() throws Exception {
		String dsl = queryDsl(ElasticUtils.Query.bool("idx").term("f", 1).must().boost(2f));
		assertThat(dsl).contains("\"boost\":2");
	}

	@Test
	void testMatchPhraseBoostEmitted() throws Exception {
		String dsl = queryDsl(ElasticUtils.Query.matchPhraseQuery("idx").query("f", "x").boost(2f));
		assertThat(dsl).contains("boost\":2");
	}

	@Test
	void testMatchPhrasePrefixBoostEmitted() throws Exception {
		String dsl = queryDsl(ElasticUtils.Query.matchPhrasePrefixQuery("idx").query("f", "x").boost(2f));
		assertThat(dsl).contains("boost\":2");
	}

	// ─────────── terms 值处理 ───────────

	@Test
	void testTermsCollectionVarargIsFlattened() throws Exception {
		String dsl = queryDsl(ElasticUtils.Query.termsQuery("idx").query("goodsId", List.of(1, 2)));
		assertThat(dsl).contains("1").contains("2").doesNotContain("[1, 2]").doesNotContain("[1,2]".replace("[", "\"").replace("]", "\""));
		// 关键: 不能出现被引号包住的整串
		assertThat(dsl).doesNotContain("\"[1, 2]\"");
	}

	@Test
	void testTermsMixedCollectionsFlattened() throws Exception {
		String dsl = queryDsl(ElasticUtils.Query.termsQuery("idx").query("goodsId", List.of(1, 2), 3));
		assertThat(dsl).doesNotContain("\"[1, 2]\"");
	}

	@Test
	void testTermsBigDecimalStaysNumberOnWire() throws Exception {
		// 断言 wire 格式(真 JSON 序列化), Query.toString 是调试格式不能作为类型证据
		String wire = com.awesomecopilot.search8x.testhelper.DslWire.toWireJson(
				ElasticUtils.Query.termsQuery("idx").query("price", new BigDecimal("10.5")));
		assertThat(wire).contains("10.5").doesNotContain("\"10.5\"");
	}

	@Test
	void testTermsEmptyValuesRejected() {
		assertThatThrownBy(() -> queryDsl(ElasticUtils.Query.termsQuery("idx").query("f", List.of())))
				.hasRootCauseInstanceOf(IllegalArgumentException.class)
				.getRootCause().hasMessageContaining("f");
	}

	// ─────────── search_after ───────────

	@Test
	void testSearchAfterLongStaysIntegerForm() throws Exception {
		String dsl = requestDsl(ElasticUtils.Query.termQuery("idx").query("f", 1)
				.sort("id:asc").searchAfter(new Object[]{1871234567890123456L}));
		assertThat(dsl).contains("1871234567890123456").doesNotContain("E17").doesNotContain("e17");
	}

	@Test
	void testSearchAfterRejectsNonZeroFrom() throws Exception {
		BaseQueryBuilder builder = ElasticUtils.Query.termQuery("idx").query("f", 1)
				.paging(20, 10).sort("price:asc").searchAfter(new Object[]{1.0});
		assertThatThrownBy(() -> requestDsl(builder))
				.hasRootCauseInstanceOf(IllegalArgumentException.class)
				.getRootCause().hasMessageContaining("search_after");
	}

	// ─────────── 装配与入口守卫 ───────────

	@Test
	void testQueryWithoutIndexIsRejected() {
		// 两参 termQuery(field, value) 门面创建的 builder 没有索引, 执行必须被拦, 不能打全集群
		assertThatThrownBy(() -> ElasticUtils.Query.termQuery("goodsId", 1).queryForList())
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("index");
	}

	@Test
	void testBoolClauseOnStandaloneBuilderGivesGuidance() {
		ElasticTermQueryBuilder standalone = new ElasticTermQueryBuilder("idx");
		standalone.query("f", 1);
		// 独立实例上调 must() 应给带指点的异常, 不是 NPE
		assertThatThrownBy(standalone::must)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("bool");
	}

	// ─────────── 公共选项 ───────────

	@Test
	void testFetchSourceFalseEmitsNativeForm() throws Exception {
		String dsl = requestDsl(ElasticUtils.Query.termQuery("idx").query("f", 1).fetchSource(false));
		assertThat(dsl).contains("\"_source\":false");
	}

	@Test
	void testHighlightSingleTagIsEmitted() throws Exception {
		String dsl = requestDsl(ElasticUtils.Query.termQuery("idx").query("f", 1)
				.highlightFields("f").highlightTags("<mark>", null));
		assertThat(dsl).contains("pre_tags").contains("<mark>");
	}

	@Test
	void testBoostModeRejectsUnknownValue() {
		assertThatThrownBy(() -> ElasticUtils.Query.termQuery("idx").query("f", 1).boostMode("bogus"))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("bogus");
	}

	@Test
	void testTrackTotalHitsAboveIntMaxIsRejected() {
		assertThatThrownBy(() -> ElasticUtils.Query.termQuery("idx").query("f", 1).trackTotalHits(3000000000L))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
