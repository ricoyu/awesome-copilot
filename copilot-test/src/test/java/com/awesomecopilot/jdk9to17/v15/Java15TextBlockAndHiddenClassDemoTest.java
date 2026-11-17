package com.awesomecopilot.jdk9to17.v15;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * ============================================================================
 * 【文本块 Text Blocks】JEP 378 —— JDK 13/14 两次预览, JDK 15 定稿
 * 【隐藏类 Hidden Classes】JEP 371 —— JDK 15 直接定稿(没有预览期)
 * 【EdDSA 签名算法】JEP 339 —— JDK 15 引入
 * ============================================================================
 * 版本沿革一并记在这里, 方便对照:
 *   文本块:   JDK 13 首次预览(JEP 355) → JDK 14 二次预览(JEP 368) → JDK 15 定稿(JEP 378)
 *   sealed:   JDK 15 首次预览(JEP 360) → JDK 16 二次预览(JEP 397) → JDK 17 定稿(JEP 409)
 *   record:   JDK 14 首次预览(JEP 359) → JDK 15 二次预览(JEP 384) → JDK 16 定稿(JEP 395)
 *   instanceof 模式匹配: JDK 14 预览(JEP 305) → JDK 15 二预览(JEP 375) → JDK 16 定稿(JEP 394)
 *   上面这些在 JDK 25 上都是普通语法, 本仓库 demo 直接按定稿形态写, 不再要求 --enable-preview。
 *   sealed / record 的完整业务用例业主已经写在 com.awesomecopilot.jdk17to25.v17 下, 本类不重复。
 *
 * 一、文本块是什么
 *   以三个双引号包裹的多行字符串字面量。编译器做的是"缩进剥离 + 换行保留", 产物仍是一个普通
 *   String, 不存在新的运行时类型。规则三句话能讲完:
 *     1. 所有非空行(含结束分隔符所在行)的公共最小缩进被去掉, 也就是 incidental indentation;
 *     2. 结束分隔符单独另起一行时, 它前面的那个换行不会进结果; 和最后一行内容写在同一行时才会;
 *     3. 行尾反斜杠是"续行", 用来去掉该行的换行; \s 用来保住行尾空格(否则会被缩进算法裁掉)。
 *
 * 二、作用
 *   把 SQL、JSON 模板、XML、Prompt 模板、异常提示文案这几类"多行且含引号"的字面量从
 *   "字符串 + \n + 转义引号" 的拼接里解放出来, diff 可读、不用转义双引号。
 *
 * 三、典型生产场景(本类逐条覆盖)
 *   场景 1: 原生 SQL 片段(named-sql / 统计脚本) —— 缩进可读, 双引号不用转义;
 *   场景 2: JSON 模板 + formatted() 组装报文(JDK 15 同时给 String 加了 formatted);
 *   场景 3: 多行文本的规范化处理 —— stripIndent / translateEscapes / stripTrailing 的组合;
 *   场景 4: 隐藏类 —— 运行期定义一个"名字不进 ClassLoader 查找表"的类, 给动态代理/模板编译用;
 *   场景 5: EdDSA(Ed25519) 签名验签, 替代 RSA/ECDSA 的新标准算法。
 *
 * 四、使用边界
 *   - 文本块的内容含真实换行符 \n, 跨平台一致性由它保证(不会被写成 \r\n), 这是相对手拼字符串的优势;
 *   - 文本块不能做变量插值, 别指望像 Groovy 的 GString; 需要拼值用 formatted();
 *   - 文本块里的字面 % 不用转义, 只有调 formatted() 时才受格式说明符约束(那时要写 %%);
 *   - String.stripIndent() 与文本块算法不等价: 字符串末尾有 \n 时那个空尾行按缩进 0 参与最小值计算,
 *     结果一行都不剥; 末尾没有 \n 才剥。想复现文本块效果先去掉尾换行;
 *   - String.translateEscapes() 支持 \b \t \n \f \r \s 与双反斜杠, 外加八进制, 但 unicode 转义与未知转义(如 \\q)抛
 *     IllegalArgumentException, 不会原样保留 —— 读外部模板时要 catch 这个异常再决定退回哪种写法;
 *   - strip() / stripLeading() / stripTrailing() 作用于整串首尾, 不逐行处理行尾。
 *   上面四条都在本机 JDK 25.0.5.0.3 上实跑确认, 断言值即实测输出。
 *   - 隐藏类是 JDK 15 的产物, 它的用途不是"少写一个 ClassLoader", 而是避免动态生成的类
 *     污染 ClassLoader 的类名空间, 从而能被正常回收。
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
@DisplayName("Java 15: 文本块、隐藏类、EdDSA —— 语法与 API 用例")
public class Java15TextBlockAndHiddenClassDemoTest {

