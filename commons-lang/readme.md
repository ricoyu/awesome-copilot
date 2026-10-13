# commons-lang

整个框架的地基，被几乎所有模块依赖。包名 `com.awesomecopilot.common.lang`。下面按包分组列出全部能力。

# 一 能力总览

| 包 | 核心类 | 提供什么 |
|----|--------|----------|
| utils | `SnowflakeId` / `WorkerIdGenerator` | 雪花算法全局 ID 生成 |
| utils | `StringUtils` / `CollectionUtils` / `Maps` / `ArrayUtils` / `ObjectUtils` | 字符串、集合、Map、数组操作 |
| utils | `DateUtils` / `DateFormatterHolder` / `SimpleDateFormatHolder` | 日期解析/格式化（含自动识别格式） |
| utils | `IOUtils` / `FileUtils` / `Resources` / `ResourceUtils` | IO 读写、文件操作、classpath 资源加载 |
| utils | `ReflectionUtils` / `GenericUtils` / `ClassUtils` / `GenericTypeInspector` | 反射与泛型内省 |
| utils | `SerializeUtils` / `KryoUtils` / `FstUtils` / `ProtostuffUtils` | 四套序列化方案（JDK / Kryo / FST / Protostuff） |
| utils | `UrlUtils` / `EscapeUtils` / `RegexUtils` / `MathUtils` / `Types` | URL 编码、HTML/JS 转义、正则、精确运算 |
| utils | `Assert` / `BizAssert` | 断言（BizAssert 失败抛 BusinessException） |
| utils | `TraceId` | 链路追踪 ID 生成与 MDC 传递 |
| resource | `PropertyReader` / `YamlReader` / `YamlProfileReaders` / `YamlOps` | 配置文件读取（见「二 读取配置文件」） |
| concurrent | `Concurrent` / `CopilotExecutors` / `CopilotThreadExecutor` / `TraceThreadPoolExecutor` | 线程池与并发执行工具 |
| ratelimit | `RateLimits` / `TokenBucketRateLimiter` / `LeakyBucketRateLimiter` / `SlidingWindow` | 三种限流算法 |
| context | `ThreadContext` | 基于 TransmittableThreadLocal 的线程上下文传递 |
| vo | `Result` / `Results` / `Page` / `PageDTO` / `OrderBean` / `Orders` | REST 通用返回体与分页/排序模型 |
| errors / exception | `ErrorType` / `ErrorTypes` / `BusinessException` / `ServiceException` 等 | 错误码接口与统一异常体系（见「1.4 错误码」） |
| transformer | `Transformers` / `ValueHandlerFactory` | 数据类型转换扩展点 |
| enums | `Gender` / `SizeUnit` | 通用枚举 |
| constants | `DateConstants` / `HttpConstants` / `Units` / `RocketMQ5DelayLevels` | 常量 |
| io | `Resource` / `ClassPathResource` / `FileSystemResource` / `AntPathMatcher` 等 | 一套不依赖 Spring 的 Resource 抽象（移植自 Spring 并裁剪） |
| functional | `Matcher` | 匹配函数式接口 |
| bean | `UrlParts` | URL 拆分模型 |

## 1.1 线程池（concurrent 包）

- `CopilotExecutors.of(name)` 创建带名字的线程池，方便日志定位；`ncoreFixedThreadPool` / `ioConcentratedFixedThreadPool` 按 CPU 密集型 / IO 密集型给默认参数。
- `Concurrent`：`submit` 返回 `FutureResult`（出错抛 `AsyncExecutionException`），`execute` 批量提交并 `await`，`schedule` 定时任务。
- `TraceThreadPoolExecutor`：提交任务时自动把父线程的 MDC 复制到子线程（logback 的 `%X{traceId}` 取自 MDC，web 层 `TraceFilter` 写入的 traceId 就在这里）；任务结束后把执行线程的 MDC 还原为运行前状态——worker 线程还原为空（不跨任务残留），拒绝策略内联执行时还原为提交线程自己的值（不会清除提交者的 traceId）。它不传播 `ThreadContext`——跨线程传播 `ThreadContext` 请用 `Concurrent`（TtlExecutors 包装）。
- `CopilotThreadFactory`：给线程命名；`AbortWithReportPolicy`：拒绝任务时打印队列积压信息再抛异常。
- `Policy` 枚举提供常用拒绝策略选择。

