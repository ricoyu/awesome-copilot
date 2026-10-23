package com.awesomecopilot.search8x.support;

import co.elastic.clients.elasticsearch._types.aggregations.Aggregate;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P1-13 修复回归：metric 聚合把"无数据"报成 0.0，javadoc 承诺的 null 是死代码。
 * <p>
 * ES 8.x 客户端（8.19.14）的 StatsAggregate / ExtendedStatsAggregate 中 min/max/avg/sum 等字段
 * 是基本类型 double，当 ES 返回 "value": null（无命中文档）时被填成 0.0，装箱后永远不为 null。
 * <p>
 * 修复方案：statsResult / extendedStatsResult 用 count == 0 判定无数据，此时 VO 的指标字段返回 null；
 * 移除原来 min != null ? min : 0.0 这类永远走 false 分支的死代码三元。
 */
class P113_MetricAggNoDataReturnsNullTest {

	// ─────────── statsResult: count == 0 时指标字段为 null ───────────

	@Test
	void statsResult_countZero_returnsNullMetrics() {
		Aggregate agg = Aggregate.of(a -> a.stats(s -> s.count(0).min(0).max(0).avg(0).sum(0)));
		Map<String, Aggregate> aggregations = new HashMap<>();
		aggregations.put("price_stats", agg);

		StatsAggResult result = AggResultSupport.statsResult(aggregations, "price_stats");

		assertThat(result).isNotNull();
		assertThat(result.getCount()).isZero();
		assertThat(result.getMin()).isNull();
		assertThat(result.getMax()).isNull();
		assertThat(result.getAvg()).isNull();
		assertThat(result.getSum()).isNull();
	}

	@Test
	void statsResult_countNonZero_returnsActualValues() {
		Aggregate agg = Aggregate.of(a -> a.stats(s -> s.count(5).min(10.0).max(100.0).avg(55.0).sum(275.0)));
		Map<String, Aggregate> aggregations = new HashMap<>();
		aggregations.put("price_stats", agg);

		StatsAggResult result = AggResultSupport.statsResult(aggregations, "price_stats");

		assertThat(result).isNotNull();
		assertThat(result.getCount()).isEqualTo(5L);
		assertThat(result.getMin()).isEqualTo(10.0);
		assertThat(result.getMax()).isEqualTo(100.0);
		assertThat(result.getAvg()).isEqualTo(55.0);
		assertThat(result.getSum()).isEqualTo(275.0);
	}

	@Test
	void statsResult_countNonZero_realZeroValuePreserved() {
		// count > 0 但真实值为 0.0 的场景（如所有文档字段值都是 0）
		Aggregate agg = Aggregate.of(a -> a.stats(s -> s.count(3).min(0.0).max(0.0).avg(0.0).sum(0.0)));
		Map<String, Aggregate> aggregations = new HashMap<>();
		aggregations.put("zero_stats", agg);

		StatsAggResult result = AggResultSupport.statsResult(aggregations, "zero_stats");

		assertThat(result).isNotNull();
		assertThat(result.getCount()).isEqualTo(3L);
		// count > 0 时 0.0 是真实计算结果，不应被替换为 null
		assertThat(result.getMin()).isEqualTo(0.0);
		assertThat(result.getMax()).isEqualTo(0.0);
		assertThat(result.getAvg()).isEqualTo(0.0);
		assertThat(result.getSum()).isEqualTo(0.0);
	}

	// ─────────── extendedStatsResult: count == 0 时指标字段为 null ───────────

	@Test
	void extendedStatsResult_countZero_returnsNullMetrics() {
		Aggregate agg = Aggregate.of(a -> a.extendedStats(es -> es
				.count(0).min(0).max(0).avg(0).sum(0)
				.sumOfSquares(0).variance(0).variancePopulation(0).varianceSampling(0)
				.stdDeviation(0).stdDeviationPopulation(0).stdDeviationSampling(0)));
		Map<String, Aggregate> aggregations = new HashMap<>();
		aggregations.put("price_ext", agg);

		ExtendedStatsAggResult result = AggResultSupport.extendedStatsResult(aggregations, "price_ext");

		assertThat(result).isNotNull();
		assertThat(result.getCount()).isZero();
		assertThat(result.getMin()).isNull();
		assertThat(result.getMax()).isNull();
		assertThat(result.getAvg()).isNull();
		assertThat(result.getSum()).isNull();
		assertThat(result.getSumOfSquares()).isNull();
		assertThat(result.getVariance()).isNull();
		assertThat(result.getStdDeviation()).isNull();
	}

	@Test
	void extendedStatsResult_countNonZero_returnsActualValues() {
		Aggregate agg = Aggregate.of(a -> a.extendedStats(es -> es
				.count(10).min(1.0).max(99.0).avg(50.0).sum(500.0)
				.sumOfSquares(33330.0).variance(250.0).variancePopulation(240.0).varianceSampling(260.0)
				.stdDeviation(15.81).stdDeviationPopulation(15.49).stdDeviationSampling(16.12)));
		Map<String, Aggregate> aggregations = new HashMap<>();
		aggregations.put("price_ext", agg);

		ExtendedStatsAggResult result = AggResultSupport.extendedStatsResult(aggregations, "price_ext");

		assertThat(result).isNotNull();
		assertThat(result.getCount()).isEqualTo(10L);
		assertThat(result.getMin()).isEqualTo(1.0);
		assertThat(result.getMax()).isEqualTo(99.0);
		assertThat(result.getAvg()).isEqualTo(50.0);
		assertThat(result.getSum()).isEqualTo(500.0);
		assertThat(result.getSumOfSquares()).isEqualTo(33330.0);
		assertThat(result.getVariance()).isEqualTo(250.0);
		assertThat(result.getStdDeviation()).isEqualTo(15.81);
	}

	// ─────────── 空入参 / 聚合名不存在 ───────────

	@Test
	void statsResult_nullAggregations_returnsNull() {
		assertThat(AggResultSupport.statsResult(null, "any")).isNull();
	}

	@Test
	void statsResult_emptyAggregations_returnsNull() {
		assertThat(AggResultSupport.statsResult(new HashMap<>(), "any")).isNull();
	}

	@Test
	void statsResult_missingAggName_returnsNull() {
		Map<String, Aggregate> aggregations = new HashMap<>();
		aggregations.put("other", Aggregate.of(a -> a.stats(s -> s.count(1).min(1).max(1).avg(1).sum(1))));
		assertThat(AggResultSupport.statsResult(aggregations, "nonexistent")).isNull();
	}

	@Test
	void extendedStatsResult_nullAggregations_returnsNull() {
		assertThat(AggResultSupport.extendedStatsResult(null, "any")).isNull();
	}

	@Test
	void extendedStatsResult_emptyAggregations_returnsNull() {
		assertThat(AggResultSupport.extendedStatsResult(new HashMap<>(), "any")).isNull();
	}
}