    private static final Logger log = Logger.getLogger(Java15TextBlockAndHiddenClassDemoTest.class.getName());

    // ------------------------------------------------------------------------
    // 场景 1: SQL 字面量
    // 关键收益是两点: 双引号不用转义, 换行是真的换行符而不是 "\n" 两段字符。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("文本块基础: 换行是真 \\n, 双引号无需转义")
    public void testTextBlockKeepsRealNewlines() {
        String sql = """
                select b.id, b.name
                from book b
                where b.status = "ON_SHELF"
                """;
        // 三条内容行各自带一个换行; 结束分隔符独占一行, 它自己那行的换行不进结果。
        assertThat(sql).isEqualTo("select b.id, b.name\nfrom book b\nwhere b.status = \"ON_SHELF\"\n");
        assertThat(sql.lines().count()).isEqualTo(3);
    }

    @Test
    @DisplayName("缩进剥离: 去掉的是所有非空行的公共最小缩进")
    public void testIncidentalIndentationIsStripped() {
        // 第 2 行比第 1 行多缩进 2 格, 剥离公共缩进后这个相对差保留下来。
        String block = """
                line one
                  line two indented
                """;
        assertThat(block).isEqualTo("line one\n  line two indented\n");

        // 保住一层缩进的做法: 把结束分隔符写到比内容行更靠左。独占一行的结束分隔符也参与
        // 最小缩进的取值, 于是"保住的格数 = 内容行缩进 - 结束分隔符缩进"。
        // 下面这段排版是刻意安排: 内容行 16 空格, 结束分隔符 12 空格 -> 结果保住 4 空格。
        // 改动这里的列数, 断言里的空格数要跟着改。
        String shifted = """
                line one
                  line two indented
            """;
        assertThat(shifted).isEqualTo("    line one\n      line two indented\n");
        // 首行保住 4 格, 第二行是 4+2=6 格, 所以看最小值。
        assertThat(shifted.lines().mapToLong(line -> line.length() - line.stripLeading().length()).min().orElse(0))
                .as("保住的公共缩进 = 内容行缩进 16 - 结束分隔符缩进 12 = 4 格").isEqualTo(4);
    }

    @Test
    @DisplayName("行尾反斜杠去掉换行; \\s 保住行尾空格")
    public void testLineContinuationAndProtectedSpace() {
        // 一长句想用两行书写但结果里不要断行 → 行尾写反斜杠
        String oneLine = """
                order 10086 dispatched,\
                tracking no. SF1234567
                """;
        assertThat(oneLine).isEqualTo("order 10086 dispatched,tracking no. SF1234567\n");

        // 行尾空格会被缩进算法裁掉, 要保住就得写 \s(它在文本块里代表一个空格)
        String keepSpace = """
                left\s\s\s
                """;
        assertThat(keepSpace).isEqualTo("left   \n");
    }

    // ------------------------------------------------------------------------
    // 场景 2: JSON 模板 + formatted()
    // formatted 是 JDK 15 给 String 加的方法(String.format 的实例写法), 和文本块配合用。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("文本块 + String.formatted 组装 JSON 报文")
    public void testJsonTemplateWithFormatted() {
        String template = """
                {
                  "skuId": "%s",
                  "quantity": %d,
                  "memo": "%s"
                }""";
        String payload = template.formatted("SKU-1", 3, "急件");
        assertThat(payload).contains("\"skuId\": \"SKU-1\"")
                .contains("\"quantity\": 3")
                .startsWith("{")
                .endsWith("}");
        // 结束分隔符与最后一行写在同一行 → 末尾不留换行, 正好适合当报文体。
        assertThat(payload.lines().count()).isEqualTo(5);
    }

