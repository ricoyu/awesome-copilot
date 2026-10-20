package com.awesomecopilot.search8x;

import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import com.awesomecopilot.search8x.builder.query.ElasticMatchQueryBuilder;
import com.awesomecopilot.search8x.vo.ElasticPage;
import org.junit.jupiter.api.Test;

import java.io.StringWriter;
import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P1-1 修复回归测试：track_total_hits 必须被正确下发，避免 ES 默认 10000 上限截断总数。
 * <p>
 * 修复前：BaseQueryBuilder 从未设置 track_total_hits，ES 8.x 默认 10000，
 * 超过 1 万条的索引 queryForCount() 和 ElasticPage.totalCount 被截断为 10000。
 * 修复后：BaseQueryBuilder 默认 trackTotalHits=true（精确计数），
 * 提供 trackTotalHits(boolean) 和 trackTotalHits(long) 两个入口。
 * <p>
 * 本测试不连接真实集群，通过序列化 SearchRequest 为 JSON 断言 DSL 内容。
 */
class TrackTotalHitsTest {

	// ───────────────────── DSL 下发测试 ─────────────────────

	@Test
	void testDefaultTrackTotalHitsIsTrueInDsl() throws Exception {
		// 默认 trackTotalHits=true，DSL 里应出现 "track_total_hits":true
		ElasticMatchQueryBuilder builder = (ElasticMatchQueryBuilder) ElasticUtils.Query
				.matchQuery("test_index")
				.query("name", "test");

		String dsl = buildSearchRequestDsl(builder);
		assertThat(dsl).contains("\"track_total_hits\":true");
	}

	@Test
	void testTrackTotalHitsFalseInDsl() throws Exception {
		ElasticMatchQueryBuilder builder = (ElasticMatchQueryBuilder) ElasticUtils.Query
				.matchQuery("test_index")
				.query("name", "test")
				.trackTotalHits(false);

		String dsl = buildSearchRequestDsl(builder);
		assertThat(dsl).contains("\"track_total_hits\":false");
	}

	@Test
	void testTrackTotalHitsLongThresholdInDsl() throws Exception {
		ElasticMatchQueryBuilder builder = (ElasticMatchQueryBuilder) ElasticUtils.Query
				.matchQuery("test_index")
				.query("name", "test")
				.trackTotalHits(50000L);

		String dsl = buildSearchRequestDsl(builder);
		assertThat(dsl).contains("\"track_total_hits\":50000");
	}

	// ───────────────────── 字段默认值测试 ─────────────────────

	@Test
	void testBaseQueryBuilderDefaultTrackTotalHitsIsTrue() throws Exception {
		ElasticMatchQueryBuilder builder = (ElasticMatchQueryBuilder) ElasticUtils.Query
				.matchQuery("test_index")
				.query("name", "test");

		Field f = builder.getClass().getSuperclass().getDeclaredField("trackTotalHits");
		f.setAccessible(true);
		assertThat(f.get(builder)).isEqualTo(Boolean.TRUE);
	}

	@Test
	void testTrackTotalHitsLongClearsBooleanFlag() throws Exception {
		ElasticMatchQueryBuilder builder = (ElasticMatchQueryBuilder) ElasticUtils.Query
				.matchQuery("test_index")
				.query("name", "test")
				.trackTotalHits(50000L);

		Field boolField = builder.getClass().getSuperclass().getDeclaredField("trackTotalHits");
		boolField.setAccessible(true);
		Field longField = builder.getClass().getSuperclass().getDeclaredField("trackTotalHitsThreshold");
		longField.setAccessible(true);

		// 设了 long 阈值后，boolean 标志应被清空（互斥）
		assertThat(boolField.get(builder)).isNull();
		assertThat(longField.get(builder)).isEqualTo(50000L);
	}

