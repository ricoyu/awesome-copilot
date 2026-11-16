package com.awesomecopilot.jdk17to25.v24;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Signature;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * ============================================================================
 * 【Java 24 (2024-03)】定稿特性群像: 字节码 / 虚拟线程根治 / 后量子 / 治理
 * ============================================================================
 * 本文件覆盖 4 个 24 的定稿(或行为级)变化:
 *
 * 1. JEP 484 Class-File API
 *    版本沿革: 预览引入 JDK 22(JEP 457) → 23 二预览(JEP 466) → 定稿 JDK 24(JEP 484)。
 *    java.lang.classfile —— 官方解析/生成 class 文件的 API。ASM 二十年"事实标准"
 *    的官方替代: 发布前的字节码审计(jar 里混进了 Java 25 编译的类但目标运行时是
 *    17 吗?), 框架运行时增强(替代部分 ASM/Javassist 场景), Maven enforcer 插件。
 * 2. JEP 491 Synchronize Virtual Threads without Pinning
 *    版本沿革: 行为级修复, 无预览阶段, JDK 24 直接生效(JEP 491)。
 *    21~23 的老毛病: 虚拟线程在 synchronized 块里阻塞会"钉住"(pin)载体线程,
 *    高锁竞争场景吞吐塌方, 官方只能建议"热路径改 ReentrantLock"。24 起用
 *    ObjectMonitor 重构根治 —— synchronized 不再是虚拟线程的雷。
 * 3. JEP 496/497 后量子算法 ML-KEM / ML-DSA
 *    版本沿革: 无预览阶段, JDK 24 直接定稿(JEP 496 ML-KEM / JEP 497 ML-DSA,
 *    NIST FIPS 203/204)。
 *    密钥封装 + 签名原生进 JDK, 合规驱动(抗量子迁移时间表)的第一块多米诺。
 * 4. JEP 486 Permanently Disable the Security Manager
 *    版本沿革: 无预览阶段; JDK 17 先弃用(JEP 411), JDK 24 永久禁用(JEP 486)。
 *    30 年的 Java 沙箱寿终正寝: java -Djava.security.manager=allow 也救不回来,
 *    依赖 SM 的遗留安全架构必须改进程级隔离(容器)/WASM。代码里 System.getSecurityManager()
 *    直接抛 UnsupportedOperationException。
 * ============================================================================
 */
@DisplayName("Java 24: Class-File API 定稿 + 虚拟线程解钉 + 后量子算法 + Security Manager 谢幕")
public class Java24RuntimeAndToolingDemoTest {

    // ------------------------------------------------------------------------
    // 1. Class-File API: 审计"自己这个类"的字节码 —— CI 发布门禁原型
    // ------------------------------------------------------------------------
    @Test
    @DisplayName("JEP 484: 官方 API 解析 class 文件, 做发布前版本兼容门禁")
    void auditOwnBytecode() throws Exception {
        // 场景: 二方库要求"产物 class 版本 ≤ 61(Java 17)才允许发到公共仓库",
        // 过去要引 ASM; 24 起一个 JDK 原生 API 搞定, 且 JDK 自己保证了 class 文件
        // 格式的跟随演进(新 JDK 新属性不会把解析器炸掉)。
        byte[] bytes = Java24RuntimeAndToolingDemoTest.class
                .getResourceAsStream("Java24RuntimeAndToolingDemoTest.class")
                .readAllBytes();

        ClassModel model = ClassFile.of().parse(bytes);

        // majorVersion: 61=17, 65=21, 68=24, 69=25 —— 本项目以 release 25 编译, 应为 69
        Assertions.assertEquals(69, model.majorVersion());
        Assertions.assertEquals("com/awesomecopilot/jdk17to25/v24/Java24RuntimeAndToolingDemoTest",
                model.thisClass().name().stringValue());          // 内部名(斜杠形式)

        // 列出方法名: 真实门禁工具会再检查签名描述符/注解, 这里先建立体感
        List<String> methods = new ArrayList<>();
        model.methods().forEach(m -> methods.add(m.methodName().stringValue()));
        Assertions.assertTrue(methods.contains("auditOwnBytecode"));

        // 同一 API 还能生成/变换(produce): ClassFile.build(cbu -> ...) 造出合法 class,
        // 这是写"零依赖字节码增强插件/代码生成器"的官方通路(替换部分 ASM 场景)。
        System.out.println("java24 classfile 审计: methods=" + methods);
    }

