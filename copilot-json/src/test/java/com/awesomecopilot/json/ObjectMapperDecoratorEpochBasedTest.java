package com.awesomecopilot.json;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * epoch 模式在预注册 JavaTimeModule 的 ObjectMapper 上仍需生效。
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
			objectMapper.registerModule(new JavaTimeModule());
			assertThat(objectMapper.isEnabled(MapperFeature.IGNORE_DUPLICATE_MODULE_REGISTRATIONS)).isTrue();

			new ObjectMapperDecorator().decorate(objectMapper);

			LocalDateTime value = LocalDateTime.of(2024, 10, 15, 21, 46, 40, 123_000_000);
			String json = objectMapper.writeValueAsString(value);
			assertThat(json).isEqualTo("1729000000123");
			assertThat(objectMapper.readValue(json, LocalDateTime.class)).isEqualTo(value);
		} finally {
			epochBasedField.setBoolean(null, originalEpochBased);
		}
	}
}
