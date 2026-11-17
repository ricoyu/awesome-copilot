package com.awesomecopilot.jdk9to17.v10;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.CharArrayWriter;
import java.io.StringReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Parameter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ============================================================================
 * 【JDK 10: var 与只读集合工厂】JEP 286 —— JDK 10(2018-03, 非 LTS)直接定稿, 无预览期
 * ============================================================================
 * 版本沿革: 局部变量类型推断 var 由 JEP 286 在 JDK 10 一次定稿;
 * List/Set/Map.copyOf 与 Collectors.toUnmodifiableList/Set/Map、Collectors.filtering/
 * flatMapping、Charset 规范化、Reader.transferTo 同属 JDK 10 的 API 补充。
 * 全部能力在 JDK 25 上可直接使用, 无需任何编译开关。
 *
 * 一、是什么
 *   var 不是新类型, 也不产生动态语义: 编译器按初始化表达式推断出确定类型并写回字节码,
 *   推断完成后变量与显式声明一字不差。copyOf/toUnmodifiable* 则补齐了 JDK 9 工厂的
 *   "从可变集合安全取出快照"这一半能力。
 *
 * 二、作用
 *   1. var 消掉泛型嵌套时的声明右侧长串, 如 var cache = new ConcurrentHashMap<String, List<Item>>();
 *   2. copyOf 对不可变集合直接复用同一实例(零拷贝), 对可变集合做拒绝 null 的深一层快照;
 *   3. toUnmodifiableList/Set/Map 让流收集结果天然不可变, 可安全跨线程共享;
 *   4. filtering/flatMapping 让 groupingBy 的 downstream 先过滤/先展开再归集;
 *   5. JDK 10 还规范化了 Charset 查找: 别名解析后 name() 统一返回 IANA 规范名。
 *
 * 三、典型生产场景(本类逐条覆盖)
 *   场景 1  var 基础推断与编译期定型;
 *   场景 2  var 的合法边界: try-with-resources 与增强 for 里可用, 字段/参数/返回值不可用;
 *   场景 3  var 接 Optional 后方法链依然类型安全;
 *   场景 4  copyOf 的复用行为与快照语义;
 *   场景 5  Collectors.toUnmodifiable* 与 unmodifiableList 包装视图的区别, 重复键报错;
 *   场景 6  Collectors.filtering 与 flatMapping;
 *   场景 7  反射读取构造器 Parameter 列表(框架绑定入参的入口);
 *   场景 8  Charset 的 IANA 规范名与别名查找;
 *   场景 9  Reader.transferTo 与分块 read(char[],int,int)。
 *
 * 四、使用边界与坑
 *   - var 不能用于字段、方法参数、方法返回类型, 不能以 null 初始化, 不能作数组元素类型;
 *   - lambda 形参上写 var 是 JDK 11 才放开的(JEP 286 明确排除), 见 v11 demo;
 *   - var 推断结果一旦确定就不可变: var list = new ArrayList<String>() 后它只能是 ArrayList,
 *     右侧换实现类而左侧沿用变量名, 是代码评审里要盯的错位点;
 *   - 运行时侧的改动(本类不断言): AppCDS(JEP 310)缩短启动时间, JVM 开始按容器配额
 *     识别 CPU 与内存上限, G1 的 Full GC 改为区域间并行(JEP 307), 三者都在 VM 实现层。
 * ============================================================================
 */
@DisplayName("JDK 10: var 局部推断与只读集合 —— 生产场景用例")
public class Java10VarAndImmutableDemoTest {

    // ------------------------------------------------------------------------
    // 场景 7 领域模型: 退款单
    // 构造器参数列表供反射用例读取; 构造器与本测试类同属一个 nest, 直接调用无需 setAccessible。
    // ------------------------------------------------------------------------

    static final class RefundOrder {
        private final String orderId;
        private final long amountCents;

        RefundOrder(String orderId, long amountCents) {
            this.orderId = orderId;
            this.amountCents = amountCents;
        }

        String orderId() {
            return orderId;
        }

        long amountCents() {
            return amountCents;
        }
    }

