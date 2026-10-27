package com.awesomecopilot.search8x;

import co.elastic.clients.elasticsearch._types.aggregations.Aggregation;
import co.elastic.clients.elasticsearch._types.aggregations.TermsAggregationCollectMode;
import co.elastic.clients.elasticsearch._types.aggregations.TermsAggregationExecutionHint;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import com.awesomecopilot.search8x.builder.agg.sub.SubAggregations;
import org.junit.jupiter.api.Test;

import java.io.StringWriter;
import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * P1-6 ~ P1-12 修复回归测试。
 * <p>
 * 本测试不连接真实集群，通过反射或直接调 buildQuery()/build() 序列化 DSL 断言。
 */
class P1FixesRegressionTest {

	// ─────────── P1-6: match field 为空退化成 match_all → 缺字段抛异常 ───────────

	@Test
	void p16_matchWithBlankFieldThrows() {
		// 通过 ElasticUtils.Query.matchQuery 入口创建 builder
		var builder = ElasticUtils.Query.matchQuery("test_index");
		// 不调 .query(field, value)，直接 buildQuery()
		assertThatThrownBy(() -> invokeBuildQuery(builder))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("match query requires a non-blank field name");
	}

	@Test
	void p16_matchWithNullFieldThrows() {
		var builder = ElasticUtils.Query.matchQuery("test_index");
		builder.query(null, "value"); // field 为 null
		assertThatThrownBy(() -> invokeBuildQuery(builder))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("match query requires a non-blank field name");
	}

	@Test
	void p16_matchWithValidFieldSucceeds() {
		var builder = ElasticUtils.Query.matchQuery("test_index");
		builder.query("title", "test");
		Query query = invokeBuildQuery(builder);
		assertThat(query).isNotNull();
		assertThat(query.isMatch()).isTrue();
	}

	// ─────────── P1-7: range 混合入参抛未包装 CCE → 分支条件改为全部 Number ───────────

	@Test
	void p17_rangeWithMixedTypesThrows() {
		var builder = ElasticUtils.Query.range("test_index");
		builder.field("price").gte(100).lte("2026-01-01"); // Number + String 混合
		assertThatThrownBy(() -> invokeBuildQuery(builder))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("mixed boundary types")
				.hasMessageContaining("lte")
				.hasMessageContaining("String");
	}

	@Test
	void p17_rangeWithAllNumbersSucceeds() {
		var builder = ElasticUtils.Query.range("test_index");
		builder.field("price").gte(100).lte(200);
		Query query = invokeBuildQuery(builder);
		assertThat(query).isNotNull();
		assertThat(query.isRange()).isTrue();
	}

	@Test
	void p17_rangeWithAllStringsSucceeds() {
		var builder = ElasticUtils.Query.range("test_index");
		builder.field("date").gte("2026-01-01").lte("2026-12-31");
		Query query = invokeBuildQuery(builder);
		assertThat(query).isNotNull();
		assertThat(query.isRange()).isTrue();
	}

	@Test
	void p17_rangeWithAllNullBoundariesRejected() {
		var builder = ElasticUtils.Query.range("test_index");
		builder.field("price"); // 不设任何边界
		// 空边界 range 会被 ES 当成无限制条件接受并匹配全部文档, 本地必须拦
		assertThatThrownBy(() -> invokeBuildQuery(builder))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("at least one boundary");
	}

	// ─────────── P1-8: date_histogram 未设时区写死东八区 → 默认不注入 ───────────

	@Test
	void p18_dateHistogramWithoutTimezoneDoesNotInjectDefault() throws Exception {
		Aggregation agg = ElasticUtils.Aggs.dateHistogram("es_agg_order")
				.of("by_month", "order_date")
				.calendarInterval(com.awesomecopilot.search8x.enums.CalendarInterval.MONTH)
				.build();
		String dsl = serializeAggregation(agg);
		// 修复前：DSL 里会出现 "time_zone":"Asia/Shanghai"
		// 修复后：不设 timezone 时不下发
		assertThat(dsl).doesNotContain("time_zone");
		assertThat(dsl).doesNotContain("Asia/Shanghai");
	}

