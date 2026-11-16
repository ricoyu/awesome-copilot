package com.awesomecopilot.jdk17to25.v21;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * ============================================================================
 * 【Java 21 (LTS, 2023-09)】JEP 444 Virtual Threads 最终定稿 —— 十年一遇的并发革命
 * ============================================================================
 * 演进: 预览引入 JDK 19(JEP 425) → 二预览 JDK 20(JEP 436) → 定稿 JDK 21(JEP 444)。
 *
 * 本质: 由 JVM 调度的用户态线程, 阻塞时"卸载(unmount)"载体平台线程, 栈保存在堆上。
 *   - 一百万条虚拟线程 ≈ 几十 MB; 一百万条平台线程 ≈ 一百万 MB 栈(直接 OOM)
 *   - 代码风格不变(同步阻塞写法), 吞吐从"线程池大小"限制中解放 —— "Thread-per-request"
 *     模型在 Java 里第一次可以不带心理负担地用于高并发 IO
 *
 * 三个高频生产场景:
 *   1. 聚合接口扇出: 一个请求要并行调 N 个下游(库存/计价/物流/风控), 以前要么串行长尾,
 *      要么 CompletableFuture+专用池, 要么 WebFlux 响应式(心智负担大)。现在: 直接开 N 条
 *      虚拟线程, 用最朴素的同步写法拿到响应式级别的吞吐。
 *   2. JDBC/日志等阻塞型中间件: 无需改造即可水平扩并发(对比 Netty 全链路改造成本)。
 *   3. 任务调度: 每任务一线程, 不再纠结"池开多大"。
 *
 * 仍然要注意的坑(demo 后注释逐条说明):
 *   - CPU 密集型任务无收益(没有阻塞点可让出)
 *   - 21~23 中 synchronized 块内阻塞会 pin 住载体线程; 24 的 JEP 491 已根治(见 v24)
 *   - ThreadLocal 每任务复制代价高/内存膨胀 → 25 定稿 ScopedValue 才是正解(见 v25)
 *   - 池化虚拟线程无意义(线程本就廉价), 正确用法是"每任务新建" + ExecutorService 关闭
 * ============================================================================
 */
@DisplayName("Java 21: 虚拟线程(定稿) —— 聚合扇出与万级并发")
public class Java21VirtualThreadsDemoTest {

    /** 模拟一次 80ms 的下游 RPC。 */
    private static String callDownstream(String api) {
        try {
            Thread.sleep(80);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return api + ":ok";
    }

    // ------------------------------------------------------------------------
    // 场景 1: 订单详情页聚合 5 个下游 —— 串行 vs 平台线程池扇出 vs 虚拟线程扇出
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("聚合扇出: 虚拟线程让同步代码获得异步吞吐")
    void fanOutAggregation() throws Exception {
        List<String> apis = List.of("inventory", "pricing", "logistics", "risk", "review");

        // (a) 串行: 5 × 80ms ≈ 400ms —— 老代码常见形态
        long begin = System.nanoTime();
        List<String> serial = new ArrayList<>();
        for (String api : apis) {
            serial.add(callDownstream(api));
        }
        long serialMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - begin);

        // (b) 虚拟线程扇出: 总耗时 ≈ 单次最慢的下游(≈80ms), 但仍是阻塞式同步写法!
        begin = System.nanoTime();
        List<String> parallel = new ArrayList<>();
        // try-with-resources: ExecutorService 在 19 起实现 AutoCloseable, close() 会等待任务完成
        try (ExecutorService vt = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<String>> futures = new ArrayList<>();
            for (String api : apis) {
                futures.add(vt.submit(() -> callDownstream(api)));
            }
            for (Future<String> f : futures) {
                parallel.add(f.get());
            }
        }
        long vtMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - begin);

