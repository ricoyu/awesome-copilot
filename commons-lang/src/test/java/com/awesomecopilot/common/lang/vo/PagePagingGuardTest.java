package com.awesomecopilot.common.lang.vo;

import com.awesomecopilot.common.lang.dto.PageDTO;
import com.fasterxml.jackson.annotation.JsonIgnore;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Page / PageDTO / OrderBean 分页排序参数守护测试。
 * <p/>
 * 固定四条契约:
 * <ol>
 * <li>Page 是 @RequestBody 直连前端的对象, 全部参数外部可控: setPageSize 收敛到
 * [1, 1000]——0/负数收敛为 1(修复前 pageSize=0 使 totalPages 按 +Inf 饱和成 21 亿,
 * 负数产出负页数/负 limit), 超大值收敛为 1000(防一次拉全表打穿接口);
 * setPageNum 负数收敛为 0(与既有 pageNum=0 特殊语义一致——从第一条开始不跳过),
 * getFirstResult 用 long 计算后饱和到 Integer.MAX_VALUE(修复前
 * (pageNum-1)*pageSize 是 int 乘法, pageNum=3亿/pageSize=10 溢出为负数直达 JDBC);</li>
 * <li>new OrderBean() 不再自带 create_time DESC 默认值——Jackson 反序列化空对象
 * {@code {"orders":[{}]}} 会产出一个调用方从未指定的排序项, 目标表无该列时查询期
 * 报 SQL 错误; 字段显式为 null, 由消费方(JPACriteriaQuery.addOrder /
 * NativeSqlQueryBuilder)按既有判空逻辑跳过; 带参构造器语义不变;</li>
 * <li>PageDTO 排序串的方向段两侧空白容忍("a:asc ,b: desc" 不再因 " desc" 抛
 * IllegalArgumentException 打挂整个分页接口);</li>
 * <li>order/orders 对外部 JSON 不可见是有意收口(防排序注入, 前端指定排序的唯一通道
 * 是 PageDTO.order 字符串与 PageDeserializer 的 order/sorts 格式), 以注解断言钉住,
 * 服务端 setOrder 通道保持可用。</li>
 * </ol>
 * <p>
 * Copyright: Copyright (c) 2026-10-12
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class PagePagingGuardTest {

	// ---------------- M1: pageSize / pageNum / firstResult / totalPages ----------------

	@Test
	public void testPageSizeClampedToAtLeastOne() {
		Page page = new Page();
		page.setPageSize(0);
		assertThat(page.getPageSize())
				.as("pageSize=0 收敛为 1(修复前 0 使 totalPages=+Inf 饱和成 21 亿, 且 limit=0 查不出数据)")
				.isEqualTo(1);
		page.setTotalCount(5);
		assertThat(page.getTotalPages()).isEqualTo(5);

		page.setPageSize(-10);
		assertThat(page.getPageSize()).isEqualTo(1);
		page.setTotalCount(5);
		assertThat(page.getTotalPages())
				.as("修复前负 pageSize 产出负 totalPages 与负 limit")
				.isEqualTo(5);
	}

	@Test
	public void testPageSizeClampedToAtMost1000() {
		Page page = new Page();
		page.setPageSize(100_000);
		assertThat(page.getPageSize())
				.as("超大 pageSize 收敛到上限 1000, 防止一次拉全表")
				.isEqualTo(1000);
		assertThat(page.getMaxResults()).isEqualTo(1000);
	}

	@Test
	public void testDefaultPageSizeUnchanged() {
		Page page = new Page();
		assertThat(page.getPageSize()).isEqualTo(10);
		assertThat(page.getPageNum()).isEqualTo(1);
	}

	@Test
	public void testNegativePageNumBecomesZeroLikePageOne() {
		Page page = new Page();
		page.setPageNum(-5);
		page.setPageSize(10);
		assertThat(page.getFirstResult())
				.as("负页码按现有 pageNum=0 特殊语义归一: 从第一条开始")
				.isZero();
	}

	@Test
	public void testPageNumZeroKeepsLegacySemantics() {
		Page page = new Page();
		page.setPageNum(0);
		page.setPageSize(2);
		//copilot-orm BatchAndBoundaryTest 钉住的既有语义: 0 = 从第一条开始, 不跳过
		assertThat(page.getFirstResult()).isZero();
	}

	@Test
	public void testFirstResultOverflowSaturatesNotNegative() {
		Page page = new Page();
		page.setPageNum(300_000_000); //3 亿, 外部可控
		page.setPageSize(10);
		//修复前实测: (3亿-1)*10 int 溢出 = -1294967296, 负 firstResult 直达 Hibernate
		assertThat(page.getFirstResult())
				.as("深分页偏移量不得溢出为负; 超界饱和到 Integer.MAX_VALUE(查询自然返回空)")
				.isEqualTo(Integer.MAX_VALUE);
	}

	@Test
	public void testPageDtoClampsExternalPagingParameters() {
		PageDTO dto = new PageDTO();

		dto.setPageSize(0);
		assertThat(dto.getPageSize()).isEqualTo(1);
		dto.setPageSize(-10);
		assertThat(dto.getPageSize()).isEqualTo(1);
		dto.setPageSize(Integer.MAX_VALUE);
		assertThat(dto.getPageSize()).isEqualTo(Page.MAX_PAGE_SIZE);

		dto.setPageNum(-5);
		assertThat(dto.getPageNum()).isZero();

		dto.setPageNum(300_000_000);
		dto.setPageSize(10);
		assertThat(dto.getPage().getFirstResult())
				.as("PageDTO 转换出的偏移量也不得因 int 乘法溢出为负")
				.isEqualTo(Integer.MAX_VALUE);
	}

	@Test
	public void testTotalPagesZeroWhenTotalCountZero() {
		Page page = new Page();
		page.setTotalCount(0);
		assertThat(page.getTotalPages()).isZero();
	}

	@Test
	public void testTotalPagesIntegerCeilAcrossPageSizeChange() {
		Page page = new Page();
		page.setPageSize(20);
		page.setTotalCount(95);
		assertThat(page.getTotalPages()).isEqualTo(5);
		page.setPageSize(10);
		assertThat(page.getTotalPages()).isEqualTo(10); //P2-31 既有重算语义保持
	}

	// ---------------- M2: OrderBean 空对象不再隐含默认排序 ----------------

	@Test
	public void testEmptyOrderBeanHasNoImplicitDefaultSort() {
		OrderBean empty = new OrderBean();
		//修复前实测: 默认值 create_time/DESC——前端传 {"orders":[{}]} 就产出一条
		//服务端从未指定的 ORDER BY create_time DESC, 表无该列直接查询期报错
		assertThat(empty.getOrderBy())
				.as("无参构造不得自带排序字段, 由消费方判 null 跳过")
				.isNull();
		assertThat(empty.getDirection()).isNull();
	}

	@Test
	public void testOrderBeanTwoArgConstructorUnchanged() {
		OrderBean bean = new OrderBean("price", OrderBean.DIRECTION.ASC);
		assertThat(bean.getOrderBy()).isEqualTo("price");
		assertThat(bean.getDirection()).isEqualTo(OrderBean.DIRECTION.ASC);
	}

	@Test
	public void testPageAddOrderStringStillSetsFullOrderBean() {
		Page page = new Page();
		page.addOrder("id", OrderBean.DIRECTION.DESC);
		assertThat(page.getOrders()).hasSize(1);
		assertThat(page.getOrders().get(0).getOrderBy()).isEqualTo("id");
		assertThat(page.getOrders().get(0).getDirection()).isEqualTo(OrderBean.DIRECTION.DESC);
	}

	// ---------------- M3: PageDTO 方向不 trim(字段侧 P1-20 已修, 方向侧补齐) ----------------

	@Test
	public void testPageDtoOrderDirectionToleratesWhitespace() {
		PageDTO dto = new PageDTO();
		//修复前实测: " asc" 进 DIRECTION.of 抛 IllegalArgumentException, 整个分页接口 400
		dto.setOrder("a:asc ,b: desc");
		Page page = dto.getPage();
		assertThat(page.getOrder().getOrderBy()).isEqualTo("a");
		assertThat(page.getOrder().getDirection()).isEqualTo(OrderBean.DIRECTION.ASC);
		assertThat(page.getOrders()).hasSize(1);
		assertThat(page.getOrders().get(0).getOrderBy()).isEqualTo("b");
		assertThat(page.getOrders().get(0).getDirection()).isEqualTo(OrderBean.DIRECTION.DESC);
	}

	// ---------------- M4: order/orders 的 JSON 收口是有意的, 钉住注解 ----------------

	@Test
	public void testOrderAccessorsIgnoredFromJsonButUsableByServer() throws Exception {
		Method getOrder = Page.class.getMethod("getOrder");
		Method getOrders = Page.class.getMethod("getOrders");
		assertThat(getOrder.isAnnotationPresent(JsonIgnore.class))
				.as("order 只能服务端设置: 前端 JSON 传排序字段名是注入面, 唯一通道是 PageDTO.order/反序列化器")
				.isTrue();
		assertThat(getOrders.isAnnotationPresent(JsonIgnore.class)).isTrue();

		//服务端通道保持可用
		Page page = new Page();
		OrderBean order = new OrderBean("id", OrderBean.DIRECTION.ASC);
		page.setOrder(order);
		assertThat(page.getOrder()).isSameAs(order);

		//普通分页参数不受收口影响
		Method getPageNum = Page.class.getMethod("getPageNum");
		assertThat(getPageNum.isAnnotationPresent(JsonIgnore.class)).isFalse();
	}
}
