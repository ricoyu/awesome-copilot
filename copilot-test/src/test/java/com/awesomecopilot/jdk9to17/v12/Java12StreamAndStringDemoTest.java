package com.awesomecopilot.jdk9to17.v12;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.Period;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * ============================================================================
 * 【JDK 12 时代: 字符串 / 收集器 / 日期流 / 数字格式化 增量】
 * ============================================================================
 * 版本沿革: JDK 12 本身没有大语言特性, 它的关键词是"核心类库补洞":
 *   String.indent / String.transform、Collectors.teeing、Files.mismatch、
 *   NumberFormat.getCompactNumberInstance 都是 JDK 12 入库(无 JEP, 属 core-libs 改进);
 *   switch 表达式 JDK 12 首次预览(JEP 325), JDK 13 二预览(JEP 354), JDK 14 定稿(JEP 361),
 *   语法用例放在本包 v14, 这里只做沿革说明; jlink 是 JDK 9(JEP 282)引入、后续版本持续演进;
 *   JDK 12 还增强了自定义伪区域能力, 但公开 API 里并没有 Locale.createLocale ——
 *   实测 JDK 25 的 javap java.util.Locale 无此方法, 本类只对稳定的标签解析行为做断言。
 * 注意: LocalDate.datesUntil 经查 JDK 25 源码 javadoc 标注 @since 9, 并非 12 的新增,
 *   因常被与 12 时代 stream API 一起演示, 本类如实覆盖并逐条实测(含 endDate 排除与零步长异常)。
 *
 * 一、是什么
 *   1. String.indent(n): 每行加 n 个空格缩进, 顺带把所有换行符(含孤立的 \r)统一成 \n,
 *      并在末尾补换行; n 为负数时每行最多左移(删除) |n| 个前导空白。
 *   2. String.transform(f): 把任意函数作用到字符串上, 让链式代码从左往右读。
 *   3. String.describeConstable(): JDK 12 定稿的常量描述接口(JEP 303)在 String 上的实现,
 *      实测返回 Optional.of(this), 即实例自身, 不做引号与转义包装。
 *   4. Files.mismatch(a, b): 返回两个文件首个不同字节的下标; 内容一致返回 -1。
 *   5. Collectors.teeing(down1, down2, merger): 一条流的数据同时喂给两个下游收集器再合并。
 *   6. LocalDate.datesUntil(end[, step]): 生成日期 Stream; end 是开区间(不含 end)。
 *   7. NumberFormat.getCompactNumberInstance(locale, style): 按 CLDR 数据输出"1万/1亿/12K/1M"。
 *
 * 二、作用
 *   消除"为了拼一段缩进文本手工写循环"、"两次遍历流算两个统计量"、
 *   "逐字节 diff 两个配置文件"这类高频小样板, 让统计/对账/报表代码贴近业务语言。
 *
 * 三、典型生产场景(本类逐条覆盖)
 *   场景 1~3: 日志告警正文统一缩进与换行 —— indent 的正/负/换行归一行为;
 *   场景 4: 配置解析链 transform(trim→parseInt);
 *   场景 5: describeConstable 的恒等语义(排查时不要把它的返回值当成"源码字面量");
 *   场景 6: 双节点部署后比对配置文件 —— Files.mismatch 定位首个差异字节;
 *   场景 7: 一条订单流同时算 min/max 与 sum/avg —— Collectors.teeing;
 *   场景 8~9: 对账单按天/按月展开日期区间 —— datesUntil 的开区间与异常边界;
 *   场景 10: Stream.collect 三参数重载做词频统计(顺带澄清: 两参数
 *            collect(Supplier, Collector) 重载在 JDK 25 上不存在, 实测 javap 只有两种形态);
 *   场景 11: 报表大数中文压缩 —— 1万/12万/100万/1亿;
 *   场景 12: 伪区域标签的现实解析结果。
 *
 * 四、使用边界/坑
 *   - indent 会把孤立 \r 也当行终止符, 输出永远以 \n 结尾; 空串 indent 结果仍是空串(不补换行);
 *   - teeing 会把元素同时交给两个下游, 并行流下要确认两个下游都无共享可变状态;
 *   - datesUntil 的 endDate 不出现; start==end 得到空流; 步长为零抛 IllegalArgumentException;
 *   - Files.mismatch 只比字节, 语义相同但编码不同的两个文本文件会报"不一致";
 *   - compact 格式化是 CLDR 数据驱动的, 期望值必须跟实现核对(本类期望值来自 JDK 25 实测)。
 * ============================================================================
 */
