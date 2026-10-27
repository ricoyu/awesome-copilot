package com.awesomecopilot.search8x;

import com.awesomecopilot.search8x.factory.ElasticsearchClientFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P0-6 修复回归测试：客户端超时与连接池配置项必须可读、可校验、有合理默认值。
 * <p>
 * 修复前 {@code ElasticsearchClientFactory.doCreateQueryClient()} 只设置了凭证，
 * 没有 {@code setRequestConfigCallback} 也没有连接池配置；
 * 修复后新增 5 个配置项（connect-timeout / socket-timeout /
 * connection-request-timeout / max-conn-total / max-conn-per-route），
 * 非法值回落硬默认值。
 * <p>
 * 本测试只验证配置读取与校验逻辑（不连接真实集群）。
 *
 * @see com.awesomecopilot.search8x.factory.ElasticsearchClientFactory
 */
class ElasticsearchClientFactoryConfigTest {

	/** 记录测试期间设置的系统属性，便于 @AfterEach 清理 */
	private final List<String> propsToClean = new ArrayList<>();

	@AfterEach
	void cleanSystemProperties() {
		for (String key : propsToClean) {
			System.clearProperty(key);
		}
		propsToClean.clear();
	}

	private void setProp(String key, String value) {
		System.setProperty(key, value);
		propsToClean.add(key);
	}

	/**
	 * 通过反射调用 private static int getIntConfigValue(String key, int defaultValue)
	 */
	private static int invokeGetIntConfigValue(String key, int defaultValue) throws Exception {
		Method m = ElasticsearchClientFactory.class.getDeclaredMethod("getIntConfigValue", String.class, int.class);
		m.setAccessible(true);
		return (int) m.invoke(null, key, defaultValue);
	}

	// ───────────────────── 默认值测试 ─────────────────────

	@Test
	void testConnectTimeoutFallsBackToDefault() throws Exception {
		// elastic.rest.connect-timeout 未在 elastic.properties 中配置，也未设系统属性
		// 应回落硬默认值 1000ms
		int value = invokeGetIntConfigValue("elastic.rest.connect-timeout", 1000);
		assertThat(value).isEqualTo(1000);
	}

	@Test
	void testSocketTimeoutFallsBackToDefault() throws Exception {
		int value = invokeGetIntConfigValue("elastic.rest.socket-timeout", 30000);
		assertThat(value).isEqualTo(30000);
	}

	@Test
	void testConnectionRequestTimeoutFallsBackToDefault() throws Exception {
		int value = invokeGetIntConfigValue("elastic.rest.connection-request-timeout", 500);
		assertThat(value).isEqualTo(500);
	}

	@Test
	void testMaxConnTotalFallsBackToDefault() throws Exception {
		int value = invokeGetIntConfigValue("elastic.rest.max-conn-total", 30);
		assertThat(value).isEqualTo(30);
	}

	@Test
	void testMaxConnPerRouteFallsBackToDefault() throws Exception {
		int value = invokeGetIntConfigValue("elastic.rest.max-conn-per-route", 10);
		assertThat(value).isEqualTo(10);
	}

	// ───────────────────── 系统属性覆盖测试 ─────────────────────

	@Test
	void testSystemPropertyOverridesDefault() throws Exception {
		setProp("elastic.rest.connect-timeout", "5000");
		int value = invokeGetIntConfigValue("elastic.rest.connect-timeout", 1000);
		assertThat(value).isEqualTo(5000);
	}

	@Test
	void testSocketTimeoutSystemPropertyOverride() throws Exception {
		setProp("elastic.rest.socket-timeout", "60000");
		int value = invokeGetIntConfigValue("elastic.rest.socket-timeout", 30000);
		assertThat(value).isEqualTo(60000);
	}

	@Test
	void testMaxConnTotalSystemPropertyOverride() throws Exception {
		setProp("elastic.rest.max-conn-total", "100");
		int value = invokeGetIntConfigValue("elastic.rest.max-conn-total", 30);
		assertThat(value).isEqualTo(100);
	}

	@Test
	void testMaxConnPerRouteSystemPropertyOverride() throws Exception {
		setProp("elastic.rest.max-conn-per-route", "50");
		int value = invokeGetIntConfigValue("elastic.rest.max-conn-per-route", 10);
		assertThat(value).isEqualTo(50);
	}

