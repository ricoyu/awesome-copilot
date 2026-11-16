package com.awesomecopilot.jdk17to25.v23;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.concurrent.atomic.LongAdder;

/*
 * ============================================================================
 * # Java 23 (2023-09) 定稿特性 —— 本 demo 以"文档/平台治理"主题组织
 *
 * ## 1. JEP 467 Markdown Documentation Comments
 *
 * **版本沿革: 无预览阶段, JDK 23 直接定稿(JEP 467)。**
 *
 * Java 23 起, 类/方法的文档注释**可以直接用 Markdown**, 不再是"HTML + 一堆 `<p>`"。
 * 对比同一段说明的两种写法:
 *
 * **旧式 javadoc:**
 * <pre>{@code
 * &#47;**
 *  * <h3>限流策略</h3>
 *  * <p>支持 <code>token-bucket</code> 与滑动窗口两种:</p>
 *  * <ul>
 *  *   <li>突发流量: 令牌桶</li>
 *  * </ul>
 *  * &#47;**
 * }</code></pre>
 *
 * **Markdown 式(23 起, 也就是本注释块自身):**
 *
 * ### 限流策略
 *
 * 支持 `token-bucket` 与**滑动窗口**两种:
 *
 * - 突发流量: 令牌桶
 * - 稳定长尾: 滑动窗口
 *
 * > 生产价值: 内部代码平台(如 GitLab Pages/自建 docsite)渲染出的文档质量
 * > 大幅提升, 且注释与 README/设计文档可用同一套语法, 迁移成本≈0。
 *
 * ## 2. JEP 471 Deprecate the Memory-Access Methods in sun.misc.Unsafe
 *
 * **版本沿革: 无预览阶段, JDK 23 直接生效(JEP 471); JDK 24 起未授权 native access
 * 追加运行时告警(JEP 472)。**
 *
 * JDK 官方正式给 `Unsafe` 的内存访问族"判了缓刑"—— 中间件(Netty/Kafka/老版
 * Guava)被推动迁移到 FFM(22 定稿)/VarHandle。本文件用 `VarHandle` 的无锁计数器
 * 演示"该用什么替代"(下方案演示)。VarHandle 本身是 JDK 9 定稿(JEP 193), 无预览阶段。
 *
 * ## 3. JEP 474 ZGC 默认分代
 *
 * **版本沿革: 分代 ZGC 由 JDK 21 引入(JEP 439), JDK 23 起默认(JEP 474); 两者均无
 * 预览阶段, 属 GC 实现/默认行为变化, 代码无感。**
 *
 * `java -XX:+UseZGC` 后默认即分代 ZGC, 高分配速率下停顿与吞吐双优 —— 升级 23+
 * 的最大隐性收益之一。
 *
 * ## 4. 23 的语言特性均为预览(每条都标出"预览引入 → 最终定稿/当前状态"):
 *
 * - JEP 455 原始类型模式: 预览引入 23(455) → 24 二预览(488) → 25 三预览(507),
 *   截至 JDK 25 仍未定稿, 需 `--enable-preview`。
 * - JEP 466 Class-File API: 预览引入 22(457) → 23 二预览(466) → 24 定稿(484), 见 v24。
 * - JEP 473 Stream Gatherers: 预览引入 22(461) → 23 二预览(473) → 24 定稿(485), 见 v24。
 * - JEP 476 模块导入声明: 预览引入 23(476) → 24 二预览(494) → 25 定稿(511), 见 v25。
 * - JEP 480 结构化并发: 孵化引入 19(428) → 20 二孵化(437) → 21 预览(453)
 *   → 22 二预览(462) → 23 三预览(480) → 24 四预览(499) → 25 五预览(505),
 *   截至 JDK 25 仍未定稿, 见 v25 说明。
 * - JEP 481 ScopedValue: 孵化引入 20(429) → 21 预览(446) → 22 二预览(464)
 *   → 23 三预览(481) → 24 四预览(487) → 25 定稿(506), 见 v25。
 * - JEP 482 灵活构造器体: 预览引入 22(447) → 23 二预览(482) → 24 三预览(492)
 *   → 25 定稿(513), 见 v25。
 * ============================================================================
 */
@DisplayName("Java 23: Markdown 文档注释 + 治理性变化(Unsafe 弃用/VarHandle 替代)")
public class Java23MarkdownDocDemoTest {

    // ------------------------------------------------------------------------
    // JEP 471 的现实回应: 老代码用 Unsafe.compareAndSwapInt 手摆 CAS 的, 迁到 VarHandle
    // ------------------------------------------------------------------------
    static final class MetricsCounter {
        private volatile long count;                            // 普通 volatile 字段即可
        private static final VarHandle COUNT;

        static {
            try {
                // VarHandle 是 9 定稿的正统"字段句柄"API, 替代 Unsafe 的
                // objectFieldOffset + compareAndSwapLong 组合
                COUNT = MethodHandles.lookup()
                        .findVarHandle(MetricsCounter.class, "count", long.class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        void increment() {
            // getAndAdd 才是 VarHandle 的正确姿势(若写成 getVolatile+set 两步, 本测试的
            // 并发断言会像早期用 Unsafe 手摆 CAS 失败那样丢更新 —— 这也是 471 弃用 Unsafe 的动机)
            COUNT.getAndAdd(this, 1L);
        }

        /** 演示原子 CAS 语义: 高并发累加正确性由 VarHandle 保证。 */
        void casIncrement(long expect, long update) {
            if (!COUNT.compareAndSet(this, expect, update)) {
                increment();                                    // 败者退化为普通路径
            }
        }

        long get() {
            return (long) COUNT.getVolatile(this);
        }
    }

    @Test
    @DisplayName("Unsafe 内存访问方法的替代者: VarHandle 原子累加")
    void varHandleInsteadOfUnsafe() throws Exception {
        MetricsCounter c = new MetricsCounter();
        LongAdder reference = new LongAdder();                  // 生产推荐: 高并发优先 LongAdder

        Thread[] ts = new Thread[8];
        for (int i = 0; i < 8; i++) {
            ts[i] = Thread.ofVirtual()                          // 21 虚拟线程在 23 已是稳定基建
                    .start(() -> {
                        for (int k = 0; k < 10_000; k++) {
                            c.increment();
                            reference.increment();
                        }
                    });
        }
        for (Thread t : ts) {
            t.join();
        }
        // VarHandle 的 getVolatile/setVolatile 语义正确性验证(非高性能计数器演示重点)
        Assertions.assertEquals(80_000L, c.get());
        Assertions.assertEquals(80_000L, reference.sum());
    }

    /*
     * ------------------------------------------------------------------------
     * 附: 23 预览特性考古卡片(启用 --enable-preview 才能编译, 生产禁用):
     *
     *   // JEP 455 原始类型模式(23 预览时): switch 上原始类型直接做模式
     *   Object obj = 42;
     *   String s = switch (obj) {
     *       case int i -> "int " + i;          // 21 已支持引用类型模式; 原始类型模式 23 才预览
     *       default -> "?";
     *   };
     *
     *   // 该特性直至本环境 JDK 25 仍为"第三预览"(JEP 507), 因此本仓库(不启用 preview)
     *   // 无法直接编译它 —— 这正是我们按"定稿特性"组织 demo 的原因: 可回归、可上线。
     * ------------------------------------------------------------------------
     */
}