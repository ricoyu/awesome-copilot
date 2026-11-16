package com.awesomecopilot.jdk17to25.v25;

import module java.base;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * ============================================================================
 * 【Java 25 (LTS)】两个"减负型"语言定稿(均标注"预览引入 → 定稿"):
 *   A. JEP 511 Module Import Declarations:
 *      预览引入 JDK 23(JEP 476) → 24 二预览(JEP 494) → 定稿 JDK 25(JEP 511)。
 *   B. JEP 513 Flexible Constructor Bodies:
 *      预览引入 JDK 22(JEP 447) → 23 二预览(JEP 482) → 24 三预览(JEP 492)
 *      → 定稿 JDK 25(JEP 513)。
 * ============================================================================
 *
 * ## A. `import module java.base;` —— 一行顶几十行 import
 *
 * 语义: 把模块的"所有导出包"导入进来, 类型按简单名解析。与显式 import 共存时
 * 显式优先; 跨模块重名包(如 java.sql.Date 与 java.util.Date 所在包)需显式声明消歧。
 *
 * 生产定位(重要, 别用错):
 *   ✔ 脚本类: 一次性数据订正 / 迁移小工具 / 教学示例 / JBang-style 单文件工具
 *     —— 与 JEP 512"紧凑源文件"(java Foo.java 直接跑) 组合, 一个文件十几行 import
 *     归零, 工具代码体量骤降。
 *   ✘ 大型工程主源码不推荐: IDE 自动 import 已经解决了痛点, 模块通配会引入
 *     命名冲突面与评审可追溯性问题。规范上请写进"仅限 tools/ 与 scripts/ 包"。
 *
 * 本文件即活体演示: 除 JUnit 三个注解外, java.base 全家(List/Map/Stream/Duration/
 * LocalDate/HttpClient...) 无需逐包 import 直接用 —— 下面测试体里能看见效果。
 *
 * ## B. 灵活构造器体: super(...) 之前可以有语句了
 *
 * 旧规则(JLS 硬规定): 显式构造器第一条语句必须是 this(...) 或 super(...)。
 * 导致两大生产顽疾:
 *   1. "参数先校验, 再生成父类消息"做不到 —— 只能把校验塞进 super(...) 的参数表达式里,
 *      于是出现 `super(check(module, code, msg))` 这种把业务校验藏进静态黑箱的丑核;
 *   2. final 字段必须先调父类构造器再赋值, 但"计算字段的中间态"若抛异常,
 *      半初始化对象(已注册进监听器/线程池)照样泄漏出去 —— fail-fast 无从做起。
 *
 * 25 定稿规则(可编译执行于本文件下半部分):
 *   - super()/this() 之前允许任意语句, 但对 this 引用受限(只能读写自己即将赋值的
 *     final 字段/调用静态方法), 防止父类未初始化就用 this 逃逸 —— 编译器检查;
 *   - 父构造器抛异常时对象压根没发布, 天然杜绝"半初始化泄漏"。
 * ============================================================================
 */
@DisplayName("Java 25: 模块导入声明 + 灵活构造器体(双定稿)")
public class Java25ModuleImportAndFlexibleConstructorDemoTest {

    // ---------------------------------------------------------------- A
    @Test
    @DisplayName("import module java.base: List/Map/Stream/Duration/LocalDate 零 import 直用")
    void moduleImportInAction() {
        // 没有任何显式 java.* import —— 全靠 `import module java.base;`
        Stream<String> names = List.of("tom", "jerry").stream().map(String::toUpperCase);
        Map<Integer, String> joined = Stream.of(1, 2).collect(Collectors.toMap(i -> i, i -> "k" + i));
        LocalDate epoch = LocalDate.ofEpochDay(0);
        String text = """
                module-import demo
                date=%s
                """.formatted(epoch.plusDays(2));   // LocalDate 代数(纯日期) vs Duration(时刻差) —— 后者 plus 会抛 UnsupportedTemporalType

        Assertions.assertEquals(List.of("TOM", "JERRY"), names.toList());
        Assertions.assertEquals(2, joined.size());
        Assertions.assertTrue(text.contains("1970-01-03"));   // epochDay(0)=1970-01-01, +2 天

        // 与显式 import 共存: 显式优先; 冲突类型必须显式(如 java.sql.Date vs java.util.Date)
        BigInteger big = new BigInteger("2").pow(128);
        Assertions.assertEquals(39, big.toString().length());
    }

