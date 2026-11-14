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
| **21 LTS** | 虚拟线程(444) / switch 模式匹配(441) / record 解构(440) / 序列集合(431) | `v21/Java21VirtualThreadsDemoTest`(订单聚合扇出, 1 万并发实测)<br>`v21/Java21SwitchRecordPatternsDemoTest`(支付回调分发)<br>`v21/Java21SequencedCollectionsDemoTest`(LRU 足迹/会话缓存) |
| **22** | 无名变量 `_`(456) / FFM API(454) / 多文件源码启动(458) | `v22/Java22UnnamedVariablesDemoTest`(对账回包)<br>`v22/Java22ForeignMemoryDemoTest`(56 字节行情报文堆外解析) |
| **23** | Markdown 文档注释(467) / Unsafe 弃用(471) / ZGC 分代默认(474) | `v23/Java23MarkdownDocDemoTest`(VarHandle 替代 Unsafe 手摆 CAS) |
| **24** | Stream Gatherers(485) / Class-File API(484) / 虚拟线程解钉(491) / ML-KEM·ML-DSA(496/497) / SM 移除(486) | `v24/Java24StreamGatherersDemoTest`(攒批/去抖/限并发富化/自定义 Gatherer)<br>`v24/Java24RuntimeAndToolingDemoTest`(字节码审计门禁/后量子签名) |
| **25 LTS** | ScopedValue(506) / 模块导入(511) / 灵活构造器体(513) / KDF API(510) / 紧凑源文件(512) | `v25/Java25ScopedValuesDemoTest`(traceId/租户上下文, 对比 ThreadLocal 串数据事故)<br>`v25/Java25ModuleImportAndFlexibleConstructorDemoTest`<br>`v25/Java25KdfAndCompactSourceFileDemoTest`(HKDF 子密钥派生 + `java Foo.java` 实测) |

## 演进时间线速记(同一特性跨版本状态)

- switch 模式匹配: 18 二预览 → 19 三预览 → 20 四预览 → **21 定稿**
- record 解构: 19 预览 → 20 二预览 → **21 定稿**
- 虚拟线程: 19 预览 → 20 二预览 → **21 定稿**; 24 JEP 491 再根治 synchronized 钉住
- FFM: 17/18 孵化 → 19/20/21 预览 → **22 定稿**
- `_` 无名变量: 21 预览 → **22 定稿**
- Gatherers: 22 预览 → 23 二预览 → **24 定稿**
- Class-File: 22 预览 → 23 二预览 → **24 定稿**
- ScopedValue: 20 孵化 → 21~24 四连预览 → **25 定稿**
- 模块导入: 23 预览 → 24 二预览 → **25 定稿**
- 灵活构造器体: 22 预览 → 23 二预览 → 24 三预览 → **25 定稿**
- 结构化并发: 19 孵化 → … → **25 仍为第五预览(505)**, 定稿版组合用法见 `v25` 文末预览卡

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