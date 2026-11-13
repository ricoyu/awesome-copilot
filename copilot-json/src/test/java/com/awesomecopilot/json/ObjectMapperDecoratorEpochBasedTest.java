package com.awesomecopilot.json;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.module.SimpleModule;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * epoch 模式在预注册 SimpleModule 的 ObjectMapper 上仍需生效。
 *
 * @author Rico Yu ricoyu520@gmail.com
 */
class ObjectMapperDecoratorEpochBasedTest {

	@Test
	void appliesEpochModuleWhenJavaTimeModuleIsAlreadyRegistered() throws Exception {
		Field epochBasedField = ObjectMapperDecorator.class.getDeclaredField("epochBased");
		epochBasedField.setAccessible(true);
		boolean originalEpochBased = epochBasedField.getBoolean(null);

		try {
			epochBasedField.setBoolean(null, true);

			ObjectMapper objectMapper = new ObjectMapper();
			objectMapper = objectMapper.rebuild().addModule(new SimpleModule()).build();
			// Jackson 3 取消了重复模块注册开关(按模块 getTypeId 去重, 装饰器内部模块均有唯一显式名),
			// 重复注册场景下 epoch 模块是否生效, 直接由下面的毫秒输出断言验证

			objectMapper = new ObjectMapperDecorator().decorate(objectMapper);

			LocalDateTime value = LocalDateTime.of(2024, 10, 15, 21, 46, 40, 123_000_000);
			String json = objectMapper.writeValueAsString(value);
			assertThat(json).isEqualTo("1729000000123");
			assertThat(objectMapper.readValue(json, LocalDateTime.class)).isEqualTo(value);
		} finally {
			epochBasedField.setBoolean(null, originalEpochBased);
		}
	}
}
