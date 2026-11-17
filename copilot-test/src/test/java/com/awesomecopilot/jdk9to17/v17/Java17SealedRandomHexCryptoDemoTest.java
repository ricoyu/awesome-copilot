package com.awesomecopilot.jdk9to17.v17;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InvalidClassException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * ============================================================================
 * 【密封类定稿】JEP 409 —— JDK 15/16 两次预览, JDK 17 正式可用
 * 【switch 模式匹配首次预览】JEP 406 —— 二预览 JDK 18/19/20, 定稿 JDK 21
 * 【增强伪随机数生成器】JEP 356
 * 【上下文相关反序列化过滤】JEP 415
 * 【恢复永久严格浮点数语义】JEP 306
 * 【摘要/签名参数长度查询】JEP 324
 * 另有 HexFormat(JDK 17 新增, 无独立 JEP)、JEP 398 移除长期废弃的 AWT 命令辅助类、
 * JEP 382 macOS 渲染管道、JEP 403 一律强封装 JDK 内部 API(用例见 v16)。
 * ============================================================================
 * 一、这一版真正影响到业务代码的三件事
 *   1. sealed 定稿: 类层次可以被编译器封闭, 配合 switch 模式匹配(21 定稿)才有"穷尽检查";
 *   2. 随机数有了统一接口 RandomGenerator: 老代码里 Random/SplittableRandom/ThreadLocalRandom
 *      是三种互不兼容的类型, 现在都能按同一接口传递, 还能按算法名挑选实现(可复现、可分叉);
 *   3. 反序列化过滤器可以按"每次调用"设置(JEP 415), 不必再全局设一个 jdk.serialFilter
 *      —— 全局过滤器会被同进程里所有反序列化共享, 对只有一两个入口需要收紧的场景是过度约束。
 *
 * 二、去重说明
 *   record / sealed + instanceof 的业务级用法业主已写在 com.awesomecopilot.jdk17to25.v17,
 *   switch 的 record 解构在 com.awesomecopilot.jdk17to25.v21, 本类不重复演示,
 *   只把 sealed 的定稿最小形态留在这里作为版本时间线的落点。
 *
 * 三、本文件所有断言的期望值来源
 *   本机 JDK 25.0.5.0.3 实测(HexFormat 输出、算法名清单、同 seed 序列、过滤器异常类型与消息、
 *   Mac.getMacLength 在未初始化时的行为), 不是照抄文档。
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
@DisplayName("Java 17: sealed 定稿、RandomGenerator、HexFormat、反序列化过滤、严格浮点")
public class Java17SealedRandomHexCryptoDemoTest {

    // ------------------------------------------------------------------------
    // 一、sealed 定稿的最小形态
    // permits 列出允许的直接影响子类;子类必须 sealed / final / 非 sealed(开放)三者之一,
    // 这样编译器才知道层次是封闭的, 后续 switch 才能做穷尽检查。
    // ------------------------------------------------------------------------

    // permits 里既可以列 record, 也可以列普通类; 普通类还要表明自己是 final / sealed / non-sealed 三者之一。
    sealed interface PayResult permits Success, Failure, Pending {
        String describe();
    }

    record Success(String tradeNo) implements PayResult {
        public String describe() {
            return "ok:" + tradeNo;
        }
    }

    record Failure(String code) implements PayResult {
        public String describe() {
            return "fail:" + code;
        }
    }

    /** 非 record 的实现: 说明 sealed 与数据载体形态无关。 */
    static final class Pending implements PayResult {
        public String describe() {
            return "pending";
        }
    }

    @Test
    @DisplayName("sealed 层次 + record: 定稿形态可直接用在生产代码里")
    public void testSealedHierarchyFinalized() {
        List<PayResult> results = List.of(new Success("T1"), new Failure("E5"), new Pending());
        assertThat(results).extracting(PayResult::describe).containsExactly("ok:T1", "fail:E5", "pending");
        // 封闭性在编译期成立: 在别处再 implements PayResult 会直接编译不过;
        // 运行期也能读到这份白名单, 做框架级的结果类型登记时可用。
        assertThat(PayResult.class.isSealed()).isTrue();
        assertThat(PayResult.class.getPermittedSubclasses()).hasSize(3);
    }

