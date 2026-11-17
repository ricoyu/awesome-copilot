package com.awesomecopilot.jdk9to17.v11;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.constant.ClassDesc;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ============================================================================
 * 【JDK 11 LTS: 字符串工具、nest 访问控制与标准 HTTP 客户端】JEP 181/309/321
 * ============================================================================
 * 版本沿革: JDK 11(2018-09, LTS)把 JEP 321 HTTP Client 从 java.net.http 转正,
 * JEP 181 用 nest 成员关系重写类间私有访问, JEP 309 允许 class 文件常量携带符号
 * (ClassDesc 家族, 位于 java.lang.constant 包, 便捷工厂在后续版本继续扩充);
 * String/Files/Predicate/Collection/Optional 则补了一批小而常用实例方法。
 * 以上在 JDK 25 上均为定稿 API, 无需 --enable-preview。
 *
 * 一、是什么
 *   HTTP Client 是 JDK 自带的 HTTP/1.1+HTTP/2 客户端(同步与异步两种调用);
 *   Nest-Based Access Control 让"同一个源文件编译出的一组 class"互为 nest 成员,
 *   互相访问 private 成员不再需要编译器生成 access$000 桥接方法;
 *   String 新方法是 isBlank/lines/repeat/strip 一族, 全部返回新串, 原串不变。
 *
 * 二、作用
 *   1. 业务代码调内部服务不再必须引 OkHttp/Apache HttpClient 这类第三方依赖;
 *   2. strip 按 Unicode 空白裁剪, 修正 trim 处理不了全角空格(U+3000)的历史问题;
 *   3. Files.readString/writeString 让"读一个小配置文件"缩成一行且固定 UTF-8;
 *   4. Predicate.not 把正向谓词复用为反向过滤; Class.descriptorString 直接给出字段描述符。
 *
 * 三、典型生产场景(本类逐条覆盖)
 *   场景 1  lambda 形参写 var —— 为了在形参加注解(JDK 11 放开);
 *   场景 2  String.isBlank/lines —— 读入多平台换行的日志按行切分;
 *   场景 3  strip 与 trim 的边界 —— 全角空格差异;
 *   场景 4  repeat/concat —— 报表缩进与拼接;
 *   场景 5  Files.readString/writeString —— 配置与中间文件整读整写(@TempDir);
 *   场景 6  Predicate.not —— 过滤链复用既有谓词;
 *   场景 7  Collection.toArray(Integer[]::new) —— 与旧写法的类型对比;
 *   场景 8  Optional.isEmpty —— 正向可读的空判断;
 *   场景 9  Nest-Based Access Control —— 嵌套类读外层私有字段, getNestHost/getNestMembers;
 *   场景 10 动态类文件常量 —— ClassDesc/Class.descriptorString 的字段描述符;
 *   场景 11 HttpClient 回环 GET —— 临时端口 HttpServer 上验证状态码/报文头/异步调用;
 *   场景 12 HttpRequest.timeout —— 服务端迟到时客户端按请求级超时终止。
 *
 * 四、使用边界与坑
 *   - HttpClient 实例线程安全且持有连接池与选择器线程, 应全局复用, 每个请求 new 一个会累积资源;
 *   - 请求级 timeout 覆盖"到收到响应头为止", 客户端级 connectTimeout 只管建连, 两者别混为一谈;
 *   - 本类只用 127.0.0.1 临时端口起测试服务器, 不访问外网, 用完 server.stop(0);
 *   - 匿名类也是 nest 成员, 断言 getNestMembers 时数量可能大于声明的内部类个数, lambda 则不列入。
 * ============================================================================
 */
@DisplayName("JDK 11 LTS: 字符串/nest/ClassDesc/HttpClient —— 生产场景用例")
public class Java11HttpClientAndNestDemoTest {

