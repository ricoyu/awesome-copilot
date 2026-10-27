package com.awesomecopilot.search8x;

import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import com.awesomecopilot.search8x.builder.query.BaseQueryBuilder;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * match / multi_match / range 的原生参数透传(离线 DSL 断言, 不连集群):
 * 这些是原生 query DSL 就有的字段, 封装此前没有入口。
 */
class QueryParamDslTest {

	private String queryDsl(BaseQueryBuilder builder) throws Exception {
		Method buildQuery = BaseQueryBuilder.class.getDeclaredMethod("buildQuery");
		buildQuery.setAccessible(true);
		Query query = (Query) buildQuery.invoke(builder);
		return query.toString();
	}

	// ─────────── match ───────────

	@Test
	void testMatchPassesAnalyzerAndFuzziness() throws Exception {
		BaseQueryBuilder builder = ElasticUtils.Query.matchQuery("idx")
				.query("goodsName", "phone")
				.analyzer("ik_max_word")
				.fuzziness("AUTO");
		assertThat(queryDsl(builder)).contains("ik_max_word").contains("AUTO");
	}

	@Test
	void testMatchPassesLenientAndZeroTermsQuery() throws Exception {
		BaseQueryBuilder builder = ElasticUtils.Query.matchQuery("idx")
				.query("price", "10")
				.lenient(true)
				.zeroTermsQuery("all");
		assertThat(queryDsl(builder)).contains("lenient").contains("all");
	}

	// ─────────── multi_match ───────────

	@Test
	void testMultiMatchPassesAnalyzerAndLenient() throws Exception {
		BaseQueryBuilder builder = ElasticUtils.Query.multiMatch("idx")
				.query("phone", "goodsName", "goodsDesc")
				.analyzer("standard")
				.lenient(true);
		assertThat(queryDsl(builder)).contains("\"analyzer\":\"standard\"").contains("lenient");
	}

	// ─────────── range ───────────

	@Test
	void testRangePassesFormatAndTimeZone() throws Exception {
		BaseQueryBuilder builder = ElasticUtils.Query.range("idx")
				.field("pay_time")
				.gte("2026-01-01")
				.lte("2026-02-01")
				.format("yyyy-MM-dd")
				.timeZone("+08:00");
		assertThat(queryDsl(builder)).contains("yyyy-MM-dd").contains("+08:00");
	}

	@Test
	void testRangeLongEpochMillisBoundaryStaysInteger() throws Exception {
		BaseQueryBuilder builder = ElasticUtils.Query.range("idx")
				.field("create_time")
				.gte(1625414400000L)
				.lte(1625500740000L);
		// Long 毫秒边界必须保持整数序列化: date 字段 epoch_millis 不接受科学计数法(1.6254144E12)
		assertThat(queryDsl(builder)).contains("1625414400000").contains("1625500740000");
	}

	@Test
	void testRangePassesBoost() throws Exception {
		BaseQueryBuilder builder = ElasticUtils.Query.range("idx")
				.field("price")
				.gte(100)
				.boost(2.0f);
		assertThat(queryDsl(builder)).contains("2.0");
	}
}