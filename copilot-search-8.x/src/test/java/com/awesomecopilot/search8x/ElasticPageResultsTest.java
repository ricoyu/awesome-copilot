package com.awesomecopilot.search8x;

import com.awesomecopilot.search8x.vo.ElasticPage;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ElasticPage 是聚合分页(terms/multiTerms 的 getPage)与零命中分页(queryForPage)的返回载体:
 * builder 必须把 results/sort 真正写进对象, emptyResult 必须给出空集合而不是 null
 */
public class ElasticPageResultsTest {

	@Test
	public void testBuilderKeepsResultsAndSort() {
		List<Map<String, Object>> rows = Collections.singletonList(Collections.singletonMap("doc_count", 7L));
		Object[] sort = new Object[]{"2026-01-10", 3L};

		ElasticPage<Map<String, Object>> page = ElasticPage.<Map<String, Object>>builder()
				.results(rows)
				.sort(sort)
				.build();

		assertThat(page.getResults()).isEqualTo(rows);
		assertThat(page.getResults()).hasSize(1);
		assertThat(page.getSort()).containsExactly("2026-01-10", 3L);
	}

	@Test
	public void testBuilderWithoutSortKeepsResults() {
		List<Map<String, Object>> rows = Arrays.asList(
				Collections.singletonMap("key", "江苏"),
				Collections.singletonMap("key", "浙江"));

		ElasticPage<Map<String, Object>> page = ElasticPage.<Map<String, Object>>builder()
				.results(rows)
				.build();

		assertThat(page.getResults()).hasSize(2);
	}

	@Test
	public void testEmptyResultReturnsEmptyCollectionsNotNull() {
		ElasticPage<Map<String, Object>> page = ElasticPage.emptyResult();

		assertThat(page.getResults()).isNotNull();
		assertThat(page.getResults()).isEmpty();
		// javadoc 承诺 sort 是长度为 0 的数组, 调用方可以直接遍历
		assertThat(page.getSort()).isNotNull();
		assertThat(page.getSort()).hasSize(0);
	}

	@Test
	public void testGetPageShapeMatchesBuilderContract() {
		// 聚合 getPage 的构造顺序: results -> sort -> 再 set 分页字段, 这里按同一条链复现一次
		ElasticPage<Map<String, Object>> page = ElasticPage.<Map<String, Object>>builder()
				.results(Collections.singletonList(Collections.singletonMap("key_as_string", "江苏|手机")))
				.sort(null)
				.build();
		page.setPageNum(1);
		page.setPageSize(10);
		page.setTotalCount(1);

		assertThat(page.getResults()).hasSize(1);
		assertThat(page.getResults().get(0).get("key_as_string")).isEqualTo("江苏|手机");
		assertThat(page.getPageNum()).isEqualTo(1);
	}
}
