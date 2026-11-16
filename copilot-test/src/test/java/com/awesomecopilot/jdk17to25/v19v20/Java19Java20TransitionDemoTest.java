package com.awesomecopilot.jdk17to25.v19v20;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * ============================================================================
 * 【Java 19 (2022-09) 与 Java 20 (2023-03)】"过渡版本"到底带来了什么?
 * ============================================================================
 * 很多团队升级评估时忽略 19/20 —— 这两个版本的策略价值远大于语法价值:
 * 它们把最重磅的并发革命以 预览(Preview)/孵化(Incubator) 形态提前放出, 收集反馈。
 *
 * 关键时间线(注意 maturity 变化, 这正是"特性演进了几轮"的证据;
 * 每一行都标出"预览/孵化引入版本 → 定稿版本"):
 *   特性                    17           18          19                  20                  21(定稿)
 *   switch 模式匹配         一预览(406)  二预览(420) 三预览(427)         四预览(433)         定稿(441)
 *   record 解构模式         -            -           预览(405)           二预览(432)         定稿(440)
 *   虚拟线程                -            -           预览(425)           二预览(436)         定稿(444)
 *   结构化并发              -            -           孵化(428)           二孵化(437)         预览(453)
 *   ScopedValue             -            -           -                   孵化(429)           预览(446)
 *   FFM(原 Panama)          孵化(412)    二孵化(419) 预览(424)           二预览(434)         三预览(442)→22 定稿(454)
 *
 * 这些预览后来都去哪了(完整生命周期, 避免"只看到 19/20 就以为永远预览"):
 *   - switch 模式匹配: 17 一预览(406) → 18 二预览(420) → 19 三预览(427)
 *     → 20 四预览(433) → 21 定稿(441)。
 *   - 结构化并发: 19 孵化(428) → 20 二孵化(437) → 21 预览(453) → 22 二预览(462)
 *     → 23 三预览(480) → 24 四预览(499) → 25 五预览(505), 截至 JDK 25 仍未定稿。
 *   - ScopedValue: 20 孵化(429) → 21 预览(446) → 22 二预览(464) → 23 三预览(481)
 *     → 24 四预览(487) → 25 定稿(506)。
 *   - FFM: 更早为 14 孵化(370) → 15 二孵化(383) → 16 三孵化(393)+Foreign Linker
 *     孵化(389) → 17 FFM 孵化(412) → 18 二孵化(419) → 19 预览(424) → 20 二预览(434)
 *     → 21 三预览(442) → 22 定稿(454)。
 *
 * 19/20 真正"定稿可直接用"的东西很少(以 HotSpot 行为/端口为主):
 *   - JEP 422: Linux/RISC-V 移植(19, 唯一工程级定稿)
 *   - Java 20: 无语言/API 级定稿 —— 429~438 全部是预览/孵化/Vector 轨道
 *   也就是说: 若你的构建不开 --enable-preview, 19/20 几乎没有可写进代码的新 API。
 *
 * 本 demo 的意义: 用 17 也能运行的"平台线程池阻塞放大"实验, 讲清楚
 * 19/20 预览的虚拟线程为什么值得等 —— 这就是当年很多团队决定"跳 19/20 直上 21"的原因。
 * ============================================================================
 */
@DisplayName("Java 19/20: 过渡版本 —— 预览机制说明 + 虚拟线程要解决的痛点复现")
public class Java19Java20TransitionDemoTest {

    /**
     * 模拟下游 RPC: 一次调用 50ms 网络往返(用 sleep 代替真实 IO)。
     * 生产中典型的"慢 SQL / 跨机房调用 / 三方 HTTP"都属此类: 等待远多于计算。
     */
    private static void callDownstream() {
        try {
            Thread.sleep(50);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // 版本沿革: 虚拟线程 预览引入 JDK 19(JEP 425) → 二预览 JDK 20(JEP 436)
    //          → 定稿 JDK 21(JEP 444); 本用例只复现痛点, 19/20 上运行不需要预览能力。
    @Test
    @DisplayName("痛点复现: 固定大小平台线程池会把并发'排队', 吞吐被线程数锁死")
    void platformThreadPoolBottleneck() throws Exception {
        int taskCount = 500;
        // 生产常见配置: 核心 50 线程(受内存限制: 每个平台线程默认 1MB 栈, 500 线程≈500MB 栈内存)
        ExecutorService pool = Executors.newFixedThreadPool(50);
        long begin = System.nanoTime();

        CountDownLatch done = new CountDownLatch(taskCount);
        AtomicInteger success = new AtomicInteger();
        for (int i = 0; i < taskCount; i++) {
            pool.submit(() -> {
                try {
                    callDownstream();
                    success.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }
        Assertions.assertTrue(done.await(30, TimeUnit.SECONDS));
        long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - begin);
        pool.shutdown();

        // 500 任务 / 50 并发 * 50ms ≈ 500ms: 耗时与"线程数"成正比被锁死。
        // 若在 19/20 上开 --enable-preview 用虚拟线程(见下方注释), 同样 500 并发 ≈ 50ms+调度开销。
        System.out.printf("java19/20 痛点实验: 平台线程池 %d 任务耗时 %d ms%n", taskCount, ms);
        Assertions.assertEquals(taskCount, success.get());
    }

    /*
     * ==========================================================================
     * 【评论区即历史】如果你在 JDK 19/20 上打开 --enable-preview, 当时可以这样写:
     * (需要 javac/java 双端都加 --enable-preview, 且 preview API 在 java.base 中
     *  以 incubator/preview 包暴露, IDE 与 CI 镜像都要配套, 这正是多数团队
     *  放弃在 19/20 尝鲜、等 21 定稿的现实原因)
     *
     *   // JDK 19 JEP 425 预览 / JDK 20 JEP 436 二预览:
     *   try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
     *       List<Future<String>> futures = IntStream.range(0, 500)
     *           .mapToObj(i -> executor.submit(() -> { callDownstream(); return "ok"; }))
     *           .toList();
     *       for (var f : futures) System.out.println(f.get());
     *   }   // 每任务一条虚拟线程, 500 条线程的栈内存从 ~500MB 降到几 MB
     *
     *   // JDK 19 JEP 424 预览 / JDK 20 JEP 434 二预览: FFM(22 定稿后见 v22 demo)
     *   // JDK 19 JEP 428 孵化 / JDK 20 JEP 437 二孵化: 结构化并发(25 仍为五预览, 见 v25 说明)
     *
     * 同一份代码在 Java 21 定稿后无需任何 flag —— 请直接对照阅读
     * v21/Java21VirtualThreadsDemoTest 中的"完全等价实现"。
     * ==========================================================================
     */
}