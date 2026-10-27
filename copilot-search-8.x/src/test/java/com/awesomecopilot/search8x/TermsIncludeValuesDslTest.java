package com.awesomecopilot.search8x;

import co.elastic.clients.elasticsearch._types.aggregations.Aggregation;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import com.awesomecopilot.search8x.builder.agg.ElasticTermsAggregationBuilder;
import org.junit.jupiter.api.Test;

import jakarta.json.stream.JsonGenerator;
import java.io.StringWriter;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * terms 聚合 include/exclude 的精确值列表形态(离线 DSL 断言, 不连集群):
 * ES 原生 include 支持 值列表 与 正则 两种互斥写法, 封装此前只有正则一种。
 */
class TermsIncludeValuesDslTest {

	private String aggDsl(Aggregation aggregation) {
		StringWriter sw = new StringWriter();
		JsonGenerator generator = new JacksonJsonpMapper().jsonProvider().createGenerator(sw);
		aggregation.serialize(generator, new JacksonJsonpMapper());
		generator.close();
		return sw.toString();
	}

	@Test
	void testIncludeValuesProducesTermsArrayInDsl() {
		Aggregation agg = ElasticUtils.Aggs.terms("idx")
				.of("a", "province")
				.include(List.of("上海", "北京"))
				.build();
		String dsl = aggDsl(agg);
		assertThat(dsl).contains("\"include\"");
		assertThat(dsl).contains("上海").contains("北京");
	}

	@Test
	void testExcludeValuesProducesTermsArrayInDsl() {
		Aggregation agg = ElasticUtils.Aggs.terms("idx")
				.of("a", "province")
				.exclude(List.of("天津"))
				.build();
		assertThat(aggDsl(agg)).contains("天津");
	}

	@Test
	void testIncludeRegexpStillWorks() {
		Aggregation agg = ElasticUtils.Aggs.terms("idx")
				.of("a", "province")
				.include("sh.*")
				.build();
		assertThat(aggDsl(agg)).contains("sh.*");
	}

	@Test
	void testIncludeValuesAndPatternTogetherRejected() {
		ElasticTermsAggregationBuilder builder = ElasticUtils.Aggs.terms("idx")
				.of("a", "province")
				.include("sh.*")
				.include(List.of("上海"));
		// 原生 DSL 的 include 只能有一种形态, 同时设置属调用方错误
		assertThatThrownBuilderBuild(builder);
	}

	private void assertThatThrownBuilderBuild(ElasticTermsAggregationBuilder builder) {
		assertThatThrownBy(builder::build)
				.isInstanceOf(IllegalArgumentException.class);
	}
}