package com.awesomecopilot.jdk17to25.v17;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * sealed + instanceof 模式匹配 精简版演示。
 * 版本沿革:
 * - sealed: 预览引入 JDK 15(JEP 360) → 二预览 JDK 16(JEP 397) → 定稿 JDK 17(JEP 409)。
 * - instanceof 模式匹配: 预览引入 JDK 14(JEP 305) → 二预览 JDK 15(JEP 375) → 定稿 JDK 16(JEP 394)。
 * - record: 预览引入 JDK 14(JEP 359) → 二预览 JDK 15(JEP 384) → 定稿 JDK 16(JEP 395)。
 */
public class SealedInstanceOfTest {
	
	// ------------------------------------------------------------------------
	// 领域模型: 用 record + sealed 定义"封闭的事件协议"
	// record(16 定稿)负责"不可变数据载体", sealed(17 定稿)负责"继承集合封闭",
	// 两者叠加使事件协议既简洁又不可被外部破坏性扩展。
	// ------------------------------------------------------------------------
	
	/**
	 * 审计事件协议: 只允许下面三个实现, 其他模块想 implements 会直接编译失败。
	 */
	sealed interface AuditEvent permits LoginEvent, RiskAlertEvent, TransferEvent {
		long occurredAt();
	}
	
	record LoginEvent(String userId, String ip,
	                  boolean mfaPassed) implements AuditEvent {
		public long occurredAt() {
			return System.currentTimeMillis();
		}
	}
	
	record RiskAlertEvent(String ruleId, int score) implements AuditEvent {
		public long occurredAt() {
			return System.currentTimeMillis();
		}
	}
	
	/**
	 * 金额用"分"做定点存储是支付系统惯例, 避免 double 精度问题。
	 */
	record TransferEvent(String fromAccount, String toAccount,
	                     long cents) implements AuditEvent {
		public long occurredAt() {
			return System.currentTimeMillis();
		}
	}
	
	// ------------------------------------------------------------------------
	// ------------------------------------------------------------------------
	// 演示 1: Java 8~15 时代的"传统写法" —— instanceof + 显式强转
	// ------------------------------------------------------------------------
	
	@Test
	@DisplayName("传统写法: instanceof 判断后必须手动强转, 冗长且易漏")
	void legacyStyleInstanceOfAndCast() {
		AuditEvent event = new TransferEvent("A1001", "B2002", 888_00L);
		
		// 旧风格: 每个分支都要"判断 + 强转"两步, 强转写错编译器还会在运行时才报 CCE 风险
		if (event instanceof TransferEvent) {
			TransferEvent t = (TransferEvent) event;               // 强制类型转换样板代码
			Assertions.assertEquals("A1001", t.fromAccount());
		} else if (event instanceof LoginEvent) {
			LoginEvent l = (LoginEvent) event;
			Assertions.assertTrue(l.ip().length() < 64);
		} else {
			// 注意: 编译器并不知道只剩 RiskAlertEvent, 因为 Java 8 时代"判断即穷尽"不可校验
			Assertions.fail();
		}
	}
	
	// ------------------------------------------------------------------------
	// 演示 2: instanceof 模式匹配
	// 版本沿革: 预览引入 JDK 14(JEP 305) → 二预览 JDK 15(JEP 375) → 定稿 JDK 16(JEP 394)。
	// ------------------------------------------------------------------------
	
	@Test
	@DisplayName("instanceof 模式匹配: 判断成功的分支内直接获得绑定变量")
	void instanceOfPatternMatching() {
		AuditEvent event = new LoginEvent("u-9527", "10.20.30.40", false);
		
		if (event instanceof LoginEvent l) {
			// l 是由模式 LoginEvent 绑定的"模式变量", 作用域遵循"流敏感"(flow-scoped):
			// 在 if(判断为 true)分支内可用; 在取反 !(...) 的分支内同样可用(编译器能证明非空)
			Assertions.assertFalse(l.mfaPassed());
			Assertions.assertEquals("10.20.30.40", l.ip());
		}
		
		// 取反惯用法: 生产代码常见"不匹配就短路返回"
		if (!(event instanceof LoginEvent l)) {
			Assertions.fail("不应到达");
		} else {
			Assertions.assertEquals("u-9527", l.userId());
		}
	}
	
	// ------------------------------------------------------------------------
	// 演示 3: sealed 的编译期约束力 + 运行期协议稳定性
	// ------------------------------------------------------------------------
	
	@Test
	@DisplayName("sealed: 继承集合被封闭, 事件协议可被编译器枚举")
	void sealedHierarchyIsEnumerable() {
		// 运行期可以读取"允许的实现清单" —— 很多序列化框架/状态机正是靠它做注册表校验
		Class<?>[] permitted = AuditEvent.class.getPermittedSubclasses();
		Assertions.assertEquals(3, permitted.length);
		// 第二套体系: 支付渠道封闭类(定义在同文件末尾的顶层, 演示 sealed/non-sealed 三态)
		Class<?>[] chans = PaymentChannel.class.getPermittedSubclasses();
		Assertions.assertEquals(3, chans.length);
		Assertions.assertEquals("WECHAT", new WechatMiniApp().channelCode());
		
		// 若外部工程尝试: class MyEvent implements AuditEvent {} → 编译错误
		// "class is not allowed in the set of permitted implementing classes"
		// 这保证了消费端 process() 的分支覆盖永远与协议同步, 新增事件类型必须先过编译器
		String desc = process(new RiskAlertEvent("R-01", 97));
		Assertions.assertTrue(desc.startsWith("ALERT"));
	}
	
	/**
	 * 消费端分发器: 17 风格 —— sealed 保证集合封闭, instanceof 模式保证类型安全。
	 */
	private static String process(AuditEvent event) {
		if (event instanceof LoginEvent l) {
			return "LOGIN:" + l.userId() + (l.mfaPassed() ? "/OK" : "/FAIL");
		} else if (event instanceof RiskAlertEvent a) {
			return "ALERT:" + a.ruleId() + "/score=" + a.score();
		} else if (event instanceof TransferEvent t) {
			return "TRANSFER:" + t.fromAccount() + "->" + t.toAccount();
		} else {
			// 编译器能证明不可达吗? 不能(17 的 if-else 尚无穷尽性检查, 该能力 21 才由
			// switch 模式匹配补上, 见 v21/Java21SwitchRecordPatternsDemoTest)
			throw new IllegalStateException("未知事件: " + event);
		}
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