        System.out.printf("java21 聚合扇出: 串行=%dms, 虚拟线程=%dms%n", serialMs, vtMs);
        Assertions.assertEquals(serial.size(), parallel.size());
        Assertions.assertTrue(vtMs < serialMs, "扇出应显著快于串行");

        // 补充: 若下游有超时要求, 生产写法是
        //   CompletableFuture.supplyAsync(task, vtExecutor).orTimeout(200, MILLISECONDS)
        // 扇出组合依然用 CF.allOf —— 虚拟线程只替换"线程来源", 不替换编排语义。
        CompletableFuture<String> sample = CompletableFuture
                .supplyAsync(() -> callDownstream("risk"), CompletableFuture.delayedExecutor(1, TimeUnit.MILLISECONDS))
                .orTimeout(2, TimeUnit.SECONDS);
        Assertions.assertEquals("risk:ok", sample.get(2, TimeUnit.SECONDS));
    }

    // ------------------------------------------------------------------------
    // 场景 2: 万级并发 —— 平台线程池"排队", 虚拟线程"照单全收"
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("10000 个阻塞任务: 虚拟线程池耗时与并发数近乎无关")
    void tenThousandBlockingTasks() throws Exception {
        int n = 10_000;

        try (ExecutorService vt = Executors.newVirtualThreadPerTaskExecutor()) {
            long begin = System.nanoTime();
            List<Future<Integer>> futures = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                futures.add(vt.submit(() -> {
                    Thread.sleep(50);                  // 阻塞时自动 unmount, 载体线程复用
                    return 1;
                }));
            }
            int sum = 0;
            for (Future<Integer> f : futures) {
                sum += f.get();
            }
            long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - begin);
            System.out.printf("java21 虚拟线程: %d 个 50ms 阻塞任务耗时 ≈ %d ms%n", n, ms);
            Assertions.assertEquals(n, sum);
            // 10000×50ms=500s 的纯串行阻塞被压缩到 1~2s 量级; 同规模平台线程池根本开不出来
            Assertions.assertTrue(ms < 5_000, "虚拟线程应把总耗时压到秒级, 实测=" + ms);
        }

        // 对比记忆: 若用 newFixedThreadPool(200), 同样任务理论下限 10000/200*50 = 2500ms,
        // 且 200 条平台线程≈200MB 栈内存; 这正是 21 之前中间件"高并发=调池参数"的由来。
    }

    // ------------------------------------------------------------------------
    // 场景 3: API 全家福 —— ofVirtual 构建器 / 命名 / isVirtual
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("Thread.ofVirtual: 命名线程 + 单任务线程的轻量用法")
    void ofVirtualApi() throws Exception {
        final int[] observed = new int[1];
        // 生产中给虚拟线程命名(带序号前缀)便于在线程 dump 与 APM 中归因
        Thread t = Thread.ofVirtual()
                .name("cache-warmer-", 1)        // 线程名: cache-warmer-1
                .unstarted(() -> observed[0] = Thread.currentThread().isVirtual() ? 1 : 0);
        t.start();
        t.join(TimeUnit.SECONDS.toMillis(5));

        Assertions.assertEquals(1, observed[0]);
        // 平台线程与虚拟线程在类型上彻底统一(都是 java.lang.Thread), 存量框架零改造
        Thread.ofPlatform().name("legacy-worker").daemon(false).start(() -> System.out.println("java21: 平台线程照常工作"));

        // 【坑】虚拟线程默认 daemon 且优先级固定 5: 不要基于线程名/优先级做调度假设
    }

    /*
     * ------------------------------------------------------------------------
     * 附: synchronized 在 21~23 会 pin 载体线程(表现为"开了虚拟线程反而变慢"),
     * 当时官方建议热路径换 ReentrantLock; 该问题在 JDK 24 JEP 491 被根治
     * (行为级修复, 无预览阶段), 完整对照实验见
     * v24/Java24RuntimeAndToolingDemoTest#virtualThreadSynchronizedNoPinning。
     * ------------------------------------------------------------------------
     */
}