    @Test
    @DisplayName("场景1: var 局部变量推断 —— 类型编译期确定, 字节码与显式声明一致(JEP 286)")
    void varLocalInference() {
        var names = new ArrayList<String>();
        names.add("copilot");
        var counter = 0;                       // 推断为 int, 后续 counter = "x" 不能编译
        counter++;
        var total = 0;
        for (var entry : Map.of("a", 1, "b", 2).entrySet()) {
            total += entry.getValue();         // entry 推断为 Map.Entry<String,Integer>
        }
        assertThat(names).containsExactly("copilot");
        assertThat(counter).isEqualTo(1);
        assertThat(total).isEqualTo(3);
        // var 只是省字面, 运行期类型仍是具体的 ArrayList
        assertThat(names).isExactlyInstanceOf(ArrayList.class);
    }

    @Test
    @DisplayName("场景2: var 的合法与非法位置 —— try-with-resources/增强 for 可用, 字段与参数不可用")
    void varUsageBoundaries() throws Exception {
        CharArrayWriter writer = new CharArrayWriter();
        // JDK 10 起 try(...) 的资源声明可用 var; 右侧类型由构造表达式确定
        try (var reader = new BufferedReader(new StringReader("var-in-twar"))) {
            reader.transferTo(writer);
        }
        assertThat(writer.toString()).isEqualTo("var-in-twar");
        // 非法写法(放这里都过不了编译, 留给注释说明):
        //   var field = ...;        -> 字段不允许 var
        //   void m(var x) {}        -> 方法参数不允许 var
        //   var m() { return 1; }   -> 返回类型不允许 var
        //   var bad = null;         -> 无从推断, 编译错误
        var empty = Optional.empty();          // 推断为 Optional<Object>, 想带类型仍需显式声明
        assertThat(empty).isEmpty();
    }

    @Test
    @DisplayName("场景3: var 接 Optional 后方法链依然类型安全")
    void varKeepsGenericsOnChains() {
        var refund = Optional.of("12.5");
        var amountCents = refund
                .map(Double::parseDouble)
                .filter(value -> value > 0)
                .map(value -> value * 100);
        // amountCents 被推断成 Optional<Double>, 每一步的 lambda 参数仍是精确类型
        assertThat(amountCents.orElse(0d)).isEqualTo(1250d);
        assertThat(refund.map(s -> s.length())).contains(4);
    }