    // ------------------------------------------------------------------------
    // 二、HexFormat —— 17 之前要么自己写查表, 要么借 DatatypeConverter/BouncyCastle
    // 生产用途: 报文摘要落库、Redis field 的 key 编码、把 byte[] 打进日志。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("HexFormat 输出小写十六进制, 可切大写并指定分隔符")
    public void testHexFormatOutput() {
        byte[] bytes = {0x0A, (byte) 0xFF, 0x00};
        assertThat(HexFormat.of().formatHex(bytes)).isEqualTo("0aff00");
        assertThat(HexFormat.of().withUpperCase().withDelimiter(":").formatHex(bytes)).isEqualTo("0A:FF:00");
        assertThat(HexFormat.of().toHexDigits((byte) 0x1F)).isEqualTo("1f");

        StringBuilder sb = new StringBuilder("digest=");
        HexFormat.of().formatHex(sb, bytes);        // 追加到已有 StringBuilder, 少一次字符串拼接
        assertThat(sb).hasToString("digest=0aff00");
    }

    @Test
    @DisplayName("HexFormat.parseHex 与 formatHex 互为逆运算, 奇数长度/非法字符抛异常")
    public void testHexParseRoundTrip() {
        byte[] bytes = {0x0A, (byte) 0xFF, 0x00};
        assertThat(HexFormat.of().parseHex("0aff00")).isEqualTo(bytes);
        // 大小写混排也能解析
        assertThat(HexFormat.of().parseHex("0Aff00")).isEqualTo(bytes);

        // 实测: 长度不是偶数抛 IllegalArgumentException, 出现非十六进制字符抛 NumberFormatException。
        assertThrows(IllegalArgumentException.class, () -> HexFormat.of().parseHex("abc"));
        assertThrows(NumberFormatException.class, () -> HexFormat.of().parseHex("az"));
    }

    // ------------------------------------------------------------------------
    // 三、RandomGenerator(JEP 356)
    //   - 统一接口: java.util.Random / SplittableRandom / ThreadLocalRandom 都实现了它,
    //     方法签名补齐了 nextInt(bound)、doubles() 等原来散落在各类里的能力;
    //   - 可按算法名取实现, 同一 seed 同一算法结果完全可复现 —— 单测里造随机数据不再靠运气;
    //   - 可分叉(split)出互不相关的子流, 并行流里比共享一个 Random 安全。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("同一算法同一 seed 的序列完全一致, 换 seed 才变")
    public void testRandomGeneratorReproducible() {
        int[] first = sequence("L64X1024MixRandom", 42L);
        int[] second = sequence("L64X1024MixRandom", 42L);
        int[] otherSeed = sequence("L64X1024MixRandom", 43L);

        assertThat(first).isEqualTo(second);
        // 概率上必然不同(3 个 0..999 的数撞车的概率极低), 这里断言的是"换了 seed 就不再是同一串"。
        assertThat(first).isNotEqualTo(otherSeed);
    }

    private static int[] sequence(String algorithm, long seed) {
        RandomGenerator generator = RandomGeneratorFactory.of(algorithm).create(seed);
        return new int[]{generator.nextInt(1000), generator.nextInt(1000), generator.nextInt(1000)};
    }

    @Test
    @DisplayName("Random/SplittableRandom/ThreadLocalRandom 都是 RandomGenerator")
    public void testLegacyRandomsShareInterface() {
        assertThat(new java.util.Random(1)).isInstanceOf(RandomGenerator.class);
        assertThat(new java.util.SplittableRandom(1)).isInstanceOf(RandomGenerator.class);
        assertThat(java.util.concurrent.ThreadLocalRandom.current()).isInstanceOf(RandomGenerator.class);

        // 于是可以写面向接口的工厂方法, 老代码传 Random 进来也能兼容。
        RandomGenerator injected = new java.util.Random(7);
        assertThat(injected.nextInt(10)).isBetween(0, 9);
        assertThat(injected.doubles(3).count()).isEqualTo(3);
    }