## 1.2 限流（ratelimit 包）

三个实现都返回统一的 `RateLimiter` 接口（`canPass()` 判断放行，`close()` 停后台任务）：

```java
// 令牌桶：桶容量 100，每 1000ms 补 10 个令牌
RateLimiter tb = new TokenBucketRateLimiter(100, 10, 1000);

// 漏桶：桶容量 50，每次流出速率 5
RateLimiter lb = new LeakyBucketRateLimiter(50, 5);

// 滑动时间窗口（精确计数）：60 秒窗口内最多 100 次
RateLimiter sw = RateLimits.slidingTimeWindow(60, TimeUnit.SECONDS).limit(100).build();

if (tb.canPass()) { ... }
```

## 1.3 Result / Page（vo 包）

- `Result<T>`：REST 统一返回体（code/message/data/page），`Results.ok(...)` / `Results.fail(ErrorType)` 快速构造。
- `Page`：pageNum/pageSize 分页模型；`PageDTO` 供查询 DTO 继承承载分页参数；`OrderBean`/`Orders` 承载排序条件。

## 1.4 错误码（errors 包，ErrorTypes 枚举）

21.0.9 起重写为统一格式，规则（新增错误码必须遵守，类头 javadoc 同步写明）：

1. 接口调用成功的错误码一律为 **0**（`SUCCESS`）。`ResultSerializer` 序列化时以 `"0"` 判成功：非 0 不输出 `data` 字段，`Results.status(code, msg)` 按是否等于 0 置 `status` 为 success/fail。
2. 错误码 **5 位定长：前 3 位是 HTTP status code 分类前缀，后 2 位是段内序号（不足补零）**。按前 3 位即可判断错误类别，如 40101/40110 都是 401（认证）类、50401 是 504（下游超时）类。
3. 仅两个保留码不参与前缀分类：`SUCCESS("0")`、`FAIL("1")`（FAIL 是 `BusinessException(String)`/`ServiceException(String)` 未指定错误码时的默认码）。
4. 分段选码原则：400=请求本身不合法；401=认证/凭证失败；403=已认证但无权限；404=资源不存在；405=方法不对；429=限流/熔断；500=服务端内部故障（含 ES 等依赖组件写失败）；504=服务端调用下游超时。
5. 码值对外发布后不改；语义错误的新增替代并标 `@Deprecated`。

全部 47 个码值（模板 key 均为 `msgTemplate` 列的国际化键，前端按 `code` 前 3 位归类处理）：

