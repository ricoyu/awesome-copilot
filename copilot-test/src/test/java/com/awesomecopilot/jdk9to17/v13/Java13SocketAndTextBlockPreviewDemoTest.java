package com.awesomecopilot.jdk9to17.v13;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.Console;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * ============================================================================
 * 【JDK 13: 阻塞 Socket 换心脏 + 文本块预览期的 String 伴生方法】
 * ============================================================================
 * 版本沿革:
 *   - JEP 353(JDK 13): java.net.Socket / ServerSocket 底层实现由 PlainSocketImpl 换成
 *     NioSocketImpl —— 纯实现替换, 公开 API 没有新增 reconfigure(): 网传的
 *     Socket#reconfigure / setBlocking / isBlocking 从未进入 GA API(实测 JDK 17/21/25 的
 *     javap 均无这三个方法, 定稿版 JEP 353 全文也不提它们)。要切换阻塞模式, 13 上
 *     与现在一样走 SocketChannel#configureBlocking。JEP 353 的价值在于: I/O 不再占用
 *     线程栈做缓冲、用 java.util.concurrent 锁替代 synchronized、为虚拟线程铺路,
 *     且线程 dump 里阻塞在 read 的栈帧变成纯 Java 栈, 排查更干净。
 *   - JEP 350(JDK 13) Dynamic CDS、JEP 351(JDK 13) ZGC 归还未用内存 —— 均属 JVM/GC 行为,
 *     单测无法直接断言, 只在注释交代意义。
 *   - 文本块: JDK 13 首次预览(JEP 355), JDK 14 二预览(JEP 368), JDK 15 定稿(JEP 378);
 *     String.stripIndent / translateEscapes 是前两个预览期挂在 String 上的伴生 API,
 *     JDK 25 源码 javadoc 标注 @since 15(随定稿转正)。真正的文本块用例在 v15。
 *     注意 String.stripTrailing 与预览无关, 它是 JDK 11 的 strip 家族成员, 本类如实标注。
 *   - "Context-specific Console"类改进只影响控制台存在与否, 单测进程里 System.console()
 *     实测为 null, 相关用例用 assumeTrue 跳过并注释原因。
 *
 * 一、是什么
 *   JDK 13 时代可演示的公开面: Socket/ServerSocket 的 setOption/getOption/supportedOptions
 *   (源码 javadoc 标注 @since 9, JDK 13 的新实现让它们统一走 NioSocketImpl),
 *   以及 stripIndent/translateEscapes 两个文本排版方法。
 *
 * 二、作用
 *   选项 API 用同一套 SocketOption 常量贯通阻塞 IO 与 NIO; stripIndent/translateEscapes
 *   把"从外部模板/配置里读进来的带缩进、带字面转义的文本"归一化, 不再手写状态机。
 *
 * 三、典型生产场景(本类逐条覆盖)
 *   场景 1: 长连接推送服务在建连后开 TCP_NODELAY 消灭小包延迟 —— setOption/getOption 回读;
 *   场景 2: 网关按会话动态调收发缓冲区 —— ServerSocket.setOption(SO_RCVBUF) 与 legacy getter 一致性;
 *   场景 3: 本机回环 echo 全链路(连接/读写/关闭)验证 13 换心脏后行为兼容 —— 1 秒内完成;
 *   场景 4: 阻塞 Socket 与 channel 系 Socket 的 getChannel 差异, 以及非阻塞读"没数据返回 0";
 *   场景 5~6: stripIndent 归一模板公共缩进; translateEscapes 展开 \n/\t/八进制并拒绝 ＼u 与非法转义;
 *   场景 7: Console 格式化在无控制台环境按前提跳过。
 *
 * 四、使用边界/坑
 *   - getOption(TCP_NODELAY) 未显式设置时返回 false(JDK 25 实测), 不是 null;
 *   - SO_TIMEOUT 不在 StandardSocketOptions 常量表里(实测编译失败), 读超时仍走 setSoTimeout;
 *   - translateEscapes 按 javadoc @implNote 明确不处理 ＼uXXXX —— Unicode 转义是编译器在
 *     词法阶段就翻译掉的, 运行期字符串里不会出现"合法的 ＼u 文本转义", 遇到即抛异常;
 *   - stripIndent 的空行处理: 只由空白组成的行视为空行, 不参与最小缩进统计。
 * ============================================================================
 */
@DisplayName("JDK 13: Socket 重实现(NIO 心脏)与文本块预览期 String 伴生方法 —— 回环实测")
public class Java13SocketAndTextBlockPreviewDemoTest {

    // ------------------------------------------------------------------------
    // 场景 1~2: 选项 API。reconfigure 不在公开 API(沿革块已注明), 这里演示的就是
    // JDK 13 新实现下真正可用的那组 SocketOption 读写口子, 全部走 127.0.0.1 临时端口。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景1: 已连接 Socket 上设 TCP_NODELAY 并读回 —— setOption 返回自身可链式")
    void connectedSocketTcpNoDelayRoundTrip() throws IOException {
        try (ServerSocket server = new ServerSocket(0); Socket client = new Socket()) {
            Thread acceptor = acceptAndClose(server);
            client.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(),
                    server.getLocalPort()), 900);