    @Test
    @DisplayName("RandomGeneratorFactory 可按名字挑算法, 未知算法抛 IllegalArgumentException")
    public void testRandomGeneratorFactoryCatalog() {
        List<String> algorithms = RandomGeneratorFactory.all()
                .map(RandomGeneratorFactory::name)
                .sorted()
                .collect(Collectors.toList());

        // 本机实测清单(13 项), 至少应包含这几类代表性实现: JDK 自带混合线性同余、SplittableRandom、
        // Random 兼容实现、Xoshiro 族。用 contains 而不是等值比较, 免得以后 JDK 增删算法把测试打死。
        assertThat(algorithms).contains("L32X64MixRandom", "L64X1024MixRandom", "Random",
                "SplittableRandom", "SecureRandom", "Xoshiro256PlusPlus");

        assertThat(RandomGenerator.getDefault()).isNotNull();
        assertThrows(IllegalArgumentException.class, () -> RandomGeneratorFactory.of("NotARealAlgorithm"));

        // 分叉能力不在 RandomGenerator 根接口上, 而是子接口 SplittableGenerator:
        // L32X64MixRandom 可分叉(并行流里每个线程一份, 比共享一个实例安全), 老的 Random 算法不可分叉。
        RandomGenerator mixed = RandomGeneratorFactory.of("L32X64MixRandom").create(1L);
        assertThat(mixed).isInstanceOf(RandomGenerator.SplittableGenerator.class);
        assertThat(((RandomGenerator.SplittableGenerator) mixed).split()).isNotSameAs(mixed);
        assertThat(RandomGeneratorFactory.of("L32X64MixRandom").isSplittable()).isTrue();
        assertThat(RandomGeneratorFactory.of("Random").create(1L))
                .isNotInstanceOf(RandomGenerator.SplittableGenerator.class);
        assertThat(mixed.ints(4).count()).isEqualTo(4);
        assertThat(mixed.doubles(3).count()).isEqualTo(3);
    }

    // ------------------------------------------------------------------------
    // 四、JEP 324: 摘要长度不用靠"猜常量"
    // 老写法是硬编码 HmacSHA256 = 32 字节, 换算法就漏改。Mac.getMacLength() 让长度跟着算法走。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("Mac.getMacLength 返回算法摘要长度, 与 doFinal 实际长度一致")
    public void testMacGetLength() throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        // 实测: 不 init 也能拿到长度(它由算法决定, 与密钥无关), 所以可以拿来做前置校验。
        assertThat(mac.getMacLength()).isEqualTo(32);

        mac.init(new SecretKeySpec("secret".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        assertThat(mac.doFinal("msg".getBytes(StandardCharsets.UTF_8))).hasSize(mac.getMacLength());

        assertThat(Mac.getInstance("HmacSHA512").getMacLength()).isEqualTo(64);
    }

    // ------------------------------------------------------------------------
    // 五、JEP 415: 上下文相关反序列化过滤器
    // 17 之前只有进程级全局过滤器(jdk.serialFilter 系统属性), 一个应用里所有反序列化被迫共用一套规则。
    // 现在可以 ObjectInputStream.setObjectInputFilter(...) 按流设置: 只给外部入口那条流收紧,
    // 内部缓存/RPC 的流不受影响。过滤维度: maxdepth / maxrefs / maxbytes / maxarray,
    // 类模式用 ! 前缀表示拒绝, 结尾 *REJECT 或 *ALLOW 决定默认策略。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("按流设置 maxarray 过滤器: 超大数组被 REJECTED, 小数组正常通过")
    public void testPerStreamDeserializationFilter() throws Exception {
        ObjectInputFilter filter = ObjectInputFilter.Config.createFilter("maxarray=1000");

        byte[] big = serialize(new int[5000]);
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(big))) {
            in.setObjectInputFilter(filter);
            InvalidClassException thrown = assertThrows(InvalidClassException.class, in::readObject);
            // 实测消息就是 "filter status: REJECTED"。
            assertThat(thrown).hasMessageContaining("REJECTED");
        }