| 段 | 码值 → 枚举 | 含义 |
|----|-------------|------|
| 保留 | 0 → SUCCESS；1 → FAIL | 成功；通用默认失败码 |
| 400 | 40001 BAD_REQUEST；40002 VALIDATION_FAIL；40003 DUPLICATE_SUBMISSION；40005 MAX_UPLOAD_SIZE_EXCEEDED；40006 MISSING_TENANT_ID | 参数不合法/校验失败/重复提交/上传超限/缺租户ID |
| 401 | 40101~40122：TOKEN_MISSING、TOKEN_INVALID、OAUTH2_GET_TOKENKEY_ERROR、TOKEN_EXPIRED、MISSING_IDEMPOTENT_TOKEN、USERNAME_PASSWORD_MISMATCH、ACCOUNT_LOCKED、ACCOUNT_DISABLED、ACCOUNT_EXPIRED、PASSWORD_EXPIRED、ALREADY_LOGIN、FIRST_LOGIN、MISSING_AUTHORIZATION、RSA_DECRYPT_FAIL、TIMESTAMP_MISSING、TIMESTAMP_INVALID、INVALID_URI_ACCESS、TIMESTAMP_MISMATCH、SMS_CODE_NOT_FOUND、SMS_CODE_EXPIRED、API_SIGN_FAILED、SMS_CODE_MISMATCH | token/密码/账户状态/验签/timestamp/验证码 |
| 403 | 40301 ACCESS_DENIED | 已认证但无权限 |
| 404 | 40401 NOT_FOUND；40402 GATEWAY_NOT_FOUND_SERVICE | 资源/目标服务不存在 |
| 405 | 40501 METHOD_NOT_ALLOWED | HTTP 方法不对 |
| 429 | 42900 TOO_MANY_REQUESTS；42901 FLOW_EXCEPTION；42902 DEGRADE_EXCEPTION；42903 HOT_PARAM_EXCEPTION；42904 SYSTEM_BLOCK_EXCEPTION；42905 AUTHORITY_BLOCK_EXCEPTION；42907 GATEWAY_FLOW_EXCEPTION；42908 GATEWAY_DEGRADE_EXCEPTION | Sentinel/网关流控熔断（42906 因与 42903 文案重复已删除，号位留空不复用） |
| 500 | 50001 INTERNAL_SERVER_ERROR；50002 CREATE_INDEX_FAIL；50003 BULK_INDEX_FAIL；50004 INSERT_DOC_FAIL | 内部错误；ES 建索引/批量写/单条写失败（依赖组件故障，从旧 403 段挪来） |
| 504 | 50401 CONNECT_TIMEOUT；50402 READ_TIMEOUT | 调用下游连接/读超时（从旧 500 段挪来，与 HTTP 504 的语义一致） |

注意：本次把全部存量码值改成 5 位定长（如 4001→40001、4011→40101、5001→50001），前端或调用方若写死过旧码需同步；正确性由 `ErrorTypesTest` 契约测试固定（码值唯一、5 位格式、逐枚举登记分段、关键码值快照），改码不登记会直接测试失败。

# 二 全局ID生成

雪花算法ID生成器 `SnowflakeId`。`workerId` / `datacenterId` 按以下优先级解析（从高到低）：

1. JVM 系统属性：`-Dcopilot.snowflake.worker-id=7`（排查问题时临时覆盖一切）
2. 环境变量：`COPILOT_SNOWFLAKE_WORKER_ID`（容器部署正解：K8s StatefulSet 的 pod 序号注入这里，每个实例天然唯一）
3. classpath / 工作目录下的 `application*.properties`：

```properties
copilot.snowflake.worker-id=1
copilot.snowflake.datacenter-id=1
```

4. classpath / 工作目录下的 `application*.yml`：

```yaml
copilot:
  snowflake:
    worker-id: 1
    datacenter-id: 1
```

5. 都没配置时才按本机 IP+进程号自动推导（会打 WARN 日志），`datacenter-id` 缺省为 1。自动推导只适合本地开发：workerId 只有 0~31 共 32 个槽，跨机器不保证不重号，生产环境务必走上面的配置。同 JVM 内多个自动推导实例撞同一编号时，后构造的会自动顺延到空闲编号，不会生成重复 ID。

注意键名是 `worker-id` / `datacenter-id`（中划线），不是 `workerId`。

## 时钟回拨处理

`nextId()` 检测到当前时间小于上次发号时间（时钟被往回调，或上次时间戳是挂钟前跳时写高的）时，按回拨幅度分两档：

