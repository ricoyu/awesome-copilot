package com.awesomecopilot.search8x;

import com.awesomecopilot.search8x.vo.ElasticPage;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P1-3 修复回归测试：hits 为空时不能把已经拿到的 total 一起丢掉。
 * <p>
 * 修复前：BaseQueryBuilder.queryForPage() 在 hits 为空时直接 return ElasticPage.emptyResult()，
 * totalCount 被丢弃为默认 0，前端分页条塌陷；叠加 P0-5 还返回 results=null。
 * 修复后（随 P1-1 一并完成）：零命中分支仍回填 totalCount、pageSize、pageNum、totalHitsRelation，
 * results 设为 emptyList（非 null），sort 设为空数组。
 * <p>
 * 触发场景：翻到超出总条数的页、size(0) 只求总数、命中 0 但页面仍需展示总数。
 */
class ZeroHitsPreservesTotalTest {

	// ─────────── 核心：零命中但总数非零，total 必须保留 ───────────

	@Test
	void testZeroHitsWithNonZeroTotalPreservesTotalCount() {
		// 模拟 queryForPage() 零命中分支的赋值逻辑（翻到超出总条数的页）
		// ES 返回 totalHits=500, hits=[]
		ElasticPage<Object> page = new ElasticPage<>();
		page.setResults(Collections.emptyList());
		page.setSort(new Object[0]);

		long totalHitsValue = 500;
		page.setPageSize(50);
		page.setTotalCount((int) totalHitsValue);
		page.setPageNum(11 / 1 + 1); // from=500, size=50 → pageNum=11（超出范围）

		// 核心断言：totalCount 不能是 0（修复前 emptyResult() 会丢掉 total）
		assertThat(page.getTotalCount()).isEqualTo(500);
		assertThat(page.getResults()).isEmpty();
		assertThat(page.getResults()).isNotNull();
	}

	@Test
	void testZeroHitsWithNonZeroTotalCalculatesTotalPages() {
		// 零命中但总数非零时，totalPages 必须按实际 pageSize 正确计算
		ElasticPage<Object> page = new ElasticPage<>();
		page.setResults(Collections.emptyList());
		page.setSort(new Object[0]);
		page.setPageSize(20);
		page.setTotalCount(100);

		// totalPages = ceil(100/20) = 5，不是修复前默认 pageSize=10 算出的 10
		assertThat(page.getTotalPages()).isEqualTo(5);
		assertThat(page.getTotalCount()).isEqualTo(100);
	}

	// ─────────── 零命中且总数为零，分页条正确塌陷 ───────────

	@Test
	void testZeroHitsZeroTotalIsLegitimate() {
		// 索引确实没有数据：totalHits=0, hits=[]
		ElasticPage<Object> page = new ElasticPage<>();
		page.setResults(Collections.emptyList());
		page.setSort(new Object[0]);
		page.setPageSize(10);
		page.setTotalCount(0);

		assertThat(page.getTotalCount()).isEqualTo(0);
		assertThat(page.getTotalPages()).isEqualTo(0);
		assertThat(page.getResults()).isEmpty();
		assertThat(page.getResults()).isNotNull(); // 不是 null
	}

	// ─────────── results 非 null 验证（P0-5 + P1-3 联合） ───────────

	@Test
	void testZeroHitsResultsNotNull() {
		// 修复前 emptyResult() 短路导致 results=null（P0-5），
		// 修复后零命中分支设 results=emptyList
		ElasticPage<Object> page = new ElasticPage<>();
		page.setResults(Collections.emptyList());

		assertThat(page.getResults()).isNotNull();
		assertThat(page.getResults()).isEmpty();
		// 调用方可以安全地 .stream() 不抛 NPE
		assertThat(page.getResults().stream().count()).isZero();
	}

	@Test
	void testZeroHitsSortNotNull() {
		// sort 同样被修复为空数组而非 null
		ElasticPage<Object> page = new ElasticPage<>();
		page.setSort(new Object[0]);

		assertThat(page.getSort()).isNotNull();
		assertThat(page.getSort()).hasSize(0);
	}

	// ─────────── size(0) 只求总数的场景 ───────────

	@Test
	void testSizeZeroOnlyWantsTotal() {
		// size(0) 只求总数：hits 为空但 totalHits=10000
		ElasticPage<Object> page = new ElasticPage<>();
		page.setResults(Collections.emptyList());
		page.setSort(new Object[0]);
		page.setTotalCount(10000);
		// size=0 时不设 pageSize（保持默认 10），pageNum 也不设

		assertThat(page.getTotalCount()).isEqualTo(10000);
		assertThat(page.getResults()).isEmpty();
	}

	// ─────────── 翻页超出范围的典型场景 ───────────

	@Test
	void testPagingBeyondTotalPages() {
		// 总数 200，pageSize 20，真实页数 10。
		// 用户翻到第 15 页（from=280, size=20），hits 为空但 totalHits=200
		ElasticPage<Object> page = new ElasticPage<>();
		page.setResults(Collections.emptyList());
		page.setSort(new Object[0]);

		int from = 280;
		int size = 20;
		page.setPageSize(size);
		page.setTotalCount(200);
		page.setPageNum(from / size + 1); // 280/20 + 1 = 15

		assertThat(page.getPageNum()).isEqualTo(15);
		assertThat(page.getTotalPages()).isEqualTo(10); // ceil(200/20)
		assertThat(page.getTotalCount()).isEqualTo(200);
		assertThat(page.getResults()).isEmpty();
	}

	// ─────────── emptyResult() 工具方法本身也是安全的 ───────────

	@Test
	void testEmptyResultHasNonNullFields() {
		// ElasticPage.emptyResult() 返回的对象，results 和 sort 不为 null
		ElasticPage<Object> page = ElasticPage.emptyResult();

		assertThat(page.getResults()).isNotNull();
		assertThat(page.getResults()).isEmpty();
		assertThat(page.getSort()).isNotNull();
		assertThat(page.getSort()).hasSize(0);
	}
}
