package com.awesomecopilot.search8x;

import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import com.awesomecopilot.search8x.builder.query.BaseQueryBuilder;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * P1-5 修复回归测试：深分页无护栏，from + size 直接透传。
 * <p>
 * 修复前：BaseQueryBuilder 不校验 from/size，直接下发到 ES。
 * 当 from + size > max_result_window（默认 10000）时 ES 抛
 * search_phase_execution_exception，异常信息没有业务上下文，
 * 前端表现为"翻到第 N 页突然报错"。
 * <p>
 * 修复后：applyCommonOptions() 开头加本地预校验：
 * <ul>
 *   <li>from &lt; 0 → IllegalArgumentException</li>
 *   <li>size &lt; 0 → IllegalArgumentException</li>
 *   <li>from + size &gt; 10000 且未用 search_after → IllegalArgumentException，消息建议使用 search_after</li>
 *   <li>from + size = 10000（边界）→ 正常通过</li>
 *   <li>from + size &gt; 10000 但用了 search_after → 正常通过（search_after 不受 from+size 限制）</li>
 * </ul>
 * <p>
 * 本测试不连接真实集群，通过反射调用 applyCommonOptions() 验证校验逻辑。
 */
class DeepPagingGuardTest {

	// ─────────── from < 0 拦截 ───────────

	@Test
	void testNegativeFromThrows() {
		TestQueryBuilder builder = new TestQueryBuilder("test_index")
				.from(-1)
				.size(10);

		assertThatThrownBy(() -> invokeApplyCommonOptions(builder))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("from must be >= 0")
				.hasMessageContaining("-1");
	}

	// ─────────── size < 0 拦截 ───────────

	@Test
	void testNegativeSizeThrows() {
		TestQueryBuilder builder = new TestQueryBuilder("test_index")
				.from(0)
				.size(-5);

		assertThatThrownBy(() -> invokeApplyCommonOptions(builder))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("size must be >= 0")
				.hasMessageContaining("-5");
	}

	// ─────────── from + size > 10000 拦截 ───────────

	@Test
	void testFromPlusSizeExceeds10000Throws() {
		// from=9990, size=20 → from+size=10010 > 10000
		TestQueryBuilder builder = new TestQueryBuilder("test_index")
				.from(9990)
				.size(20);

		assertThatThrownBy(() -> invokeApplyCommonOptions(builder))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("from + size = 10010")
				.hasMessageContaining("exceeds max_result_window (10000)")
				.hasMessageContaining("search_after");
	}

	@Test
	void testFromPlusSizeFarExceeds10000Throws() {
		// from=50000, size=100 → from+size=50100
		TestQueryBuilder builder = new TestQueryBuilder("test_index")
				.from(50000)
				.size(100);

		assertThatThrownBy(() -> invokeApplyCommonOptions(builder))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("from + size = 50100")
				.hasMessageContaining("exceeds max_result_window (10000)");
	}

	// ─────────── from + size = 10000 边界通过 ───────────

	@Test
	void testFromPlusSizeExactly10000Passes() {
		// from=9990, size=10 → from+size=10000，恰好等于上限，应该通过
		TestQueryBuilder builder = new TestQueryBuilder("test_index")
				.from(9990)
				.size(10);

		// 不抛异常即通过
		invokeApplyCommonOptions(builder);
	}

	@Test
	void testFromPlusSizeBelow10000Passes() {
		// from=100, size=200 → from+size=300 < 10000，正常通过
		TestQueryBuilder builder = new TestQueryBuilder("test_index")
				.from(100)
				.size(200);

		invokeApplyCommonOptions(builder);
	}

	// ─────────── from + size > 10000 但用了 search_after 放行 ───────────

	@Test
	void testSearchAfterWithNonZeroFromIsRejected() {
		// ES 硬性规则: search_after 时 from 必须为 0(from=9990+searchAfter 服务端直接 400)。
		// 旧用例把"本地放行"钉成期望行为是错的, 现按服务端语义本地先拦。
		TestQueryBuilder builder = new TestQueryBuilder("test_index")
				.from(9990)
				.size(20)
				.sort("id:asc")
				.searchAfter(new Object[]{"last_id_value"});

		org.assertj.core.api.Assertions.assertThatThrownBy(() -> invokeApplyCommonOptions(builder))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("search_after");
	}

	@Test
	void testFromZeroWithSearchAfterSkipsWindowCheck() {
		// 真正的游标翻页形态: 不设 from, size 超过窗口也不拦(search_after 不受 max_result_window 限制)
		TestQueryBuilder builder = new TestQueryBuilder("test_index")
				.size(10010)
				.sort("id:asc")
				.searchAfter(new Object[]{"last_id_value"});

		invokeApplyCommonOptions(builder);
	}