- **回拨 ≤ 60 秒**：立即改用"虚拟时间"续发——时间戳不从挂钟取，接着上次的 `lastTimestamp` 走。本进程内时间戳永不倒退，(时间戳, 序列) 组合不会重复，取号完全不中断。代价：这段时间生成的 ID 里时间戳段最多比真实挂钟超前 60 秒，事后按 ID 估算生成时间会偏早一点。
- **回拨 > 60 秒**：直接抛异常拒绝发号。超过 1 分钟的回拨多半是虚机快照恢复或手动大改系统时间，此时机器 ID 可能已被快照里带出来的另一个实例复用，进程内状态防不住跨进程重复 ID，必须人工介入排查后重启。

早期版本（≤2026-09-27）还有一档"回拨 ≤50ms 先在 `synchronized` 临界区里 `sleep(1)` 等挂钟追回，最多等 1 秒"，已删除：`nextId()` 是高并发入口，等挂钟的 1 秒里锁不释放，一次 NTP 微调会让所有取号线程（包括与回拨无关、本可走虚拟时间立即拿到号的）在同一把锁上排队等待；等不到照样要降级，等待的这段时间纯浪费。删除后轻微回拨一律走虚拟时间，不阻塞任何线程。

配套防重复设计：

1. 虚拟时间毫秒内序列溢出时不能等挂钟走到下一毫秒（虚拟模式下等不到），直接把虚拟时间戳加 1 毫秒，且这个虚拟毫秒的 sequence 从一半（2048）起步而不是 0——防同 workerId 的另一进程（从未经历回拨，挂钟真走到该毫秒后从 0 发号）与本进程在同一毫秒的序列空间重叠撞号。
2. 自动推导 workerId 的槽位有跨进程文件锁租约（`java.io.tmpdir` 下 `copilot-snowflake-{slot}.lock` 独占锁）+ JVM 内登记表两层认领：同机多进程不会拿到同一编号；实例被回收后槽位经 `java.lang.ref.Cleaner` 自动释放，长生命周期进程里反复构造不会耗尽 32 个槽。显式配置的实例不认领登记，但构造时同样探测该槽位租约——若已被同机其它进程（含自动推导撞号的实例）或同 JVM 另一生成器持有，打 WARN 提示可能重号，编号本身保持配置值不变。
3. 租约检测的边界：`java.io.tmpdir` 在 Linux 上是全机共享的 /tmp，跨进程检测对所有账号有效；Windows 上 TEMP 按用户隔离，不同服务账号的进程互相看不到锁文件，跨账号场景只能靠显式配置 worker-id 保证不重号。


# 三 读取配置文件

commons-lang 提供两套配置读取入口，统一在 `com.awesomecopilot.common.lang.resource` 包：

| 类 | 读什么 | 推荐入口 |
|----|--------|----------|
| `PropertyReader` | `xxx.properties` | `new PropertyReader("elastic")` |
| `YamlReader` | `xxx.yml` / `xxx.yaml` | 不建议直接用，用下面的 |
| `YamlProfileReaders` | `xxx.yml` + `xxx-<profile>.yml` | `YamlProfileReaders.instance("application")` |
| `YamlOps` | 接口 | 接收 `YamlReader` / `YamlProfileReaders` 两种实现的统一变量类型 |

## 文件查找优先级（两套都一样）

同一个资源名会在三个位置各找一遍，**优先级从高到低**：

1. 工作目录下的 `config/` 目录（`./config/xxx.properties`）
2. 工作目录（`./xxx.properties`）
3. classpath 根（jar 里打包的那份）

YAML 每个位置先找 `.yml` 再回退 `.yaml`。用途：jar 里带默认值，部署时在应用目录放同名文件覆盖，不用重新打包。

## PropertyReader 用法

```java
PropertyReader reader = new PropertyReader("elastic");   // 读 elastic.properties
if (reader.resourceExists()) {                            // 三个位置都没找到时是 false
    String host = reader.getString("elastic.host");       // 找不到返回 null
    int port = reader.getInt("elastic.port", 9200);       // 带默认值
    boolean on = reader.getBoolean("elastic.auth", false);
    List<String> hosts = reader.getStrList("elastic.hosts");          // 逗号分隔转List
    Set<String> tags = reader.getStringAsSet("scan.tags");            // 逗号分隔转Set
    Map<String, String> accounts = reader.getMap("company.accounts"); // 冒号后保留完整值；"CMT:" 的值为空字符串
    LocalDate day = reader.getLocalDate("stat.date");
}
```

