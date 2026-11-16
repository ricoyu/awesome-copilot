package com.awesomecopilot.jdk17to25.v22;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SequenceLayout;
import java.lang.foreign.StructLayout;
import java.lang.foreign.ValueLayout;

import static java.lang.foreign.MemoryLayout.PathElement;

/**
 * ============================================================================
 * 【Java 22 (2024-03)】JEP 454 Foreign Function & Memory API 最终定稿
 * ============================================================================
 * 版本沿革: 预览引入 JDK 19(JEP 424) → 20 二预览(JEP 434) → 21 三预览(JEP 442)
 *          → 定稿 JDK 22(JEP 454)。更早的孵化期: 14 孵化(370) → 15 二孵化(383)
 *          → 16 三孵化(393)+Foreign Linker 孵化(389) → 17 FFM 孵化(412)
 *          → 18 二孵化(419)。API 包名 java.lang.foreign。
 *
 * 定稿内容分两块:
 *   A. 堆外内存(Off-heap Memory):
 *      - Arena: 内存生命周期域(ofConfined 单线程 / ofShared 跨线程 / ofAuto GC 兜底)
 *      - MemorySegment: 一段内存的视图, 支持定长读写/拷贝/切片, 越界与 use-after-free
 *        在运行期强制检查 —— 彻底替代 sun.misc.Unsafe(23 起其内存访问方法被标记废弃)
 *      - MemoryLayout: structLayout/sequenceLayout/ValueLayout, 声明即二进制布局,
 *        自带字段偏移计算(byteOffset(PathElement...)), 告别手数字节偏移
 *   B. 本地函数调用(Downcall): Linker.nativeLinker() + SymbolLookup + MethodHandle,
 *      替代 JNI —— 无胶水 C 代码, 无需重新编译 native 库。
 *      (B 依赖本机符号, 跨平台差异大, 本 demo 只以注释展示, 避免 CI 环境不可移植)
 *
 * 生产场景: 行情/网关定长报文解析
 *   交易所/支付网关的二进制协议是"定长字段 + 偏移"结构(如下 56 字节行情快照),
 *   传统做法: ByteBuffer 手摆 + 偏移硬编码 + 拆箱装箱。FFM 的优势:
 *     1. 布局即文档(structLayout 声明字段名, 偏移由 API 计算, 协议变更只改声明)
 *     2. 堆外 Arena 批量分配不吃 GC(行情网关每秒数万消息, 堆内缓冲放大 Young GC)
 *     3. 大报文可整段 mmap(arena=ofShared + map)实现零拷贝转发
 *
 * 运行时提示: 以 Class-Path 方式调用 downcall 需 --enable-native-access; 本 demo 仅用
 * 纯内存 API, 无需任何特殊 flag。
 * ============================================================================
 */
@DisplayName("Java 22: FFM API(定稿) —— 56 字节行情快照的堆外解析")
public class Java22ForeignMemoryDemoTest {

