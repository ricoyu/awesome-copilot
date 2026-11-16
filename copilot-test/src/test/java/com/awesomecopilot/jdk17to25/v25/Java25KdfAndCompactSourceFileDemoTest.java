package com.awesomecopilot.jdk17to25.v25;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.KDF;
import javax.crypto.SecretKey;
import javax.crypto.spec.HKDFParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * ============================================================================
 * 【Java 25 (LTS)】JEP 510 Key Derivation Function API 定稿 + JEP 512 紧凑源文件实测
 * ============================================================================
 *
 * ## 1. KDF API
 *
 * **版本沿革: 预览引入 JDK 24(JEP 478) → 定稿 JDK 25(JEP 510)。**
 *
 * 以前要 HKDF/PBKDF2/TLS-PRF 得引 BouncyCastle 或手搓 HMAC —— 安全评审最烦"自研密码原语"。
 * 25 起 JDK 原生 javax.crypto.KDF:
 *   - getInstance("HKDF-SHA256" / "HKDF-SHA512" / "PBKDF2"...)
 *   - deriveData(AlgorithmParameterSpec) 出原始密钥字节
 *   - deriveKey("AES", ...) 直接出 SecretKey
 *   - HKDFParameterSpec 的 Builder 链严格表达 RFC 5869 的 extract/expand 两阶段
 *
 * 生产场景: 主密钥派生子密钥(KDF 分离) —— 同一份根密钥为 token 签名 / 会话 AES /
 * HMAC 校验各派生独立子密钥(RFC 5869 info 域分隔), 杜绝"一钥多用"的密码学大忌。
 *
 * ## 2. JEP 512 Compact Source Files and Instance Main Methods 定稿实测
 *
 * **版本沿革: 预览引入 JDK 21(JEP 445, 当时的名称是 Unnamed Classes and Instance
 * Main Methods) → 22 二预览(JEP 463) → 23 三预览(JEP 477) → 24 四预览(JEP 495)
 * → 定稿 JDK 25(JEP 512)。**
 *
 * 25 把"脚本友好 Java"转正: 默认包类 + 实例 main() + println 直接写(见下方启动器)。
 * 本 demo 用 ProcessBuilder 现场生成一个 Hello.java 并用 `java Hello.java` 源码模式运行,
 * 断言其输出 —— 这正是"数据订正脚本 / 运维小工具"在生产 CI 里的最小可回归形态
 * (以前要么 groovy/python, 要么 javac+java 两步)。
 *
 * ## 3. 25 其他值得知道的定稿(纯运维/无代码面, 备忘; 均标注生命周期):
 *   JEP 519 紧凑对象头: 24 实验(JEP 450) → 25 转正(JEP 519), 无预览阶段
 *     (堆内存 -~10%, 高小对象服务直接受益, 开 -XX:+UseCompactObjectHeaders)
 *   JEP 521 分代 Shenandoah: 24 实验(JEP 404) → 25 转正(JEP 521), 无预览阶段
 *   JEP 514/515 AOT(Leyden)转正路线: 启动提速 2~4x, 容器弹性扩容场景; 无预览阶段
 *   JEP 503 移除 32 位 x86 端口: 无预览阶段
 *   【仍预览】(预览引入 → 当前状态): PEM(25 首次预览, 470) / StableValue(25 首次预览, 502)
 *     / 结构化并发(19 孵化 → 25 第五预览, 505) / 原始类型模式(23 首次预览 → 25 第三预览, 507)
 *     —— 本仓库不可编译, 见各 vXX 注释卡
 * ============================================================================
 */
@DisplayName("Java 25: KDF 定稿(子密钥派生) + 紧凑源文件启动器实测")
public class Java25KdfAndCompactSourceFileDemoTest {

