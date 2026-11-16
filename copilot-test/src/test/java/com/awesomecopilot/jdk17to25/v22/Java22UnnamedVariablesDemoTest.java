package com.awesomecopilot.jdk17to25.v22;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ============================================================================
 * 【Java 22 (2024-03)】JEP 456 Unnamed Variables and Patterns 最终定稿
 * ============================================================================
 * 版本沿革: 预览引入 JDK 21(JEP 443 "Unnamed Patterns and Variables", 仅一轮预览)
 *          → 定稿 JDK 22(JEP 456)。本类所有 `_` 用法在 22 起无需 --enable-preview。
 * <p>
 * 业务载体: EVE/Suricata 告警落库链路(NTA 日常代码)
 * 抓包导出的告警 JSON --Jackson--> List<AlarmEvent> --高危筛选--> 批量写 ES
 * DTO 组件固定 8 个且两两嵌套, 一轮处理真正消费的只有 3~4 个 —— 这就是 `_` 的
 * 主场: 语法上写清"该组件被有意忽略", 而不是编 tmp/__1/e2/ignored 这类占位名。
 * <p>
 * 七个落点(demo 逐条覆盖, 每条都是能直接抄进业务的写法; 1~5 高频, 6~7 低频但真实存在):
 * 1. record 解构:          case AlarmEvent(String sig, int priority,
 * Endpoint(String srcIp, int _, String _), ...)
 * 2. lambda 形参:          riskScore.replaceAll((_, s) -> ...)   // BiFunction 形参个数固定, 只用一个
 * 3. 普通局部变量:         var _ = Integer.parseInt(sid); var _ = Integer.parseInt(rev);
 * // 同作用域可重复声明 —— 占位名做不到的事
 * 4. catch:                catch (NumberFormatException _) { 兜底 + 脏数据计数 }
 * 5. try-with-resources:   try (var _ = MDC.putCloseable("traceId", id))  // 只借 close() 还原上下文
 * 6. 增强 for 变量:        for (var _ : cursor) batch++;         // 游标/流式 Iterable 只能逐个取, 拿不到总数
 * 7. switch 分支块内变量:  case N -> { var _ = ...; yield x; }    // 分支需要额外语句时的占位
 * <p>
 * 为什么不是"新语法炫技":
 * - `_` 不引入名字, 所以同一作用域声明多次互不冲突, 也不必为避开重名去编 revIgnored/rev2
 * - 引用 `_` 是编译错误: "误用已 close 的资源""误把旧 catch 变量再抛出去"这类事故被前移到编译期挡掉
 * - 评审规则可机械化落地: 具名而未使用的局部变量一律打回, 要丢弃就写 `_`
 * <p>
 * 边界(本机 javac 25.0.5 --release 22 逐位实测, 非文档转述):
 * - 合法: 局部变量 / 增强 for 变量 / try-with-resources 资源 / catch 形参 /
 * lambda 形参 / 解构模式组件位(同一模式内可出现多个 `_`) / switch 箭头分支块内变量
 * - 非法(编译期 错误: 此处不允许使用下划线): 方法形参 int _ / 字段 static int _ /
 * 对 `_` 赋值或读取(println(_)) —— 赋值与读取两条报错文案完全相同, 实测均在声明之后的引用处报出
 * - 同一 try 内两个资源位都写 `var _` 不冲突(与具名资源的撞名规则不同);
 *   外层块的 `_` 与 switch 分支内的 `_` 也不冲突
 * - 版本门槛实测文案: --release 21 下 for (var _ : xs) 与 try (var _ = ...) 均报
 *   错误: -source 21 中不支持 未命名变量 (请使用 -source 22 或更高版本以启用 未命名变量)
 * - 解构模式只面向 record: Map.Entry 等 JDK 类型至今不是 record, 无法解构
 * - 增强 for 的 `for (var _ : xs)` 只在"元素取不出第二遍"时才有价值: 游标型 Iterable
 *   (每次 next() 消费一条)拿不到 size, 只能迭代计数; List/Set 有 size(), 用 `_` 反而绕
 * ============================================================================
 */