    /**
     * 定长报文布局(字节序遵循本环境默认 Little-Endian, 与 x86/主流网关一致)。
     * 注意 structLayout 不自动补对齐 —— 需要显式 paddingLayout(与真实二进制协议手册一致,
     * 反而是好事: 布局声明 = 协议文档, 不存在"隐式填充"造成的跨语言错位)。
     *
     *  offset | field   | size
     * --------+---------+-----
     *   0     | seq     |  4
     *   4     | (pad)   |  4   <- 协议保留位/对齐
     *   8     | tsMillis|  8
     *  16     | price   |  4    (×10000 定点)
     *  20     | qty     |  4
     *  24     | symbol  | 20   (ASCII, NUL 结尾)
     *  44     | (pad)   | 12   <- 协议尾部保留
     */
    static final StructLayout TICK = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("seq"),
            MemoryLayout.paddingLayout(4),
            ValueLayout.JAVA_LONG.withName("tsMillis"),
            ValueLayout.JAVA_INT.withName("price"),
            ValueLayout.JAVA_INT.withName("qty"),
            MemoryLayout.sequenceLayout(20, ValueLayout.JAVA_BYTE).withName("symbol"),
            MemoryLayout.paddingLayout(12));

    static final long OFF_SEQ = TICK.byteOffset(PathElement.groupElement("seq"));
    static final long OFF_TS = TICK.byteOffset(PathElement.groupElement("tsMillis"));
    static final long OFF_PRICE = TICK.byteOffset(PathElement.groupElement("price"));
    static final long OFF_QTY = TICK.byteOffset(PathElement.groupElement("qty"));
    static final long OFF_SYMBOL = TICK.byteOffset(PathElement.groupElement("symbol"));

    // ------------------------------------------------------------------------
    @Test
    @DisplayName("布局声明即协议文档: 字段偏移由 API 计算而非手摆")
    void layoutDeclaresProtocol() {
        Assertions.assertEquals(56, TICK.byteSize());
        Assertions.assertEquals(8, OFF_TS);
        Assertions.assertEquals(24, OFF_SYMBOL);
    }

    @Test
    @DisplayName("写侧: 网关打包报文进堆外内存(Arena 域内分配, 关闭即整域释放)")
    void packTickIntoOffHeap() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment msg = arena.allocate(TICK);           // 未初始化? JDK 分配的段为零填充
            msg.set(ValueLayout.JAVA_INT, OFF_SEQ, 9527);
            msg.set(ValueLayout.JAVA_LONG, OFF_TS, 1_700_000_000_000L);
            msg.set(ValueLayout.JAVA_INT, OFF_PRICE, 12_345_67); // 1234.567 万分之一价格单位
            msg.set(ValueLayout.JAVA_INT, OFF_QTY, 800);
            msg.setString(OFF_SYMBOL, "600519.SH");             // NUL 结尾字符串(UTF-8)

            // 模拟"发网": 拷贝 56 字节给下游(生产上是 writev / ring buffer)
            MemorySegment copy = arena.allocate(TICK);
            MemorySegment.copy(msg, 0, copy, 0, TICK.byteSize());
            Assertions.assertEquals(9527, copy.get(ValueLayout.JAVA_INT, OFF_SEQ));
            Assertions.assertEquals("600519.SH", copy.getString(OFF_SYMBOL));
        }   // Arena close: 本域全部分配一次性归还, 无需逐块 free —— 泄漏防护优于 malloc/JNI
    }

    @Test
    @DisplayName("读侧: 一次网络批次缓冲的 1 万条报文零对象解析 vs ByteBuffer 对照")
    void parseBurstFromSocketBuffer() {
        int n = 10_000;
        byte[] wire = new byte[n * 56];                          // 模拟内核收包合并后的整块缓冲

        // ---- FFM: 把整块 wire 视为一个"堆外可见"的段(零拷贝视图, 不复制数据) ----
        long begin = System.nanoTime();
        long sumPrice;
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment batch = arena.allocate(wire.length);
            batch.asByteBuffer().put(wire);   // 数组 → 段 的整块拷贝(等价于 memcpy)
            long acc = 0;
            for (int i = 0; i < n; i++) {
                MemorySegment tick = batch.asSlice((long) i * TICK.byteSize(), TICK.byteSize());
                acc += tick.get(ValueLayout.JAVA_INT, OFF_PRICE);
                Assertions.assertEquals(0, tick.get(ValueLayout.JAVA_INT, OFF_SEQ)); // wire 全 0
            }
            sumPrice = acc;
        }
        long ffmMs = (System.nanoTime() - begin) / 1_000_000;

        // ---- ByteBuffer 对照组: 语义等价, 但偏移/边界要自己管(历史代码常见越界事故) ----
        java.nio.ByteBuffer bb = java.nio.ByteBuffer.wrap(wire).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        long acc2 = 0;
        for (int i = 0; i < n; i++) {
            acc2 += bb.getInt(16);
        }
        Assertions.assertEquals(sumPrice, acc2);
        System.out.printf("java22 FFM: %d 条报文解析耗时 %d ms (ByteBuffer 结果一致)%n", n, ffmMs);
    }

    /*
     * ------------------------------------------------------------------------
     * Downcall(本地函数调用)速记 —— 22 定稿后替代 JNI 的标准姿势, 因平台符号差异
     * 不在 CI 执行, 生产落地时按 OS 分支封装:
     *
     *   Linker linker = Linker.nativeLinker();
     *   SymbolLookup libproc = SymbolLookup.libraryLookup("c", arena);   // 或 loaderLookup()
     *   MethodHandle getpid = linker.downcallHandle(
     *       libproc.find("getpid").orElseThrow(),
     *       FunctionDescriptor.of(ValueLayout.JAVA_INT));                // int getpid(void)
     *   int pid = (int) getpid.invokeExact();
     *
     * 运行需: java --enable-native-access=<module|ALL-UNNAMED> ... (24 起对未授权调用告警)
     *
     * 关联演进:
     *   - 23: sun.misc.Unsafe 内存访问方法被标记待移除(JEP 471) → 中间件升级潮
     *   - 24: 未授权 native access 运行时告警(JEP 472)
     *   - 19~21 预览时代该 API 曾名 "Foreign Memory/Linker", 文档考古时注意包名变化
     * ------------------------------------------------------------------------
     */
}