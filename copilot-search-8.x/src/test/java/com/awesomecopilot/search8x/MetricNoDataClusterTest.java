package com.awesomecopilot.search8x;

import com.awesomecopilot.search8x.support.BulkResult;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 单值 metric 聚合(min/max/avg/sum)的"无数据"语义:
 * 没有命中文档(或字段无值)时返回 null, 不再是与真实值 0 无法区分的 0.0。
 * 实现方式是每个入口在同一个请求里捎带一个同字段的 value_count, count=0 判 null。
 * 真集群端到端, 只经 ElasticUtils.Aggs 门面发起。
 */
public class MetricNoDataClusterTest {

	private static final List<String> createdIndices = new ArrayList<>();

	@AfterAll
	public static void cleanUp() {
		for (String index : createdIndices) {
			try {
				ElasticUtils.Admin.deleteIndex(index);
			} catch (Exception ignored) {
			}
		}
	}

	private String emptyIndex() {
		String index = "metric_nodata_" + System.nanoTime();
		createdIndices.add(index);
		ElasticUtils.Admin.createIndex(index).create();
		return index;
	}

	private void writeOne(String index, double price) {
		Map<String, Object> doc = new LinkedHashMap<>();
		doc.put("price", price);
		ElasticUtils.index(index).doc(doc).refresh(true).execute();
	}

	@Test
	public void testAvgIsNullWhenNoDocuments() {
		assertThat(ElasticUtils.Aggs.avg(emptyIndex()).of("a", "price").get()).isNull();
	}

	@Test
	public void testMinIsNullWhenNoDocuments() {
		assertThat(ElasticUtils.Aggs.min(emptyIndex()).of("m", "price").get()).isNull();
	}

	@Test
	public void testMaxIsNullWhenNoDocuments() {
		assertThat(ElasticUtils.Aggs.max(emptyIndex()).of("x", "price").get()).isNull();
	}

	@Test
	public void testSumIsNullWhenNoDocuments() {
		assertThat(ElasticUtils.Aggs.sum(emptyIndex()).of("s", "price").get()).isNull();
	}

	@Test
	public void testAvgReturnsRealValueAfterWritingDoc() {
		String index = emptyIndex();
		writeOne(index, 100.0);
		assertThat(ElasticUtils.Aggs.avg(index).of("a", "price").get()).isEqualTo(100.0);
	}

	@Test
	public void testZeroValuedDocDistinguishableFromNoData() {
		// 真实值恰好是 0.0 时不能与"无数据"混淆: 写了 0 的文档, avg 返回 0.0 而不是 null
		String index = emptyIndex();
		writeOne(index, 0.0);
		Double avg = ElasticUtils.Aggs.avg(index).of("a", "price").get();
		assertThat(avg).isNotNull();
		assertThat(avg).isEqualTo(0.0);
	}

	@Test
	public void testFilterMatchingNothingGivesNullNotZero() {
		// 有文档但过滤条件命中 0 篇: 单值 metric 同样要返回 null
		String index = emptyIndex();
		writeOne(index, 50.0);
		Double sum = (Double) ElasticUtils.Aggs.sum(index)
				.of("s", "price")
				.setQuery(ElasticUtils.Query.termQuery(index).query("nonexistent_tag", "nope"))
				.get();
		assertThat(sum).isNull();
	}
}