	// ───────────────────── 非法值回落测试 ─────────────────────

	@Test
	void testNonNumericValueFallsBackToDefault() throws Exception {
		setProp("elastic.rest.connect-timeout", "abc");
		int value = invokeGetIntConfigValue("elastic.rest.connect-timeout", 1000);
		assertThat(value).isEqualTo(1000);
	}

	@Test
	void testZeroValueFallsBackToDefault() throws Exception {
		// 0 不是合法正整数，应回落默认值
		setProp("elastic.rest.socket-timeout", "0");
		int value = invokeGetIntConfigValue("elastic.rest.socket-timeout", 30000);
		assertThat(value).isEqualTo(30000);
	}

	@Test
	void testNegativeValueFallsBackToDefault() throws Exception {
		setProp("elastic.rest.max-conn-total", "-5");
		int value = invokeGetIntConfigValue("elastic.rest.max-conn-total", 30);
		assertThat(value).isEqualTo(30);
	}

	@Test
	void testEmptyStringValueFallsBackToDefault() throws Exception {
		setProp("elastic.rest.connection-request-timeout", "  ");
		int value = invokeGetIntConfigValue("elastic.rest.connection-request-timeout", 500);
		assertThat(value).isEqualTo(500);
	}

	// ───────────────────── close() 生命周期测试 ─────────────────────

	@Test
	void testCloseIsIdempotentWhenClientNotInitialized() throws Exception {
		// 先把工厂静态字段快照并清空, 构造出"未初始化"状态; 测完原样放回,
		// 避免在全量套件共享 JVM 里关掉前面测试已经建好的真实客户端
		java.lang.reflect.Field restField = ElasticsearchClientFactory.class.getDeclaredField("sharedRestClient");
		java.lang.reflect.Field clientField = ElasticsearchClientFactory.class.getDeclaredField("sharedQueryClient");
		restField.setAccessible(true);
		clientField.setAccessible(true);
		Object savedRest = restField.get(null);
		Object savedClient = clientField.get(null);
		try {
			restField.set(null, null);
			clientField.set(null, null);
			ElasticsearchClientFactory.close();
			ElasticsearchClientFactory.close();
		} finally {
			restField.set(null, savedRest);
			clientField.set(null, savedClient);
		}
	}

	@Test
	void testInitFailureDoesNotLeaveRestClientRegistered() throws Exception {
		// doCreateQueryClient 里 RestClient 已建好、后续步骤失败时, 已建的连接池必须被关闭并从静态字段清除,
		// 否则下次重建会覆盖引用、旧连接池与 IO 线程永远释放不掉
		java.lang.reflect.Field restField = ElasticsearchClientFactory.class.getDeclaredField("sharedRestClient");
		java.lang.reflect.Field clientField = ElasticsearchClientFactory.class.getDeclaredField("sharedQueryClient");
		restField.setAccessible(true);
		clientField.setAccessible(true);
		Object savedRest = restField.get(null);
		Object savedClient = clientField.get(null);
		try {
			restField.set(null, null);
			clientField.set(null, null);
			try (org.mockito.MockedStatic<com.awesomecopilot.json.jackson.ObjectMapperFactory> mocked =
					org.mockito.Mockito.mockStatic(com.awesomecopilot.json.jackson.ObjectMapperFactory.class)) {
				mocked.when(com.awesomecopilot.json.jackson.ObjectMapperFactory::createOrFromBeanFactory)
						.thenThrow(new RuntimeException("模拟 mapper 创建失败"));

				org.assertj.core.api.Assertions.assertThatThrownBy(() -> ElasticsearchClientFactory.createQueryClient())
						.isInstanceOf(com.awesomecopilot.search8x.exception.TransportClientInitException.class);

				org.assertj.core.api.Assertions.assertThat(restField.get(null))
						.as("初始化失败后 sharedRestClient 应被关闭并置空")
						.isNull();
			}
		} finally {
			// 失败路径已把 sharedRestClient 置 null 并关闭了本次新建的 client;
			// 恢复快照时只放回原引用(原客户端由 ElasticUtils.QUERY_CLIENT 长期持有, 未被关闭)
			restField.set(null, savedRest);
			clientField.set(null, savedClient);
		}
	}
}
