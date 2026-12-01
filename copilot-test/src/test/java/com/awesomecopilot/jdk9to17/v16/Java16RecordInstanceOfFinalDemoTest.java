package com.awesomecopilot.jdk9to17.v16;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.InaccessibleObjectException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * ============================================================================
 * 【record 定稿】JEP 395 —— JDK 14/15 两次预览, JDK 16 正式可用
 * 【instanceof 模式匹配定稿】JEP 394 —— JDK 14/15 两次预览, JDK 16 正式可用
 * 【Stream.toList() 与 mapMulti】JDK 16 新增
 * 【强封装 JDK 内部 API】JEP 396
 * 【Unix-Domain Socket 通道】JEP 380
 * 【附加区域服务】JEP 379(day period B、glue pattern、时区本地化名)
 * ============================================================================
 * 一、这一版语言层的意义
 *   16 是 sealed 之前最后一块语法拼图: record 与 instanceof 模式匹配同时定稿,
 *   "不可变数据载体 + 带绑定的类型判断"第一次可以不带 --enable-preview 用在生产代码里。
 *   密封层次要等 17, switch 的模式匹配要等 21, 所以 16 这一档能做到的组合是
 *   record + 普通类层次 + instanceof 链, 这也是绝大多数业务代码今天的样子。
 *
 * 二、record 的要点(本类只补充 16 定稿时容易被误解的三处, 完整用法见 jdk17to25/v17)
 *   1. 不可变只到"引用"这一层: 组件是 List/Map/数组时, 传进来的实例如果可变,
 *      record 里的内容照样能被外部改 —— 要自己拷贝或用不可变集合;
 *   2. equals/hashCode/toString 由全部组件自动生成, 数组组件的 equals 是引用比较;
 *   3. record 能 implements 接口、能加静态工厂和领域方法, 但不能声明额外实例字段。
 *
 * 三、instanceof 模式匹配的作用
 *   把"判类型 + 强转 + 命名"三步并成一步, 并且编译器保证判空后变量 definite assignment。
 *   变量作用域遵循"作用域有限定(scope restriction)"规则: && 左侧、if 的否定分支里都能用,
 *   而 || 右侧、方法引用那种"方法体之外"的位置不能用 —— 这是 16 定稿时定下的规则, 21 的
 *   record 解构模式继续沿用同一套。
 *
 * 四、API 侧的实测结论(JDK 25.0.5.0.3 本机跑过, 断言值即实测输出)
 *   - Stream.toList() 允许 null, 返回的是 ImmutableCollections$ListN, 改它会抛
 *     UnsupportedOperationException;而 Collectors.toUnmodifiableList()/toUnmodifiableSet()
 *     遇到 null 直接抛 NullPointerException —— 两者不等价, 迁移时要看清楚;
 *   - Stream.mapMulti 与 flatMap 结果一致, 区别是它不要求为每个元素创建中间 Stream,
 *     展开逻辑多而元素量大时少一层对象分配;
 *   - JEP 396 之后反射访问 java.base 未 open 的包会抛 InaccessibleObjectException,
 *     消息里直接写着 module java.base does not "opens java.lang" to unnamed module,
 *     临时放行用 --add-opens java.base/java.lang=ALL-UNNAMED, 长期方案是换公开 API;
 *   - JEP 380 的 AF_UNIX 通道在本机 Windows 11 上可用(bind 到临时目录的 .sock 文件),
 *     跨平台代码要先试开一次, 抛 UnsupportedOperationException 就按跳过处理 —— ServerSocketChannel
    上并没有 isSupported(ProtocolFamily) 这种探测方法(本机 javap 确认只有 open()/open(ProtocolFamily));
 *   - JEP 379 让 DateTimeFormatter 的 'B'(day period)在英文下输出 in the morning /
 *     in the afternoon / at night, 并支持 "MMMM 'of' yyyy" 这种带介词的月份格式。
 * ============================================================================
 * <p>
 * Copyright: Copyright (c) 2026-11-16
 * <p>
 * Company: Awesome Copilot
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
@DisplayName("Java 16: record 与 instanceof 定稿、Stream.toList/mapMulti、强封装、AF_UNIX 通道")
public class Java16RecordInstanceOfFinalDemoTest {

    // ------------------------------------------------------------------------
    // 一、record 定稿(JEP 395)
    // ------------------------------------------------------------------------

    /** 组件里有可变集合的 record: 用来演示"浅不可变"这个坑。 */
    record TagBundle(List<String> tags, List<String> immutableTags) {
    }

    @Test
    @DisplayName("record 浅不可变: 传入可变 List 时, 外部改动会反映到 record 里")
    public void testRecordShallowImmutability() {
        List<String> mutable = new ArrayList<>();
        mutable.add("orig");
        TagBundle bundle = new TagBundle(mutable, List.of("fixed"));

        // 引用不可变(组件不能被换成别的 List), 但内容跟着传入实例走。
        mutable.add("injected");
        assertThat(bundle.tags()).containsExactly("orig", "injected");

        // 传不可变集合才是真安全: 想改会抛 UnsupportedOperationException。
        assertThrows(UnsupportedOperationException.class, () -> bundle.immutableTags().add("x"));
    }

