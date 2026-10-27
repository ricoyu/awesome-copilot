package com.awesomecopilot.search8x;

import com.awesomecopilot.search8x.enums.CalendarInterval;
import com.awesomecopilot.search8x.vo.CompositeResult;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ES 原生 composite 聚合的真入口(Aggs.compositeAgg), 与既有"一次挂多个聚合"的组装器
 * Aggs.composite 不同: 这里的响应透出 after_key, 能用它连续翻页取完所有桶。
 * 真集群端到端, 数据用 es_agg_order(省份 3 个值, 按月 3 个桶)。
 */
public class NativeCompositeAggTest {

	private static final String IDX = "es_agg_order";

	@Test
	public void testFirstPageReturnsRowsAndAfterKey() {
		CompositeResult page1 = ElasticUtils.Aggs.compositeAgg(IDX)
				.size(2)
				.termsSource("province", "province")
				.get();

		assertThat(page1.getRows()).as("第一页要返回桶行").hasSize(2);
		for (Map<String, Object> row : page1.getRows()) {
			// 单源 composite 的行: key 即该源的取值, 另有 doc_count
			assertThat(row).containsKey("key").containsKey("doc_count");
		}
		assertThat(page1.getAfterKey()).as("composite 响应必须透出 after_key, 否则无法翻页").isNotNull();
		assertThat(page1.getAfterKey()).containsKey("province");
	}

	@Test
	public void testSecondPageContinuesViaAfterKey() {
		CompositeResult page1 = ElasticUtils.Aggs.compositeAgg(IDX)
				.size(2)
				.termsSource("province", "province")
				.get();

		CompositeResult page2 = ElasticUtils.Aggs.compositeAgg(IDX)
				.size(2)
				.termsSource("province", "province")
				.after(page1.getAfterKey())
				.get();

		assertThat(page2.getRows()).as("3 个省份值, 第二页至少 1 行").isNotEmpty();
		Set<Object> firstPageKeys = new HashSet<>(page1.getRows().stream().map(r -> r.get("key")).toList());
		for (Map<String, Object> row : page2.getRows()) {
			assertThat(firstPageKeys).as("第二页不能与第一页重复").doesNotContain(row.get("key"));
		}
	}

	@Test
	public void testDateHistogramSourceComposite() {
		CompositeResult page = ElasticUtils.Aggs.compositeAgg(IDX)
				.size(2)
				.dateHistogramSource("month", "pay_time", CalendarInterval.MONTH)
				.get();

		assertThat(page.getRows()).isNotEmpty();
		assertThat(page.getAfterKey()).isNotNull();
	}

	@Test
	@SuppressWarnings("unchecked")
	public void testMultiSourceOrdered() {
		CompositeResult page = ElasticUtils.Aggs.compositeAgg(IDX)
				.size(3)
				.termsSource("province", "province")
				.termsSource("category", "category")
				.get();

		assertThat(page.getRows()).isNotEmpty();
		Map<String, Object> first = page.getRows().get(0);
		// 多源 composite 的行 key 是「源名 -> 值」组成的 Map
		assertThat(first).containsKey("key").containsKey("doc_count");
		Map<String, Object> compositeKey = (Map<String, Object>) first.get("key");
		assertThat(compositeKey).containsKeys("province", "category");
		// 多源的 after_key 每个源一项
		assertThat(page.getAfterKey()).containsKeys("province", "category");
	}
}