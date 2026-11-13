package com.awesomecopilot.search8x.factory;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import co.elastic.clients.transport.rest_client.RestClientTransport;
import com.awesomecopilot.common.lang.resource.PropertyReader;
import com.awesomecopilot.json.jackson.ObjectMapperFactory;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.awesomecopilot.search8x.exception.TransportClientInitException;
import org.apache.http.HttpHost;
import org.apache.http.auth.AuthScope;
import org.apache.http.auth.UsernamePasswordCredentials;
import org.apache.http.client.CredentialsProvider;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.impl.client.BasicCredentialsProvider;
import org.apache.http.impl.nio.client.HttpAsyncClientBuilder;
import org.elasticsearch.client.RestClient;
import org.elasticsearch.client.RestClientBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * 创建 Elasticsearch 客户端。
 * <ul>
 * <li>{@link #createQueryClient()} — 查询模块使用 co.elastic.clients elasticsearch-java 8.x</li>
 * <li>{@link #createHighLevelClient()} — 聚合/索引管理等仍使用 RestHighLevelClient（7.17.x REST 适配）</li>
 * </ul>
 * 两者共享同一 {@link RestClient} 连接池（7.17.23 版本）。
 *
 * @author Rico Yu ricoyu520@gmail.com
 */
public final class ElasticsearchClientFactory {

	private static final Logger log = LoggerFactory.getLogger(ElasticsearchClientFactory.class);

	private static final String CONFIG_PREFIX = "elastic";
	private static final String REST_HOSTS_KEY = CONFIG_PREFIX + ".rest.hosts";
	private static final String USERNAME_KEY = CONFIG_PREFIX + ".username";
	private static final String PASSWORD_KEY = CONFIG_PREFIX + ".password";

	// P0-6 修复：超时与连接池可配置入口
	// 默认值与 elasticsearch-rest-client 8.19.14 RestClientBuilder.java:51-54 保持一致
	private static final String CONNECT_TIMEOUT_KEY = CONFIG_PREFIX + ".rest.connect-timeout";
	private static final String SOCKET_TIMEOUT_KEY = CONFIG_PREFIX + ".rest.socket-timeout";
	private static final String CONNECTION_REQUEST_TIMEOUT_KEY = CONFIG_PREFIX + ".rest.connection-request-timeout";
	private static final String MAX_CONN_TOTAL_KEY = CONFIG_PREFIX + ".rest.max-conn-total";
	private static final String MAX_CONN_PER_ROUTE_KEY = CONFIG_PREFIX + ".rest.max-conn-per-route";

	// 默认值（与 ES RestClientBuilder 原生默认一致）
	private static final int DEFAULT_CONNECT_TIMEOUT_MS = 1000;
	private static final int DEFAULT_SOCKET_TIMEOUT_MS = 30000;
	private static final int DEFAULT_CONNECTION_REQUEST_TIMEOUT_MS = 500;
	private static final int DEFAULT_MAX_CONN_TOTAL = 30;
	private static final int DEFAULT_MAX_CONN_PER_ROUTE = 10;

	private static volatile ElasticsearchClient sharedQueryClient;
	private static volatile RestClient sharedRestClient;
	private static final AtomicBoolean SHUTDOWN_HOOK_REGISTERED = new AtomicBoolean(false);

	private ElasticsearchClientFactory() {
	}

	/**
	 * 查询模块官方 8.x 客户端(单例模式)。
	 * <p>
	 * 配置加载优先级:
	 * <ol>
	 * <li>Spring Environment (支持 Nacos 配置中心)</li>
	 * <li>系统属性 (-Delastic.rest.hosts=...)</li>
	 * <li>环境变量 (ELASTIC_REST_HOSTS)</li>
	 * <li>classpath:elastic.properties (向后兼容)</li>
	 * </ol>
	 *
	 * @return ElasticsearchClient
	 */
	public static ElasticsearchClient createQueryClient() {
		if (sharedQueryClient == null) {
			synchronized (ElasticsearchClientFactory.class) {
				if (sharedQueryClient == null) {
					sharedQueryClient = doCreateQueryClient();
				}
			}
		}
		return sharedQueryClient;
	}

	private static ElasticsearchClient doCreateQueryClient() {
		try {
			// 1. 读取配置
			String hostsStr = getConfigValue(REST_HOSTS_KEY, "http://localhost:9200");
			String username = getConfigValue(USERNAME_KEY, "");
			String password = getConfigValue(PASSWORD_KEY, "");

			// P0-6 修复：读取超时与连接池配置
			int connectTimeoutMs = getIntConfigValue(CONNECT_TIMEOUT_KEY, DEFAULT_CONNECT_TIMEOUT_MS);
			int socketTimeoutMs = getIntConfigValue(SOCKET_TIMEOUT_KEY, DEFAULT_SOCKET_TIMEOUT_MS);
			int connectionRequestTimeoutMs = getIntConfigValue(CONNECTION_REQUEST_TIMEOUT_KEY, DEFAULT_CONNECTION_REQUEST_TIMEOUT_MS);
			int maxConnTotal = getIntConfigValue(MAX_CONN_TOTAL_KEY, DEFAULT_MAX_CONN_TOTAL);
			int maxConnPerRoute = getIntConfigValue(MAX_CONN_PER_ROUTE_KEY, DEFAULT_MAX_CONN_PER_ROUTE);

			log.info("初始化 ES 8.x 客户端, hosts={}, username={}, connectTimeout={}ms, socketTimeout={}ms, " +
					"connectionRequestTimeout={}ms, maxConnTotal={}, maxConnPerRoute={}",
					hostsStr, username, connectTimeoutMs, socketTimeoutMs,
					connectionRequestTimeoutMs, maxConnTotal, maxConnPerRoute);

			// 2. 解析 HTTP Hosts
			List<HttpHost> httpHosts = parseHosts(hostsStr);

			// 3. 创建 RestClient
			RestClientBuilder builder = RestClient.builder(httpHosts.toArray(new HttpHost[0]));

			// 4. P0-6 修复：配置超时（setRequestConfigCallback）
			builder.setRequestConfigCallback((RequestConfig.Builder requestConfig) -> {
				requestConfig.setConnectTimeout(connectTimeoutMs);
				requestConfig.setSocketTimeout(socketTimeoutMs);
				requestConfig.setConnectionRequestTimeout(connectionRequestTimeoutMs);
				return requestConfig;
			});

			// 5. P0-6 修复：配置认证 + 连接池（setHttpClientConfigCallback）
			builder.setHttpClientConfigCallback((HttpAsyncClientBuilder httpClientBuilder) -> {
				// 连接池配置
				httpClientBuilder.setMaxConnTotal(maxConnTotal);
				httpClientBuilder.setMaxConnPerRoute(maxConnPerRoute);

				// 认证配置
				if (username != null && !username.trim().isEmpty()) {
					final CredentialsProvider credentialsProvider = new BasicCredentialsProvider();
					credentialsProvider.setCredentials(AuthScope.ANY,
							new UsernamePasswordCredentials(username, password));
					httpClientBuilder.setDefaultCredentialsProvider(credentialsProvider);
				}
				return httpClientBuilder;
			});

			sharedRestClient = builder.build();

			// 6. 注册 JVM 关闭钩子，确保连接池被释放
			registerShutdownHook();

			// 7. 创建 ES 8.x Transport
			ObjectMapper mapper = ObjectMapperFactory.createOrFromBeanFactory();
			RestClientTransport transport = new RestClientTransport(
					sharedRestClient,
					new co.elastic.clients.json.jackson.Jackson3JsonpMapper((JsonMapper) mapper)
			);

			// 8. 创建 ElasticsearchClient
			ElasticsearchClient client = new ElasticsearchClient(transport);

			log.info("ES 8.x 客户端初始化成功");
			return client;

		} catch (Exception e) {
			log.error("ES 8.x 客户端初始化失败", e);
			// 失败发生在 RestClient 已 build 之后时, 把它关闭并从静态字段清除,
			// 否则下次重建会覆盖引用, 旧连接池与 IO 线程永远释放不掉
			if (sharedRestClient != null) {
				try {
					sharedRestClient.close();
				} catch (Exception closeException) {
					log.warn("初始化失败后关闭已建 RestClient 时出现异常", closeException);
				}
				sharedRestClient = null;
			}
			throw new TransportClientInitException("Failed to initialize ES 8.x client", e);
		}
	}

	/**
	 * 关闭底层 RestClient，释放连接池与 IO 线程。
	 * <p>
	 * 调用后 {@link #createQueryClient()} 会重新初始化客户端（下次调用时）。
	 * 注意: ElasticUtils.QUERY_CLIENT / INDEX_CLIENT 是 static final, 类加载时拿到了旧实例就固定持有;
	 * 已经用过 ElasticUtils 的进程里调用本方法, 之后 ElasticUtils 的每个请求都会报
	 * "I/O reactor status: STOPPED", 本 JVM 内无法恢复, 只能重启进程。
	 * 生产环境通常不需要主动调用——JVM 关闭钩子会自动执行。
	 */
	public static synchronized void close() {
		if (sharedRestClient != null) {
			try {
				sharedRestClient.close();
				log.info("ES RestClient 已关闭");
			} catch (IOException e) {
				log.warn("关闭 ES RestClient 时出现异常", e);
			}
			sharedRestClient = null;
			sharedQueryClient = null;
		}
	}

	/**
	 * 注册 JVM 关闭钩子，保证进程退出时连接池被释放、IO 线程被回收。
	 * 只注册一次（幂等）。
	 */
	private static void registerShutdownHook() {
		if (SHUTDOWN_HOOK_REGISTERED.compareAndSet(false, true)) {
			Runtime.getRuntime().addShutdownHook(new Thread(() -> {
				if (sharedRestClient != null) {
					try {
						sharedRestClient.close();
						log.info("JVM 关闭钩子：ES RestClient 已关闭");
					} catch (IOException e) {
						log.warn("JVM 关闭钩子：关闭 ES RestClient 异常", e);
					}
				}
			}, "es-rest-client-shutdown-hook"));
		}
	}

	/**
	 * 聚合等模块暂用的 HLRC（7.17.x REST 适配）。
	 * TODO: Migrate to ES 8.x Java Client API
	 */
	public static Object createHighLevelClient() {
		throw new UnsupportedOperationException("ES 7.x RestHighLevelClient has been removed. Please migrate to ES 8.x Java Client API.");
	}

	/**
	 * 读取整数型配置值。读取顺序与 {@link #getConfigValue} 一致：
	 * Spring Environment → 系统属性 → 环境变量 → 本地配置文件 → 硬默认值。
	 * 配置值为空、非数字或 ≤ 0 时回落硬默认值。
	 */
	private static int getIntConfigValue(String key, int defaultValue) {
		String strValue = getConfigValue(key, null);
		if (strValue == null || strValue.trim().isEmpty()) {
			return defaultValue;
		}
		try {
			int value = Integer.parseInt(strValue.trim());
			if (value <= 0) {
				log.warn("配置项 {} = {} 无效（须为正整数），使用默认值 {}", key, strValue, defaultValue);
				return defaultValue;
			}
			return value;
		} catch (NumberFormatException e) {
			log.warn("配置项 {} = {} 不是合法整数，使用默认值 {}", key, strValue, defaultValue);
			return defaultValue;
		}
	}

	/**
	 * 获取配置值,按优先级读取:
	 * 1. Spring Environment (支持 Nacos)
	 * 2. 系统属性
	 * 3. 环境变量(将.转换为_并转大写)
	 * 4. 本地配置文件
	 *
	 * @param defaultValue 默认值，传 null 表示无默认
	 */
	private static String getConfigValue(String key, String defaultValue) {
		// 1. 尝试 Spring Environment (如果存在)
		String value = getFromSpringEnvironment(key);
		if (value != null && !value.trim().isEmpty()) {
			log.debug("从 Spring Environment 读取配置: {}={}", key, value);
			return value;
		}

		// 2. 系统属性
		value = System.getProperty(key);
		if (value != null && !value.trim().isEmpty()) {
			log.debug("从系统属性读取配置: {}={}", key, value);
			return value;
		}

		// 3. 环境变量 (elastic.rest.hosts -> ELASTIC_REST_HOSTS)
		String envKey = key.toUpperCase().replace('.', '_');
		value = System.getenv(envKey);
		if (value != null && !value.trim().isEmpty()) {
			log.debug("从环境变量读取配置: {}={}", envKey, value);
			return value;
		}

		// 4. 本地配置文件 (classpath:elastic.properties)
		// PropertyReader 期望完整的资源名称(不带 .properties 后缀)
		// getString() 期望完整的属性名,如 "elastic.rest.hosts"
		PropertyReader reader = new PropertyReader(CONFIG_PREFIX);
		value = reader.getString(key);  // 直接使用完整的 key
		if (value != null && !value.trim().isEmpty()) {
			log.debug("从本地配置文件读取配置: {}={}", key, value);
			return value;
		}

		log.debug("使用默认值: {}={}", key, defaultValue);
		return defaultValue;
	}

	/**
	 * 尝试从 Spring Environment 读取配置(如果 Spring 存在)
	 * 支持 Nacos 配置中心
	 * 
	 * 注意: 由于这是静态工厂类,不在 Spring 容器中,无法直接注入配置。
	 * 推荐使用以下方式之一:
	 * 1. 在 Spring Boot 应用中创建配置类,通过 @PostConstruct 调用 initClient(config)
	 * 2. 通过环境变量或系统属性传递配置
	 * 3. 使用 Spring Cloud Bootstrap 阶段的监听器
	 */
	private static String getFromSpringEnvironment(String key) {
		try {
			// 检测 Spring 是否存在
			Class.forName("org.springframework.core.env.Environment");
			log.debug("检测到 Spring 环境");
			
			// 方案1: 尝试从已注册的 Spring Context 获取(需要应用主动注册)
			// 这是最可靠的方式,但需要应用在启动时调用 registerContext()
			if (SPRING_CONTEXT != null) {
				try {
					java.lang.reflect.Method getPropertyMethod = SPRING_CONTEXT.getClass().getMethod("getProperty", String.class);
					String value = (String) getPropertyMethod.invoke(SPRING_CONTEXT, key);
					if (value != null && !value.trim().isEmpty()) {
						log.info("从 Spring Environment 读取配置成功: {}={}", key, value);
						return value;
					}
				} catch (Exception e) {
					log.warn("从 Spring Context 读取配置失败: {}", e.getMessage());
				}
			}
			
			// 方案2: 尝试通过 Spring Boot 的 Binder API 读取配置
			// 这需要 Spring Boot 2.x+ 且 Environment 已初始化
			try {
				Class<?> binderClass = Class.forName("org.springframework.boot.context.properties.bind.Binder");
				Class<?> environmentClass = Class.forName("org.springframework.core.env.Environment");
				
				// 如果能加载 Binder,说明 Spring Boot 存在
				// 但这里我们无法直接获取 Environment 实例,需要应用层提供
				log.debug("检测到 Spring Boot 环境,建议通过 @ConfigurationProperties 注入配置");
			} catch (ClassNotFoundException e) {
				// Spring Boot 不存在,只有 Spring Framework
			}
			
		} catch (ClassNotFoundException e) {
			// Spring 不存在,返回 null
			log.trace("Spring 环境未检测到");
		}
		
		return null;
	}
	
	/**
	 * 注册 Spring ApplicationContext,使工厂能够从 Spring Environment 读取配置
	 * 
	 * 在 Spring Boot 应用中,创建如下配置类:
	 * <pre>{@code
	 * @Configuration
	 * public class ElasticSearchConfig {
	 *     @Autowired
	 *     private ConfigurableApplicationContext context;
	 *     
	 *     @PostConstruct
	 *     public void init() {
	 *         ElasticsearchClientFactory.registerContext(context);
	 *     }
	 * }
	 * }</pre>
	 * 
	 * @param applicationContext Spring 应用上下文
	 */
	public static void registerContext(Object applicationContext) {
		SPRING_CONTEXT = applicationContext;
		log.info("已注册 Spring ApplicationContext,将优先从 Spring Environment 读取配置");
	}
	
	// Spring ApplicationContext 引用(可选)
	private static volatile Object SPRING_CONTEXT = null;

	/**
	 * 解析多个 ES 主机地址
	 * 支持格式: http://host1:9200,http://host2:9200
	 */
	private static List<HttpHost> parseHosts(String hostsStr) {
		if (hostsStr == null || hostsStr.trim().isEmpty()) {
			throw new TransportClientInitException("elastic.rest.hosts 不能为空");
		}

		return Arrays.stream(hostsStr.split(","))
				.map(String::trim)
				.filter(s -> !s.isEmpty())
				.map(ElasticsearchClientFactory::toHttpHost)
				.collect(Collectors.toList());
	}

	/**
	 * 将字符串转换为 HttpHost
	 * 支持以下格式:
	 * - http://host:9200 (完整URL)
	 * - host:9200 (主机:端口)
	 * - host (默认端口9200)
	 */
	private static HttpHost toHttpHost(String hostUrl) {
		try {
			// 如果没有协议前缀,添加 http://
			String normalizedUrl = hostUrl.trim();
			if (!normalizedUrl.startsWith("http://") && !normalizedUrl.startsWith("https://")) {
				normalizedUrl = "http://" + normalizedUrl;
			}
			
			java.net.URI uri = java.net.URI.create(normalizedUrl);
			String scheme = uri.getScheme() == null ? "http" : uri.getScheme();
			int port = uri.getPort() > 0 ? uri.getPort() : ("https".equals(scheme) ? 443 : 9200);
			return new HttpHost(uri.getHost(), port, scheme);
		} catch (Exception e) {
			log.error("解析 ES REST 地址失败: {}", hostUrl, e);
			throw new TransportClientInitException("无效的 elastic.rest.hosts: " + hostUrl, e);
		}
	}
}