    @Test
    @DisplayName("场景4: List/Set/Map.copyOf —— 对不可变集合复用实例, 对可变集合做拒绝 null 的快照")
    void copyOfSnapshotAndReuse() {
        List<Integer> immutable = List.of(1, 2);
        Set<Integer> immutableSet = Set.of(1);
        Map<String, Integer> immutableMap = Map.of("a", 1);
        // 源已是 JDK 9 工厂造的不可变集合: copyOf 直接返回同一对象, 零拷贝
        assertThat(List.copyOf(immutable)).isSameAs(immutable);
        assertThat(Set.copyOf(immutableSet)).isSameAs(immutableSet);
        assertThat(Map.copyOf(immutableMap)).isSameAs(immutableMap);
        // 源是可变集合: 得到真正的快照, 之后源怎么改都影响不到副本
        List<Integer> mutable = new ArrayList<>(List.of(1, 2));
        List<Integer> snapshot = List.copyOf(mutable);
        mutable.add(3);
        assertThat(snapshot).containsExactly(1, 2);
        assertThatThrownBy(() -> snapshot.add(9)).isInstanceOf(UnsupportedOperationException.class);
        // 快照同样拒绝 null 元素, 规则与 List.of 相同
        assertThatThrownBy(() -> List.copyOf(Arrays.asList("a", null)))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("场景5: Collectors.toUnmodifiable* —— 收集即不可变; 与包装视图的区别; 重复键报错")
    void collectorsToUnmodifiable() {
        var collected = Stream.of(3, 1, 2, 3).collect(Collectors.toUnmodifiableList());
        assertThat(collected).containsExactly(3, 1, 2, 3);
        assertThatThrownBy(() -> collected.add(9)).isInstanceOf(UnsupportedOperationException.class);
        assertThat(Stream.of("a", "b", "a").collect(Collectors.toUnmodifiableSet()))
                .containsExactlyInAnyOrder("a", "b");
        assertThat(Stream.of("x", "y").collect(Collectors.toUnmodifiableMap(s -> s, String::length)))
                .containsOnly(Map.entry("x", 1), Map.entry("y", 1));
        // 键重复且没有 merge 函数: 与 Collectors.toMap 一致, 抛 IllegalStateException
        assertThatThrownBy(() -> Stream.of("x", "x").collect(Collectors.toUnmodifiableMap(s -> s, s -> s)))
                .isInstanceOf(IllegalStateException.class);
        // 对照: Collections.unmodifiableList 是包装视图, 源列表后续新增会反映到视图里, 它不是快照
        List<String> base = new ArrayList<>();
        List<String> view = Collections.unmodifiableList(base);
        base.add("late");
        assertThat(view).containsExactly("late");
    }

    @Test
    @DisplayName("场景6: Collectors.filtering 与 flatMapping —— groupingBy 下游先过滤/先展开再归集")
    void filteringAndFlatMapping() {
        Map<String, List<Integer>> byParity = Stream.of(1, 2, 3, 4, 5, 6).collect(
                Collectors.groupingBy(i -> i % 2 == 0 ? "even" : "odd",
                        Collectors.filtering(i -> i > 2, Collectors.toList())));
        // 不满足 filtering 条件的元素不进入下游, 而不是进入后再删
        assertThat(byParity).containsEntry("even", List.of(4, 6)).containsEntry("odd", List.of(3, 5));
        Map<String, List<String>> tags = Stream.of(List.of("a,b"), List.of("c")).collect(
                Collectors.groupingBy(l -> "x",
                        Collectors.flatMapping(l -> l.stream().flatMap(s -> Arrays.stream(s.split(","))),
                                Collectors.toList())));
        assertThat(tags.values().iterator().next()).containsExactly("a", "b", "c");
    }

    @Test
    @DisplayName("场景7: 反射读取构造器参数 —— Constructor.getParameters 与 Parameter(JDK 8 引入, 框架入口)")
    void constructorParametersReflection() throws Exception {
        Constructor<?> ctor = RefundOrder.class.getDeclaredConstructor(String.class, long.class);
        Parameter[] params = ctor.getParameters();
        assertThat(ctor.getParameterCount()).isEqualTo(2);
        assertThat(params[0].getType()).isEqualTo(String.class);
        assertThat(params[1].getType()).isEqualTo(long.class);
        // 形参名要编译期开 -parameters 才能取到, 否则是 arg0/arg1; 本用例只断言与构建参数无关的事实
        RefundOrder created = (RefundOrder) ctor.newInstance("RO-9", 990L);
        assertThat(created.orderId()).isEqualTo("RO-9");
        assertThat(created.amountCents()).isEqualTo(990L);
    }

    @Test
    @DisplayName("场景8: Charset 的 IANA 规范名 —— 别名查找归一, name() 不再随写法漂移")
    void charsetCanonicalNames() {
        assertThat(StandardCharsets.UTF_8.name()).isEqualTo("UTF-8");
        Charset looked = Charset.forName("utf8");
        // 任意大小写的别名都解析到同一个规范实例, 比较时可用 == 之外仍推荐 equals
        assertThat(looked).isSameAs(StandardCharsets.UTF_8);
        assertThat(looked.name()).isEqualTo("UTF-8");
        // 别名表本身是区分大小写的集合: 登记的是大写 UTF8 与 unicode-1-1-utf-8
        assertThat(looked.aliases()).contains("UTF8").doesNotContain("utf8");
    }

    @Test
    @DisplayName("场景9: Reader.transferTo 与分块 read(char[],int,int) —— 字符流的整段搬运")
    void readerTransferToAndChunkedRead() throws Exception {
        CharArrayWriter writer = new CharArrayWriter();
        new StringReader("abcdef").transferTo(writer);
        assertThat(writer.toString()).isEqualTo("abcdef");
        StringReader reader = new StringReader("abcdef");
        char[] buffer = new char[4];
        assertThat(reader.read(buffer, 0, 4)).isEqualTo(4);
        assertThat(new String(buffer, 0, 4)).isEqualTo("abcd");
        assertThat(reader.read(buffer, 0, 4)).isEqualTo(2);   // 尾批不满一个缓冲
        assertThat(new String(buffer, 0, 2)).isEqualTo("ef");
        assertThat(reader.read(buffer, 0, 4)).isEqualTo(-1);  // 读尽返回 -1
    }
}
