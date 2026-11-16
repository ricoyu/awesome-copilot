package com.awesomecopilot.jdk17to25.v18;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * ============================================================================
 * 【Java 18 (2022-03)】定稿特性演示 —— 非 LTS, 但解决了两枚"生产级痛点"
 * ============================================================================
 * 版本沿革(每个特性都明确标注"预览引入版本 → 定稿版本"):
 * 1. JEP 400 UTF-8 by Default
 *    - 生命周期: 无预览阶段, JDK 18 直接定稿。
 *    - 平台默认字符集从"随 OS 漂移"改为固定 UTF-8(FileReader / PrintWriter /
 *      new String(byte[]) / String#getBytes() 等全部受影响)
 *    - 生产价值: 终结了"Windows 上 GBK、Linux 上 UTF-8, 同一份配置/导出文件
 *      跨环境乱码"的经典事故; 团队规范从此可以直接豁免"到处显式传 charset"
 *      (但评审时仍建议对"编解码边界"显式指定, 详见下方演示的坑)
 * 2. JEP 408 Simple Web Server
 *    - 生命周期: 无预览阶段, JDK 18 直接定稿(随 jdk.httpserver 工具提供)。
 *    - HttpServer 增加无参 create() 工厂 + 单行 main 即可拉起一个本地 HTTP 服务
 *    - 生产价值: 前后端联调时给"尚未就绪的下游接口"起 mock; 内网只读诊断端点;
 *      二进制目录浏览(jwebserver)。以前要起 Tomtycat/Jetty, 现在 0 依赖
 * 3. JEP 413 Code Snippets in Java API Documentation
 *    - 生命周期: 无预览阶段, JDK 18 直接定稿(仅影响 javadoc 工具)。
 *    - 文档里可用 {@snippet} 标签嵌入带高亮/行号裁剪的代码片段, 见下方注释
 *
 * 其他(同样标注生命周期):
 * - JEP 416 用 MethodHandle 重写核心反射: 无预览阶段, JDK 18 直接定稿(实现级性能变化)。
 * - JEP 418 互联网地址解析 SPI: 无预览阶段, JDK 18 直接定稿。
 * - JEP 420 switch 模式匹配: 预览引入 JDK 17(JEP 406 第一次预览)
 *   → JDK 18 第二次预览(JEP 420) → JDK 19 第三次预览(427) → JDK 20 第四次预览(433)
 *   → JDK 21 定稿(JEP 441)。JDK 18 时仍必须开 --enable-preview 才能使用。
 * ============================================================================
 */
@DisplayName("Java 18: 默认 UTF-8 + 一行代码的简易 Web 服务器")
public class Java18Utf8AndSimpleWebServerDemoTest {

    // ------------------------------------------------------------------------
    // 演示 1: JEP 400 —— 默认字符集行为
    // 生命周期: 无预览阶段, JDK 18 直接定稿。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("JEP 400: 所有平台默认字符集统一为 UTF-8")
    void utf8ByDefault() {
        // 18 之前: defaultCharset 取决于 OS(Windows 中文环境曾是 GBK), 18 起恒为 UTF-8
        Assertions.assertEquals("UTF-8", Charset.defaultCharset().name());

        // 不显式指定字符集的"裸"API 现在也安全了:
        String original = "订单快照-含中文与emoji😀";
        byte[] encoded = original.getBytes();                 // 18 起等价于 getBytes(UTF_8)
        String decoded = new String(encoded);                 // 18 起等价于 new String(b, UTF_8)
        Assertions.assertEquals(original, decoded);

        // 文件同理: 11 就有的 Files.readString/writeString 本就固定 UTF-8,
        // 而老的 FileReader/InputStreamReader 在 18 后不再随平台漂移。
        try {
            Path tmp = Files.createTempFile("java18-utf8", ".txt");
            Files.write(tmp, "缓存预热配置=64g\n".getBytes());   // 裸 getBytes 现在即 UTF-8
            String back = new String(Files.readAllBytes(tmp));   // 裸构造器现在即 UTF-8
            Assertions.assertTrue(back.startsWith("缓存预热配置"));
            Files.deleteIfExists(tmp);
        } catch (Exception e) {
            Assertions.fail("不应发生: " + e);
        }

        // 【坑】标准输出仍由 stdout.encoding 控制台编码决定, 与 defaultCharset 解耦;
        // 在 GBK 控制台(如 chcp 936 的 Windows cmd)直接 System.out 中文可能仍显示乱码,
        // 这是"显示层"问题而非"字节层"问题 —— 数据交换一律 UTF-8 后事故面大幅收窄。
        System.out.println("java18: default charset = " + Charset.defaultCharset());
    }

    // ------------------------------------------------------------------------
    // 演示 2: JEP 408 —— 零依赖 mock 服务器
    // 生命周期: 无预览阶段, JDK 18 直接定稿。
    // 场景: 下游"汇率服务"接口未就绪, 我方先按契约本地起一个 mock 完成联调与单测
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("JEP 408: HttpServer.create() 单行拉起本地 mock 服务")
    void simpleWebServerMock() throws Exception {
        // 无参 create() 只创建未绑定实例, 再 bind 即可; backlog 传 0 表示用系统默认值
        HttpServer mock = HttpServer.create();
        mock.bind(new InetSocketAddress(0), 0);   // 只传端口, 0 = 系统随机分配可用端口

        // 契约: GET /api/rate?pair=USDCNY -> {"pair":"...","rate":7.2}
        mock.createContext("/api/rate", exchange -> {
            String pair = exchange.getRequestURI().getQuery();            // 形如 pair=USDCNY
            byte[] body = ("{\"pair\":\"" + pair + "\",\"rate\":7.2183}")
                    .getBytes();                                           // 18 起 getBytes() 即 UTF-8
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            try (var os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        mock.start();
        int port = mock.getAddress().getPort();
        try {
            HttpResponse<String> resp = HttpClient.newHttpClient().send(          // 11 定稿的新一代 HTTP 客户端
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/rate?pair=USDCNY")).build(),
                    HttpResponse.BodyHandlers.ofString());
            Assertions.assertEquals(200, resp.statusCode());
            Assertions.assertTrue(resp.body().contains("7.2183"));
            System.out.println("java18 mock response: " + resp.body());
        } finally {
            mock.stop(0);   // 参数为"等待既有请求结束的秒数"
        }

        // 扩展(未在本 demo 执行): JDK 自带的整站启动器等价于
        //   jwebserver -p 8000 -d ./www -a localhost -of text/plain
        // 内网临时发个文件目录/静态页连 nginx 都不用装。
    }

    // ------------------------------------------------------------------------
    // 演示 3: JEP 413 —— javadoc 代码片段(写法示范, 需 javadoc 工具渲染才有效果)
    // 生命周期: 无预览阶段, JDK 18 直接定稿。
    //
    // 在真正的 javadoc 注释里可以写:
    //   {@snippet :
    //     HttpServer mock = HttpServer.create();
    //     mock.bind(new InetSocketAddress(0), 0);
    //     mock.start();
    //   }
    // 支持 region 裁剪、高亮标记 {@code hi}、源文件引用 src=..., 对二方库文档非常友好。
    // ------------------------------------------------------------------------
}