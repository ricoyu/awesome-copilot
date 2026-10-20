package com.awesomecopilot.search8x;

import com.awesomecopilot.search8x.vo.ElasticPage;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P1-2 修复回归测试：queryForPage() 必须回填 pageSize/pageNum，使 totalPages 按实际 size 计算。
 * <p>
 * 修复前：BaseQueryBuilder.queryForPage() 只 setTotalCount，不设 pageSize/pageNum。
 * Page 默认 pageSize=10，导致 totalPages 恒按 10 计算；pageNum 恒为默认 1。
 * 修复后：setTotalCount 之前先 setPageSize，再从 from/size 反推 pageNum。
 * <p>
 * 本测试不连接真实集群，直接验证 Page 装配数学关系。
 */
class QueryForPagePagingTest {

	// ─────────── 核心修复：setPageSize 后再 setTotalCount，totalPages 按实际 pageSize 计算 ───────────

	@Test
	void testTotalPagesUsesActualPageSizeNotDefault() {
		// 模拟 queryForPage 修复后的赋值顺序：先 setPageSize，再 setTotalCount
		ElasticPage<Object> page = new ElasticPage<>();
		page.setPageSize(50);
		page.setTotalCount(100);

		// 100 / 50 = 2 页，不是默认的 100 / 10 = 10 页
		assertThat(page.getTotalPages()).isEqualTo(2);
		assertThat(page.getPageSize()).isEqualTo(50);
	}

	@Test
	void testTotalPagesWithNonEvenDivision() {
		ElasticPage<Object> page = new ElasticPage<>();
		page.setPageSize(30);
		page.setTotalCount(100);

		// ceil(100 / 30.0) = ceil(3.333) = 4
		assertThat(page.getTotalPages()).isEqualTo(4);
	}

	@Test
	void testTotalPagesWithSingleItem() {
		ElasticPage<Object> page = new ElasticPage<>();
		page.setPageSize(20);
		page.setTotalCount(1);

		assertThat(page.getTotalPages()).isEqualTo(1);
	}

	@Test
	void testTotalPagesZeroCount() {
		ElasticPage<Object> page = new ElasticPage<>();
		page.setPageSize(20);
		page.setTotalCount(0);

		assertThat(page.getTotalPages()).isEqualTo(0);
	}

	@Test
	void testDefaultPageSizeRemainsWhenSizeNotSet() {
		// 模拟只设了 from 没设 size 的场景：pageSize 保持默认 10
		ElasticPage<Object> page = new ElasticPage<>();
		page.setTotalCount(100);

		// 默认 pageSize=10, totalPages = ceil(100/10) = 10
		assertThat(page.getTotalPages()).isEqualTo(10);
		assertThat(page.getPageSize()).isEqualTo(10);
	}

	// ─────────── pageNum 从 from/size 反推 ───────────

	@Test
	void testPageNumFromPaging200_50() {
		// paging(200, 50) → from=200, size=50 → pageNum = 200/50 + 1 = 5
		int from = 200;
		int size = 50;

		ElasticPage<Object> page = new ElasticPage<>();
		page.setPageSize(size);
		page.setTotalCount(1000);
		page.setPageNum(from / size + 1);

		assertThat(page.getPageNum()).isEqualTo(5);
		assertThat(page.getPageSize()).isEqualTo(50);
		assertThat(page.getTotalPages()).isEqualTo(20); // 1000/50
	}

	@Test
	void testPageNumFromFirstPage() {
		// paging(0, 50) → from=0, size=50 → pageNum = 0/50 + 1 = 1
		int from = 0;
		int size = 50;

		ElasticPage<Object> page = new ElasticPage<>();
		page.setPageSize(size);
		page.setTotalCount(200);
		page.setPageNum(from / size + 1);

		assertThat(page.getPageNum()).isEqualTo(1);
	}

	@Test
	void testPageNumFromMiddlePage() {
		// paging(60, 20) → from=60, size=20 → pageNum = 60/20 + 1 = 4
		int from = 60;
		int size = 20;

		ElasticPage<Object> page = new ElasticPage<>();
		page.setPageSize(size);
		page.setTotalCount(100);
		page.setPageNum(from / size + 1);

		assertThat(page.getPageNum()).isEqualTo(4);
		assertThat(page.getTotalPages()).isEqualTo(5); // ceil(100/20)
	}