@DisplayName("Java 22: 无名变量与无名模式 `_` —— EVE 告警落库")
public class Java22UnnamedVariablesDemoTest {
	
	/**
	 * 告警 DTO: 8 组件固定(字段数由上游 JSON 决定, 不会为业务裁剪), 落库只消费 sig/priority/src.ip/dst.ip/appProto
	 */
	record AlarmEvent(String signatureId, int priority, Endpoint src, Endpoint dst,
	                  String appProto, long timestampMicros, String direction, Raw pcapRef) {
	}
	
	record Endpoint(String ip, int port, String zone) {
	}
	
	record Raw(String hexHead, int capturedBytes, String spillFile) {
	}
	
	private static final List<AlarmEvent> ALARMS = List.of(
			new AlarmEvent("2221001:3", 1, new Endpoint("10.10.20.31", 49522, "办公网"),
					new Endpoint("203.0.113.77", 443, "DMZ"), "https", 1762999485123456L, "to_server",
					new Raw("16030100", 1480, "pcap/20261113/batch001.pcapng:1048576")),
			new AlarmEvent("2100876:7", 2, new Endpoint("10.10.31.8", 60114, "服务器区"),
					new Endpoint("198.51.100.9", 3389, "外联"), "tls", 1762999486000000L, "to_server",
					new Raw("16030101", 512, "pcap/20261113/batch001.pcapng:2097152")),
			new AlarmEvent("2221001:4", 1, new Endpoint("10.10.20.31", 51008, "办公网"),
					new Endpoint("203.0.113.90", 80, "DMZ"), "http", 1762999487330000L, "to_client",
					new Raw("47455420", 96, "pcap/20261113/batch001.pcapng:3145728")));
	
	// ------------------------------------------------------------------------
	@Test
	@DisplayName("解构: 8 组件只命名要用的 4 个, 其余写 `_`(含嵌套 Endpoint 的组件位)")
	void buildIndexDocForHighPriorityAlarms() {
		List<String> docs = new ArrayList<>();
		
		for (AlarmEvent alarm : ALARMS) {
			// 4 个端口/区域/抓包引用对建索引没用, 但它们占了组件位置, 不写出来就编译不过 ——
			// 21 的等价写法要在这里编出 sport/szone/dport/dzone/dir/ts/raw 七个再也不会引用的名字
			String doc = switch (alarm) {
				case AlarmEvent(
						String sig, int priority,
						Endpoint(String srcIp, int _, String _),
						Endpoint(String dstIp, int _, String _),
						String proto, long _, String _, Raw _
				)
						when priority == 1 -> sig + "|" + srcIp + "->" + dstIp + "/" + proto;
				default -> null;
			};
			if (doc != null) {
				docs.add(doc);
			}
		}
		
		Assertions.assertEquals(2, docs.size());
		Assertions.assertEquals("2221001:3|10.10.20.31->203.0.113.77/https", docs.get(0));
		// 低危那条(2100876:7)没进 docs —— 解构里的 `_` 就是"我们看过且确认不需要"的证据
		Assertions.assertFalse(docs.stream().anyMatch(d -> d.startsWith("2100876")));
	}
	
	// ------------------------------------------------------------------------
	@Test
	@DisplayName("lambda 形参 `_`: 函数式接口形参个数固定, 只用其中一个")
	void normalizeRiskScoresByThreshold() {
		Map<String, Integer> riskScore = new LinkedHashMap<>(
				Map.of("2221001", 87, "2100876", 41, "2229999", 63));
		
		// BiFunction 要求 (key, value) 两个形参都要写, key 从不使用 -> `_`
		// 换 21 之前只能写 (k, s) 让 IDE 挂一个 unused 警告, 或改成 entrySet 手工迭代
		riskScore.replaceAll((_, score) -> score >= 60 ? 100 : 0);
		
		Assertions.assertEquals(Map.of("2221001", 100, "2100876", 0, "2229999", 100), riskScore);
		
		// 同理: BiConsumer 双形参只消费 value
		List<Integer> escalated = new ArrayList<>();
		riskScore.forEach((_, score) -> {
			if (score == 100) {
				escalated.add(score);
			}
		});
		Assertions.assertEquals(2, escalated.size());
	}
	