    @Test
    @DisplayName("record 自动生成的 equals/hashCode/toString 覆盖全部组件")
    public void testRecordGeneratedMembers() {
        var a = new TagBundle(List.of("t1"), List.of("t2"));
        var b = new TagBundle(List.of("t1"), List.of("t2"));
        assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
        // toString 是 "TagBundle[tags=..., immutableTags=...]" 这种带组件名的形态, 日志直接可用。
        assertThat(a.toString()).startsWith("TagBundle[tags=[t1]").contains("immutableTags=[t2]");
    }

    @Test
    @DisplayName("局部 record + 静态工厂: 承载 stream 聚合的中间结果")
    public void testLocalRecordAndFactory() {
        // 只在方法内可见的 record, 适合当 stream 聚合的临时载体, 不用为它单独建 DTO 文件。
        record Count(String skuId, int quantity) {
            static Count of(String skuId, long quantity) {
                return new Count(skuId, Math.toIntExact(quantity));
            }
        }
        List<Count> top = Stream.of("A", "A", "B")
                .collect(Collectors.groupingBy(s -> s, Collectors.counting()))
                .entrySet().stream()
                .map(e -> Count.of(e.getKey(), e.getValue()))
                .sorted((x, y) -> Integer.compare(y.quantity(), x.quantity()))
                .toList();
        assertThat(top).containsExactly(new Count("A", 2), new Count("B", 1));
    }

    // ------------------------------------------------------------------------
    // 二、instanceof 模式匹配定稿(JEP 394)
    // ------------------------------------------------------------------------

    /** 用来做类型分支的老式入参。 */
    private static String describe(Object o) {
        if (o instanceof String s && !s.isBlank()) {
            // && 左侧绑定的变量, 右侧可直接用; 这里省掉了判类型后再强转。
            return "string:" + s.trim();
        } else if (o instanceof Number n) {
            return "number:" + n.intValue();
        } else if (!(o instanceof Boolean)) {
            // 否定形式里绑定的变量不能用(编译器无法确定它非空), 所以这里只判类型不命名。
            return "other:" + o;
        }
        return "bool";
    }

    @Test
    @DisplayName("instanceof 模式匹配: 判类型即绑定, && 短路里可用")
    public void testInstanceOfPatternBinding() {
        assertThat(describe("  hello  ")).isEqualTo("string:hello");
        assertThat(describe(42)).isEqualTo("number:42");
        assertThat(describe(List.of(1))).isEqualTo("other:[1]");
        assertThat(describe(Boolean.TRUE)).isEqualTo("bool");
    }

    @Test
    @DisplayName("instanceof 绑定变量可在后续条件里继续收窄类型")
    public void testInstanceOfWithNestedNarrowing() {
        Object value = "abc";
        if (value instanceof CharSequence cs) {
            assertThat(cs.length()).isEqualTo(3);
            if (cs instanceof String s) {
                assertThat(s.toUpperCase(Locale.ROOT)).isEqualTo("ABC");
            }
        } else {
            throw new AssertionError("不该走到这里");
        }
    }