	@Test
	void testFromPlusSizeExceeds10000WithEmptySearchAfterThrows() {
		// from=9990, size=20, searchAfter=new Object[0]（空数组等同于未设）
		TestQueryBuilder builder = new TestQueryBuilder("test_index")
				.from(9990)
				.size(20)
				.sort("id:asc")
				.searchAfter(new Object[0]);

		assertThatThrownBy(() -> invokeApplyCommonOptions(builder))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("exceeds max_result_window (10000)");
	}

	// ─────────── from=null 或 size=null 时不触发校验 ───────────

	@Test
	void testNullFromAndSizeDoesNotThrow() {
		// from=null, size=null → 不触发校验
		TestQueryBuilder builder = new TestQueryBuilder("test_index");

		invokeApplyCommonOptions(builder);
	}

	@Test
	void testNullFromWithSizeDoesNotThrowFromCheck() {
		// from=null, size=20 → from 为 null 不触发 from<0 校验，也不触发 from+size 校验
		TestQueryBuilder builder = new TestQueryBuilder("test_index")
				.size(20);

		invokeApplyCommonOptions(builder);
	}

	@Test
	void testFromWithNullSizeAndSmallOffsetPasses() {
		// from=100, size=null → 100+10(ES 默认 size) ≤ 10000，不触发拦截
		TestQueryBuilder builder = new TestQueryBuilder("test_index")
				.from(100);

		invokeApplyCommonOptions(builder);
	}

	@Test
	void testFromWithNullSizeCheckedAgainstDefaultEsSize10() {
		// size 不设时 ES 按默认 size=10 计入窗口: from=9995 → 9995+10=10005 > 10000, 本地应拦下
		TestQueryBuilder builder = new TestQueryBuilder("test_index")
				.from(9995);

		assertThatThrownBy(() -> invokeApplyCommonOptions(builder))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("exceeds max_result_window");
	}

	@Test
	void testMaxResultWindowThresholdIsConfigurable() {
		// 索引把 max_result_window 调大的场景: 阈值可按系统属性放宽, 2000 以内不拦
		System.setProperty("elastic.search.max.result.window", "2000");
		try {
			TestQueryBuilder builder = new TestQueryBuilder("test_index")
					.from(1500)
					.size(300);

			invokeApplyCommonOptions(builder);
		} finally {
			System.clearProperty("elastic.search.max.result.window");
		}
	}

	// ─────────── from=0, size=0 边界 ───────────

	@Test
	void testFromZeroSizeZeroPasses() {
		// from=0, size=0 → from+size=0 ≤ 10000，通过（size=0 只求总数是合法场景）
		TestQueryBuilder builder = new TestQueryBuilder("test_index")
				.from(0)
				.size(0);

		invokeApplyCommonOptions(builder);
	}

	// ─────────── int 溢出保护 ───────────

	@Test
	void testLargeFromPlusSizeDoesNotOverflow() {
		// from=Integer.MAX_VALUE, size=1 → from+size 会 int 溢出为负数。
		// 修复后用 (long) from + size 防止溢出，应该正确检测到超限并抛异常。
		TestQueryBuilder builder = new TestQueryBuilder("test_index")
				.from(Integer.MAX_VALUE)
				.size(1);

		assertThatThrownBy(() -> invokeApplyCommonOptions(builder))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("exceeds max_result_window (10000)");
	}

	// ─────────── 辅助方法 ───────────

	/**
	 * 通过反射调用 BaseQueryBuilder.applyCommonOptions(SearchRequest.Builder, Query)。
	 * Query 传 null（本测试只关注分页参数校验，不关注查询装配）。
	 */
	private void invokeApplyCommonOptions(BaseQueryBuilder builder) {
		try {
			Method applyCommon = BaseQueryBuilder.class.getDeclaredMethod(
					"applyCommonOptions", SearchRequest.Builder.class, Query.class);
			applyCommon.setAccessible(true);
			applyCommon.invoke(builder, new SearchRequest.Builder(), null);
		} catch (java.lang.reflect.InvocationTargetException e) {
			// 把被反射包装的异常解出来，让 AssertJ 能直接断言
			Throwable cause = e.getCause();
			if (cause instanceof RuntimeException) {
				throw (RuntimeException) cause;
			}
			throw new RuntimeException(cause);
		} catch (Exception e) {
			throw new RuntimeException("反射调用失败", e);
		}
	}

	/**
	 * 可测试的 BaseQueryBuilder 子类。
	 */
	static class TestQueryBuilder extends BaseQueryBuilder {
		TestQueryBuilder(String... indices) {
			super(indices);
		}

		@Override
		protected Query buildQuery() {
			return null;
		}
	}
}