	// ------------------------------------------------------------------------
	@Test
	@DisplayName("普通局部变量 `_`: 同作用域多处「只验格式、丢返回值」不再互撞名字")
	void validateSignatureIdWithoutNaming() {
		List<String> legal = new ArrayList<>();
		for (AlarmEvent alarm : ALARMS) {
			String[] parts = alarm.signatureId().split(":");      // 上游约定 "sid:rev", 如 "2221001:3"
			var _ = Integer.parseInt(parts[0]);                    // sid: 能解析即合法, 解析结果不参与任何计算
			var _ = Integer.parseInt(parts[1]);                    // rev: 同上 —— 同作用域第二个 `_`, 不冲突
			legal.add(alarm.signatureId());
		}
		Assertions.assertEquals(3, legal.size());
	}
	
	// ------------------------------------------------------------------------
	@Test
	@DisplayName("catch 无名异常: 降级分支只需要「失败」这个事实, 拿不到异常对象也就无法误重抛")
	void parseTimestampWithFallback() {
		// 上游混发: 多数是微秒时间戳, 偶发漏出 ISO 串或空值; 单条脏数据不能整批 ES bulk 失败
		List<String> rawTimestamps = List.of("1762999485123456", "2026-11-13T02:14:45Z", "");
		long floorMicros = 1762999485000000L;
		List<Long> timestamps = new ArrayList<>();
		int dirtyCount = 0;
		
		for (String raw : rawTimestamps) {
			try {
				timestamps.add(Long.parseLong(raw));
			} catch (NumberFormatException _) {
				// 要带原始串打日志用 raw 就够了, 异常对象本身没有价值 —— 这正是 `_` 诚实的地方;
				// 真需要 getMessage/堆栈定位时才保留具名 e
				timestamps.add(floorMicros);
				dirtyCount++;
			}
		}
		
		Assertions.assertEquals(List.of(1762999485123456L, floorMicros, floorMicros), timestamps);
		Assertions.assertEquals(2, dirtyCount);
	}
	
	// ------------------------------------------------------------------------
	@Test
	@DisplayName("try-with-resources `_`: 只借 close() 还原 MDC, 句柄零价值且语法上不可能被误用")
	void indexBatchWithTraceId() {
		/*
		 * `_` 换来了什么(javac --release 22 + slf4j 2.0.17 + logback 1.5.25 实测):
		 * 1. 资源位只有 close() 的副作用有价值 —— MDCCloseable 的 close() 仅一条 MDC.remove(key),
		 *    key 字段无 getter、构造器 private, 句柄本身零信息量;具名 ignored 只会挂 unused 警告、招评审噪音。
		 * 2. 引用 `_` 直接编译报错, 误用前移到编译期;具名句柄则块内手动 close()、外传、赋字段三种写法
		 *    全都编得过, 表现为并发批量下偶发缺 traceId 且几乎不可复现。
		 * 3. `_` 不引入名字, 同一 try 可并列多个资源互不冲突, 与具名资源混写亦可。
		 * 4. 版本门槛 --release 22+(21 仅 JEP 443 预览); 模块回退 21 需还原具名 ignored。
		 * <p>
		 * 另外两个与 `_` 无关的坑:
		 * - close() 是 remove 不是"还原上一层", 同 key 嵌套 putCloseable 时内层退出会抹掉外层值;
		 * - 末尾 assertNull 断的是"退出块即已 remove"; classpath 缺 logback 时 SLF4J 退化 NOP
		 *   静默吞掉所有 put, 会误报 was: <null>, 走 mvn test 不会踩到。
		 */
		List<String> indexed = new ArrayList<>();
		try (var _ = MDC.putCloseable("traceId", "eve-batch-001")) { // 如果给一个变量, 这里会有warning Variable 'closed' is never used
			// 块内自始至终不需要这个 Scope 句柄, 但 logback pattern 里的 %X{traceId} 全靠它生效
			for (AlarmEvent alarm : ALARMS) {
				indexed.add(alarm.signatureId());
			}
			Assertions.assertEquals("eve-batch-001", MDC.get("traceId"));
		}
		// 17 惯用法要写 try (MDC.CloseableAdapter ignored = ...) —— "ignored" 这个名字本身就是评审噪音
		Assertions.assertNull(MDC.get("traceId"));
		Assertions.assertEquals(3, indexed.size());
	}

