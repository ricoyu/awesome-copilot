package com.awesomecopilot.jdk9to17.v9;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.StringReader;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.concurrent.SubmissionPublisher;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.*;

/**
 * ============================================================================
 * 【JDK 9 核心语言与 API 增强】JEP 213/254/261 —— JDK 9(2017-09, 非 LTS)
 * ============================================================================
 * 版本沿革: JDK 9 一次纳入语言微调(JEP 213: 接口私有方法/匿名类钻石/effectively final)、
 * 模块系统(JEP 261)、紧凑字符串(JEP 254), 以及集合/Stream/Optional/CompletableFuture/Flow
 * 等 API 补充。以下能力在 JDK 25 上全部定稿, 本类用例无需 --enable-preview。
 * <p>
 * 一、是什么
 * JDK 9 的改动大多落在"造对象与传数据"的样板上: List/Set/Map.of 一行造不可变集合,
 * 接口里可以写 private 方法复用 default 逻辑, CompletableFuture 自带超时算子,
 * java.util.concurrent.Flow 把 reactive-streams 规范接口内置进 JDK。
 * <p>
 * 二、作用
 * 1. 不可变集合工厂: 替代 Collections.unmodifiableList(Arrays.asList(...)) 双层包装;
 * 2. Stream takeWhile/dropWhile: 对有序流做前缀短路扫描, 不必全量处理再截断;
 * 3. Optional.or / ifPresentOrElse / stream: 消掉嵌套 isPresent 判断, 能接入流管道;
 * 4. CompletableFuture.orTimeout / completeOnTimeout: 给远程调用统一的超时与默认值语义;
 * 5. VarHandle: 用公开、类型安全的字段级原子操作替代 sun.misc.Unsafe 的私有入口。
 * <p>
 * 三、典型生产场景(本类逐条覆盖)
 * 场景 1/2/3  接口私有方法拆 default 逻辑, 匿名类钻石省去类型实参, try-with-resources 引用已赋值变量;
 * 场景 4/5    不可变集合工厂(null/重复/改不动三组边界), Stream 新算子(takeWhile/dropWhile/iterate/ofNullable);
 * 场景 6/7    Optional.or 多级数据源回退, Objects.requireNonNullElse(Get) 空值给默认且惰性构造;
 * 场景 8      CompletableFuture 超时族: orTimeout/completeOnTimeout/completeAsync/delayedExecutor;
 * 场景 9      Flow 最小发布订阅: SubmissionPublisher 直连执行器推订单事件, 断言不依赖时序;
 * 场景 10/11  ProcessHandle 取本进程 pid 与可执行文件路径, StackWalker 取调用者类名与方法名;
 * 场景 12/13  VarHandle 字段原子读改写, InputStream readAllBytes/transferTo/nullInputStream;
 * 场景 14     JPMS 模块归属: 平台类在具名模块, classpath 上的本测试类在 unnamed module。
 * <p>
 * 四、使用边界与坑
 * - List/Set/Map.of 与 copyOf 都拒绝 null 元素, 修改操作抛 UnsupportedOperationException;
 * - 可变参数版 Set.of 对重复元素直接报错, 与 HashSet.add 的返回值语义不同;
 * - 紧凑字符串(JEP 254)是 String 内部 char[] 换 byte[]+coder 的实现层改动, Latin-1
 * 字符串约占一半内存, API 无变化, 因此本类不给它写断言;
 * - 模块系统: src/main/java 放 module-info.java 声明 requires/exports 才是具名模块,
 * classpath 代码属 unnamed module; 运行期补模块用 --add-modules 模块名。
 * ============================================================================
 */
@DisplayName("JDK 9: 核心语言与 API 增强 —— 生产场景用例")
public class Java9CoreApiDemoTest {
	
	// ------------------------------------------------------------------------
	// 场景 1 领域模型: 优惠券可用性规则
	// private 方法(含 private static)让接口默认实现可以拆分逻辑, helper 不出现在实现方视野里。
	// ------------------------------------------------------------------------
	
	interface CouponRule {
		List<String> BLOCKED_TAGS = List.of("expired", "frozen");
		
		default boolean usable(String tag) {
			return present(tag) && !blocked(tag);
		}
		
		private static boolean present(String tag) {
			return tag != null && !tag.trim().isEmpty();
		}
		