            // JDK 25 实测: 未显式设置时 getOption 返回 false, 而不是 null
            assertEquals(Boolean.FALSE, client.getOption(StandardSocketOptions.TCP_NODELAY));
            Socket returned = client.setOption(StandardSocketOptions.TCP_NODELAY, true);
            assertThat(returned).isSameAs(client);
            assertEquals(Boolean.TRUE, client.getOption(StandardSocketOptions.TCP_NODELAY));
            // JDK 13 之前的 legacy getter 与选项 API 读到的必须是同一个事实
            assertThat(client.getTcpNoDelay()).isTrue();
            // JEP 353 换的是心脏: 阻塞 API 建出来的 Socket 依旧没有关联 channel(实测 null)
            assertThat(client.getChannel()).isNull();
            joinQuietly(acceptor);
        }
    }

    @Test
    @DisplayName("场景1补充: supportedOptions 集合 —— 客户端集与服务器监听套接字集不同")
    void supportedOptionsReflectSocketRole() throws IOException {
        try (Socket unconnected = new Socket()) {
            assertThat(unconnected.supportedOptions())
                    .contains(StandardSocketOptions.TCP_NODELAY, StandardSocketOptions.SO_LINGER,
                            StandardSocketOptions.SO_RCVBUF, StandardSocketOptions.SO_REUSEADDR);
            // 未连接的普通 Socket: SO_LINGER 读回 -1 表示禁用(JDK 25 实测)
            assertEquals(Integer.valueOf(-1), unconnected.getOption(StandardSocketOptions.SO_LINGER));
        }
        try (ServerSocket server = new ServerSocket(0)) {
            assertThat(server.supportedOptions())
                    .contains(StandardSocketOptions.SO_RCVBUF)
                    .doesNotContain(StandardSocketOptions.TCP_NODELAY); // 监听套接字无连接, 没有 Nagle 可调
            assertEquals(Boolean.FALSE, server.getOption(StandardSocketOptions.SO_REUSEADDR));
        }
    }

    @Test
    @DisplayName("场景2: ServerSocket 设 SO_RCVBUF 后两个 getter 读到同一结果")
    void serverSocketReceiveBufferSizeOption() throws IOException {
        try (ServerSocket server = new ServerSocket(0)) {
            ServerSocket returned = server.setOption(StandardSocketOptions.SO_RCVBUF, 8192);
            assertThat(returned).isSameAs(server);
            // JDK 25 + Windows 回环实测: 读回恰好 8192; 其他平台内核可能上调, 故只断言不小于请求值
            assertThat(server.getOption(StandardSocketOptions.SO_RCVBUF))
                    .isGreaterThanOrEqualTo(8192);
            assertEquals(server.getOption(StandardSocketOptions.SO_RCVBUF),
                    server.getReceiveBufferSize());
            // SO_TIMEOUT 不是 StandardSocketOptions 成员(实测编译不过), 读超时只能走老 setter
            server.setSoTimeout(500);
            assertEquals(500, server.getSoTimeout());
        }
    }

    // ------------------------------------------------------------------------
    // 场景 3: 回环 echo —— 验证 JEP 353 换实现后"行为兼容"这条卖点本身。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景3: 127.0.0.1 echo 全链路 —— 阻塞读写在 NioSocketImpl 上语义不变")
    void loopbackEchoOverReimplementedSocket() throws Exception {
        long begin = System.nanoTime();
        try (ServerSocket server = new ServerSocket(0)) {
            AtomicReference<String> received = new AtomicReference<>();
            CountDownLatch done = new CountDownLatch(1);
            Thread worker = new Thread(() -> {
                try (Socket peer = server.accept()) {
                    byte[] buf = new byte[4];
                    int n = peer.getInputStream().read(buf);
                    received.set(new String(buf, 0, n));
                    peer.getOutputStream().write(buf, 0, n); // 原样回写
                } catch (IOException ignored) {
                    // 对端先关闭时 accept/read 抛错属于预期路径
                } finally {
                    done.countDown();
                }
            });
            worker.setDaemon(true);
            worker.start();

            try (Socket client = new Socket()) {
                client.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(),
                        server.getLocalPort()), 900);
                client.getOutputStream().write("ping".getBytes());
                client.getOutputStream().flush();
                assertThat(new String(client.getInputStream().readNBytes(4))).isEqualTo("ping");
            }
            assertThat(done.await(900, TimeUnit.MILLISECONDS)).isTrue();
            assertEquals("ping", received.get());
        }
        // 约束: 整套回环交互必须远小于 1 秒(实测毫秒级), 超了说明用例设计有问题
        assertThat((System.nanoTime() - begin) / 1_000_000).isLessThan(1000);
    }

    // ------------------------------------------------------------------------
    // 场景 4: 阻塞模式切换的正道 —— SocketChannel#configureBlocking(JEP 353 后依旧如此)。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景4: 非阻塞 channel 上读不到数据返回 0, 且其 Socket 视图能拿到 channel")
    void channelBackedNonBlockingReadReturnsZero() throws IOException {
        try (ServerSocket server = new ServerSocket(0); SocketChannel channel = SocketChannel.open()) {
            channel.configureBlocking(false);
            assertThat(channel.isBlocking()).isFalse();
            // 回环三次握手即时完成: 非阻塞 connect 发起后 finishConnect 确定返回 true(JDK 25 实测)
            channel.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(),
                    server.getLocalPort()));
            assertThat(channel.finishConnect()).isTrue();
            // 服务端还没 accept 后写入任何字节, 非阻塞读语义化地返回 0 而不是抛异常
            assertEquals(0, channel.read(ByteBuffer.allocate(8)));
            // 与场景 1 对照: 只有 channel 系的 Socket 才有关联 channel
            assertThat(channel.socket().getChannel()).isNotNull();
        }
    }

    // ------------------------------------------------------------------------
    // 场景 5~6: stripIndent / translateEscapes —— 文本块 13/14 两度预览期挂在 String 上
    // 的伴生方法, 随 JDK 15 文本块定稿转正(javadoc @since 15)。期望值全部来自 JDK 25 实测。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景5: stripIndent —— 按最小公共缩进整体左移, 空白行视作空行")
    void stripIndentNormalizesCommonIndent() {
        assertEquals("x\n    y\n  z", "    x\n        y\n      z".stripIndent());
        // 行尾空白被清理; 输入不以换行结尾则输出也不补(JDK 25 实测)
        assertEquals("a\nb", "  a  \n  b  ".stripIndent());
        // 只含空白的行不参与公共缩进统计, 归一成空行
        assertEquals("a\n\nb", "  a  \n \n  b".stripIndent());
        // 尾行只有缩进空白时: 该尾行删除并补一个换行(JEP 355 预览期约定的行为)
        assertEquals("first\n    second\n", "    first\n        second\n    ".stripIndent());
    }

    @Test
    @DisplayName("场景6: translateEscapes —— 展开 \\n/\\t/八进制, 与 JLS 词法转义同规则")
    void translateEscapesHandlesJlsEscapes() {
        assertEquals("\n\t", "\\n\\t".translateEscapes());
        assertEquals("\\A", "\\\\A".translateEscapes());      // \\ 译成单个反斜杠
        assertEquals("\b\f\r\"\\", "\\b\\f\\r\\\"\\\\".translateEscapes());
        assertEquals("A", "\\101".translateEscapes());        // 八进制 101 = 'A'
        assertEquals("\bA", "\\010A".translateEscapes());     // 最多取三位八进制, 剩余照抄
    }

    @Test
    @DisplayName("场景6补充: translateEscapes 明确不处理 \\uXXXX —— Unicode 转义归编译器管")
    void translateEscapesRejectsUnicodeAndUnknownEscapes() {
        // "\\" + "u..." 拼接是为了绕开编译器对源码里 ＼u 的词法翻译, 拿到真实的文本反斜杠 u
        IllegalArgumentException unicode = assertThrows(IllegalArgumentException.class,
                () -> ("\\" + "u00E9").translateEscapes());
        assertEquals("Invalid escape sequence: \\u \\\\u0075", unicode.getMessage());
        IllegalArgumentException unknown = assertThrows(IllegalArgumentException.class,
                () -> ("\\" + "q").translateEscapes());
        assertEquals("Invalid escape sequence: \\q \\\\u0071", unknown.getMessage());
        // stripTrailing 常被误传是文本块预览伴生 API: javadoc 实测 @since 11, 属 JDK 11 trim 家族
        assertEquals("a  \n  b", "a  \n  b\t".stripTrailing());
    }

    // ------------------------------------------------------------------------
    // 场景 7: Console —— "Context-specific Console"类改进依赖真实控制台;
    // surefire/IDE 单测进程通常拿不到(System.console() 实测 null), 按前提跳过。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景7: Console.format 仅在有真实控制台时验证, 无控制台按前提跳过")
    void consoleFormattingOnlyWhenAvailable() {
        Console console = System.console();
        Assumptions.assumeTrue(console != null,
                "单测进程无交互控制台, System.console() 为 null, Console 格式化用例按前提跳过");
        // format 返回 Console 自身便于链式, 这里连写两行示例输出到受控终端
        assertThat(console.format("%s=%d%n", "connections", 42)).isSameAs(console);
    }

    // ------------------------------------------------------------------------
    // 辅助: 起一个接收后立即关闭的守护线程, 让客户端 connect 能走完三次握手。
    // ------------------------------------------------------------------------

    private static Thread acceptAndClose(ServerSocket server) {
        Thread t = new Thread(() -> {
            try (Socket peer = server.accept()) {
                // 立即关闭, 目的只是让 connect 成功
            } catch (IOException ignored) {
                // 服务器已关闭时 accept 抛错属于预期路径
            }
        });
        t.setDaemon(true);
        t.start();
        return t;
    }

    private static void joinQuietly(Thread t) throws IOException {
        try {
            t.join(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("等待接收线程被中断", e);
        }
    }
}