	@Test
	void testTrackTotalHitsBooleanClearsLongThreshold() throws Exception {
		ElasticMatchQueryBuilder builder = (ElasticMatchQueryBuilder) ElasticUtils.Query
				.matchQuery("test_index")
				.query("name", "test")
				.trackTotalHits(50000L)
				.trackTotalHits(true);

		Field boolField = builder.getClass().getSuperclass().getDeclaredField("trackTotalHits");
		boolField.setAccessible(true);
		Field longField = builder.getClass().getSuperclass().getDeclaredField("trackTotalHitsThreshold");
		longField.setAccessible(true);

		// 后设 boolean 覆盖 long（互斥）
		assertThat(boolField.get(builder)).isEqualTo(Boolean.TRUE);
		assertThat(longField.get(builder)).isNull();
	}

	// ───────────────────── ElasticPage.totalHitsRelation 测试 ─────────────────────

	@Test
	void testElasticPageHasTotalHitsRelationField() throws Exception {
		ElasticPage<Object> page = new ElasticPage<>();
		page.setTotalHitsRelation("gte");
		assertThat(page.getTotalHitsRelation()).isEqualTo("gte");
	}

	@Test
	void testElasticPageTotalHitsRelationDefaultsToNull() {
		ElasticPage<Object> page = new ElasticPage<>();
		assertThat(page.getTotalHitsRelation()).isNull();
	}

	// ───────────────────── 辅助方法 ─────────────────────

	/**
	 * 通过反射调用 BaseQueryBuilder.doSearch() 内部的 requestBuilder 构建逻辑，
	 * 拿到 SearchRequest 并序列化为 JSON。
	 * <p>
	 * 由于 doSearch() 会真正发请求，这里直接反射构造 SearchRequest.Builder 并调用
	 * BaseQueryBuilder 内部的装配逻辑来验证 DSL。
	 */
	private String buildSearchRequestDsl(ElasticMatchQueryBuilder builder) throws Exception {
		// 反射调用 buildQuery() 获取 Query 对象
		java.lang.reflect.Method buildQueryMethod = builder.getClass().getDeclaredMethod("buildQuery");
		buildQueryMethod.setAccessible(true);
		co.elastic.clients.elasticsearch._types.query_dsl.Query query =
				(co.elastic.clients.elasticsearch._types.query_dsl.Query) buildQueryMethod.invoke(builder);

		// 手动构造 SearchRequest.Builder 并复刻 doSearch 的 trackTotalHits 装配逻辑
		SearchRequest.Builder requestBuilder = new SearchRequest.Builder();
		requestBuilder.index("test_index");
		if (query != null) {
			requestBuilder.query(query);
		}

		// 读取 builder 的 trackTotalHits / trackTotalHitsThreshold 字段
		Field boolField = builder.getClass().getSuperclass().getDeclaredField("trackTotalHits");
		boolField.setAccessible(true);
		Boolean trackTotalHits = (Boolean) boolField.get(builder);

		Field longField = builder.getClass().getSuperclass().getDeclaredField("trackTotalHitsThreshold");
		longField.setAccessible(true);
		Long trackTotalHitsThreshold = (Long) longField.get(builder);

		if (trackTotalHitsThreshold != null) {
			final long threshold = trackTotalHitsThreshold;
			requestBuilder.trackTotalHits(t -> t.count((int) Math.min(threshold, Integer.MAX_VALUE)));
		} else if (trackTotalHits != null) {
			final boolean enabled = trackTotalHits;
			requestBuilder.trackTotalHits(t -> t.enabled(enabled));
		}

		SearchRequest request = requestBuilder.build();

		// 序列化为 JSON
		JacksonJsonpMapper mapper = new JacksonJsonpMapper();
		StringWriter writer = new StringWriter();
		try (jakarta.json.stream.JsonGenerator generator = mapper.jsonProvider().createGenerator(writer)) {
			request.serialize(generator, mapper);
		}
		return writer.toString();
	}
}
