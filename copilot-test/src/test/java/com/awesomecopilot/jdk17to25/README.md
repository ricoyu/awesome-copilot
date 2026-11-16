# Java 17 → 25 新特性生产级 Demo 包

包路径: `com.awesomecopilot.jdk17to25` (位于 `copilot-test/src/test/java`)

所有 demo 均为 **JUnit 5 测试类**, 可在 IDE 里直接运行单个方法, 或:

```
mvn -pl copilot-test test -Dtest="com.awesomecopilot.jdk17to25.**"
```

工程以 `maven-compiler-plugin <release>25</release>` 编译, **未启用 `--enable-preview`** ——
因此每个 demo 只使用对应版本"已定稿"的能力; 预览/孵化中的特性(如结构化并发 JEP 505、
原始类型模式 JEP 507)以"预览卡"注释块呈现, 不可直接编译。

## 版本 → 特性 → 文件 导航

| 版本 | 关键定稿(本包已演示) | 文件 |
|------|----------------------|------|
| **17 LTS** | sealed 封闭类(409) / instanceof 模式匹配(397) / record 数据载体(395, 16 定稿、17 起常用) | `v17/Java17SealedAndInstanceOfDemoTest` — 审计事件中心<br>`v17/Java17RecordDemoTest`(下单 DTO/金额值对象/幂等键/分页/局部 record 报表/数组防御/Jackson) |
| **18** | UTF-8 默认(400) / 简易 Web 服务器(408) / javadoc 片段(413) | `v18/Java18Utf8AndSimpleWebServerDemoTest` — 乱码治理 + 本地 mock 下游 |
| **19/20** | (过渡版本: 虚拟线程等均为预览) | `v19v20/Java19Java20TransitionDemoTest` — 平台线程池痛点复现 + 预览卡 |
| **21 LTS** | 虚拟线程(444) / switch 模式匹配(441) / record 解构(440) / 序列集合(431) | `v21/Java21VirtualThreadsDemoTest`(订单聚合扇出, 1 万并发实测)<br>`v21/Java21SwitchRecordPatternsDemoTest`(支付回调分发)<br>`v21/Java21SealedRecordSwitchSyntaxDemoTest`(sealed+record+新 switch 语法全景: 箭头/yield/守卫/null/穷尽性)<br>`v21/Java21SequencedCollectionsDemoTest`(LRU 足迹/会话缓存) |
| **22** | 无名变量 `_`(456) / FFM API(454) / 多文件源码启动(458) | `v22/Java22UnnamedVariablesDemoTest`(对账回包)<br>`v22/Java22ForeignMemoryDemoTest`(56 字节行情报文堆外解析) |
| **23** | Markdown 文档注释(467) / Unsafe 弃用(471) / ZGC 分代默认(474) | `v23/Java23MarkdownDocDemoTest`(VarHandle 替代 Unsafe 手摆 CAS) |
| **24** | Stream Gatherers(485) / Class-File API(484) / 虚拟线程解钉(491) / ML-KEM·ML-DSA(496/497) / SM 移除(486) | `v24/Java24StreamGatherersDemoTest`(攒批/去抖/限并发富化/自定义 Gatherer)<br>`v24/Java24RuntimeAndToolingDemoTest`(字节码审计门禁/后量子签名) |
| **25 LTS** | ScopedValue(506) / 模块导入(511) / 灵活构造器体(513) / KDF API(510) / 紧凑源文件(512) | `v25/Java25ScopedValuesDemoTest`(traceId/租户上下文, 对比 ThreadLocal 串数据事故)<br>`v25/Java25ModuleImportAndFlexibleConstructorDemoTest`<br>`v25/Java25KdfAndCompactSourceFileDemoTest`(HKDF 子密钥派生 + `java Foo.java` 实测) |

## 演进时间线速记(同一特性"预览引入 → 定稿"全链路)

### 语言 / 语法