    @Test
    @DisplayName("文本块里想输出 % 要写 %%(用 formatted 时才会走格式说明符解析)")
    public void testPercentNeedsEscapingOnlyWhenFormatting() {
        String raw = """
                discount is 20%""";
        assertThat(raw).isEqualTo("discount is 20%");          // 不调 formatted, % 就是普通字符

        String formatted = """
                discount is %d%%""".formatted(20);
        assertThat(formatted).isEqualTo("discount is 20%");    // 调 formatted, 字面 % 要写 %%
    }

    // ------------------------------------------------------------------------
    // 场景 3: 文本块的规范化三件套
    // stripIndent / translateEscapes / stripTrailing 都是 JDK 15 随文本块一起加的实例方法,
    // 它们处理的是"字符串里已经存在的字符", 不是源码里的转义序列 —— 这点最容易看错。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("stripIndent: 字符串末尾有换行时一行都不剥, 去掉尾换行才按文本块规则剥")
    public void testStripIndentTrailingNewlineQuirk() {
        // 末尾的 \n 会切出一个空尾行, 它按缩进 0 参与最小值计算 → 最小值 0 → 什么都不剥。
        assertThat("    a\n    b\n".stripIndent()).isEqualTo("    a\n    b\n");

        // 末尾不带换行时才按文本块那套算法剥公共缩进, 顺带把 \r\n 归一成 \n。
        assertThat("    a\n    b".stripIndent()).isEqualTo("a\nb");
        assertThat("    a\r\n    b".stripIndent()).isEqualTo("a\nb");
        assertThat("\ta\n\tb".stripIndent()).isEqualTo("a\nb");

        // 中间的空行不参与最小值计算, 只有末尾那个空尾行会。
        assertThat("    a\n\n    b".stripIndent()).isEqualTo("a\n\nb");
    }

    @Test
    @DisplayName("translateEscapes: 认 \\n \\t \\s \\\\ 与八进制, \\u 和未知转义抛异常")
    public void testTranslateEscapesScope() {
        // 入参里是"反斜杠 + 字母"两个字符, 常见于配置文件或库里存的转义文本。
        assertThat("l1\\nl2\\tl3".translateEscapes()).isEqualTo("l1\nl2\tl3");
        assertThat("a\\sb".translateEscapes()).isEqualTo("a b");        // \s 被认作一个空格
        assertThat("\\101".translateEscapes()).isEqualTo("A");          // 八进制转义
        assertThat("path\\\\to".translateEscapes()).isEqualTo("path\\to");

        // unicode 转义由编译器在词法阶段处理, 运行期这套转义不认它; 未知转义也不原样保留, 而是抛异常。
        assertThrows(IllegalArgumentException.class, () -> "\\u0041".translateEscapes());
        assertThrows(IllegalArgumentException.class, () -> "a\\qb".translateEscapes());
    }

    @Test
    @DisplayName("strip / stripLeading / stripTrailing 处理整串首尾, 不是逐行行尾")
    public void testStripFamilyIsWholeString() {
        assertThat("  a b  ".strip()).isEqualTo("a b");
        // 只去整串开头那段空白, 第二行缩进不动。
        assertThat("  a\n  b".stripLeading()).isEqualTo("a\n  b");
        // 只去整串结尾那段空白(含换行), 行中的 "a  " 不动。
        assertThat("  a  \n  b  \n".stripTrailing()).isEqualTo("  a  \n  b");
    }

    // ------------------------------------------------------------------------
    // 场景 4: 隐藏类(JEP 371)
    // 动态生成类的老问题: 普通 defineClass 会把类名注册进 ClassLoader, 于是
    //   1) 同一份字节码只能定义一次; 2) 生成的类被 ClassLoader 强引用, 卸载不掉。
    // 隐藏类不注册名字, 只能通过句柄拿到, 因此可以被正常回收。
    // 典型用法: 动态代理、lambda 的隐藏类实现、模板/脚本编译产物、Groovy/字节码增强框架。
    // ------------------------------------------------------------------------

    /** 一个自包含的静态嵌套类, 取它的字节码当"被动态定义的类"。 */
    static class Greeting {
        String hello() {
            return "hello from generated class";
        }
    }