必填配置使用 fail-fast 接口，避免缺失时延迟到下游初始化或首次请求才暴露：

```java
String clusterName = reader.requireString("cluster.name"); // 缺失/空白时抛异常并列出资源名、key 和搜索位置
int port = reader.requireInt("elastic.port");              // 缺失或非整数时抛异常并保留解析原因
List<String> hosts = reader.requireStringList("elastic.hosts"); // 缺失或没有有效列表项时抛异常
```

注意点：

- **用带资源名的构造器**。无参构造器 `new PropertyReader()` 不加载任何文件，读出来全是默认值，是个空壳。
- `getInt(property)`（不带默认值那种）找不到或不是数字时返回 **-1**——如果 -1 在你的配置里是合法值就区分不开了，建议一律用带默认值的重载。
- `getMap(property)` 每项只按第一个冒号分隔，因此 URL 等含冒号的值会完整保留；显式空值（`CMT:`）返回空字符串，无冒号（`CMT`）仍返回 `null`。
- `getBoolean` 接受 `true/yes/1/on` 和 `false/no/0/off`（忽略大小写及首尾空格）；未知非空值会记录 WARN 并回退到 false 或显式默认值，避免拼写错误被静默当作 false。
- `getString` / `getInt` 等兼容型 getter 仍保留原有空值、哨兵和默认值语义；必填配置应使用 `requireString` / `requireInt` / `requireStringList`。配置资源在 classpath、工作目录和 `config/` 三处均未找到时会记录 WARN；fail-fast 异常会列明资源名、属性名和全部搜索位置。
- 资源名可以带包路径（如 `config/jdbc`），`ResourceBundle` 还支持语言后缀文件（`elastic_zh_CN.properties` 优先于 `elastic.properties`）。
- **配置不会自动热加载**：`PropertyReader` 在构造时读取工作目录与 `config/` 文件；已创建的实例不会随文件变化而更新。classpath 配置还会被 JDK `ResourceBundle` 缓存，因此仅 `new PropertyReader(...)` 也不保证读到 classpath 文件的新内容。变更后如需重新读取 classpath 配置，先调用 `PropertyReader.clearResourceBundleCache()`，再创建新实例。该方法清理 `PropertyReader` 所用类加载器的 ResourceBundle 缓存，影响该类加载器下所有资源；不会更新已有实例，也不会重建已初始化的 `static final` 消费方，后者需由应用重建或重启。
- 编码：classpath 那份由 `ResourceBundle.getBundle` 读取（JDK 9+ 按 UTF-8 解码，非法 UTF-8 字节才回退 ISO-8859-1），工作目录/`config/` 那两份由 `new PropertyResourceBundle(FileInputStream)` 读取（JDK 21 同样是 UTF-8 优先）。实测同一份 UTF-8 中文值两个位置读出的字符完全一致（`你好世界`），**配置文件用 UTF-8 保存即可**；Windows 控制台打印出的"乱码"多是终端 GBK 显示问题，不是配置读错。
- 配置稳定时实例可长期复用；如果要应用文件变更，按上面的缓存与实例生命周期说明显式重建。

## YAML 用法（推荐入口 YamlProfileReaders）

```java
YamlOps yaml = YamlProfileReaders.instance("application");   // 读 application.yml
if (yaml.exists()) {
    Integer timeout = yaml.getInt("spring.redis.timeout");    // 找不到返回 null
    String host = yaml.getString("spring.redis.host", "127.0.0.1");
    Boolean enable = yaml.getBoolean("copilot.trace.enabled", false);
}
```

行为与坑：