		private boolean blocked(String tag) {
			return BLOCKED_TAGS.contains(tag);
		}
	}
	
	abstract static class LocalCache<K, V> {
		abstract V load(K key);
		
		V get(K key) {
			return load(key);
		}
	}
	
	static final class MutableCounter {
		int count;
	}
	
	private static final VarHandle COUNT_HANDLE;
	
	static {
		try {
			COUNT_HANDLE = MethodHandles.lookup().findVarHandle(MutableCounter.class, "count", int.class);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}
	
	@Test
	@DisplayName("场景1: 接口私有方法 —— default 逻辑拆分, helper 对实现方不可见(JDK 9, JEP 213)")
	void interfacePrivateMethods() {
		CouponRule rule = new CouponRule() {
		};
		assertThat(rule.usable("newbie")).isTrue();
		assertThat(rule.usable("expired")).isFalse();     // private blocked() 命中黑名单
		assertThat(rule.usable("  ")).isFalse();          // private static present() 拦截空白
		assertThat(rule.usable(null)).isFalse();
	}
	
	/*abstract static class LocalCache<K, V> {
		abstract V load(K key);
		
		V get(K key) {
			return load(key);
		}
	}*/
	
	@Test
	@DisplayName("场景2: 匿名类钻石 <> —— 泛型父类不再重复写类型实参(JDK 9, JEP 213)")
	void anonymousClassDiamond() {
		// JDK 9 之前必须写 new LocalCache<String, String>() { ... }; 钻石由目标类型推断
		LocalCache<String, String> cache = new LocalCache<>() {
			@Override
			String load(String key) {
				return "v-" + key;
			}
		};
		assertThat(cache.get("k1")).isEqualTo("v-k1");
	}
	
	@Test
	@DisplayName("场景3: try-with-resources 接受 effectively final 变量(JDK 9, JEP 213)")
	void tryWithResourcesEffectivelyFinal() throws Exception {
		// JDK 9 之前资源只能在 try(...) 括号里现场声明; 现在已赋值且不再改的变量可直接引用
		BufferedReader reader = new BufferedReader(new StringReader("x\ny"));
		try (reader) {
			assertThat(reader.readLine()).isEqualTo("x");
			assertThat(reader.readLine()).isEqualTo("y");
		}
	}
	
	@Test
	@DisplayName("场景4: List/Set/Map.of 不可变工厂 —— 改不动、不许 null、不许重复三组边界")
	void immutableCollectionFactories() {
		assertThat(List.of(1, 2, 3)).containsExactly(1, 2, 3);
		assertThat(Set.of("a", "b")).containsExactlyInAnyOrder("a", "b");
		assertThat(Map.ofEntries(Map.entry("region", "hz"), Map.entry("level", "3")))
				.containsEntry("region", "hz")
				.containsEntry("level", "3");
		// 坑 1: 不可变, 修改操作直接抛 UnsupportedOperationException
		assertThatThrownBy(() -> List.of(1, 2).add(3)).isInstanceOf(UnsupportedOperationException.class);
		// 坑 2: 拒绝 null 元素, 与可含 null 的 Arrays.asList 行为不同, 迁移时要留意
		assertThatThrownBy(() -> List.of("a", null)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> Map.of("k", null)).isInstanceOf(NullPointerException.class);
		// 坑 3: 可变参数版 Set.of 遇到重复元素当场抛错, 不像 HashSet 那样默默去重
		assertThatThrownBy(() -> Set.of("a", "b", "a")).isInstanceOf(IllegalArgumentException.class);
	}
	
	@Test
	@DisplayName("场景5: Stream takeWhile/dropWhile/iterate/ofNullable —— 前缀短路扫描")
	void streamNewOperators() {
		List<Integer> scores = List.of(90, 80, 55, 40, 95);
		// takeWhile 从头部扫到第一个不满足就停: 尾部的 95 不会被捞回来, 它依赖顺序
		assertThat(scores.stream().takeWhile(s -> s >= 60).toList()).containsExactly(90, 80);
		// dropWhile 丢弃满足条件的前缀, 常用于跳过报文头行
		assertThat(scores.stream().dropWhile(s -> s >= 60).toList()).containsExactly(55, 40, 95);
		// 三参 iterate 自带终止条件, 不怕 limit 忘了写导致无限流; 两参版仍是 JDK 8 旧 API
		assertThat(Stream.iterate(1, i -> i < 16, i -> i * 2).toList()).containsExactly(1, 2, 4, 8);
		// ofNullable: 在 flatMap 里安全摊平可空元素, 不必先 filter(Objects::nonNull)
		assertThat(Stream.ofNullable(null).count()).isZero();
		assertThat(Stream.ofNullable("v").toList()).containsExactly("v");
	}
	
	@Test
	@DisplayName("场景6: Optional.or / ifPresentOrElse / stream —— 少写嵌套判断")
	void optionalNewMethods() {
		Optional<String> none = Optional.empty();
		// or: 区域配置缺失时再查一层备用配置, 替代 if(!x.isPresent()) x = 备用
		assertThat(none.or(() -> Optional.of("fallback-region")).orElse("?")).isEqualTo("fallback-region");
		StringBuilder log = new StringBuilder();
		Optional.of("v").ifPresentOrElse(s -> log.append("present:").append(s), () -> log.append("absent"));
		none.ifPresentOrElse(s -> log.append("?"), () -> log.append("|absent"));
		assertThat(log).hasToString("present:v|absent");
		// stream(): 空 Optional 摊平成 0 个元素, 非空摊平成 1 个, 可直接进 flatMap 管道
		assertThat(Optional.of("a").stream().count()).isEqualTo(1);
		assertThat(none.stream().count()).isZero();
	}
	
	@Test
	@DisplayName("场景7: Objects.requireNonNullElse(Get) —— 值为空时给默认, Get 版惰性构造")
	void objectsRequireNonNullElseVariants() {
		assertThat(Objects.requireNonNullElse("parsed", "fallback")).isEqualTo("parsed");
		assertThat(Objects.requireNonNullElse(null, "fallback")).isEqualTo("fallback");
		AtomicBoolean supplierInvoked = new AtomicBoolean();
		String result = Objects.requireNonNullElseGet("x", () -> {
			supplierInvoked.set(true);
			return "expensive-default";
		});
		assertThat(result).isEqualTo("x");
		assertThat(supplierInvoked).isFalse(); // 值非 null 时 supplier 一次都不执行
	}
	
	@Test
	@DisplayName("场景8: CompletableFuture orTimeout/completeOnTimeout/completeAsync/delayedExecutor")
	void completableFutureTimeoutApis() {
		CompletableFuture<String> hanging = new CompletableFuture<>();
		hanging.orTimeout(30, TimeUnit.MILLISECONDS); // 到期自动以 TimeoutException 终止
		assertThatExceptionOfType(CompletionException.class)
				.isThrownBy(hanging::join)
				.withCauseInstanceOf(TimeoutException.class);
		// 坑: completeOnTimeout 返回 this 而不是值, 默认值要从 future 上再取
		CompletableFuture<String> guarded = new CompletableFuture<>();
		assertThat(guarded.completeOnTimeout("empty-page", 30, TimeUnit.MILLISECONDS)).isSameAs(guarded);
		assertThat(guarded.join()).isEqualTo("empty-page");
		assertThat(new CompletableFuture<Integer>().completeAsync(() -> 7).join()).isEqualTo(7);
		String delayed = CompletableFuture
				.supplyAsync(() -> "slow-sql", CompletableFuture.delayedExecutor(30, TimeUnit.MILLISECONDS))
				.join();
		assertThat(delayed).isEqualTo("slow-sql");
	}
	
	@Test
	@DisplayName("场景9: Flow 最小发布订阅 —— SubmissionPublisher 推订单事件, 结果确定可断言")
	void flowMinimalPubSub() throws Exception {
		List<String> received = new CopyOnWriteArrayList<>();
		CountDownLatch completed = new CountDownLatch(1);
		// Runnable::run 让投递在 submit 调用线程内同步完成, 测试因此不依赖时序; 生产默认用独立执行器
		SubmissionPublisher<String> publisher = new SubmissionPublisher<>(Runnable::run, Flow.defaultBufferSize());
		try {
			publisher.subscribe(new Flow.Subscriber<>() {
				private Flow.Subscription subscription;
				
				@Override
				public void onSubscribe(Flow.Subscription s) {
					this.subscription = s;
					s.request(Long.MAX_VALUE);
				}
				
				@Override
				public void onNext(String item) {
					received.add(item);
				}
				
				@Override
				public void onError(Throwable throwable) {
					completed.countDown();
				}
				
				@Override
				public void onComplete() {
					completed.countDown();
				}
			});
			publisher.submit("order-1");
			publisher.submit("order-2");
			// 主动 close 才会触发 onComplete; 该方法幂等, finally 里重复调用无害
			publisher.close();
			assertThat(completed.await(2, TimeUnit.SECONDS)).isTrue();
		} finally {
			publisher.close();
		}
		assertThat(received).containsExactly("order-1", "order-2");
	}
	
	@Test
	@DisplayName("场景10: ProcessHandle —— 本进程 pid/存活/可执行文件路径, 替代解析 RuntimeMXBean")
	void processHandleSelfInspection() {
		ProcessHandle self = ProcessHandle.current();
		assertThat(self.pid()).isPositive();      // pid() 返回 long, 摆脱旧 int 假设
		assertThat(self.isAlive()).isTrue();
		assertThat(self.info().command()).isPresent();
		// Windows 下是 ...\bin\java.exe, Linux 下是 .../bin/java, 共同点是包含 java
		assertThat(self.info().command().orElseThrow().toLowerCase(Locale.ROOT)).contains("java");
	}
	
	@Test
	@DisplayName("场景11: StackWalker —— 取调用者类名与方法名, 不构造异常对象")
	void stackWalkerCallerFrames() {
		// 旧写法 new Throwable().getStackTrace() 会把整栈物化成对象; StackWalker 按帧惰性遍历
		assertThat(describeCallerFrame()).isEqualTo("Java9CoreApiDemoTest#stackWalkerCallerFrames");
	}
	
	/**
	 * 由测试方法直接调用, skip(1) 跳过自身帧后, 栈顶即调用者, 结果与运行环境无关。
	 */
	private String describeCallerFrame() {
		return StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE)
				.walk(frames -> frames.skip(1).findFirst()
						.map(f -> f.getDeclaringClass().getSimpleName() + "#" + f.getMethodName())
						.orElse("NONE"));
	}
	