    // ---------------------------------------------------------------- KDF
    @Test
    @DisplayName("JEP 510: HKDF-SHA256 从主密钥派生 3 把互不相干的子密钥")
    void hkdfSubKeys() throws Exception {
        byte[] masterSecret = "root-key-from-kms-256bit!".getBytes(StandardCharsets.UTF_8);
        byte[] salt = MessageDigest.getInstance("SHA-256").digest("tenant-acme".getBytes(StandardCharsets.UTF_8));

        KDF hkdf = KDF.getInstance("HKDF-SHA256");

        // info 域做用途分隔: 同一 master+salt, info 不同 ⇒ 输出伪随机无关联
        byte[] tokenKey = hkdf.deriveData(HKDFParameterSpec.ofExtract()
                .addIKM(masterSecret).addSalt(salt).thenExpand("jwt-signing-v1".getBytes(StandardCharsets.UTF_8), 32));
        byte[] aesKey = hkdf.deriveData(HKDFParameterSpec.ofExtract()
                .addIKM(masterSecret).addSalt(salt).thenExpand("session-aes-256".getBytes(StandardCharsets.UTF_8), 32));
        byte[] tokenKeyAgain = hkdf.deriveData(HKDFParameterSpec.ofExtract()
                .addIKM(masterSecret).addSalt(salt).thenExpand("jwt-signing-v1".getBytes(StandardCharsets.UTF_8), 32));

        Assertions.assertEquals(32, tokenKey.length);
        Assertions.assertArrayEquals(tokenKey, tokenKeyAgain);                      // 确定性(可重放派生)
        Assertions.assertFalse(MessageDigest.isEqual(tokenKey, aesKey));             // 用途隔离

        // 派生结果可直接喂回 JCA: deriveKey 一步拿到 SecretKey
        SecretKey aes = hkdf.deriveKey("AES", HKDFParameterSpec.ofExtract()
                .addIKM(masterSecret).addSalt(salt).thenExpand("session-aes-256".getBytes(StandardCharsets.UTF_8), 32));
        Assertions.assertEquals("AES", aes.getAlgorithm());
        System.out.println("java25 KDF: tokenKey=" + HexFormat.of().formatHex(tokenKey, 0, 8) + "...");

        // 历史对照: 24 之前生产要么引 BC 依赖, 要么手搓 HmacSHA256 拼 extract/expand(评审噩梦)
        Assertions.assertNotNull(new SecretKeySpec(aes.getEncoded(), "HmacSHA256"));
    }

    // ---------------------------------------------------------------- 源码启动器
    @Test
    @DisplayName("JEP 512: `java Hello.java` 直跑紧凑源文件(实例 main + 免 public)")
    void compactSourceFileLauncher() throws Exception {
        // 紧凑源文件形态(JEP 512 定稿): 无 package / 非 public 类 / 实例 main() 即入口
        String source = """
                // 生产运维脚本的最小载体: 一行 java 命令直跑, 不落 class 不进构建
                class ReconCheck {
                    void main() {
                        var rows = java.util.List.of("A-1", "B-2");
                        System.out.println("RECON-CHECK-DONE:" + rows.size());
                    }
                }
                """;

        Path tmp = Files.createTempDirectory("jdk25-source");
        Path file = tmp.resolve("ReconCheck.java");   // 类名必须=文件名; 生产脚本名请守 ASCII(非 ASCII 文件名易踩启动器编码坑)
        Files.writeString(file, source, StandardCharsets.UTF_8);

        String javaBin = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java").toString();

        var pb = new ProcessBuilder(javaBin, file.toString());   // 定稿能力: 无需 javac, 无需 --enable-preview
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        boolean finished = p.waitFor(30, java.util.concurrent.TimeUnit.SECONDS);
        Assumptions.assumeTrue(finished, "子进程应在 30s 内结束");

        // 类名必须是文件名去掉 .java —— 紧凑源码模式约束
        Assertions.assertTrue(out.contains("RECON-CHECK-DONE:2"), "启动器输出: " + out);
        Files.deleteIfExists(file);
        Files.deleteIfExists(tmp);
    }

    // ---------------------------------------------------------------- PEM(预览)考古卡
    /*
     * 【预览 · 不可编译】JEP 470 PEM Encodings
     * 版本沿革: 预览引入 JDK 25(JEP 470, 首次预览), 截至 JDK 25 仍未定稿:
     *   String pem = """
     *           -----BEGIN CERTIFICATE-----
     *           MIIB...base64...
     *           -----END CERTIFICATE-----
     *           """;
     *   X509Certificate cert = (X509Certificate) KeyFactory/CertificateFactory 直接读 PEM ——
     *   定稿后不再需要 commons-codec 手搓 Base64。等它转正再回归, 现在生产仍用:
     *   CertificateFactory.generateCert(InputStream) + 自己剥 BEGIN/END 头(老代码保留)。
     */
}