@DisplayName("JDK 12: 字符串/收集器/日期流/数字压缩 —— 核心类库增量实测")
public class Java12StreamAndStringDemoTest {

    // ------------------------------------------------------------------------
    // 场景 1~3: String.indent —— JDK 12 定稿。
    // 告警文本先统一缩进再拼接页脚, 输出永远 LF 收尾, 跨平台日志排版不再手工补空格。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景1: indent 正数 —— 每行补 n 个空格并在末尾追加换行")
    void indentAddsSpacesAndAppendsNewline() {
        assertEquals("  abc\n", "abc".indent(2));
        assertEquals("  a\n  b\n  c\n", "a\nb\nc".indent(2));
        // 已有换行符时重复 indent(0) 不改变内容 —— 幂等, 可安全放在循环里
        assertEquals("a\n", "a\n".indent(0));
    }

    @Test
    @DisplayName("场景2: indent 做换行归一 —— \\r\\n 与孤立 \\r 统一成 \\n")
    void indentNormalizesLineTerminators() {
        assertEquals("a\nb\n", "a\r\nb".indent(0));
        assertEquals(" a\n b\n", "a\rb".indent(1));
        // 空行也会被补上缩进空格(实测: 中间空行变成"一个空格"), 做逐行 diff 比对时要意识到这点
        assertEquals(" a\n \n b\n", "a\r\n\r\nb".indent(1));
    }

    @Test
    @DisplayName("场景3: indent 负数 —— 每行最多删除 |n| 个前导空白, 不足则删到非空白")
    void indentNegativeStripsLeadingWhitespace() {
        assertEquals("  a\nb\n", "    a\n  b".indent(-2));
        assertEquals("a\n", " a".indent(-9));
        // 坑: 空字符串 indent 后仍是空串, 不会补换行(与普通行不同)
        assertEquals("", "".indent(3));
    }

    // ------------------------------------------------------------------------
    // 场景 4~5: String.transform / describeConstable —— 均为 JDK 12 入库。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景4: transform —— 把解析函数链成从左往右读的一行代码")
    void transformChainsParsing() {
        Integer parsed = "  42  ".transform(String::trim).transform(Integer::parseInt);
        assertEquals(Integer.valueOf(42), parsed);
        // transform 只是 f.apply(this) 的链式写法, 语义与 JDK 8 的 Function 组合完全等价
        assertEquals("ok".transform(s -> s + "!"), "ok!");
    }

    @Test
    @DisplayName("场景5: describeConstable 实测返回实例自身, 不是带引号的源码字面量")
    void describeConstableReturnsTheInstanceItself() {
        String raw = "Hi\n中文\t\u00e9\"x";
        Optional<String> desc = raw.describeConstable();
        assertThat(desc).isPresent();
        // JDK 25 实测: 返回 Optional.of(this), 引号与转义包装是 ConstantUtils 的职责, 不在 String 上
        assertThat(desc.get()).isSameAs(raw);
    }

