package com.awesomecopilot.jdk17to25.v17;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * record 精简版演示。
 * 版本沿革: 预览引入 JDK 14(JEP 359) → 二预览 JDK 15(JEP 384) → 定稿 JDK 16(JEP 395)。
 * record 解构模式: 预览引入 JDK 19(JEP 405) → 二预览 JDK 20(JEP 432) → 定稿 JDK 21(JEP 440)。
 */
public class RecordTest {
	
	// ------------------------------------------------------------------------
	// 场景 1 领域模型: 下单入参 DTO
	// 紧凑构造器(compact constructor)不写参数列表, 参数在构造器体末尾自动赋给字段,
	// 适合集中做"入参校验 + 归一化 + 防御性拷贝"。
	// ------------------------------------------------------------------------
	
	record OrderItem(String skuId, int quantity, long unitPriceCents) {
		OrderItem {
			if (skuId == null || skuId.isBlank()) {
				throw new IllegalArgumentException("skuId 不能为空");
			}
			if (quantity <= 0) {
				throw new IllegalArgumentException("quantity 必须大于 0");
			}
			if (unitPriceCents < 0) {
				throw new IllegalArgumentException("unitPriceCents 不能为负");
			}
		}
		
		/**
		 * 小计(分): record 同样可以声明领域方法, 而不是只能当哑数据袋。
		 */
		long subtotalCents() {
			return Math.multiplyExact((long) quantity, unitPriceCents);
		}
	}
	
	record CreateOrderRequest(String userId, List<OrderItem> items, String couponCode) {
		CreateOrderRequest {
			if (userId == null || userId.isBlank()) {
				throw new IllegalArgumentException("userId 不能为空");
			}
			if (items == null || items.isEmpty()) {
				throw new IllegalArgumentException("items 不能为空");
			}
			// 防御性拷贝: 外部持有的原 List 后续怎么改, 都不会穿透到 record 内部
			items = List.copyOf(items);
			// 归一化: 空白优惠码统一为 null, 其余去空格转大写, 避免下游重复判空
			couponCode = (couponCode == null || couponCode.isBlank())
					? null : couponCode.trim().toUpperCase(Locale.ROOT);
		}
		
		long totalCents() {
			long total = 0L;
			for (OrderItem item : items) {
				total = Math.addExact(total, item.subtotalCents());
			}
			return total;
		}
	}
	
	@Test
	@DisplayName("场景1: 下单 DTO —— 紧凑构造器校验 + 集合防御性拷贝 + 访问器不可变")
	void orderRequestDto() {
		List<OrderItem> mutableItems = new ArrayList<>(List.of(
				new OrderItem("SKU-1", 2, 3999L),
				new OrderItem("SKU-2", 1, 12800L)));
		
		CreateOrderRequest request = new CreateOrderRequest("u-1001", mutableItems, " newuser ");
		
		Assertions.assertEquals("NEWUSER", request.couponCode());          // 归一化生效
		Assertions.assertEquals(2 * 3999L + 12800L, request.totalCents()); // 领域方法复用组件
		Assertions.assertEquals(2, request.items().size());
		
		// 外部继续修改原 List, record 内部不受影响 —— 说明构造时已拷贝
		mutableItems.clear();
		Assertions.assertEquals(2, request.items().size());
		
		// List.copyOf 返回不可变视图, 调用方无法绕过 record 偷偷塞订单项
		Assertions.assertThrows(UnsupportedOperationException.class,
				() -> request.items().add(new OrderItem("SKU-X", 1, 1L)));
		
		// 校验收敛在构造器: 非法数据根本无法构造出对象, 领域层无需层层判空
		Assertions.assertThrows(IllegalArgumentException.class, () -> new OrderItem(" ", 1, 100L));
		Assertions.assertThrows(IllegalArgumentException.class, () -> new OrderItem("SKU-1", 0, 100L));
		Assertions.assertThrows(IllegalArgumentException.class,
				() -> new CreateOrderRequest("u-1", List.of(), null));
	}
	
	// ------------------------------------------------------------------------
	// 场景 3 领域模型: MQ 幂等键
	// ------------------------------------------------------------------------
	
	record IdempotencyKey(String tenantId, String requestId) {
		IdempotencyKey {
			if (tenantId == null || tenantId.isBlank()) {
				throw new IllegalArgumentException("tenantId 不能为空");
			}
			if (requestId == null || requestId.isBlank()) {
				throw new IllegalArgumentException("requestId 不能为空");
			}
		}
	}
	
	@Test
	@DisplayName("场景3: MQ 幂等键 —— 自动 equals/hashCode 让 record 直接做 Map key")
	void idempotencyKeyAsMapKey() {
		// 消费端常见做法: 已处理消息登记表, 用复合业务键判重
		Map<IdempotencyKey, String> processed = new HashMap<>();
		IdempotencyKey key = new IdempotencyKey("tenant-a", "msg-9001");
		
		Assertions.assertNull(processed.putIfAbsent(key, "TRADE-001"));
		
		// 消息重投时构造出的是"值相等"的新对象, HashMap 能正确命中同一个 key
		String previous = processed.putIfAbsent(
				new IdempotencyKey("tenant-a", "msg-9001"), "TRADE-999");
		Assertions.assertEquals("TRADE-001", previous);
		Assertions.assertEquals(1, processed.size());
		
		// 不同租户的相同 requestId 互不干扰 —— 复合键的隔离性由组件共同决定
		processed.putIfAbsent(new IdempotencyKey("tenant-b", "msg-9001"), "TRADE-002");
		Assertions.assertEquals(2, processed.size());
	}
	
	// ------------------------------------------------------------------------
	// 场景 5: 方法内的局部 record —— stream 聚合的中间结果
	// 局部 record 的作用域仅限方法内, 用来替代 Map.Entry 或临时内部类, 可读性更高。
	// ------------------------------------------------------------------------
	
	@Test
	@DisplayName("场景5: 局部 record —— 承载 stream 聚合结果, 输出销量 Top N")
	void localRecordForAggregation() {
		record OrderLine(String skuId, int quantity, long unitPriceCents) {
			long revenueCents() {
				return Math.multiplyExact((long) quantity, unitPriceCents);
			}
		}
		
		record SkuSales(String skuId, long quantity, long revenueCents) {
		}
		
		List<OrderLine> lines = List.of(
				new OrderLine("SKU-A", 2, 3999L),
				new OrderLine("SKU-B", 1, 12900L),
				new OrderLine("SKU-A", 3, 3999L),
				new OrderLine("SKU-C", 5, 1999L),
				new OrderLine("SKU-B", 2, 12900L));
		
		// 按 SKU 分组后聚合成 SkuSales, 再按销售额倒序取 Top N
		Map<String, List<OrderLine>> grouped = lines.stream()
				.collect(Collectors.groupingBy(OrderLine::skuId));
		
		List<SkuSales> ranking = grouped.entrySet().stream()
				.map(entry -> new SkuSales(
						entry.getKey(),
						entry.getValue().stream().mapToLong(OrderLine::quantity).sum(),
						entry.getValue().stream().mapToLong(OrderLine::revenueCents).sum()))
				.sorted(Comparator.comparingLong(SkuSales::revenueCents).reversed())
				.limit(2)
				.toList();
		
		Assertions.assertEquals(List.of(
				new SkuSales("SKU-B", 3, 38700L),
				new SkuSales("SKU-A", 5, 19995L)), ranking);
	}
}
