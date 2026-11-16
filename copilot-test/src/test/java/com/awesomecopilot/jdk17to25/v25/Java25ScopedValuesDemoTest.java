package com.awesomecopilot.jdk17to25.v25;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * ============================================================================
 * 【Java 25 (LTS, 2025-09)】JEP 506 Scoped Values 最终定稿
 * ============================================================================
 * 版本沿革: 孵化引入 JDK 20(JEP 429) → 预览引入 JDK 21(JEP 446) → 22 二预览(464)
 *          → 23 三预览(481) → 24 四预览(487) → 定稿 JDK 25(JEP 506)。历经六版, 修正式定稿。
 *
 * 它解决的是虚拟线程时代的"上下文传递"老大难:
 *   ThreadLocal 三宗罪(平台线程池时代被"池化"掩盖, 虚拟线程 per-task 时代全面暴露):
 *     1. 可变: 任何一帧代码都能 set(), 跨组件互相踩踏(鉴权过滤器刚写的 userId 被
 *        公共库覆盖), 排查极难;
 *     2. 继承靠复制: InheritableThreadLocal 在创建子线程时"深复制", 100 万虚拟线程
 *        × 上下文对象 = 内存灾难; 而池化线程根本不会触发继承;
 *     3. 忘记 remove(): 池线程复用导致"上一个请求的租户 ID 漏进下一个请求" —— 
 *        多租户系统最恶心的串数据事故根因之一。
 *   ScopedValue:
 *     - 不可变(绑定点就是写入点), 按"作用域"自动起绑解绑(try 块结束即失效)
 *     - 绑定即快照: Carrier 可整体随任务搬运到新线程重绑, 值本体零复制共享;
 *       配合(预览中的)结构化并发还可做到"fork 即继承"
 *     - 无 set/remove API, 串数据从"运行期事故"变成"编译期不可能"
 *
 * 生产场景: 网关 → 业务 → DAO 全链路携带 traceId/tenantId/userId
 *   (日志 MDC、APM 打标、数据权限拦截器、计费埋点都是同类需求)
 *
 * 与结构化并发(JEP 505)的关系: 25 中结构化并发仍为第五预览, 故本文件用
 * "虚拟线程执行器 + ScopedValue.where().run()" 演示 —— 语义正确; 待结构化并发
 * 定稿后, 子作用域可进一步用 scope.fork 继承父绑定(文末附预览代码)。
 * ============================================================================
 */
@DisplayName("Java 25: ScopedValue(定稿) —— 全链路上下文传递")
public class Java25ScopedValuesDemoTest {

    // 上下文键: static final + 匿名, 全项目唯一入口(想覆盖只能在 where 的作用域内)
    static final ScopedValue<String> TRACE_ID = ScopedValue.newInstance();
    static final ScopedValue<String> TENANT_ID = ScopedValue.newInstance();
    static final ScopedValue<Long> USER_ID = ScopedValue.newInstance();

    // ------------------------------------------------------------------------
    @Test
    @DisplayName("基本绑定: where().get(), 作用域内可见, 作用域外立瞎")
    void basicBinding() throws Exception {
        Assertions.assertFalse(TRACE_ID.isBound());                  // 未绑定即不可见(也绝不能读到别人残留)

        String result = ScopedValue.where(TRACE_ID, "tr-2025-0001").call(() -> {
            Assertions.assertTrue(TRACE_ID.isBound());
            return TRACE_ID.get().toUpperCase();
        });
        Assertions.assertEquals("TR-2025-0001", result);
        Assertions.assertFalse(TRACE_ID.isBound());                  // 出了 where 域, 自动解绑

        // 嵌套"影子绑定": 内层临时改值, 退出内层自动恢复外层 —— 测试夹具/多租户试算神器
        ScopedValue.where(TRACE_ID, "outer").run(() ->
                ScopedValue.where(TRACE_ID, "inner").run(() ->
                        Assertions.assertEquals("inner", TRACE_ID.get())));
        // 无 set: 下一行会编译失败 ——
        // ScopedValue.where 返回 Carrier, 只能 run/call/get/isBound, 不存在"写"API
    }

