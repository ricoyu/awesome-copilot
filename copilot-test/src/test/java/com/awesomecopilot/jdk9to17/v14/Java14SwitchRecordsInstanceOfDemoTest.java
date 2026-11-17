package com.awesomecopilot.jdk9to17.v14;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.net.URL;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * ============================================================================
 * 【JDK 14: switch 表达式定稿 + record / instanceof 模式 / 有益空指针首秀】
 * ============================================================================
 * 版本沿革:
 *   - switch 表达式: JDK 12 首次预览(JEP 325) → JDK 13 二预览(JEP 354) → JDK 14 定稿(JEP 361)。
 *     本类是它在本仓库的正式用例: 箭头分支、多标签合并、代码块分支配 yield。
 *   - instanceof 模式匹配: JDK 14 首次预览(JEP 305) → 二预览 JDK 15(JEP 344) → 定稿 JDK 16(JEP 394)。
 *   - record: JDK 14 首次预览(JEP 359) → 二预览 JDK 15(JEP 384) → 定稿 JDK 16(JEP 395)。
 *     14 预览期允许 record 被继承(非 final), 从 15 的二预览起改为隐式 final。
 *   - sealed: JDK 17 定稿(JEP 409)之前经历了 JDK 14(JEP 360)/15/16 三轮预览;
 *     "对 sealed 层次做穷尽 switch"的写法依赖 switch 模式匹配, 那是 JDK 21 定稿(JEP 441)的事,
 *     在 JDK 14 当时只能写成"分支 + default 抛异常"。本文件按 JDK 25 语法直接编译运行,
 *     两种写法各留一个用例并注释清楚当年的真实形态。
 *   - 有益的空指针提示(JEP 358): JDK 14 引入(JVM 参数 -XX:+ShowCodeDetailsInExceptionMessages
 *     开启), JDK 15 起默认开启, 25 上默认生效(实测)。前提: 字节码带 LocalVariableTable,
 *     maven-compiler-plugin 的 debug 参数默认 true, 因此消息里能看到变量名;
 *     若编译不带 -g, 实测变量名会退化成 <local1> 这类槽位号 —— 断言只依赖两种模式下都不变的片段。
 *   - java.net.URL 的多 String 构造器在 JDK 20 被标废弃(实测注解 since="20", forRemoval=false),
 *     替代是 java.net.URI 与 URL.of(URI, base) —— JDK 14 时代还是新 URL(spec) 的地盘, 注释交代。
 *
 * 一、是什么
 *   switch 表达式把"语句 switch"的 fallthrough 陷阱、破例 default、必须 break 三件套一并取消;
 *   instanceof 模式把"判断 + 强转 + 改名"三行压成一行; record 给出不可变数据载体的最短写法;
 *   有益 NPE 让空指针异常消息直接说出"哪个变量上的哪个调用落在了 null 引用"。
 *
 * 二、作用
 *   状态机/计费分档这类"按输入分发再算值"的代码变成表达式, 编译器接管穷尽性检查;
 *   类型分发与判空样板减少一个数量级; 线上 NPE 排查从"猜哪个引用为空"变成读消息。
 *
 * 三、典型生产场景(本类逐条覆盖)
 *   场景 1: 订单状态机分档给审批级别(枚举 selector, 穷尽可不写 default);
 *   场景 2: 报文错误码归类(String selector);
 *   场景 3: 批量折扣按件数分档(int selector + 多标签 + yield 代码块);
 *   场景 4~5: sealed 层次(圆/矩形/三角)算面积 —— JDK 21 式穷尽写法与 JDK 14 式 default 分支形态并存;
 *   场景 6: record 最小形态 —— 14 预览当时的语法边界; 完整能力见 v16;
 *   场景 7: instanceof 模式 + 守卫条件做消息分发;
 *   场景 8: 有益 NPE 消息实测包含"哪个调用 + 哪个引用";
 *   场景 9: URL 构造器废弃状态注解实测 + 解析功能不受影响。
 *
 * 四、使用边界/坑
 *   - yield 只在代码块分支里出现; 表达式形式没有 fallthrough, 也没有 default 漏分支还能编译的事;
 *   - switch 表达式的 selector 类型只有 枚举/String/整型族/char 与(定稿后才有模式的)引用类型;
 *   - instanceof 模式绑定变量的作用域是"条件为真能到达的分支", else 分支里不能直接用;
 *   - 有益 NPE 依赖调试信息, 精简发布镜像若关掉 -g 就没有变量名;
 *   - record/instanceof 模式在 14 上必须 --enable-preview 才能跑, 生产可用是 16 以后的事。
 * ============================================================================
 */