	@Test
	void p18_dateHistogramWithExplicitTimezoneStillWorks() throws Exception {
		Aggregation agg = ElasticUtils.Aggs.dateHistogram("es_agg_order")
				.of("by_month", "order_date")
				.calendarInterval(com.awesomecopilot.search8x.enums.CalendarInterval.MONTH)
				.timezone("UTC")
				.build();
		String dsl = serializeAggregation(agg);
		assertThat(dsl).contains("time_zone");
		assertThat(dsl).contains("UTC");
	}

	// ─────────── P1-9: 子聚合 HashMap 重名覆盖 → LinkedHashMap + 重名检测 ───────────

	@Test
	void p19_duplicateSubAggregationNameThrows() {
		assertThatThrownBy(() ->
				ElasticUtils.Aggs.terms("test_index")
						.of("by_category", "category")
						.subAggregation(SubAggregations.avg("avg_price", "price"))
						.subAggregation(SubAggregations.avg("avg_price", "discount_price")) // 重名
						.build()
		).isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("duplicate sub-aggregation name")
				.hasMessageContaining("avg_price");
	}

	@Test
	void p19_uniqueSubAggregationNamesSucceed() {
		Aggregation agg = ElasticUtils.Aggs.terms("test_index")
				.of("by_category", "category")
				.subAggregation(SubAggregations.avg("avg_price", "price"))
				.subAggregation(SubAggregations.avg("avg_discount", "discount"))
				.build();
		String dsl = serializeAggregation(agg);
		assertThat(dsl).contains("avg_price");
		assertThat(dsl).contains("avg_discount");
	}

	// ─────────── P1-10: terms 排序除 key 外全改 _count → 三分支原样透传 ───────────
	// 通过 ElasticUtils.Aggs.terms(...).sort(...) 入口验证 DSL 输出

	@Test
	void p110_sortByKeyMapsTo_key() throws Exception {
		Aggregation agg = ElasticUtils.Aggs.terms("test_index")
				.of("by_category", "category")
				.sort("key:asc")
				.build();
		String dsl = serializeAggregation(agg);
		assertThat(dsl).contains("\"_key\"");
	}

	@Test
	void p110_sortBy_countMapsTo_count() throws Exception {
		Aggregation agg = ElasticUtils.Aggs.terms("test_index")
				.of("by_category", "category")
				.sort("_count:desc")
				.build();
		String dsl = serializeAggregation(agg);
		assertThat(dsl).contains("\"_count\"");
	}

	@Test
	void p110_sortByCountWithoutUnderscoreMapsTo_count() throws Exception {
		Aggregation agg = ElasticUtils.Aggs.terms("test_index")
				.of("by_category", "category")
				.sort("count:desc")
				.build();
		String dsl = serializeAggregation(agg);
		assertThat(dsl).contains("\"_count\"");
	}

	@Test
	void p110_sortBySubAggNamePassesThrough() throws Exception {
		// 修复前：sort("avg_price:asc") 会被改写成 _count，子聚合排序失效
		// 修复后：原样透传 "avg_price"，由 ES 校验该聚合名是否存在
		Aggregation agg = ElasticUtils.Aggs.terms("test_index")
				.of("by_category", "category")
				.sort("avg_price:asc")
				.build();
		String dsl = serializeAggregation(agg);
		assertThat(dsl).contains("\"avg_price\"");
		assertThat(dsl).doesNotContain("\"_count\"");
	}

	// ─────────── P1-11: terms 聚合参数面过窄 → 补 min_doc_count/missing 等入口 ───────────

	@Test
	void p111_termsMinDocCountAppearsInDsl() throws Exception {
		Aggregation agg = ElasticUtils.Aggs.terms("test_index")
				.of("by_category", "category")
				.minDocCount(0)
				.build();
		String dsl = serializeAggregation(agg);
		assertThat(dsl).contains("\"min_doc_count\":0");
	}