	// ------------------------------------------------------------------------
	@Test
	@DisplayName("增强 for 形参 `_`: 游标型 Iterable 只能逐条 next(), 取不到 size 就只能迭代计数")
	void countPcapSegmentsFromCursor() {
		/*
		 * 业务原型: 读 pcapng 的自定义块流。上游给的是"每次 next() 就消费一条"的游标,
		 * 没有 size(), 元素也取不出第二遍 —— 循环体只要"走过多少条"这个数,
		 * 块对象本身一次都不引用 -> `_`。
		 * 具名写法要么编 seg/block/discard 一个永不引用的名字, 要么退化成手写 while (it.hasNext()) it.next()。
		 */
		int[] consumed = {0};
		Iterator<String> pcapBlocks = new Iterator<>() {
			private int cursor;

			@Override
			public boolean hasNext() {
				return cursor < BLOCK_COUNT;
			}

			@Override
			public String next() {
				if (!hasNext()) {
					throw new java.util.NoSuchElementException();
				}
				consumed[0]++;                    // 记录"这一条确实被消费掉了"
				return "idb-" + cursor++;
			}
		};
		// 同一个 Iterable 实例复用同一个游标: 遍历一次就把源头抽干
		Iterable<String> stream = () -> pcapBlocks;

		int batches = 0;
		for (var _ : stream) {
			batches++;
		}
		Assertions.assertEquals(BLOCK_COUNT, batches);
		Assertions.assertEquals(BLOCK_COUNT, consumed[0]);

		// 对照组: 游标已空, 再迭代一遍拿到 0 —— 这就是"不能改用 xs.size()、也不能重取"的证据
		int again = 0;
		for (var _ : stream) {
			again++;
		}
		Assertions.assertEquals(0, again);
		Assertions.assertEquals(BLOCK_COUNT, consumed[0]);
	}

	private static final int BLOCK_COUNT = 3;

	// ------------------------------------------------------------------------
	@Test
	@DisplayName("switch 分支块内 `_`: 分支需要额外语句才能 yield 时, 占位不占名")
	void describePriorityWithoutNamingTemp() {
		// 箭头分支要写多条语句才必须包 { }，包了 { } 就常需要一个"只在本分支有意义"的中间值。
		// 该值不参与 yield 计算时，具名写法必然挂 unused 警告；`_` 让评审一眼看出是刻意的占位。
		List<String> labels = new ArrayList<>();
		for (AlarmEvent alarm : ALARMS) {
			labels.add(switch (alarm.priority()) {
				case 1 -> {
					var _ = "priority=1 走高危通道, 这里只是留下分支说明";
					yield "HIGH|" + alarm.signatureId();
				}
				case 2 -> {
					var _ = 2;                     // 与上一个分支的 `_` 互不相干, 不冲突
					yield "MEDIUM|" + alarm.signatureId();
				}
				default -> "LOW|" + alarm.signatureId();
			});
		}
		Assertions.assertEquals(List.of(
				"HIGH|2221001:3", "MEDIUM|2100876:7", "HIGH|2221001:4"), labels);
	}

	/*
	 * ------------------------------------------------------------------------
	 * 同版本其他定稿(配套 demo):
	 *   JEP 454 Foreign-Function & Memory API 定稿 → v22/Java22ForeignMemoryDemoTest
	 *   JEP 458 Launch Multi-File Source-Code Programs: `java Main.java` 直接跑多文件
	 *         源码(工具脚本/一次性数据订正不再需要先 javac; CI 里一行就能跑胶水代码),
	 *         属启动器工具能力, 无新语言语法, 不单独建文件。
	 *   JEP 430 Region-to-Region Copying in G1(纯 GC 内部优化, 代码无感)
	 * ------------------------------------------------------------------------
	 */
	
	@Test
	public void testUnamedVariables() {
		var _ = 1;
		var _ = "hello world";
		var _ = new int[]{1, 2, 3};
		var _ = new String[]{"hello", "world"};
	}
}