@DisplayName("JDK 14: switch 表达式定稿与 record/instanceof/NPE 三连预览 —— 定稿语法实测")
public class Java14SwitchRecordsInstanceOfDemoTest {

    // ------------------------------------------------------------------------
    // 场景 1~3: switch 表达式三种 selector。箭头是 12/13 两轮预览打磨出的最终形态(JEP 361)。
    // ------------------------------------------------------------------------

    enum ApprovalLevel { LOW, MID, HIGH }

    @Test
    @DisplayName("场景1: 枚举 selector —— 覆盖全部枚举常量时可以省掉 default")
    void switchExpressionOverEnumIsExhaustive() {
        int rank = switch (ApprovalLevel.HIGH) {
            case LOW -> 1;
            case MID -> 2;
            case HIGH -> 3;
        };
        assertEquals(3, rank);
    }

    @Test
    @DisplayName("场景2: String selector —— 多标签合并分支, 未覆盖输入必须走 default")
    void switchExpressionOverStringNeedsDefault() {
        assertEquals("blank-ish", label(""));
        assertEquals("blank-ish", label(" "));
        assertEquals("ok", label("ok"));
        assertEquals("other:x", label("x"));
    }

    private static String label(String s) {
        return switch (s) {
            case "", " " -> "blank-ish";
            case "ok" -> "ok";
            default -> "other:" + s;
        };
    }

    @Test
    @DisplayName("场景3: int selector + 多标签 + 代码块分支配 yield")
    void switchExpressionOverIntWithYieldBlock() {
        assertEquals("empty", bulk(0));
        assertEquals("small", bulk(2));
        // default 分支要算中间变量再出值 —— 这正是当年 yield 取代"临时变量+break"的动机
        assertEquals("bulk-3", bulk(7));
    }

    private static String bulk(int qty) {
        return switch (qty) {
            case 0 -> "empty";
            case 1, 2, 3 -> "small";
            default -> {
                int half = qty / 2;
                yield "bulk-" + half;
            }
        };
    }

    // ------------------------------------------------------------------------
    // 场景 4~5: sealed + record + switch 的 ADT 雏形。
    // sealed(JEP 360)在 14 只是预览, "按 sealed 成员穷尽匹配"要等 JDK 21 switch 模式定稿;
    // 因此这里同时保留"JDK 14 当年写得出"的 default 抛异常形态, 两种风格对照。
    // ------------------------------------------------------------------------

    sealed interface Shape permits Circle, Rect, Triangle {}

    /** 圆 —— record 语法 14 预览(JEP 359), 本类只演示最小形态, 完整能力见 v16/v17。 */
    record Circle(double r) implements Shape {}

    record Rect(double w, double h) implements Shape {}

    record Triangle(double base, double height) implements Shape {}

    @Test
    @DisplayName("场景4: sealed 层次穷尽匹配(21 定稿写法) —— 三个分支覆盖全部 permits, 不写 default")
    void sealedPatternSwitchIsExhaustiveWithoutDefault() {
        assertEquals(Math.PI, area(new Circle(1.0)), 0.0);
        assertEquals(6.0, area(new Rect(2.0, 3.0)), 0.0);
        assertEquals(10.0, area(new Triangle(4.0, 5.0)), 0.0);
    }

    private static double area(Shape shape) {
        // 注释: 在 JDK 14 上 case 里绑定类型是不可用的(模式匹配 switch 尚未存在),
        // 只能 instanceof 链或 default throw。这里按 25 的定稿语法直接穷尽 sealed。
        return switch (shape) {
            case Circle c -> Math.PI * c.r() * c.r();
            case Rect r -> r.w() * r.h();
            case Triangle t -> t.base() * t.height() / 2;
        };
    }

    @Test
    @DisplayName("场景5: 混用分支 + default 分支 —— JDK 14 年代处理未知子类型的标准形态")
    void mixedSwitchKeepsDefaultBranch() {
        assertEquals("circle:2.0", describe(new Circle(2.0)));
        // 只匹配了 Circle, Rect 落入 default: 类名字符串来自 JDK 25 实测
        assertEquals("unknown:Rect", describe(new Rect(1.0, 1.0)));
    }

    private static String describe(Shape shape) {
        return switch (shape) {
            case Circle c -> "circle:" + c.r();
            default -> "unknown:" + shape.getClass().getSimpleName();
        };
    }