        byte[] small = serialize(new int[10]);
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(small))) {
            in.setObjectInputFilter(filter);
            int[] arr = (int[]) in.readObject();
            assertThat(arr).hasSize(10);
        }

        // 同一进程里没设过滤器的流不受影响 —— 这正是"上下文相关"的价值。
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(big))) {
            assertThat((int[]) in.readObject()).hasSize(5000);
        }
    }

    @Test
    @DisplayName("过滤器串语法错误抛 IllegalArgumentException, 不支持 pattern= 这种键")
    public void testFilterSyntaxIsValidatedAtCreate() {
        // createFilter 只做语法检查, 不实例化过滤器就抛异常 —— 配置项要在启动时校验一次。
        assertThrows(IllegalArgumentException.class, () -> ObjectInputFilter.Config.createFilter("nonsense="));
        assertThat(ObjectInputFilter.Config.createFilter("maxbytes=2048;*REJECT")).isNotNull();

        // 类名拒绝模式: ! 前缀表示黑名单, 结尾 *ALLOW 表示其余放行。
        ObjectInputFilter blacklist = ObjectInputFilter.Config.createFilter("!java.util.logging.**;*ALLOW");
        assertThat(blacklist).isNotNull();
    }

    // ------------------------------------------------------------------------
    // 六、JEP 306: 浮点语义永久严格
    // 17 起所有浮点运算都按 strict 语义执行, strictfp 关键字变成历史遗留: 留着不报错, 但 javac 会警告
    // (本机 JDK 25.0.5 实测原文): warning: [strictfp] as of release 17, all floating-point expressions
    // are evaluated strictly and 'strictfp' is not required
    // 意义是同一份 double 计算在不同 CPU/不同平台上的结果不再有差异, 金融/风控这类对账场景受益。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("strictfp 语义已成默认: 同一表达式结果稳定, 且与 Math.fma 无关路径一致")
    public void testStrictFloatSemanticsIsDefault() {
        double x = 1.1, y = 2.2;
        double plain = x * y;
        double again = x * y;
        assertThat(plain).isEqualTo(again);
        // 关联求值(fma)是 JDK 9 起的显式入口, 需要它时明确调用而不是靠 strictfp。
        assertThat(Math.fma(x, y, 0.0)).isCloseTo(plain, org.assertj.core.data.Offset.offset(1e-12));
    }

    // ------------------------------------------------------------------------
    // 七、顺带一条 17 的密码学改进: SecureRandom 支持按算法参数实例化, 且默认实现可被
    // -Djava.security.properties 里的 NativePRNG/DRBG 指定; 需要"强随机"的场合仍然建议
    // 显式 getInstanceStrong(), 它会阻塞到种子池就绪, 别在请求线程里调用。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("SecureRandom 的实例既可用也可取强随机源, 两者都实现 RandomGenerator")
    public void testSecureRandomStillImplementsRandomGenerator() throws Exception {
        SecureRandom normal = new SecureRandom();
        assertThat(normal).isInstanceOf(RandomGenerator.class);
        normal.setSeed(1L);
        byte[] buf = new byte[16];
        normal.nextBytes(buf);
        assertThat(buf).hasSize(16);

        // 强随机源在本机是 Windows-PRNG(默认实例是 DRBG), 算法名随平台变, 所以只断言非空。
        SecureRandom strong = SecureRandom.getInstanceStrong();
        assertThat(strong.getAlgorithm()).isNotBlank();
        assertThat(strong.generateSeed(8)).hasSize(8);
        // 同一实例连续两次 generateSeed 不应相同(128 位撞车概率可忽略)。
        assertThat(Arrays.equals(strong.generateSeed(16), strong.generateSeed(16))).isFalse();
    }

    private static byte[] serialize(Object obj) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ObjectOutputStream oos = new ObjectOutputStream(bos)) {
            oos.writeObject(obj);
        }
        return bos.toByteArray();
    }
}