- **支持 Spring 风格的 profile**：主文件里有 `spring.profiles.active: prod` 时，会额外加载 `application-prod.yml`，取值时 profile 文件优先、profile 里没有的键回落到主文件。profile 文件同样按"config目录→工作目录→classpath"找。
- **例外：`getBoolean` 没有这个回落**——profile 文件存在时它只查 profile 文件，profile 里没配就直接返回 null，不会回落到主文件（`getInt`/`getString` 都会回落）。布尔开关建议写在同一个文件里，或改用 `getBoolean(path, 默认值)` 显式给默认。
- **进程级缓存**：同一资源名只读盘解析一次，之后 `instance()` 返回共享实例（构造后只读，线程安全）。改了磁盘上的 yml 想让它生效，要调 `YamlProfileReaders.clearCache()` 再重新 `instance()`；已保存旧引用的调用方也需重新获取实例。
- **key 两种写法都能取**：`getInt("spring.redis.timeout")` 既能命中扁平写法（`spring.redis.timeout: 5000` 整体一个 key），也能命中嵌套写法（逐层缩进），内部先整体查、再按 `.` 拆开逐层下钻。
- 取值返回**包装类型**，`null` 表示没有这个配置——和 PropertyReader 用 -1/false 当哨兵的风格相反，判空请以 `null` 为准。

## 两套怎么选

properties 和 yml 各用各的没有强制约定（`elastic.properties`、`redis.properties` 走 PropertyReader，Spring 项目的 `application.yml` 走 YamlProfileReaders）。需要"同一组键两种格式都能配"时，参考 `SnowflakeId` 无参构造器的做法：先 `new PropertyReader("application")`，`resourceExists()` 为 false 再退回 `YamlProfileReaders.instance("application")`。

# 四 序列化（utils 包）

| 工具类 | 底层 | 特点 |
|--------|------|------|
| `SerializeUtils` | JDK Serializable | 通用但慢，产物最大 |
| `KryoUtils` | kryo5 | 快、产物小，需注册类更稳 |
| `FstUtils` | FST | 传统 JDK 序列化的直接替代，接口几乎一样 |
| `ProtostuffUtils` | protostuff | 免注解免 schema，POJO 直接序列化 |

统一约定：入参为对象、出参 `byte[]`（反序列化给 `byte[]` + Class/TypeReference）。跨语言场景仍要用 JSON 或 protobuf。

# 五 其他常用工具速查

```java
StringUtils.joinWith(",", list);          // 拼接；uniqueKey(...) 生成稳定唯一键
StringUtils.appendUrlParameter(url, k, v);// 往 URL 追加参数，自动判断 ? / & 并编码
StringUtils.escapeHtml4(s);               // HTML 转义（还有 clean/cleanPath 等）
DateUtils.parse(str);                     // 各种 parse/format，字符串自动识别格式
                                    // toLocalDateTime / toDate / dateDiff / convert2TargetTimezone
EnumUtils.toEnum(MyEnum.class, value);    // String 按 name 匹配，其他类型按构造参数字段匹配
IOUtils.readFileAsString(path);           // 读流/落盘：readAsString、copy、move、deleteDirectory、closeSilently
MathUtils.add(a, b);                      // BigDecimal 精确加减乘除（add/sub/mul/div/round）
BizAssert.notNull(obj, "xx不能为空");      // 断言失败抛 BusinessException；Assert 同签名失败抛 IllegalArgumentException
DynamicUtils.createObject(Bean.class, map); // byte-buddy 动态造对象并填属性（Java 17+ 可用）
PrimitiveUtils                            // AtomicXxx 原子操作辅助
Results.success(data).build();            // Result 快捷构造（另有 fail()/status(ErrorType)）
```

`Transformers.convert(value, Float.class/Double.class)` 支持任意 `Number` 子类及数字字符串；无法解析的字符串或不支持的源类型会抛出带目标类型信息的 `IllegalArgumentException`。