    // ------------------------------------------------------------------------
    // 场景 6: Files.mismatch —— JDK 12 入库。
    // 蓝绿两套节点配置疑似漂移, 逐字节找首个差异点, 比先全文读进内存再比较省一整份文件体积。
    // ------------------------------------------------------------------------

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("场景6: Files.mismatch —— 内容差一个字节时返回首个差异下标, 一致返回 -1")
    void filesMismatchLocatesFirstDiffByte() throws IOException {
        Path a = tempDir.resolve("app-a.yml");
        Path b = tempDir.resolve("app-b.yml");
        Files.writeString(a, "hello world");
        Files.writeString(b, "hello warld");
        // 'o' 与 'a' 在下标 7 处首次不同(JDK 25 实测值)
        assertEquals(7L, Files.mismatch(a, b));
        // 完全相同返回 -1(而不是 0)
        assertEquals(-1L, Files.mismatch(a, a));
        // 一空一满: 下标 0 即差异, 长度差本身不算不一致
        Path empty = tempDir.resolve("empty.yml");
        Files.createFile(empty);
        assertEquals(0L, Files.mismatch(empty, a));
        assertThrows(NoSuchFileException.class, () -> Files.mismatch(tempDir.resolve("nope"), a));
    }

    // ------------------------------------------------------------------------
    // 场景 7: Collectors.teeing —— JDK 12 入库。
    // 一次遍历同时产出两个统计量, 省掉"数据源只能消费一次"时被迫落两份中间集合的写法。
    // ------------------------------------------------------------------------

    /** 结果载体用 record(它本身是 JDK 16 语法, 见 v16), 这里只当不可变二元组使用。 */
    record MinMax(long min, long max) {}

    @Test
    @DisplayName("场景7: teeing —— 一条流同时算最大最小值与总和均值")
    void teeingCollectsTwoStatsInOnePass() {
        MinMax mm = Stream.of(5L, 3L, 8L, 1L).collect(Collectors.teeing(
                Collectors.minBy(Long::compareTo),
                Collectors.maxBy(Long::compareTo),
                (min, max) -> new MinMax(min.orElseThrow(), max.orElseThrow())));
        assertEquals(new MinMax(1L, 8L), mm);

        double[] sumAvg = Stream.of(1.0, 2.0, 3.0, 4.0).collect(Collectors.teeing(
                Collectors.summingDouble(d -> d),
                Collectors.averagingDouble(d -> d),
                (sum, avg) -> new double[]{sum, avg}));
        assertEquals(10.0, sumAvg[0], 0.0);
        assertEquals(2.5, sumAvg[1], 0.0);
    }

    // ------------------------------------------------------------------------
    // 场景 8~9: LocalDate.datesUntil —— 源码 javadoc 实测标注 @since 9, 非 JDK 12 新增;
    // 账单/排班/促销档期按天或按月展开成日期流的标配写法, 开区间的坑必须写进注释。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景8: datesUntil —— endDate 不出现, start==end 得到空流, Period 步长按月展开")
    void datesUntilExcludesEndDate() {
        LocalDate start = LocalDate.of(2026, 1, 1);
        // [start, end) 左闭右开: 1/1~1/4 只产出 3 天(JDK 25 实测)
        assertEquals(3L, start.datesUntil(start.plusDays(3)).count());
        assertEquals(0L, start.datesUntil(start).count());
        List<LocalDate> billDays = start.datesUntil(LocalDate.of(2026, 6, 1), Period.ofMonths(1)).toList();
        assertEquals(List.of("2026-01-01", "2026-02-01", "2026-03-01", "2026-04-01", "2026-05-01"),
                billDays.stream().map(Object::toString).toList());
    }

    @Test
    @DisplayName("场景9: datesUntil 边界 —— 零步长与倒退区间都抛 IllegalArgumentException")
    void datesUntilRejectsZeroStepAndBackwardRange() {
        LocalDate start = LocalDate.of(2026, 1, 1);
        IllegalArgumentException zeroStep =
                assertThrows(IllegalArgumentException.class, () -> start.datesUntil(start, Period.ZERO));
        assertEquals("step is zero", zeroStep.getMessage());
        IllegalArgumentException backward =
                assertThrows(IllegalArgumentException.class, () -> start.datesUntil(start.minusDays(1)));
        assertEquals("2025-12-31 < 2026-01-01", backward.getMessage());
    }

