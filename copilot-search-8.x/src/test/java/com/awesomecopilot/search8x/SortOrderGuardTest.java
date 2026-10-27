package com.awesomecopilot.search8x;

import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import com.awesomecopilot.search8x.builder.query.BaseQueryBuilder;
import com.awesomecopilot.search8x.builder.query.ElasticMatchQueryBuilder;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * 查询公共装配(applyCommonOptions)里两处本地守卫的离线断言, 不连接集群:
 * - sort 子句的排序方向只认 asc/desc, 其余拼写当场抛错, 不静默按升序处理
 * - 深分页窗口校验在 size 未设时按 ES 默认 size=10 计入(该场景在 DeepPagingGuardTest 覆盖)
 */
class SortOrderGuardTest {

	// ─────────── sort 方向解析 ───────────

	@Test
	void testSortClauseWithUnrecognizedOrderThrows() {
		ElasticMatchQueryBuilder builder = (ElasticMatchQueryBuilder) ElasticUtils.Query
				.matchQuery("test_index")
				.query("name", "x")
				.sort("price:descending");

		assertThatThrownBy(() -> invokeApplyCommonOptions(builder))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("price:descending");
	}

	@Test
	void testSortClauseAscendingAndDescendingPass() {
		ElasticMatchQueryBuilder builder = (ElasticMatchQueryBuilder) ElasticUtils.Query
				.matchQuery("test_index")
				.query("name", "x")
				.sort("price:asc")
				.sort("qty:desc");

		assertThatCode(() -> invokeApplyCommonOptions(builder)).doesNotThrowAnyException();
	}

	@Test
	void testSortClauseWithoutOrderDefaultsToAsc() {
		// "field" 不带冒号是原生合法写法(默认升序), 不该被守卫拦下
		ElasticMatchQueryBuilder builder = (ElasticMatchQueryBuilder) ElasticUtils.Query
				.matchQuery("test_index")
				.query("name", "x")
				.sort("price");

		assertThatCode(() -> invokeApplyCommonOptions(builder)).doesNotThrowAnyException();
	}

	/**
	 * 反射调用 BaseQueryBuilder.applyCommonOptions(SearchRequest.Builder, Query),
	 * 只驱动排序装配分支, 不发起请求; 解包 InvocationTargetException 让断言直接打在业务异常上
	 */
	private void invokeApplyCommonOptions(BaseQueryBuilder builder) {
		try {
			Method applyCommon = BaseQueryBuilder.class.getDeclaredMethod(
					"applyCommonOptions", SearchRequest.Builder.class, Query.class);
			applyCommon.setAccessible(true);
			applyCommon.invoke(builder, new SearchRequest.Builder(), null);
		} catch (java.lang.reflect.InvocationTargetException e) {
			Throwable cause = e.getCause();
			if (cause instanceof RuntimeException) {
				throw (RuntimeException) cause;
			}
			throw new RuntimeException(cause);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}
}