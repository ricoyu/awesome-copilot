package com.awesomecopilot.jdk17to25.v22;

import com.awesomecopilot.jdk17to25.v22.Java22UnnamedVariablesDemoTest.AlarmEvent;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 无名变量/无名模式 `_` 精简版演示。
 * 版本沿革: 预览引入 JDK 21(JEP 443 "Unnamed Patterns and Variables", 仅一轮预览)
 *          → 定稿 JDK 22(JEP 456)。22 起无需 --enable-preview。
 */
public class UnamedTest {
	
	private static final List<AlarmEvent> ALARMS = List.of(
			new AlarmEvent("2221001:3", 1, new Java22UnnamedVariablesDemoTest.Endpoint("10.10.20.31", 49522, "办公网"),
					new Java22UnnamedVariablesDemoTest.Endpoint("203.0.113.77", 443, "DMZ"), "https", 1762999485123456L, "to_server",
					new Java22UnnamedVariablesDemoTest.Raw("16030100", 1480, "pcap/20261113/batch001.pcapng:1048576")),
			new AlarmEvent("2100876:7", 2, new Java22UnnamedVariablesDemoTest.Endpoint("10.10.31.8", 60114, "服务器区"),
					new Java22UnnamedVariablesDemoTest.Endpoint("198.51.100.9", 3389, "外联"), "tls", 1762999486000000L, "to_server",
					new Java22UnnamedVariablesDemoTest.Raw("16030101", 512, "pcap/20261113/batch001.pcapng:2097152")),
			new AlarmEvent("2221001:4", 1, new Java22UnnamedVariablesDemoTest.Endpoint("10.10.20.31", 51008, "办公网"),
					new Java22UnnamedVariablesDemoTest.Endpoint("203.0.113.90", 80, "DMZ"), "http", 1762999487330000L, "to_client",
					new Java22UnnamedVariablesDemoTest.Raw("47455420", 96, "pcap/20261113/batch001.pcapng:3145728")));
	
	@Test
	public void testUnamedLambda() {
		Map<String, Integer> riskScore = new LinkedHashMap<>(Map.of("2221001", 87, "2100876", 41, "2229999", 63));
		
		// BiFunction 要求 (key, value) 两个形参都要写, key 从不使用 -> `_`
		// 换 21 之前只能写 (k, s) 让 IDE 挂一个 unused 警告, 或改成 entrySet 手工迭代
		riskScore.replaceAll((_, v) -> {
			return v >= 60 ? 100 : 0;
		});
		
		// 同理: BiConsumer 双形参只消费 value
		List<Integer> escalated = new ArrayList<>();
		riskScore.forEach((_, v) -> escalated.add(v));
		assertEquals(3, escalated.size());
	}
	
	@Test
	@DisplayName("普通局部变量 `_`: 同作用域多处「只验格式、丢返回值」不再互撞名字")
	public void testIgnoreReturnValue() {
		for (AlarmEvent alarm : ALARMS) {
			String[] parts = alarm.signatureId().split(":");
			int _ = Integer.parseInt(parts[0]); //如果不给我变量赋值, 这边会有个warning Result of 'Integer.parseInt()' is ignored
			int _ = Integer.parseInt(parts[1]);
		}
	}
	
	/**
	 * 就是catch块里面不需要用到异常对象, 不需要在这里打log的情况
	 */
	@Test
	@DisplayName("catch 无名异常: 降级分支只需要「失败」这个事实, 拿不到异常对象也就无法误重抛")
	public void testUnnamedException() {
		// 上游混发: 多数是微秒时间戳, 偶发漏出 ISO 串或空值; 单条脏数据不能整批 ES bulk 失败
		List<String> rawTimestamps = List.of("1762999485123456", "2026-11-13T02:14:45Z", "");
		List<Long> timestamps = new ArrayList<>();
		int dirtyCount = 0;
		
		for (String raw : rawTimestamps) {
			try {
				timestamps.add(Long.parseLong(raw));
			} catch (NumberFormatException _) {
				// 要带原始串打日志用 raw 就够了, 异常对象本身没有价值 —— 这正是 `_` 诚实的地方;
				// 真需要 getMessage/堆栈定位时才保留具名 e
				dirtyCount++;
			}
		}
		
		Assertions.assertEquals(2, dirtyCount);
	}
	
	@Test
	public void testUnnamedTryWithResources() {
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

	@Test
	public void testUnnamedEnhancedFor() {
		int[] nexted = {0};
		Iterator<String> blocks = new Iterator<>() {
			private int cursor;

			@Override
			public boolean hasNext() {
				return cursor < 3;
			}

			@Override
			public String next() {
				if (!hasNext()) {
					throw new NoSuchElementException();
				}
				nexted[0]++;
				return "idb-" + cursor++;
			}
		};
		Iterable<String> once = () -> blocks;

		int n = 0;
		for (var _ : once) {   // 循环体只要条数, 元素一次都不引用
			n++;
		}
		assertEquals(3, n);
		assertEquals(3, nexted[0]);

		// 游标已被抽干: 再迭代一遍是 0, 所以这里既不能 size() 也不能重取
		int m = 0;
		for (var _ : once) {
			m++;
		}
		assertEquals(0, m);
	}

	@Test
	public void testUnnamedInSwitchBranch() {
		for (AlarmEvent alarm : ALARMS) {
			String label = switch (alarm.priority()) {
				case 1 -> {
					var _ = "分支需要额外语句才包 { }, 这个中间值不参与 yield";
					yield "HIGH";
				}
				case 2 -> {
					var _ = 2;   // 与上一个分支的 `_` 不冲突
					yield "MEDIUM";
				}
				default -> "LOW";
			};
			Assertions.assertNotNull(label);
		}
	}

	@Test
	public void testTwoUnnamedResourcesInOneTry() throws Exception {
		// 具名资源同 try 撞名会编译失败, 两个 `var _` 不会
		try (var _ = new java.io.ByteArrayInputStream(new byte[1]);
		     var _ = new java.io.ByteArrayInputStream(new byte[1])) {
		}
	}
}