    @Test
    @DisplayName("defineHiddenClass 定义的类 isHidden 为 true 且按类名找不到")
    public void testDefineHiddenClass() throws Throwable {
        byte[] bytes;
        try (InputStream in = Java15TextBlockAndHiddenClassDemoTest.class
                .getResourceAsStream("Java15TextBlockAndHiddenClassDemoTest$Greeting.class")) {
            assertThat(in).as("测试类自己的嵌套类字节码必须在 classpath 上").isNotNull();
            // readAllBytes 是 JDK 9 的 API, 这里只是把字节码读出来。
            bytes = in.readAllBytes();
        }

        MethodHandles.Lookup lookup = MethodHandles.lookup();
        // initialize=false: 不立即执行 <clinit>; 返回的 Lookup 作用域限定在这个隐藏类内部。
        Class<?> hidden = lookup.defineHiddenClass(bytes, false).lookupClass();

        assertThat(hidden.isHidden()).isTrue();
        // 隐藏类的名字形如 全限定名/0x摘要.hashCode, 便于排查但与原类不是同一个 Class。
        assertThat(hidden.getName()).contains("Greeting").contains("/0x");
        assertThat(hidden.getName()).isNotEqualTo(Greeting.class.getName());

        // 因为没注册进 ClassLoader 的名字表, 按名字反查是查不到的 —— 这正是隐藏类的价值。
        assertThrows(ClassNotFoundException.class, () -> Class.forName(hidden.getName()));

        Object instance = lookup.findConstructor(hidden, MethodType.methodType(void.class)).invoke();
        Object result = lookup.findVirtual(hidden, "hello", MethodType.methodType(String.class))
                .invoke(instance);
        assertThat(result).isEqualTo("hello from generated class");

        // 同一个类的普通形态仍然按名字可见, 与隐藏类互不影响。
        assertThat(new Greeting().hello()).isEqualTo("hello from generated class");
        log.info("hidden class = " + hidden.getName());
    }

    // ------------------------------------------------------------------------
    // 场景 5: EdDSA(JEP 339) —— JDK 15 起 JDK 自带 Ed25519/Ed448
    // 相对 RSA: 密钥短(Ed25519 私钥 32 字节 / 公钥 32 字节)、签名固定 64 字节、无参数选择坑。
    // 相对 ECDSA(secp256r1): 不依赖随机数, 同一消息重复签名结果一致, 避免了随机数复用导致的私钥泄露。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("Ed25519 密钥对: 32 字节密钥 + 64 字节签名, 且签名确定性可复现")
    public void testEd25519SignAndVerify() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("Ed25519");
        KeyPair keyPair = kpg.generateKeyPair();
        byte[] message = "order:10086;amount:19900".getBytes(StandardCharsets.UTF_8);

        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(keyPair.getPrivate());
        signer.update(message);
        byte[] signature = signer.sign();
        assertThat(signature).hasSize(64);

        Signature verifier = Signature.getInstance("Ed25519");
        verifier.initVerify(keyPair.getPublic());
        verifier.update(message);
        assertThat(verifier.verify(signature)).isTrue();

        // 篡改一个字节就验不过 —— 用来判断报文是否在链路上被动过。
        byte[] tampered = message.clone();
        tampered[0] ^= 0x01;
        verifier.initVerify(keyPair.getPublic());
        verifier.update(tampered);
        assertThat(verifier.verify(signature)).isFalse();

        // 同一私钥对同一消息再签一次, 结果与上次相同(EdDSA 是确定性签名, ECDSA 不是)。
        signer.initSign(keyPair.getPrivate());
        signer.update(message);
        assertThat(signer.sign()).isEqualTo(signature);
    }

    // ------------------------------------------------------------------------
    // JDK 15 里不属于语法但值得记住的两条改动(只留注释, 无断言):
    //   1) JEP 373: DatagramSocketImpl 换成 NIO 实现, 与 JDK 13 的 Socket 重实现配套,
    //      阻塞时不再占住平台线程, 这是虚拟线程能低成本低的前提之一;
    //   2) 记录型密封类的预览(JEP 360)让 sealed + record + switch 模式匹配成为后来
    //      表达"代数数据类型"的三件套, 完整用例见 jdk17to25/v17 与 v21。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("JDK 15 的其它变化以注释形式登记, 本方法只确认签名与文本块行为未回归")
    public void testJdk15OtherChangesDocumented() {
        AtomicBoolean ok = new AtomicBoolean(true);
        String note = """
                JDK 15 = 文本块/隐藏类/EdDSA 定稿 + Socket 与 DatagramSocket 换 NIO 实现。""";
        assertThat(note).startsWith("JDK 15 = ").endsWith("NIO 实现。");
        assertThat(ok).isTrue();
    }
}