    // ------------------------------------------------------------------------
    // 场景 10: Stream.collect 重载辨析 —— JDK 25 实测 javap: Stream 只有 collect(Collector)
    // 与 collect(Supplier, BiConsumer, BiConsumer) 两种形态; 网传的
    // collect(Supplier, Collector) 两参数重载在 JDK 17/21/25 上都不存在, 不虚构, 只留注释。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景10: collect 三参数重载 —— 词频统计手写累加器, 归并函数负责并行合并")
    void collectThreeArgFormForWordFrequency() {
        Map<Integer, Long> lengthFreq = Stream.of("a", "bb", "cc", "ddd").collect(
                HashMap::new,
                (map, word) -> map.merge(word.length(), 1L, Long::sum),
                HashMap::putAll);
        assertEquals(new TreeMap<>(Map.of(1, 1L, 2, 2L, 3, 1L)), new TreeMap<>(lengthFreq));
        assertEquals(List.of("x", "y", "x"), Stream.of("x", "y", "x").collect(Collectors.toList()));
    }

    // ------------------------------------------------------------------------
    // 场景 11: NumberFormat.getCompactNumberInstance —— JDK 12 入库。
    // 报表大数中文压缩, 期望值全部来自 JDK 25 + 本地 CLDR 实测, 换 locale 数据要重测。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景11: 紧凑数字 —— 中文按万/亿进位, 英文按 K/M/B, 千元以内保留千分位")
    void compactNumberFormattingChineseUnits() {
        NumberFormat zh = NumberFormat.getCompactNumberInstance(Locale.CHINA, NumberFormat.Style.SHORT);
        NumberFormat zhLong = NumberFormat.getCompactNumberInstance(Locale.CHINA, NumberFormat.Style.LONG);
        NumberFormat en = NumberFormat.getCompactNumberInstance(Locale.US, NumberFormat.Style.SHORT);
        // 默认小数位为 0: 12345 截到"1万"(不是"1.2万")
        assertEquals("1万", zh.format(12_345));
        assertEquals("12万", zh.format(123_456));
        assertEquals("100万", zh.format(1_000_000));
        assertEquals("1亿", zh.format(123_456_789));
        assertEquals("10亿", zh.format(1_000_000_000));
        assertEquals("1亿", zhLong.format(123_456_789));
        // SHORT 与 LONG 在中文里输出相同(亿/万本身就是短标签), 差异体现在部分其他语言
        // 一万以下不进 compact: 1000 走普通分组格式
        assertEquals("1,000", zh.format(1_000));
        assertEquals("12K", en.format(12_345));
        assertEquals("1M", en.format(1_000_000));
        assertEquals("1B", en.format(1_000_000_000));
        zh.setMaximumFractionDigits(1);
        assertEquals("1.2万", zh.format(12_345));
        assertEquals("1.2亿", zh.format(123_456_789));
    }

    // ------------------------------------------------------------------------
    // 场景 12: JDK 12 的自定义伪区域 —— 公开 API 里找不到 createLocale(实测),
    // 这里只对 BCP47 解析的确定行为做断言, 伪能力本身以注释说明, 不硬造期望值。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景12: 伪区域标签的现实 —— 非法标签解析成 ROOT, 退化构造器只做小写化")
    void pseudoLocaleRealityCheck() {
        // "--x-" 开头的伪区域标签不是合法 BCP47, forLanguageTag 按规范解析失败退化为 ROOT
        assertThat(Locale.forLanguageTag("--x-fake-pseudo-loc-en-US")).isEqualTo(Locale.ROOT);
        Locale legacy = new Locale("--x-fake-pseudo-loc-en-US");
        // 被废弃的构造器不校验语言标签: 原样存入并小写化(JDK 25 实测), toLanguageTag 则归一为 und
        assertEquals("--x-fake-pseudo-loc-en-us", legacy.getLanguage());
        assertEquals("und", legacy.toLanguageTag());
    }
}