    // ------------------------------------------------------------------------
    @Test
    @DisplayName("Carrier 搬运到 50 条虚拟线程: 上下文随任务走, 值本体零复制")
    void propagateIntoVirtualThreads() throws Exception {
        List<String> observed = new CopyOnWriteArrayList<>();

        // 定稿 API 的诚实姿势(本实现与 JEP 506 文档一致):
        //   1) 当前线程: where().run()/call() 内直接可见;
        //   2) 跨线程: Carrier 是"可捕获、可搬运、不可变"的上下文对象 —— 随任务带走,
        //      在任务线程上重绑(值本体零复制, 只传引用);
        //   "新启动线程自动继承绑定"属于仍在预览的结构化并发(JEP 505)版图(文末预览卡),
        //   不开 --enable-preview 时, 显式搬运 Carrier 恰好也是对 Executor 语义最诚实的写法。
        var carrier = ScopedValue.where(TRACE_ID, "tr-9527")
                .where(TENANT_ID, "acme")
                .where(USER_ID, 42L);

        try (ExecutorService vt = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> fs = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                fs.add(vt.submit(() -> carrier.run(() -> observed.add(
                        TRACE_ID.get() + "|" + TENANT_ID.get() + "|" + USER_ID.get()))));
            }
            for (Future<?> f : fs) {
                f.get();
            }
        }
        Assertions.assertEquals(50, observed.size());
        Assertions.assertTrue(observed.stream().allMatch(s -> s.equals("tr-9527|acme|42")),
                "50 条虚拟线程全部正确读到绑定: " + observed.getFirst());
    }

    // ------------------------------------------------------------------------
    @Test
    @DisplayName("对照组: ThreadLocal 在池化线程上的跨请求泄漏(真实事故最小复现)")
    void threadLocalLeakControlGroup() throws Exception {
        // 经典写法: ThreadLocal + 固定线程池, 忘了 finally remove
        ThreadLocal<String> legacyCtx = new ThreadLocal<>();
        var pool = java.util.concurrent.Executors.newFixedThreadPool(1);   // 单线程池放大问题

        pool.submit(() -> {
            legacyCtx.set("tenant=EVIL");          // 请求 A 写入
            // ... "忘记" remove, 生产里这行遗漏 = 数据越权事故
        });
        String leaked = pool.submit(legacyCtx::get).get();   // 请求 B 复用同一池线程 → 读到 A 的租户!
        pool.shutdown();

        Assertions.assertEquals("tenant=EVIL", leaked);      // 事故复现 ✔ (这就是当年多租户串数据的原型)

        // ScopedValue 无此忧: 没有 set, 出了 where 域即自动不可见 —— 把"纪律问题"变成"语言保证"
    }

    /*
     * ------------------------------------------------------------------------
     * 【预览区 · 不可编译】结构化并发(JEP 505, JDK 25 第五预览)
     * 版本沿革: 孵化引入 JDK 19(JEP 428) → 20 二孵化(JEP 437) → 21 预览(JEP 453)
     *          → 22 二预览(JEP 462) → 23 三预览(JEP 480) → 24 四预览(JEP 499)
     *          → 25 五预览(JEP 505); 截至 JDK 25 仍未定稿。
     * 定稿后的组合拳长这样(本仓库不启用 --enable-preview, 故仅作演进说明):
     *
     *   try (var scope = StructuredTaskScope.open()) {
     *       var user = scope.fork(() -> loadUser());            // 自动继承 TRACE_ID 绑定
     *       var plan = scope.fork(() -> loadSubscription());    // 失败/取消作为单元传播
     *       scope.join();                                       // 子任务生命周期被 scope 管死
     *       return new Dashboard(user.get(), plan.get());       // 永不悬挂: 出错时全部已回收
     *   }
     *
     * 预览期同样有 ScopedValue 支持: scope.fork(task, TENANT_ID, "acme") 直接换绑。
     * 观察: 25 定稿的 ScopedValue + 25 预览的结构化并发, 是 Loom 三部曲的最后两步,
     * 预计 26/27 定稿 —— 届时 v21 的"扇出等待样板"可整体删除。
     * ------------------------------------------------------------------------
     */
}