	@Test
	@DisplayName("场景12: VarHandle —— 实例字段的原子读改写, Unsafe 的公开替代(JDK 9)")
	void varHandleFieldReadModifyWrite() {
		MutableCounter counter = new MutableCounter();
		COUNT_HANDLE.set(counter, 10);
		assertThat((Integer) COUNT_HANDLE.getAndAdd(counter, 1)).isEqualTo(10); // 返回旧值
		assertThat((Integer) COUNT_HANDLE.get(counter)).isEqualTo(11);
		assertThat(COUNT_HANDLE.compareAndSet(counter, 11, 20)).isTrue();
		assertThat(COUNT_HANDLE.compareAndSet(counter, 999, 0)).isFalse();      // 期望值不符则放弃
		assertThat((Integer) COUNT_HANDLE.getAndAdd(counter, 5)).isEqualTo(20);
		assertThat((Integer) COUNT_HANDLE.get(counter)).isEqualTo(25);
	}
	
	@Test
	@DisplayName("场景13: InputStream readAllBytes/transferTo/nullInputStream —— 不再手写缓冲循环")
	void inputStreamNewMethods() throws Exception {
		byte[] raw = "hello".getBytes(StandardCharsets.UTF_8);
		assertThat(new String(new ByteArrayInputStream(raw).readAllBytes(), StandardCharsets.UTF_8))
				.isEqualTo("hello");
		ByteArrayOutputStream sink = new ByteArrayOutputStream();
		new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8)).transferTo(sink);
		assertThat(sink.toString(StandardCharsets.UTF_8)).isEqualTo("abc");
		// null 对象流: 空响应体场景不必现场 new 一个空数组包装
		assertThat(InputStream.nullInputStream().read()).isEqualTo(-1);
	}
	
	@Test
	@DisplayName("场景14: JPMS 模块归属 —— 平台类在 java.base, classpath 代码在 unnamed module")
	void jpmsModuleAttribution() {
		// 平台类来自具名模块; 本测试走 classpath(surefire), 属 unnamed module, getName() 为 null
		assertThat(String.class.getModule().isNamed()).isTrue();
		assertThat(String.class.getModule().getName()).isEqualTo("java.base");
		assertThat(getClass().getModule().isNamed()).isFalse();
		assertThat(getClass().getModule().getName()).isNull();
	}
}
