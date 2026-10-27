package com.awesomecopilot.search8x;

import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import com.awesomecopilot.search8x.builder.query.ElasticScrollQueryBuilder;
import org.junit.jupiter.api.Test;

import java.io.StringWriter;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P1-4 修复回归测试：scroll 初始查询必须复用基类全部装配能力。
 * <p>
 * 修复前：ElasticScrollQueryBuilder.doInitialSearch() 自建 SearchRequest.Builder，
 * 只放 index/query/size/source，丢掉 sort、highlight、fetchSource(false)、
 * trackTotalHits、search_after；且 includes/excludes 同时设置时 excludes 被忽略
 * （if...else if 二选一，与 BaseQueryBuilder 同时下发的语义相反）。
 * 修复后：doInitialSearch() 改调基类 resolveQuery() + applyCommonOptions()，
 * scroll 只在公共选项之上额外加 scroll(time)。
 * <p>
 * 本测试不连接真实集群，通过序列化 SearchRequest 为 JSON 断言 DSL 内容。
 */
class ScrollInitialQueryP14Test {

	// ─────────── sort 不再被丢弃 ───────────

	@Test
	void testSortAppearsInScrollInitialDsl() throws Exception {
		ElasticScrollQueryBuilder scroll = new TestScrollBuilder("test_index")
				.sort("price:desc")
				.queryBuilder(ElasticUtils.Query.matchQuery("test_index").query("name", "test"));

		String dsl = buildScrollInitialDsl(scroll);
		assertThat(dsl).contains("\"sort\"");
		assertThat(dsl).contains("\"price\"");
		assertThat(dsl).contains("\"desc\"");
	}

	// ─────────── highlight 不再被丢弃 ───────────

	@Test
	void testHighlightAppearsInScrollInitialDsl() throws Exception {
		ElasticScrollQueryBuilder scroll = new TestScrollBuilder("test_index")
				.highlightFields("title")
				.queryBuilder(ElasticUtils.Query.matchQuery("test_index").query("name", "test"));

		String dsl = buildScrollInitialDsl(scroll);
		assertThat(dsl).contains("\"highlight\"");
		assertThat(dsl).contains("\"title\"");
	}

	// ─────────── fetchSource(false) 生效 ───────────

	@Test
	void testFetchSourceFalseAppearsInScrollInitialDsl() throws Exception {
		ElasticScrollQueryBuilder scroll = new TestScrollBuilder("test_index")
				.fetchSource(false)
				.queryBuilder(ElasticUtils.Query.matchQuery("test_index").query("name", "test"));

		String dsl = buildScrollInitialDsl(scroll);
		// fetchSource(false) 下发原生形态 {"_source":false}(旧版是空 includes 数组, 会让 ES 回每命中一个空 {})
		assertThat(dsl).contains("\"_source\":false");
	}

	// ─────────── includes + excludes 同时设置均下发（修前 excludes 被丢弃） ───────────

	@Test
	void testBothIncludesAndExcludesAppearInScrollInitialDsl() throws Exception {
		ElasticScrollQueryBuilder scroll = new TestScrollBuilder("test_index")
				.includeSources("title", "price")
				.excludeSources("description")
				.queryBuilder(ElasticUtils.Query.matchQuery("test_index").query("name", "test"));

		String dsl = buildScrollInitialDsl(scroll);
		assertThat(dsl).contains("\"includes\"");
		assertThat(dsl).contains("\"title\"");
		assertThat(dsl).contains("\"price\"");
		assertThat(dsl).contains("\"excludes\"");
		assertThat(dsl).contains("\"description\"");
	}

	// ─────────── trackTotalHits 默认不下发 ───────────

	@Test
	void testTrackTotalHitsNotSentByDefaultInScrollInitialDsl() throws Exception {
		ElasticScrollQueryBuilder scroll = new TestScrollBuilder("test_index")
				.queryBuilder(ElasticUtils.Query.matchQuery("test_index").query("name", "test"));

		String dsl = buildScrollInitialDsl(scroll);
		// 默认与 ES 原生一致: 不下发 track_total_hits(数到 10000 停)
		assertThat(dsl).doesNotContain("\"track_total_hits\"");
	}