    // ------------------------------------------------------------------------
    // 场景 1 注解与场景 9 nest 成员
    // NotBlank 同时适用于形参声明与类型使用; lambda 形参自 JDK 11 起可用 var 携带注解(JEP 323)。
    // 注: 仅声明 TYPE_USE 时 javac 同样接受, 但 IntelliJ 会误报 "'var' type may not be annotated"。
    // NestMate 访问外层类的 private 字段 internalToken, 靠 nestmates 直接放行。
    // ------------------------------------------------------------------------

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.PARAMETER, ElementType.TYPE_USE})
    @interface NotBlank {}

    private final String internalToken = "nest-token";

    static class NestMate {
        static String readToken(Java11HttpClientAndNestDemoTest outer) {
            return outer.internalToken; // JDK 11 起无需合成 access$000 桥方法
        }
    }

    @Test
    @DisplayName("场景1: lambda 形参用 var —— 唯一动机是给形参写注解(JDK 11 放开)")
    void varOnLambdaParameters() {
        Function<String, Integer> length = (var text) -> text.length();
        Function<String, Integer> annotated = (@NotBlank var text) -> text.strip().length();
        assertThat(length.apply("abcd")).isEqualTo(4);
        assertThat(annotated.apply(" ab cd ")).isEqualTo(5);
        // 同一形参列表里 var 与显式类型不能混写; lambda 上的 var 也永远不能初始化成 null
    }

    @Test
    @DisplayName("场景2: String.isBlank 与 lines —— 空白判定与跨平台按行切分")
    void stringIsBlankAndLines() {
        assertThat("   ".isBlank()).isTrue();
        assertThat("\t\n".isBlank()).isTrue();
        assertThat(" a".isBlank()).isFalse();
        // lines 同时认 \n、\r\n、\r 三种换行, 老写法 split("\\r?\\n") 会把 \r 单独的行漏掉
        assertThat("a\r\nb\rc\nd".lines().toList()).containsExactly("a", "b", "c", "d");
    }

    @Test
    @DisplayName("场景3: strip 与 trim 的分工 —— trim 只去 U+0020 以下, strip 按 Unicode 空白")
    void stringStripVersusTrim() {
        String padded = "\u3000hi\u3000"; // 前后是全角空格 U+3000
        assertThat(padded.trim()).isEqualTo(padded); // trim 视而不见
        assertThat(padded.strip()).isEqualTo("hi");  // strip 能去掉
        assertThat("  x  ".stripLeading()).isEqualTo("x  ");
        assertThat("  x  ".stripTrailing()).isEqualTo("  x");
    }

    @Test
    @DisplayName("场景4: String.repeat 与 concat —— 缩进填充与不产生中间 Builder 的拼接")
    void stringRepeatAndConcat() {
        assertThat("ab".repeat(3)).isEqualTo("ababab");
        assertThat("x".repeat(0)).isEmpty();
        assertThatThrownBy(() -> "x".repeat(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThat("order-".concat("1001")).isEqualTo("order-1001");
    }

    @Test
    @DisplayName("场景5: Files.readString/writeString —— 一行整读整写, 默认 UTF-8, 默认覆盖")
    void filesReadStringWriteString(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("conf.txt");
        Files.writeString(file, "第一行\n第二行");
        assertThat(Files.readString(file)).isEqualTo("第一行\n第二行"); // 中文按 UTF-8 原样往返
        Files.writeString(file, "覆盖后");          // 不传选项即 CREATE+TRUNCATE_EXISTING
        assertThat(Files.readString(file)).isEqualTo("覆盖后");
        Files.writeString(file, "!", StandardOpenOption.APPEND);
        assertThat(Files.readString(file)).isEqualTo("覆盖后!");
    }

    @Test
    @DisplayName("场景6: Predicate.not —— 复用正向谓词做反向过滤, 不手写取反 lambda")
    void predicateNotFilter() {
        List<String> raw = List.of("keep", "", "x");
        assertThat(raw.stream().filter(Predicate.not(String::isBlank)).toList())
                .containsExactly("keep", "x");
        Predicate<String> promotion = s -> s.startsWith("PROMO");
        assertThat(raw.stream().filter(Predicate.not(promotion)).count()).isEqualTo(3);
    }

    @Test
    @DisplayName("场景7: Collection.toArray(Integer[]::new) —— 与旧写法 toArray(new Integer[0]) 对比")
    void collectionToArrayIntFunction() {
        List<Integer> nums = new ArrayList<>(List.of(1, 2, 3));
        Integer[] modern = nums.toArray(Integer[]::new);
        Integer[] legacy = nums.toArray(new Integer[0]);
        assertThat(modern).containsExactly(1, 2, 3);
        assertThat(modern.getClass()).isEqualTo(legacy.getClass());
        assertThat(modern.getClass().getComponentType()).isEqualTo(Integer.class);
    }

    @Test
    @DisplayName("场景8: Optional.isEmpty —— 正向书写空判断, 替代 !isPresent()")
    void optionalIsEmpty() {
        Optional<String> none = Optional.empty();
        assertThat(none.isEmpty()).isTrue();
        assertThat(Optional.of("v").isEmpty()).isFalse();
        String branch = none.isEmpty() ? "empty-branch" : "present-branch";
        assertThat(branch).isEqualTo("empty-branch");
    }

    @Test
    @DisplayName("场景9: Nest-Based Access Control —— 宿主/成员判定与私有字段直读(JEP 181)")
    void nestBasedAccessControl() {
        // 顶层类是自身 nest 的宿主; 本文件中所有嵌套类与匿名类的宿主都是这个测试类
        assertThat(Java11HttpClientAndNestDemoTest.class.getNestHost())
                .isSameAs(Java11HttpClientAndNestDemoTest.class);
        assertThat(NestMate.class.getNestHost())
                .isSameAs(Java11HttpClientAndNestDemoTest.class);
        List<String> members = Arrays.stream(getClass().getNestMembers()).map(Class::getName).toList();
        assertThat(members).contains(Java11HttpClientAndNestDemoTest.class.getName(), NestMate.class.getName());
        assertThat(members.size()).isGreaterThanOrEqualTo(2);
        // 语义验证: 成员间直接读私有字段, 无需反射也无需合成桥方法
        assertThat(NestMate.readToken(this)).isEqualTo("nest-token");
    }

    @Test
    @DisplayName("场景10: 动态类文件常量 —— ClassDesc 与 Class.descriptorString 的字段描述符(JEP 309)")
    void dynamicClassFileConstants() {
        assertThat(ClassDesc.of("java.lang.String").descriptorString()).isEqualTo("Ljava/lang/String;");
        assertThat(ClassDesc.of("java.lang", "String").descriptorString()).isEqualTo("Ljava/lang/String;");
        assertThat(String.class.descriptorString()).isEqualTo("Ljava/lang/String;");
        assertThat(int.class.descriptorString()).isEqualTo("I");
        assertThat(ClassDesc.ofDescriptor("[I").isArray()).isTrue();
        assertThat(ClassDesc.ofDescriptor("[I").componentType().descriptorString()).isEqualTo("I");
        // 意义: class 文件的 ldc 从此可以携带"类符号"而非已加载的 Class, 框架按名传类型不必触发加载
    }

    @Test
    @DisplayName("场景11: HttpClient 回环 GET —— 状态码/响应头/请求回显与 sendAsync(JEP 321)")
    void httpClientGetRoundTrip() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ping", exchange -> {
            byte[] body = "pong".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("X-Demo", "jdk11");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();   // 传 0 由系统分配, 从绑定地址回取
            assertThat(port).isPositive();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/ping"))
                    .timeout(Duration.ofSeconds(5))     // 请求级超时, 构造期即固定
                    .header("Accept", "text/plain")
                    .GET()
                    .build();
            assertThat(request.timeout()).isPresent();
            assertThat(request.method()).isEqualTo("GET");
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).isEqualTo("pong");
            assertThat(response.headers().firstValue("X-Demo")).contains("jdk11");
            assertThat(response.request().method()).isEqualTo("GET");
            HttpResponse<String> async = HttpClient.newHttpClient()
                    .sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .get(3, TimeUnit.SECONDS);          // 等待结果而非固定 sleep, 断言确定
            assertThat(async.body()).isEqualTo("pong");
        } finally {
            server.stop(0); // 参数 0 表示不等在途请求, 立即释放端口
        }
    }

    @Test
    @DisplayName("场景12: HttpRequest.timeout —— 服务端迟到 150ms, 客户端 30ms 即按超时终止")
    void httpClientRequestTimeout() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/slow", exchange -> {
            try {
                Thread.sleep(150); // 模拟下游慢响应; 远大于 30ms 请求超时, 结论不随时序抖动翻转
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            byte[] body = "late".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            HttpRequest slowRequest = HttpRequest
                    .newBuilder(URI.create("http://127.0.0.1:" + port + "/slow"))
                    .timeout(Duration.ofMillis(30))
                    .GET()
                    .build();
            assertThatThrownBy(() -> HttpClient.newHttpClient()
                    .send(slowRequest, HttpResponse.BodyHandlers.ofString()))
                    .isInstanceOf(HttpTimeoutException.class);
        } finally {
            server.stop(0);
        }
    }
}
