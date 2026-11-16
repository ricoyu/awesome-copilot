package com.awesomecopilot.jdk17to25.v17;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * ============================================================================
 * 【Java 17 (LTS, 2021-09)】语言级定稿特性演示
 * ============================================================================
 * 版本沿革(每个特性都明确标注"预览引入版本 → 定稿版本"):
 * 1. JEP 409 Sealed Classes(封闭类)
 * - 预览引入: JDK 15(JEP 360) → 二预览: JDK 16(JEP 397) → 定稿: JDK 17(JEP 409)。
 * - 精确控制哪些类可以继承/实现自己: sealed / non-sealed / permits
 * - 价值: 把"继承体系"变成可枚举的"代数数据类型(ADT)", 编译器可校验分支完整性
 * 2. JEP 394 Pattern Matching for instanceof(实例模式匹配)
 * - 预览引入: JDK 14(JEP 305) → 二预览: JDK 15(JEP 375) → 定稿: JDK 16(JEP 394)。
 *   注意不是 JEP 397 —— JEP 397 是 JDK 16 的 sealed 二预览; instanceof 模式匹配
 *   在 JDK 16 已定稿, 本类把它与 JDK 17 定稿的 sealed 组合演示, 故归在 v17。
 * - instanceof 判断成功后直接把绑定变量写入模式, 告别"判断 + 强转"两行 boilerplate
 * <p>
 * 配套背景(非 17 引入但通常在 17 项目里组合使用, 同样给出完整沿革):
 * - switch 表达式: 预览引入 JDK 12(JEP 325) → 二预览 JDK 13(JEP 354) → 定稿 JDK 14(JEP 361)
 * - 文本块:       预览引入 JDK 13(JEP 355) → 二预览 JDK 14(JEP 368) → 定稿 JDK 15(JEP 378)
 * - records:      预览引入 JDK 14(JEP 359) → 二预览 JDK 15(JEP 384) → 定稿 JDK 16(JEP 395)
 * - Java 16 的 record 与 17 的 sealed 组合, 就是本世纪 Java 领域建模的"黄金搭档"
 * <p>
 * 生产场景: 审计事件中心
 * 上游多个业务系统向 Kafka 推送异构审计事件(登录/风控告警/转账), 消费端需要按类型
 * 分发处理。Java 8 风格要写大量 instanceof + 强转, 且第三方可以随意 extends 事件接口
 * 导致处理器出现"未知类型"分支; 17 用 sealed 接口把事件协议封闭成"可枚举集合",
 * 配合 instanceof 模式绑定, 代码量减半且类型安全。
 * <p>
 * 运行前提: 本项目以 maven-compiler-plugin <release>25</release> 编译, 17 的全部定稿
 * 特性天然向下兼容, 可直接编译运行。演示 5 是 Java 21 能力的前瞻对照(sealed + switch
 * 穷尽性), 在 17 上不合法但本项目可直接跑, 仅用于展示演进关系, 不计入 17 特性清单。
 * ============================================================================
 */
@DisplayName("Java 17: sealed 封闭类 + instanceof 模式匹配")
public class Java17SealedAndInstanceOfDemoTest {
	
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
	
	record LoginEvent(String userId, String ip, boolean mfaPassed) implements AuditEvent {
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
	record TransferEvent(String fromAccount, String toAccount, long cents) implements AuditEvent {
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
	// (演示 1 的传统写法即 JDK 14 之前的状态; v17 项目可直接使用定稿能力)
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
	// 版本沿革: 预览引入 JDK 15(JEP 360) → 二预览 JDK 16(JEP 397) → 定稿 JDK 17(JEP 409)。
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
	// 演示 4: 组合拳 —— 模式匹配 + record + 文本块(15 定稿)输出结构化审计日志
	// 生产里常把审计事件渲染成 JSON 投递给 ELK, 文本块让内嵌 JSON 可读性发生质变
	// ------------------------------------------------------------------------
	
	@Test
	@DisplayName("组合场景: 事件分发 + 文本块输出审计 JSON")
	void combinedAuditLogRendering() {
		AuditEvent event = new TransferEvent("A1001", "B2002", 123_456L);
		String logLine = renderAuditLog(event);
		Assertions.assertTrue(logLine.contains("\"type\": \"TRANSFER\""));
		Assertions.assertTrue(logLine.contains("\"amount\": \"1234.56\""));
		System.out.println(logLine);
	}
	
	private static String renderAuditLog(AuditEvent event) {
		String type;
		String payload;
		if (event instanceof LoginEvent l) {
			type = "LOGIN";
			payload = "{\"user\": \"" + l.userId() + "\", \"ip\": \"" + l.ip() + "\"}";
		} else if (event instanceof RiskAlertEvent a) {
			type = "ALERT";
			payload = "{\"rule\": \"" + a.ruleId() + "\", \"score\": " + a.score() + "}";
		} else if (event instanceof TransferEvent t) {
			type = "TRANSFER";
			// 分转元, 保留两位小数的定点格式化 —— 账务系统标配
			payload = String.format("{\"from\": \"%s\", \"to\": \"%s\", \"amount\": \"%.2f\"}",
					t.fromAccount(), t.toAccount(), t.cents() / 100.0);
		} else {
			throw new IllegalStateException();
		}
		// 文本块: 无需转义引号, 多行 JSON 保持原形(注意末尾 """ 独占一行表示每行追加换行符)
		return """
				{
				  "type": "%s",
				  "payload": %s,
				  "emittedBy": "audit-consumer-v17"
				}
				""".formatted(type, payload);
	}
	
