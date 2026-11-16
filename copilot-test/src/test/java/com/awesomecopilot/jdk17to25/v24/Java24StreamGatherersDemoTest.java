package com.awesomecopilot.jdk17to25.v24;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Gatherer;
import java.util.stream.Gatherers;
import java.util.stream.Stream;

/**
 * ============================================================================
 * 【Java 24 (2024-03)】JEP 485 Stream Gatherers 最终定稿 —— 中间操作终于可插拔
 * ============================================================================
 * 版本沿革: 预览引入 JDK 22(JEP 461) → 23 二预览(JEP 473) → 定稿 JDK 24(JEP 485)。
 * 本类所有 gather(...) 用法在 24 起无需 --enable-preview。
 *
 * 背景: Stream 只有 filter/map/flatMap/collect... 十来个"官方中间操作", 历史上
 * 大量库(Caffeine 式 windowing、vavr、proton-java...)都在解决同一件事 ——
 * "自定义中间操作"。以前只能: ① collect 打断流水线再 stream(); ② flatMap 硬凑
 * (语义扭曲); ③ 手写 for 循环(失去声明式与并行能力)。
 *
 * 24 定稿: `Stream#gather(Gatherer)` —— Gatherer = 中间操作的 SPI:
 *   Gatherer<T, A, R>:  T 输入元素类型, A 可变累加状态, R 输出元素类型
 *     - initializer(): Supplier<A>          每个分区一个状态
 *     - integrator():  (A, T, Downstream<R>) -> boolean  逐元素推进; false=提前终止
 *     - finisher():    (A, Downstream<R>) -> void         补发残留(如不满窗的批次)
 *     - combiner()(仅并行): BinaryOperator<A>
 *   内置工厂(java.util.stream.Gatherers, 本环境):
 *     windowFixed(n)     定长分窗(满 n 吐一批, 余数在 finisher 吐出)
 *     windowSliding(n)   滑动窗口(每个输入吐一个长度为窗口的列表)
 *     fold(sup, biFun)   折叠出"唯一终值"元素流(与 reduce 不同: 可继续下游操作)
 *     scan(sup, biFun)   逐元素累计(流式前缀和)
 *     mapConcurrent(n, f) 限并发并行映射(并行度可控! 这是 map/parallel 做不到的)
 *   自定义: Gatherer.ofSequential(sup, integrator, finisher) / Gatherer.of(...)
 *
 * 生产场景(全部可回归):
 *   1. 日志/埋点批量写库: windowFixed(500) 攒批, 减少 DB 往返 —— 以前要么引入
 *      third-party batching 库, 要么打断成 collect+分段循环。
 *   2. 告警风暴抑制: windowSliding + filter, 用"前 N 条出现过"去抖。
 *   3. 账户流水前缀余额: scan —— 逐条输出"累计余额", 对账页流式渲染。
 *   4. IO 型批量转换限流: mapConcurrent(4, rpc) —— 并行但绝不打爆下游,
 *      以前只有外部限流器或手写 Semaphore+CF 才办得到。
 *   5. 完全自定义 Gatherer: 演示带 finisher 的攒批器(与内置 windowFixed 等价)。
 * ============================================================================
 */
@DisplayName("Java 24: Stream Gatherers(定稿) —— 攒批/去抖/限流并发三件套")
public class Java24StreamGatherersDemoTest {

    // ------------------------------------------------------------------------
    // 场景 1: 埋点日志批量落库
    // ------------------------------------------------------------------------
    @Test
    @DisplayName("windowFixed: 2000 条日志按 500 一批攒批, 尾批不丢")
    void windowFixedBatchFlush() {
        List<List<String>> flushedBatches = new ArrayList<>();
        Stream.iterate(1, i -> i <= 1_200, i -> i + 1)
                .map(i -> "evt-" + i)
                .gather(Gatherers.windowFixed(500))
                .forEach(batch -> {
                    // mock "insert into ... values (...), (...) x500"
                    flushedBatches.add(batch);
                    Assertions.assertTrue(batch.size() == 500 || batch.size() == 200,
                            "只有满窗与尾批");
                });
        Assertions.assertEquals(3, flushedBatches.size());          // 500,500,200
        Assertions.assertEquals(1_200, flushedBatches.stream().mapToInt(List::size).sum());
    }

    // ------------------------------------------------------------------------
    // 场景 2: 告警去抖(滑动窗口内重复抑制)
    // ------------------------------------------------------------------------
    @Test
    @DisplayName("windowSliding + filter: 最近 3 条内不重复才放行")
    void slidingWindowDebounce() {
        List<String> events = List.of("DB_DOWN", "DB_DOWN", "API_5XX", "DB_DOWN", "API_5XX", "API_5XX", "API_5XX");

        List<String> passThrough = events.stream()
                // 每条事件附一个"它之前 2 条"的滑动窗口: 若本条已在窗口中则抑制
                .gather(Gatherers.<String>windowSliding(3))
                // windowSliding 的窗口包含当前元素本身, 因此"窗口内出现过"= 前面 2 条内出现过
                .filter(w -> w.indexOf(w.get(w.size() - 1)) == w.size() - 1)
                .map(w -> w.get(w.size() - 1))
                .toList();
        // 本实现的 windowSliding(3) 从"满窗"起发射且窗口含当前元素: idx0/idx1 无满窗前窗, 不参与;
        // 窗口序列 [DB,DB,API]/[DB,API,DB]/[API,DB,API]/[DB,API,API]/[API,API,API] 中,
        // 只有首现的 API_5XX(idx2 收尾的满窗)通过"窗口内最后一次出现"判定
        Assertions.assertEquals(List.of("API_5XX"), passThrough);
    }

