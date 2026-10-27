package com.awesomecopilot.search8x;

import com.awesomecopilot.search8x.builder.agg.sub.SubAggregations;
import com.awesomecopilot.search8x.vo.ElasticPage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * terms 聚合分页(bucket_sort)的两个缺口:
 * 1. 总桶数: 父聚合响应没有总桶数字段, getPage 通过捎带 cardinality 子聚合回填 totalCount;
 * 2. 深页数据: bucket_sort 的 from 要求父 terms 至少返回 from+size 个桶,
 *    调用方把 size 设小时必须自动抬升, 否则第三页起永远是空列表且不报错。
 * 真集群端到端, 临时索引 5 个不同品牌。
 */
public class TermsPageTotalBumpTest {

	private static final List<String> createdIndices = new ArrayList<>();
	private static String index;

	@BeforeAll
	public static void setUp() {
		index = "terms_page_bump_" + System.nanoTime();
		createdIndices.add(index);
		ElasticUtils.Admin.createIndex(index).create();
		for (int i = 1; i <= 5; i++) {
			Map<String, Object> doc = new LinkedHashMap<>();
			doc.put("brand", "brand-" + i);
			doc.put("price", (double) i);
			ElasticUtils.index(index).doc(doc).execute();
		}
		// 让 5 条文档进入可搜索状态
		ElasticUtils.index(index).doc(Map.of("flush_probe", true)).refresh(true).execute();
	}

	@AfterAll
	public static void cleanUp() {
		for (String idx : createdIndices) {
			try {
				ElasticUtils.Admin.deleteIndex(idx);
			} catch (Exception ignored) {
			}
		}
	}

	@Test
	public void testGetPageReportsBucketTotal() {
		ElasticPage page = ElasticUtils.Aggs.terms(index)
				.of("brand_agg", "brand.keyword")
				.subAggregation(SubAggregations.bucketSort("bs").paging(0, 2))
				.getPage();

		assertThat(page.getResults()).as("第一页两行").hasSize(2);
		assertThat(page.getTotalCount()).as("总桶数经 cardinality 回填, 5 个小基数是精确的").isEqualTo(5);
	}

	@Test
	public void testDeepPageNotEmptyWhenUserSizeSmallerThanOffset() {
		// 用户把父 terms size 设为 2, 但 bucket_sort 要跳到 from=2:
		// 不抬升的话父桶只回 2 个, 跳 2 之后为空; 抬到 from+size=4 后第二页有数据
		ElasticPage page = ElasticUtils.Aggs.terms(index)
				.of("brand_agg", "brand.keyword")
				.size(2)
				.subAggregation(SubAggregations.bucketSort("bs").paging(2, 2))
				.getPage();

		assertThat(page.getResults()).as("第二页(from=2)应有两行而不是空").hasSize(2);
	}
}