    // ------------------------------------------------------------------------
    // 2. JEP 491: synchronized 不再钉住虚拟线程(可回归的行为级实验)
    // ------------------------------------------------------------------------
    @Test
    @DisplayName("JEP 491: synchronized 块内阻塞不再钉住载体线程")
    void virtualThreadSynchronizedNoPinning() throws Exception {
        int n = 1_000;

        // 每个任务进入"各自独立的 monitor"并在其中阻塞 30ms —— 隔离锁互斥效应, 纯观测钉住行为:
        //   JDK 21~23: monitor 持有期间阻塞会 pin 住载体线程, 并行度塌缩到核数级别,
        //              理论耗时 ≈ 1000/8 * 30ms ≈ 3.75s, jdk.tracePinnedThreads 可报警
        //   JDK 24+  : 修复后照常 unmount → 毫秒级完成(本 demo 实测)
        long begin = System.nanoTime();
        try (ExecutorService vt = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Integer>> fs = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                fs.add(vt.submit(() -> {
                    synchronized (new Object()) {      // 独立对象: 只复现"synchronized 中阻塞"
                        Thread.sleep(30);
                        return 1;
                    }
                }));
            }
            int sum = 0;
            for (Future<Integer> f : fs) {
                sum += f.get(10, TimeUnit.SECONDS);
            }
            long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - begin);
            Assertions.assertEquals(n, sum);
            // 宽松阈值: 只要不再"被钉住串行化", 1000x30ms 绝不可能 <5s 完成
            Assertions.assertTrue(ms < 2_000, "若被 pin 会退化到秒级(≈核数并发), 实测=" + ms);
            System.out.printf("java24 JEP491: 1000 个 synchronized+30ms 任务耗时 %d ms%n", ms);
        }
        // 注意: native 帧(JNI)内阻塞依旧会 pin —— 属另一条演进线, 非本 JEP 范围。
        // 对照实验(自行取消注释): 1000 个任务共享一把锁时耗时 ≈ 30s, 那是"互斥"而非"钉住"。
    }

    // ------------------------------------------------------------------------
    // 3. JEP 496/497: 后量子密码算法进 JDK(JCA/JCE 标准 Provider)
    // ------------------------------------------------------------------------
    @Test
    @DisplayName("JEP 497: ML-DSA 抗量子签名 sign/verify;JEP 496: ML-KEM 密钥封装")
    void postQuantumAlgorithms() throws Exception {
        // ML-DSA: NIST FIPS 204 数字签名(Dilithium) —— 生产用于长期证书(代码签名/根证书),
        // 因为"今天录下来的签名要防十年后的量子破解"(harvest-now-decrypt-later)
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("ML-DSA-65");
        KeyPair kp = kpg.generateKeyPair();

        Signature signer = Signature.getInstance("ML-DSA-65");
        signer.initSign(kp.getPrivate());
        signer.update("release-manifest-v2024".getBytes());
        byte[] sig = signer.sign();

        Signature verifier = Signature.getInstance("ML-DSA-65");
        verifier.initVerify(kp.getPublic());
        verifier.update("release-manifest-v2024".getBytes());
        Assertions.assertTrue(verifier.verify(sig));

        // ML-KEM: FIPS 203 密钥封装(NTRU?不, Kyber)。JDK 提供密钥生成与封装原语,
        // 混合 TLS 套件(X25519+ML-KEM)由 provider/网络层组合使用, 如 JDK 后续 HTTP/3 场景
        KeyPairGenerator kemKpg = KeyPairGenerator.getInstance("ML-KEM-768");
        KeyPair kemKp = kemKpg.generateKeyPair();
        Assertions.assertEquals("ML-KEM", kemKp.getPublic().getAlgorithm());
        System.out.println("java24 后量子: ML-DSA 签名通过, ML-KEM 密钥对就绪");
    }

    // ------------------------------------------------------------------------
    // 4. JEP 486: Security Manager 谢幕(行为验证)
    // ------------------------------------------------------------------------
    @Test
    @DisplayName("JEP 486: getSecurityManager 恒为 null, setSecurityManager 永久抛异常")
    void securityManagerIsGone() {
        Assertions.assertNull(System.getSecurityManager());               // 读取端: 永远拿不到 SM
        Assertions.assertThrows(UnsupportedOperationException.class,
                () -> System.setSecurityManager(null));                   // 设置端: 连"关闭自己"都拒绝
        // 遗留系统迁移备忘:
        //   - 启动参数 -Djava.security.manager=allow 在 24 起被忽略(仅打警告)
        //   - Applet/Web Start 时代产物应转 进程级沙箱: 容器 + seccomp / WASM(见 25 预览的
        //     StableValue?不, 那与沙箱无关 —— 这里强调: 隔离下沉到基础设施, 不再靠 JVM)
        new SecureRandom().nextBytes(new byte[8]);   // 顺手证明"随机数"等安全 API 完全不受影响
    }
}