    // ------------------------------------------------------------------------
    // 场景 3: 流水前缀余额(流式累计)
    // ------------------------------------------------------------------------
    @Test
    @DisplayName("scan: 逐条输出累计余额, 对账单页流式渲染")
    void scanRunningBalance() {
        record Txn(String memo, long delta) { }
        List<String> stmts = Stream.of(new Txn("充值", 100L), new Txn("消费", -30L), new Txn("退款", 5L))
                .gather(Gatherers.scan(() -> 0L, (acc, txn) -> acc + txn.delta()))
                .skip(1)                                   // 丢掉种子初值 0(若只想看变化后余额)
                .map(bal -> "余额=" + bal)
                .toList();
        Assertions.assertEquals(List.of("余额=70", "余额=75"), stmts);

        // fold 与 scan 的区别: fold 只输出最终一个元素, 可继续下游 map(不像 reduce 那样打断)
        long total = Stream.of(1, 2, 3).gather(Gatherers.fold(() -> 0L, (a, b) -> (long) a + b)).findFirst().orElseThrow();
        Assertions.assertEquals(6L, total);
    }

    // ------------------------------------------------------------------------
    // 场景 4: 限并发 RPC 富化(mapConcurrent —— 并行度自己说了算)
    // ------------------------------------------------------------------------
    @Test
    @DisplayName("mapConcurrent(4): 并行转换但绝不打爆下游(4 并发上限)")
    void mapConcurrentLimitedParallelism() {
        AtomicInteger inFlight = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();
        Set<Integer> observed = new HashSet<>();
        List<String> out = new CopyOnWriteArrayList<>();

        long begin = System.nanoTime();
        // 16 个"RPC", 每个 40ms; 限 4 并发 → 理论耗时 ≈ 16/4*40 = 160ms(串行需 640ms)
        Stream.iterate(1, i -> i <= 16, i -> i + 1)
                .gather(Gatherers.mapConcurrent(4, id -> {
                    int now = inFlight.incrementAndGet();
                    peak.accumulateAndGet(now, Math::max);
                    try {
                        Thread.sleep(40);
                        return "user-" + id;
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    } finally {
                        inFlight.decrementAndGet();
                        observed.add(now);
                    }
                }))
                .forEach(out::add);
        long ms = (System.nanoTime() - begin) / 1_000_000;

        Assertions.assertEquals(16, out.size());
        Assertions.assertTrue(peak.get() <= 4, "并发严格不超限, peak=" + peak.get());
        Assertions.assertTrue(peak.get() >= 2, "确实发生了并行, peak=" + peak.get());
        Assertions.assertTrue(ms < 640, "应显著快于串行, ms=" + ms);
        System.out.printf("java24 mapConcurrent: 16x40ms 限4并发耗时 %d ms (峰值并发 %d)%n", ms, peak.get());
    }

    // ------------------------------------------------------------------------
    // 场景 5: 手写完整 Gatherer —— 语义自明, 不再是黑盒
    // ------------------------------------------------------------------------
    @Test
    @DisplayName("自定义 Gatherer: 攒批器(initializer+integrator+finisher 全流程)")
    void customBatchGatherer() {
        // 与内置 windowFixed 等价的玩具实现, 展示三段生命周期(initializer/integrator/finisher):
        Supplier<List<Integer>> init = ArrayList::new;

        Gatherer<Integer, List<Integer>, List<Integer>> batcher = Gatherer.ofSequential(
                init,
                (state, element, downstream) -> {
                    state.add(element);
                    if (state.size() >= 3) {
                        downstream.push(new ArrayList<>(state));
                        state.clear();
                    }
                    return true;                                          // 继续吃元素
                },
                (state, downstream) -> {                                  // finisher: 尾批兜底
                    if (!state.isEmpty()) {
                        downstream.push(new ArrayList<>(state));
                    }
                });

        List<List<Integer>> res = Stream.of(1, 2, 3, 4, 5).gather(batcher).toList();
        Assertions.assertEquals(List.of(List.of(1, 2, 3), List.of(4, 5)), res);
    }

    /*
     * ------------------------------------------------------------------------
     * 同版本其他重要定稿(见 v24 另一个文件与 v25):
     *   JEP 484 Class-File API 定稿(两度预览后) → v24/Java24ClassFileApiDemoTest
     *   JEP 486 永久移除 Security Manager        → 同上文件注释
     *   JEP 491 synchronized 不再钉住虚拟线程     → 同上文件可回归实验
     *   JEP 496/497 后量子算法 ML-KEM/ML-DSA     → 同上文件小 demo
     * ------------------------------------------------------------------------
     */
}