	// ------------------------------------------------------------------------
	// 演示 5(前瞻对照): sealed + switch 模式匹配 —— 这是 Java 21 才定稿的能力
	// 版本沿革: 预览引入 JDK 17(JEP 406) → JDK 18 二预览(JEP 420)
	//          → JDK 19 三预览(JEP 427) → JDK 20 四预览(JEP 433) → 定稿 JDK 21(JEP 441);
	//          其中 record 解构模式为 JDK 19 预览(JEP 405) → JDK 20 二预览(JEP 432)
	//          → JDK 21 定稿(JEP 440)。
	// 17 的 switch 不能按类型分支, 本段在 17 上无法编译; 本项目以
	// release 25 编译, 所以能直接跑。同主题完整版见 v21/Java21SwitchRecordPatternsDemoTest。
	// 价值: process() 里那个"永远走不到"的 throw, 到这里被编译器彻底消灭 ——
	// sealed 封闭集合 + switch 穷尽性检查 = 新增事件类型会让所有分发点编译失败。
	// ------------------------------------------------------------------------
	
	@Test
	@DisplayName("前瞻对照: switch 模式匹配让 sealed 的穷尽性从'注释'变成'编译错误'")
	void sealedWithSwitchPatternMatching() {
		// 守卫 + 解构: 未过 MFA 的登录走风险分支(分支顺序即优先级, 守卫分支在前)
		Assertions.assertEquals("LOGIN-RISK:u-9527",
				processBySwitch(new LoginEvent("u-9527", "10.20.30.40", false)));
		Assertions.assertEquals("LOGIN:u-9527/OK",
				processBySwitch(new LoginEvent("u-9527", "10.20.30.40", true)));
		Assertions.assertEquals("ALERT:R-01/score=97",
				processBySwitch(new RiskAlertEvent("R-01", 97)));
		Assertions.assertEquals("TRANSFER:A1001->B2002",
				processBySwitch(new TransferEvent("A1001", "B2002", 888_00L)));
		
		// 【与 process() 的关键差异】
		//   1. 新增事件类型只需改 AuditEvent 的 permits, 这条 switch 立刻编译失败,
		//      而 process() 的 if-else 链编译器无法证明穷尽, 只能靠运行期 throw 兜底;
		//   2. 若 event 为 null 且没有 case null, switch 会抛 NPE(21 起可显式 case null,
		//      见 v21 演示)。
	}
	
	/**
	 * switch 表达式形态: 无 default, 由 sealed 保证穷尽性。
	 */
	private static String processBySwitch(AuditEvent event) {
		return switch (event) {
			case LoginEvent(String userId, String ip, boolean mfaPassed) when !mfaPassed -> "LOGIN-RISK:" + userId;
			case LoginEvent(String userId, String ip, boolean mfaPassed) -> "LOGIN:" + userId + "/OK";
			case RiskAlertEvent(String ruleId, int score) -> "ALERT:" + ruleId + "/score=" + score;
			case TransferEvent(String from, String to, long cents) -> "TRANSFER:" + from + "->" + to;
			// 无 default: AuditEvent 已被 sealed 封闭, 编译器可证明上面 4 个分支覆盖全部类型
		};
	}
	
	// ------------------------------------------------------------------------
	// 附注: 本文件各演示类可直接在 IDE 中作为 JUnit 5 运行。
	// 与后续版本的演进关系:
	//   - 17: 只能 instanceof 绑定, switch 里还不能对 sealed 做穷尽模式匹配(21 定稿)
	//   - 21: switch 模式匹配 + record 解构 → process() 可改写为演示 5 的 processBySwitch()
	//   - 22: 无用变量可写 _(见 v22)
	// ------------------------------------------------------------------------
}

// ==== sealed 三态: final / sealed / non-sealed(顶层定义, 与被测试类同包) ====
abstract sealed class PaymentChannel permits AlipayChannel, WechatChannel, OpenGatewayAdapter {
	abstract String channelCode();
}

/**
 * final: 叶子节点, 不可再扩展。
 */
final class AlipayChannel extends PaymentChannel {
	String channelCode() {
		return "ALIPAY";
	}
}

/**
 * sealed: 中间节点可以继续封闭地再分层(小程序/公众号)。
 * 省略 permits: 同一编译单元(同一个 .java 文件)内的直接子类会自动成为 permitted 子类,
 * 因此不必先列出尚未编写的类名, 编写顺序也不影响编译。
 */
sealed class WechatChannel extends PaymentChannel {
	String channelCode() {
		return "WECHAT";
	}
}

final class WechatMiniApp extends WechatChannel {
}

final class WechatOfficial extends WechatChannel {
}

/**
 * non-sealed: 显式"重新开放"继承 —— 常见于框架 SPI 层,
 * 例如开放平台适配器允许商户在自己工程里继续 extends, 这是三态设计的现实妥协点。
 */
non-sealed class OpenGatewayAdapter extends PaymentChannel {
	String channelCode() {
		return "OPEN";
	}
}