    // ---------------------------------------------------------------- B
    /**
     * 生产场景: 业务异常类。要求 ——
     *   1. 错误码必须落在 [10000, 99999](公司规范段), 违规参数要"在创建对象前"就失败;
     *   2. 父类 RuntimeException 的 message 需要用**已经校验过的字段**拼出来;
     *   3. 老写法(22~24 无法在 super 前写语句)只能 `super(buildMessage(...))` 把
     *      校验和拼装都塞进静态方法, 堆栈首帧扑朔迷离。
     */
    static final class BizException extends RuntimeException {
        private final int code;
        private final String module;

        BizException(String module, int code, String detail) {
            // ---- super 之前的"预备区": 只能碰局部变量/静态方法/即将赋值的 final 字段 ----
            if (module == null || module.isBlank()) {
                throw new IllegalArgumentException("module 必填");     // fail-fast: 连对象都没构造出来
            }
            if (code < 10_000 || code > 99_999) {
                throw new IllegalArgumentException("错误码越界: " + code);   // 生产里这行省下无数次"半初始化异常被吞"
            }
            this.module = module;                               // 定稿规则: super 前允许给 this 的字段赋值
            this.code = code;
            String message = "[%s/%d] %s".formatted(module, code, detail);   // 用校验后的干净值拼父类消息
            super(message);
            // ---- super 之后: 常规初始化区, this 完全可用 ----
            // 定稿红利: 到这里 this 才"完全可用", 常规注册/埋点逻辑放这里最安全
        }

        int code() { return code; }
        String module() { return module; }
    }

    @Test
    @DisplayName("灵活构造器体: 先校验后 super, 半初始化对象无处遁形")
    void flexibleConstructorBodies() {
        BizException ok = new BizException("SETTLE", 41002, "金额不平");
        Assertions.assertEquals("[SETTLE/41002] 金额不平", ok.getMessage());
        Assertions.assertEquals("SETTLE", ok.module());

        // 参数非法 → 抛的甚至是另一个异常, 且 BizException 对象从未诞生(不可能被 finalize/监控误采集)
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new BizException("SETTLE", 7, "越界错误码"));

        // 旧时代(≤21)等价逻辑必须写成 super(msg) 一行内联所有校验, 或引入 Builder —— 对比阅读
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new BizException(" ", 41002, "空模块名"));
    }

    // 另一处演示: this(...) 委托构造器同样允许前置语句
    static final class QueryFilter {
        private final int limit;
        private final String orderBy;

        QueryFilter(int limitRaw) {
            int limit = Math.max(1, Math.min(limitRaw, 500));   // 钳位(生产: 分页护栏)
            String orderBy = "created_at";                        // 白名单默认值
            this(orderBy, limit);                                 // 25 起: 先算好, 再 this(...) 委托
        }

        private QueryFilter(String orderBy, int limit) {
            this.orderBy = orderBy;
            this.limit = limit;
        }

        int limit() { return limit; }
    }

    @Test
    @DisplayName("this(...) 委托前置语句: 归一化参数后再生成对象")
    void statementsBeforeThis() {
        Assertions.assertEquals(500, new QueryFilter(9999).limit());    // 越界分页被钳位
        Assertions.assertEquals(1, new QueryFilter(0).limit());
    }

    /*
     * ------------------------------------------------------------------------
     * 附 25 其他定稿(行为级/工具级, 无代码可回归处放注释):
     *   JEP 512 紧凑源文件与实例 main:
     *     预览引入 JDK 21(JEP 445) → 22 二预览(JEP 463) → 23 三预览(JEP 477)
     *     → 24 四预览(JEP 495) → 定稿 JDK 25(JEP 512)。
     *     class Hello { void main() { System.out.println("hi"); } }   // java Hello.java 直接跑
     *     —— 默认包/默认方法/无需 public static void main(String[])。
     *   JEP 519 紧凑对象头: 24 实验(JEP 450) → 25 转正(JEP 519), 无预览阶段;
     *     对象头 12→8 字节, -XX:+UseCompactObjectHeaders。
     *   JEP 521 分代 Shenandoah: 24 实验(JEP 404) → 25 转正(JEP 521), 无预览阶段。
     *   JEP 510 KDF: 预览引入 24(JEP 478) → 25 定稿(510), 见下一文件。
     *   仍在预览(预览引入版本 → 当前状态):
     *     JEP 470 PEM(25 首次预览) / JEP 502 StableValue(25 首次预览)
     *     / JEP 505 结构化并发(19 孵化 → 25 第五预览)
     *     / JEP 507 原始类型模式(23 首次预览 → 25 第三预览)。
     * ------------------------------------------------------------------------
     */
}