    // ------------------------------------------------------------------------
    // 场景 6: record 最小形态。JDK 14 预览(JEP 359)当时的两个显著差异:
    //   a) 允许声明非 final 的 record(15 的二预览 JEP 384 起改为隐式 final);
    //   b) 使用必须带 --enable-preview, class 文件带 preview 标志位, 跨版本不能直接跑。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景6: record 最小形态 —— 规范构造器/访问器/值语义三件套")
    void minimalRecordStillCarriesValueSemantics() {
        Point origin = new Point(0, 0);
        Point same = new Point(0, 0);
        assertEquals("Point[x=0, y=0]", origin.toString());
        assertEquals(same, origin);
        assertEquals(same.hashCode(), origin.hashCode());
        assertThat(Point.class.getDeclaredFields()).hasSize(2); // 实例状态只能来自组件
    }

    record Point(int x, int y) {}

    // ------------------------------------------------------------------------
    // 场景 7: instanceof 模式(JEP 305, 14 首预览)。判定即绑定, 守卫直接跟在 && 后。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景7: instanceof 模式 + 守卫 —— 空串不满足守卫, 继续走后续分支")
    void instanceofPatternWithGuards() {
        assertEquals("other", typeOf(""));      // 守卫 !s.isEmpty() 为假, 整体条件不成立
        assertEquals("string:hi", typeOf("hi"));
        assertEquals("int:42", typeOf(42));
        assertEquals("list:2", typeOf(List.of(1, 2)));
    }

    private static String typeOf(Object o) {
        if (o instanceof String s && !s.isEmpty()) {
            return "string:" + s;
        } else if (o instanceof Integer i) {
            return "int:" + i;
        } else if (o instanceof List<?> list) {
            return "list:" + list.size();
        }
        return "other";
    }

    // ------------------------------------------------------------------------
    // 场景 8: 有益的空指针提示(JEP 358, JDK 14 引入/15 起默认开启)。
    // 消息期望值来自 JDK 25 + javac -g 实测(maven-compiler-plugin 默认 debug=true)。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景8: NPE 消息点名调用与引用 —— 变量/链式调用/数组元素三种形态实测")
    void helpfulNpeNamesTheNullReference() {
        // 三个辅助方法里的解引用都写成方法体内的直接语句(不用 lambda/方法引用),
        // 否则编译器插入 Objects.requireNonNull, 消息就不是 JEP 358 的点名句了。
        NullPointerException simple =
                assertThrows(NullPointerException.class, Java14SwitchRecordsInstanceOfDemoTest::npePlain);
        assertThat(simple.getMessage())
                .contains("Cannot invoke \"String.length()\"")
                .contains("\"target\" is null");

        NullPointerException chained =
                assertThrows(NullPointerException.class, Java14SwitchRecordsInstanceOfDemoTest::npeChained);
        assertThat(chained.getMessage())
                .contains("Cannot invoke \"java.util.Map.get(Object)\"")
                .contains("\"m\" is null");

        NullPointerException element =
                assertThrows(NullPointerException.class, Java14SwitchRecordsInstanceOfDemoTest::npeArray);
        assertThat(element.getMessage())
                .contains("Cannot invoke \"String.isEmpty()\"")
                .contains("\"arr[0]\" is null");
    }

    private static void npePlain() {
        String target = null;
        target.length();
    }

    private static void npeChained() {
        Map<String, List<String>> m = null;
        m.get("k").size();
    }

    private static void npeArray() {
        Object[] arr = new Object[1];
        arr[0] = null;
        ((String) arr[0]).isEmpty();
    }

    // ------------------------------------------------------------------------
    // 场景 9: java.net.URL 构造器废弃沿革。JDK 14 时代 URL(String) 仍是主流入口;
    // JDK 20 起被标注废弃(注解属性实测 since="20", forRemoval=false), 推荐 URI 解析或 URL.of。
    // 本用例只做离线解析, 不产生任何网络访问。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景9: URL(String) 注解实测 —— 20 起废弃但功能不变")
    void urlStringConstructorDeprecatedSinceTwenty() throws Exception {
        Constructor<?> ctor = URL.class.getConstructor(String.class);
        Deprecated annotation = ctor.getAnnotation(Deprecated.class);
        assertThat(annotation).isNotNull();
        assertEquals("20", annotation.since());
        assertThat(annotation.forRemoval()).isFalse();

        @SuppressWarnings("deprecation")
        URL url = new URL("https://example.com/a");
        assertEquals("example.com", url.getHost());
        assertEquals("/a", url.getPath());
    }
}