	@Test
	void p111_termsMissingStringAppearsInDsl() throws Exception {
		Aggregation agg = ElasticUtils.Aggs.terms("test_index")
				.of("by_category", "category")
				.missing("N/A")
				.build();
		String dsl = serializeAggregation(agg);
		assertThat(dsl).contains("missing");
		assertThat(dsl).contains("N/A");
	}

	@Test
	void p111_termsIncludePatternAppearsInDsl() throws Exception {
		Aggregation agg = ElasticUtils.Aggs.terms("test_index")
				.of("by_category", "category")
				.include(".*phone.*")
				.build();
		String dsl = serializeAggregation(agg);
		assertThat(dsl).contains("include");
		assertThat(dsl).contains(".*phone.*");
	}

	@Test
	void p111_termsExcludePatternAppearsInDsl() throws Exception {
		Aggregation agg = ElasticUtils.Aggs.terms("test_index")
				.of("by_category", "category")
				.exclude("test.*")
				.build();
		String dsl = serializeAggregation(agg);
		assertThat(dsl).contains("exclude");
		assertThat(dsl).contains("test.*");
	}

	@Test
	void p111_termsExecutionHintAppearsInDsl() throws Exception {
		Aggregation agg = ElasticUtils.Aggs.terms("test_index")
				.of("by_category", "category")
				.executionHint(TermsAggregationExecutionHint.Map)
				.build();
		String dsl = serializeAggregation(agg);
		assertThat(dsl).contains("execution_hint");
		assertThat(dsl).contains("map");
	}

	@Test
	void p111_termsCollectModeAppearsInDsl() throws Exception {
		Aggregation agg = ElasticUtils.Aggs.terms("test_index")
				.of("by_category", "category")
				.collectMode(TermsAggregationCollectMode.BreadthFirst)
				.build();
		String dsl = serializeAggregation(agg);
		assertThat(dsl).contains("collect_mode");
		assertThat(dsl).contains("breadth_first");
	}

	// ─────────── P1-12: _id/_highlight 三出口统一 ───────────
	// P1-12 的修复是纯代码层面的（enrichSource/convertSource 方法提取），
	// 真实行为需要连 ES 集群验证。这里只验证 enrichSource 方法存在且可被反射找到，
	// 确保修复代码没有被意外删除。

	@Test
	void p112_enrichSourceMethodExists() throws Exception {
		Class<?> clazz = com.awesomecopilot.search8x.builder.query.BaseQueryBuilder.class;
		Method method = clazz.getDeclaredMethod("enrichSource",
				co.elastic.clients.elasticsearch.core.search.Hit.class);
		assertThat(method).isNotNull();
	}

	@Test
	void p112_convertSourceMethodExists() throws Exception {
		Class<?> clazz = com.awesomecopilot.search8x.builder.query.BaseQueryBuilder.class;
		Method method = clazz.getDeclaredMethod("convertSource", java.util.Map.class);
		assertThat(method).isNotNull();
	}

	// ─────────── 辅助方法 ───────────

	private Query invokeBuildQuery(Object builder) {
		try {
			// buildQuery() 是 protected，通过反射调用
			Method method = builder.getClass().getDeclaredMethod("buildQuery");
			method.setAccessible(true);
			return (Query) method.invoke(builder);
		} catch (java.lang.reflect.InvocationTargetException e) {
			Throwable cause = e.getCause();
			if (cause instanceof RuntimeException) {
				throw (RuntimeException) cause;
			}
			throw new RuntimeException(cause);
		} catch (Exception e) {
			throw new RuntimeException("反射调用 buildQuery 失败", e);
		}
	}

	private String serializeAggregation(Aggregation agg) {
		JacksonJsonpMapper mapper = new JacksonJsonpMapper();
		StringWriter writer = new StringWriter();
		try (jakarta.json.stream.JsonGenerator generator = mapper.jsonProvider().createGenerator(writer)) {
			agg.serialize(generator, mapper);
		}
		return writer.toString();
	}
}