	// ─────────── constant_score 包装参与初始查询 ───────────

	@Test
	void testConstantScoreAppliedToScrollInitialQuery() throws Exception {
		ElasticScrollQueryBuilder scroll = new TestScrollBuilder("test_index")
				.constantScore(true)
				.queryBuilder(ElasticUtils.Query.matchQuery("test_index").query("name", "test"));

		String dsl = buildScrollInitialDsl(scroll);
		assertThat(dsl).contains("\"constant_score\"");
	}

	// ─────────── scroll 参数本身仍然下发 ───────────

	@Test
	void testScrollTimeStillWorks() throws Exception {
		// scroll 参数走 HTTP query param 不在 JSON body 里，序列化看不到。
		// 这里只验证设了 scrollTime 后 DSL 主体仍然正确生成。
		ElasticScrollQueryBuilder scroll = new TestScrollBuilder("test_index")
				.scrollTime("2m")
				.queryBuilder(ElasticUtils.Query.matchQuery("test_index").query("name", "test"));

		String dsl = buildScrollInitialDsl(scroll);
		// 主体查询正常生成
		assertThat(dsl).contains("\"query\"");
		assertThat(dsl).contains("\"match\"");
	}

	// ─────────── size 仍然下发 ───────────

	@Test
	void testSizeStillAppearsInDsl() throws Exception {
		ElasticScrollQueryBuilder scroll = new TestScrollBuilder("test_index")
				.size(200)
				.queryBuilder(ElasticUtils.Query.matchQuery("test_index").query("name", "test"));

		String dsl = buildScrollInitialDsl(scroll);
		assertThat(dsl).contains("\"size\":200");
	}

	// ─────────── 辅助方法 ───────────

	/**
	 * 模拟 doInitialSearch() 的装配逻辑（resolveQuery + applyCommonOptions + scroll），
	 * 拿到 SearchRequest 并序列化为 JSON。
	 */
	private String buildScrollInitialDsl(ElasticScrollQueryBuilder scroll) throws Exception {
		Class<?> baseClass = com.awesomecopilot.search8x.builder.query.BaseQueryBuilder.class;

		java.lang.reflect.Method resolveQuery = baseClass.getDeclaredMethod("resolveQuery");
		resolveQuery.setAccessible(true);
		co.elastic.clients.elasticsearch._types.query_dsl.Query query =
				(co.elastic.clients.elasticsearch._types.query_dsl.Query) resolveQuery.invoke(scroll);

		SearchRequest.Builder requestBuilder = new SearchRequest.Builder();

		java.lang.reflect.Method applyCommon = baseClass.getDeclaredMethod("applyCommonOptions",
				SearchRequest.Builder.class,
				co.elastic.clients.elasticsearch._types.query_dsl.Query.class);
		applyCommon.setAccessible(true);
		applyCommon.invoke(scroll, requestBuilder, query);

		// scroll 额外加 scroll(time)
		java.lang.reflect.Field scrollTimeField = ElasticScrollQueryBuilder.class.getDeclaredField("scrollTime");
		scrollTimeField.setAccessible(true);
		String scrollTime = (String) scrollTimeField.get(scroll);
		final String st = scrollTime;
		SearchRequest request = requestBuilder.scroll(s -> s.time(st)).build();

		JacksonJsonpMapper mapper = new JacksonJsonpMapper();
		StringWriter writer = new StringWriter();
		try (jakarta.json.stream.JsonGenerator generator = mapper.jsonProvider().createGenerator(writer)) {
			request.serialize(generator, mapper);
		}
		return writer.toString();
	}

	/**
	 * 可测试的 scroll builder 子类：暴露 buildQuery() 的默认实现（返回 null，由 externalQuery 承载）。
	 */
	static class TestScrollBuilder extends ElasticScrollQueryBuilder {
		TestScrollBuilder(String... indices) {
			super(indices);
		}

		@Override
		protected co.elastic.clients.elasticsearch._types.query_dsl.Query buildQuery() {
			return null;
		}
	}
}