    // ------------------------------------------------------------------------
    // 三、Stream.toList() 与 mapMulti(JDK 16)
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("Stream.toList() 允许 null 且结果不可修改; Collectors.toUnmodifiableList 遇 null 抛 NPE")
    public void testStreamToListVsUnmodifiableCollector() {
        List<String> withNull = Stream.of("a", null, "b").toList();
        assertThat(withNull).containsExactly("a", null, "b");
        // 返回的是 ImmutableCollections$ListN, 所以 add 会被拒。
        assertThrows(UnsupportedOperationException.class, () -> withNull.add("c"));

        assertThatThrownBy(() -> Stream.of("a", null).collect(Collectors.toUnmodifiableList()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Stream.of("a", null).collect(Collectors.toUnmodifiableSet()))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("mapMulti 与 flatMap 结果一致, 但不用为每个元素造中间 Stream")
    public void testMapMultiEqualsFlatMap() {
        List<Integer> viaFlatMap = Stream.of(1, 2, 3)
                .flatMap(i -> Stream.of(i, i * 10))
                .toList();
        List<Integer> viaMapMulti = Stream.of(1, 2, 3)
                .<Integer>mapMulti((i, consumer) -> {
                    consumer.accept(i);
                    consumer.accept(i * 10);
                })
                .toList();
        assertThat(viaMapMulti).isEqualTo(viaFlatMap).containsExactly(1, 10, 2, 20, 3, 30);
    }

    // ------------------------------------------------------------------------
    // 四、强封装 JDK 内部实现(JEP 396)
    // JDK 16 起默认拒绝反射访问未导出的内部 API, 老框架里那些 setAccessible 的黑魔法
    // 会在运行期直接抛 InaccessibleObjectException, 消息里点名是哪个模块的哪个包没 open,
    // 自己拼 --add-opens java.base/java.lang=ALL-UNNAMED 可以临时放行, 长期还是该换公开 API。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("反射访问 java.lang.String 私有字段抛 InaccessibleObjectException")
    public void testStrongEncapsulationOfJdkInternals() {
        // lambda 里不能带返回值: assertThrows 收的是 Executable(void), 这里只要求表达式被执行。
        InaccessibleObjectException thrown = assertThrows(InaccessibleObjectException.class, () -> {
            var field = String.class.getDeclaredField("value");
            field.setAccessible(true);
            field.get("x");
        });
        // 实测消息只点名缺哪个包的 open, 不会替你把 --add-opens 参数写出来:
        //   module java.base does not "opens java.lang" to unnamed module @...
        assertThat(thrown).hasMessageContaining("does not \"opens java.lang\"")
                .hasMessageContaining("module java.base");
    }

    // ------------------------------------------------------------------------
    // 五、Unix-Domain Socket 通道(JEP 380)
    // 同机进程通信(应用与本地 agent/守护进程)用 AF_UNIX 比 127.0.0.1:port 省掉 TCP 栈,
    // 不占端口、不会被防火墙拦, 权限由 socket 文件的文件系统权限决定。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("AF_UNIX 通道在同机传一段字节(本机 Windows 11 实测支持)")
    public void testUnixDomainSocketChannel(@TempDir Path dir) throws Exception {
        Path socketFile = dir.resolve("demo.sock");
        UnixDomainSocketAddress address = UnixDomainSocketAddress.of(socketFile);

        // ServerSocketChannel 没有 isSupported(ProtocolFamily) 这种静态探测方法(本机 javap 确认只有 open()),
        // 是否支持只能试开一次: 平台不支持时 open 抛 UnsupportedOperationException, 这里按"跳过"处理。
        ServerSocketChannel opened;
        try {
            opened = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
        } catch (UnsupportedOperationException e) {
            Assumptions.abort("当前 JDK/操作系统不支持 AF_UNIX 通道, 跳过");
            return;
        }

        try (ServerSocketChannel server = opened) {
            server.bind(address);

            Thread clientThread = new Thread(() -> {
                try (SocketChannel client = SocketChannel.open(StandardProtocolFamily.UNIX)) {
                    client.connect(address);
                    client.write(ByteBuffer.wrap("ping".getBytes(StandardCharsets.UTF_8)));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            clientThread.start();

            ByteBuffer buffer = ByteBuffer.allocate(16);
            try (SocketChannel accepted = server.accept()) {
                while (buffer.position() < 4 && accepted.read(buffer) >= 0) {
                    // 阻塞式读, 攒够 4 字节再退出循环
                }
            }
            clientThread.join(2000);

            buffer.flip();
            byte[] received = new byte[buffer.remaining()];
            buffer.get(received);
            assertThat(new String(received, StandardCharsets.UTF_8)).isEqualTo("ping");
        }
    }

    // ------------------------------------------------------------------------
    // 六、附加区域服务(JEP 379)
    // 'B' 是 day period(时段名), 和 'a'(AM/PM)互补; 另外月份可以写成 "MMMM 'of' yyyy" 这种带介词的形式。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("DateTimeFormatter 的 B 输出时段名, MMMM 'of' yyyy 输出带介词的月份")
    public void testDayPeriodAndGluePattern() {
        ZoneId zone = ZoneId.systemDefault();
        assertThat(hourText(9, zone)).isEqualTo("in the morning");
        assertThat(hourText(15, zone)).isEqualTo("in the afternoon");
        assertThat(hourText(23, zone)).isEqualTo("at night");

        String glue = LocalDateTime.of(2026, 1, 1, 9, 0).atZone(zone)
                .format(DateTimeFormatter.ofPattern("MMMM 'of' yyyy", Locale.ENGLISH));
        assertThat(glue).isEqualTo("January of 2026");
    }

    private static String hourText(int hour, ZoneId zone) {
        return LocalDateTime.of(2026, 1, 1, hour, 30).atZone(zone)
                .format(DateTimeFormatter.ofPattern("B", Locale.ENGLISH));
    }

    // ------------------------------------------------------------------------
    // 其它 JDK 16 变化登记(不适合写断言):
    //   JEP 338 Vector API、JEP 389 Foreign Linker API 都是 incubator, 需要 --add-modules,
    //   生产代码不要碰;JEP 390 给 javac 加了按内容编译的 API;JEP 392 让 jpackage 进 incubator,
    //   到 17 才定稿。日常开发里能直接感知的就是本类这六组。
    // ------------------------------------------------------------------------
}