	@Test
	void testPageNumFromNonAlignedOffset() {
		// from=30, size=50 → pageNum = 30/50 + 1 = 0 + 1 = 1（还在第一页范围内）
		int from = 30;
		int size = 50;

		ElasticPage<Object> page = new ElasticPage<>();
		page.setPageSize(size);
		page.setTotalCount(200);
		page.setPageNum(from / size + 1);

		assertThat(page.getPageNum()).isEqualTo(1);
	}

	// ─────────── 赋值顺序不影响结果 ───────────

	@Test
	void testSetTotalCountBeforePageSize_StillCorrectsOnNextSet() {
		// 即使先 setTotalCount（用默认 pageSize=10 算出 totalPages=100），
		// 后续 setPageSize 会触发 updatePagingStatus 重算
		ElasticPage<Object> page = new ElasticPage<>();
		page.setTotalCount(1000); // 默认 pageSize=10 → totalPages=100
		assertThat(page.getTotalPages()).isEqualTo(100);

		page.setPageSize(50); // 触发重算 → totalPages=20
		assertThat(page.getTotalPages()).isEqualTo(20);
	}

	@Test
	void testSetPageSizeBeforeTotalCount_CorrectImmediately() {
		// 修复后的顺序：先 pageSize 再 totalCount，totalPages 一次算对
		ElasticPage<Object> page = new ElasticPage<>();
		page.setPageSize(50);
		page.setTotalCount(1000);

		assertThat(page.getTotalPages()).isEqualTo(20);
	}

	// ─────────── totalCount 饱和处理 ───────────

	@Test
	void testTotalCountSaturation() {
		// 总数超过 Integer.MAX_VALUE 时饱和到 Integer.MAX_VALUE
		long total = (long) Integer.MAX_VALUE + 100L;
		int saturated = total > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) total;

		ElasticPage<Object> page = new ElasticPage<>();
		page.setPageSize(100);
		page.setTotalCount(saturated);

		assertThat(page.getTotalCount()).isEqualTo(Integer.MAX_VALUE);
		// totalPages = ceil(Integer.MAX_VALUE / 100.0) = 21474837
		assertThat(page.getTotalPages()).isEqualTo((int) Math.ceil(Integer.MAX_VALUE / 100.0));
	}

	// ─────────── 零命中场景 ───────────

	@Test
	void testZeroHitsWithPagingStillSetsPageSizeAndPageNum() {
		// 零命中也要回填 pageSize 和 pageNum
		int from = 100;
		int size = 20;

		ElasticPage<Object> page = new ElasticPage<>();
		page.setPageSize(size);
		page.setTotalCount(0);
		page.setPageNum(from / size + 1);

		assertThat(page.getPageNum()).isEqualTo(6); // 100/20 + 1
		assertThat(page.getPageSize()).isEqualTo(20);
		assertThat(page.getTotalCount()).isEqualTo(0);
		assertThat(page.getTotalPages()).isEqualTo(0);
	}

	@Test
	void testZeroHitsFirstPage() {
		// from=0, size=10, totalCount=0
		ElasticPage<Object> page = new ElasticPage<>();
		page.setPageSize(10);
		page.setTotalCount(0);
		page.setPageNum(0 / 10 + 1);

		assertThat(page.getPageNum()).isEqualTo(1);
		assertThat(page.getTotalPages()).isEqualTo(0);
	}

	// ─────────── size 被 Page.MAX_PAGE_SIZE 截断 ───────────

	@Test
	void testPageSizeClampedToMaxPageSize() {
		// Page.setPageSize 会将值收敛到 [1, MAX_PAGE_SIZE=1000]
		ElasticPage<Object> page = new ElasticPage<>();
		page.setPageSize(5000); // 超过 MAX_PAGE_SIZE

		assertThat(page.getPageSize()).isEqualTo(1000); // 被截断
		page.setTotalCount(5000);
		assertThat(page.getTotalPages()).isEqualTo(5); // 5000/1000
	}
}