- switch 表达式: 12 预览(325) → 13 二预览(354) → **14 定稿(361)**
- 文本块: 13 预览(355) → 14 二预览(368) → **15 定稿(378)**
- instanceof 模式匹配: 14 预览(305) → 15 二预览(375) → **16 定稿(394)**
- record: 14 预览(359) → 15 二预览(384) → **16 定稿(395)**
- sealed: 15 预览(360) → 16 二预览(397) → **17 定稿(409)**
- switch 模式匹配: 17 一预览(406) → 18 二预览(420) → 19 三预览(427) → 20 四预览(433) → **21 定稿(441)**
- record 解构: 19 预览(405) → 20 二预览(432) → **21 定稿(440)**
- `_` 无名变量/无名模式: 21 预览(443) → **22 定稿(456)**
- 模块导入: 23 预览(476) → 24 二预览(494) → **25 定稿(511)**
- 灵活构造器体: 22 预览(447) → 23 二预览(482) → 24 三预览(492) → **25 定稿(513)**
- 紧凑源文件/实例 main: 21 预览(445) → 22 二预览(463) → 23 三预览(477) → 24 四预览(495) → **25 定稿(512)**
- 原始类型模式: 23 预览(455) → 24 二预览(488) → 25 第三预览(507), 仍未定稿

### API / 运行时

- 虚拟线程: 19 预览(425) → 20 二预览(436) → **21 定稿(444)**; 24 JEP 491 再根治 synchronized 钉住
- FFM: 14 孵化(370) → 15 二孵化(383) → 16 三孵化(393)+Foreign Linker 孵化(389) → 17 FFM 孵化(412) → 18 二孵化(419) → 19 预览(424) → 20 二预览(434) → 21 三预览(442) → **22 定稿(454)**
- ScopedValue: 20 孵化(429) → 21 预览(446) → 22 二预览(464) → 23 三预览(481) → 24 四预览(487) → **25 定稿(506)**
- Gatherers: 22 预览(461) → 23 二预览(473) → **24 定稿(485)**
- Class-File API: 22 预览(457) → 23 二预览(466) → **24 定稿(484)**
- KDF API: 24 预览(478) → **25 定稿(510)**
- 结构化并发: 19 孵化(428) → 20 二孵化(437) → 21 预览(453) → 22 二预览(462) → 23 三预览(480) → 24 四预览(499) → **25 仍为第五预览(505)**, 组合用法见 `v25` 文末预览卡
- PEM: 25 首次预览(470), 仍未定稿; StableValue: 25 首次预览(502), 仍未定稿

### 无预览阶段、直接定稿 / 直接生效

- 18: UTF-8 默认(400) / 简易 Web 服务器(408) / javadoc 代码片段(413) / 反射重写(416) / 地址解析 SPI(418)
- 21: 序列集合(431)
- 23: Markdown 文档注释(467) / Unsafe 内存访问方法弃用(471) / 分代 ZGC 默认(474)
- 24: 后量子 ML-KEM(496) / ML-DSA(497) / 永久禁用 Security Manager(486) / 虚拟线程解绑(491)
- 25: 紧凑对象头(24 实验 450 → 25 转正 519) / 分代 Shenandoah(24 实验 404 → 25 转正 521) / 移除 32 位 x86(503)

## 本环境 JDK 25.0.5 实测差异备忘(demo 已按实际行为断言)

1. `windowSliding(n)` 从**满窗**起发射(无爬坡窗口), 与部分社区文章示例不同;
2. 定稿的 `ScopedValue.Carrier` 仅提供 `where/run/call/get`; **线程间"搬运 Carrier"重绑**
   是当前稳定 API 的并发用法, "新线程自动继承"属预览中的结构化并发(505)版图;
3. `Map.Entry` 不支持 record 式解构模式(解构定稿范围=record);
4. `HttpServer` 未实现 `AutoCloseable`, 用 `stop(0)` 收尾;
5. 源码启动器(`java Foo.java`)对非 ASCII 文件名不友好, 运维脚本守 ASCII;
6. `System.getSecurityManager()` 恒为 `null`, `setSecurityManager` 抛
   `UnsupportedOperationException`(JEP 486 生效);
7. `MemoryLayout.structLayout` 不自动补对齐, 需显式 `paddingLayout`(与协议手册逐字节对齐反而是优点)。

## 典型实测数据(JDK 25 + 本机)

- 聚合扇出: 5 下游串行 402ms → 虚拟线程 97ms
- 10000 个 50ms 阻塞任务: 虚拟线程 ≈ 78ms
- 1000 任务 synchronized 内阻塞 30ms: 44ms(JEP 491 无钉住)
- mapConcurrent(4) 处理 16×40ms RPC: 185ms(峰值并发恒 ≤4)