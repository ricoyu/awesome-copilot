package com.awesomecopilot.json;

import com.awesomecopilot.common.lang.vo.OrderBean;
import com.awesomecopilot.common.lang.vo.OrderBean.DIRECTION;
import com.awesomecopilot.common.lang.vo.Page;
import com.awesomecopilot.json.exception.JacksonException;
import com.awesomecopilot.json.jackson.JacksonUtils;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 评审 H7 项配套测试：PageDeserializer 的 order/sorts 清洗一致性、畸形输入 NPE、双写矛盾。
 * <p>
 * 修复内容：
 * ① order 分支与 sorts 分支共用同一清洗链（trimAll(SQL_TRIM_STR) + trimQuote），
 *    修复前 order 分支零过滤、sorts 至少走 trimAll+trimQuote，两条排序入口防护不对称；
 * ② 畸形输入（空 order 对象、非对象 order、数字 sorts 元素、非法 direction）
 *    全部走 reportInputMismatch 抛 JacksonException，不再 NPE 或静默 null；
 * ③ order 只写 page.order、sorts 只写 page.orders，修复前同一 OrderBean 同时写入
 *    order 和 orders[0]（双写），且同时传 order+sorts 时 sorts 被静默丢弃；
 * ④ pageNum/pageSize 非数字节点走 reportInputMismatch，不再 intValue() 静默归 0。
 * <p>
 * Copyright: (C), 2026-10-16
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class PageDeserializerTest {

	// ========== 基准用例：修复不能改废既有能力 ==========

	@Test
	public void orderObject_basicAsc() {
		String json = "{\"pageNum\":1,\"pageSize\":10,\"order\":{\"orderBy\":\"create_time\",\"direction\":\"ASC\"}}";
		Page page = JacksonUtils.toObject(json, Page.class);

		assertThat(page).isNotNull();
		assertThat(page.getPageNum()).isEqualTo(1);
		assertThat(page.getPageSize()).isEqualTo(10);
		assertThat(page.getOrder()).isNotNull();
		assertThat(page.getOrder().getOrderBy()).isEqualTo("create_time");
		assertThat(page.getOrder().getDirection()).isEqualTo(DIRECTION.ASC);
	}

	@Test
	public void orderObject_descDirection() {
		String json = "{\"pageNum\":1,\"pageSize\":10,\"order\":{\"orderBy\":\"create_time\",\"direction\":\"DESC\"}}";
		Page page = JacksonUtils.toObject(json, Page.class);

		assertThat(page.getOrder().getOrderBy()).isEqualTo("create_time");
		assertThat(page.getOrder().getDirection()).isEqualTo(DIRECTION.DESC);
	}

	@Test
	public void orderObject_defaultDirectionIsAsc() {
		String json = "{\"pageNum\":1,\"pageSize\":10,\"order\":{\"orderBy\":\"create_time\"}}";
		Page page = JacksonUtils.toObject(json, Page.class);

		assertThat(page.getOrder().getDirection()).isEqualTo(DIRECTION.ASC);
	}

	@Test
	public void sortsArray_singleElement() {
		String json = "{\"pageNum\":1,\"pageSize\":10,\"sorts\":[\"-create_time\"]}";
		Page page = JacksonUtils.toObject(json, Page.class);

		assertThat(page.getOrder()).isNull();
		List<OrderBean> orders = page.getOrders();
		assertThat(orders).hasSize(1);
		assertThat(orders.get(0).getOrderBy()).isEqualTo("create_time");
		assertThat(orders.get(0).getDirection()).isEqualTo(DIRECTION.DESC);
	}

	@Test
	public void sortsArray_multipleElements() {
		String json = "{\"pageNum\":1,\"pageSize\":10,\"sorts\":[\"-create_time\",\"name\",\"age\"]}";
		Page page = JacksonUtils.toObject(json, Page.class);

		List<OrderBean> orders = page.getOrders();
		assertThat(orders).hasSize(3);
		assertThat(orders.get(0).getOrderBy()).isEqualTo("create_time");
		assertThat(orders.get(0).getDirection()).isEqualTo(DIRECTION.DESC);
		assertThat(orders.get(1).getOrderBy()).isEqualTo("name");
		assertThat(orders.get(1).getDirection()).isEqualTo(DIRECTION.ASC);
		assertThat(orders.get(2).getOrderBy()).isEqualTo("age");
		assertThat(orders.get(2).getDirection()).isEqualTo(DIRECTION.ASC);
	}

	@Test
	public void sortsSingleString() {
		String json = "{\"pageNum\":1,\"pageSize\":10,\"sorts\":\"-create_time\"}";
		Page page = JacksonUtils.toObject(json, Page.class);

		List<OrderBean> orders = page.getOrders();
		assertThat(orders).hasSize(1);
		assertThat(orders.get(0).getOrderBy()).isEqualTo("create_time");
		assertThat(orders.get(0).getDirection()).isEqualTo(DIRECTION.DESC);
	}

	@Test
	public void missingPageNumAndPageSize_returnsNull() {
		String json = "{\"foo\":\"bar\"}";
		Page page = JacksonUtils.toObject(json, Page.class);

		assertThat(page).isNull();
	}

	@Test
	public void currentPage_aliasForPageNum() {
		String json = "{\"currentPage\":3,\"pageSize\":20}";
		Page page = JacksonUtils.toObject(json, Page.class);

		assertThat(page).isNotNull();
		assertThat(page.getPageNum()).isEqualTo(3);
		assertThat(page.getPageSize()).isEqualTo(20);
	}

	// ========== H7-① order 分支清洗：与 sorts 分支防护一致 ==========

	@Test
	public void orderBranch_sanitizesSqlInjectionChars() {
		// 空格、括号、星号、反斜杠、斜杠都应被 trimAll 清除
		String json = "{\"pageNum\":1,\"pageSize\":10,\"order\":{\"orderBy\":\"id (SELECT *)\"}}";
		Page page = JacksonUtils.toObject(json, Page.class);

		assertThat(page.getOrder().getOrderBy()).isEqualTo("idSELECT");
	}

	@Test
	public void orderBranch_trimQuote() {
		// 引号应被 trimQuote 清除
		String json = "{\"pageNum\":1,\"pageSize\":10,\"order\":{\"orderBy\":\"'create_time'\"}}";
		Page page = JacksonUtils.toObject(json, Page.class);

		assertThat(page.getOrder().getOrderBy()).isEqualTo("create_time");
	}

	// ========== H7-② 畸形输入：不再 NPE，走 reportInputMismatch ==========

	@Test
	public void orderEmptyObject_noOrderBy_throwsJacksonException() {
		// 修复前：get("orderBy") 为 null → textValue() NPE
		String json = "{\"pageNum\":1,\"pageSize\":10,\"order\":{}}";

		assertThatThrownBy(() -> JacksonUtils.toObject(json, Page.class))
				.isInstanceOf(JacksonException.class);
	}

	@Test
	public void orderIsString_throwsJacksonException() {
		// 修复前："order":"abc" → orderNode.get("orderBy") 为 null → NPE
		String json = "{\"pageNum\":1,\"pageSize\":10,\"order\":\"abc\"}";

		assertThatThrownBy(() -> JacksonUtils.toObject(json, Page.class))
				.isInstanceOf(JacksonException.class);
	}

	@Test
	public void sortsElementIsNumber_throwsJacksonException() {
		// 修复前：textValue() 返回 null → .trim() NPE
		String json = "{\"pageNum\":1,\"pageSize\":10,\"sorts\":[123]}";

		assertThatThrownBy(() -> JacksonUtils.toObject(json, Page.class))
				.isInstanceOf(JacksonException.class);
	}

	@Test
	public void invalidDirection_throwsJacksonException() {
		// 修复前：lookupEnum 返回 null → OrderBean direction 静默 null
		String json = "{\"pageNum\":1,\"pageSize\":10,\"order\":{\"orderBy\":\"id\",\"direction\":\"bogus\"}}";

		assertThatThrownBy(() -> JacksonUtils.toObject(json, Page.class))
				.isInstanceOf(JacksonException.class);
	}

	@Test
	public void pageNumIsString_throwsJacksonException() {
		// 修复前：文本节点 intValue() 静默归 0
		String json = "{\"pageNum\":\"abc\",\"pageSize\":10}";

		assertThatThrownBy(() -> JacksonUtils.toObject(json, Page.class))
				.isInstanceOf(JacksonException.class);
	}

	@Test
	public void pageSizeIsString_throwsJacksonException() {
		String json = "{\"pageNum\":1,\"pageSize\":\"abc\"}";

		assertThatThrownBy(() -> JacksonUtils.toObject(json, Page.class))
				.isInstanceOf(JacksonException.class);
	}

	@Test
	public void pageIsArray_throwsJacksonException() {
		// 顶层不是对象
		String json = "[1,2,3]";

		assertThatThrownBy(() -> JacksonUtils.toObject(json, Page.class))
				.isInstanceOf(JacksonException.class);
	}

	// ========== H7-③ 双写修复：order 与 sorts 独立 ==========

	@Test
	public void orderAndSorts_combined_orderGoesToOrderSortsGoesToOrders() {
		// 修复前：order 同时写入 order 和 orders[0]（双写），sorts 被静默丢弃
		String json = "{\"pageNum\":1,\"pageSize\":10,\"order\":{\"orderBy\":\"create_time\",\"direction\":\"DESC\"},\"sorts\":[\"name\",\"-age\"]}";
		Page page = JacksonUtils.toObject(json, Page.class);

		// order 字段只来自 order 对象
		assertThat(page.getOrder()).isNotNull();
		assertThat(page.getOrder().getOrderBy()).isEqualTo("create_time");
		assertThat(page.getOrder().getDirection()).isEqualTo(DIRECTION.DESC);

		// orders 只来自 sorts，不包含 order 的重复项
		List<OrderBean> orders = page.getOrders();
		assertThat(orders).hasSize(2);
		assertThat(orders.get(0).getOrderBy()).isEqualTo("name");
		assertThat(orders.get(0).getDirection()).isEqualTo(DIRECTION.ASC);
		assertThat(orders.get(1).getOrderBy()).isEqualTo("age");
		assertThat(orders.get(1).getDirection()).isEqualTo(DIRECTION.DESC);
	}

	@Test
	public void orderOnly_doesNotWriteToOrders() {
		// 修复前：order 同时写入 orders[0]（双写）
		String json = "{\"pageNum\":1,\"pageSize\":10,\"order\":{\"orderBy\":\"create_time\",\"direction\":\"ASC\"}}";
		Page page = JacksonUtils.toObject(json, Page.class);

		assertThat(page.getOrder()).isNotNull();
		assertThat(page.getOrders()).isEmpty();
	}

	@Test
	public void sortsOnly_orderIsNull() {
		String json = "{\"pageNum\":1,\"pageSize\":10,\"sorts\":[\"-create_time\"]}";
		Page page = JacksonUtils.toObject(json, Page.class);

		assertThat(page.getOrder()).isNull();
		assertThat(page.getOrders()).hasSize(1);
	}

	// ========== pagingIgnore ==========

	@Test
	public void pagingIgnore_true() {
		String json = "{\"pageNum\":1,\"pageSize\":10,\"pagingIgnore\":true}";
		Page page = JacksonUtils.toObject(json, Page.class);

		assertThat(page.isPagingIgnore()).isTrue();
	}

	@Test
	public void pagingIgnore_false() {
		String json = "{\"pageNum\":1,\"pageSize\":10,\"pagingIgnore\":false}";
		Page page = JacksonUtils.toObject(json, Page.class);

		assertThat(page.isPagingIgnore()).isFalse();
	}

	// ========== pageSize 饱和 ==========

	@Test
	public void pageSize_clampedToMax() {
		String json = "{\"pageNum\":1,\"pageSize\":99999}";
		Page page = JacksonUtils.toObject(json, Page.class);

		assertThat(page.getPageSize()).isEqualTo(Page.MAX_PAGE_SIZE);
	}

	@Test
	public void pageSize_clampedToMin() {
		String json = "{\"pageNum\":1,\"pageSize\":0}";
		Page page = JacksonUtils.toObject(json, Page.class);

		assertThat(page.getPageSize()).isEqualTo(1);
	}
}
