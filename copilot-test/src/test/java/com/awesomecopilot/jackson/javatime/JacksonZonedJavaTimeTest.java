package com.awesomecopilot.jackson.javatime;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

public class JacksonZonedJavaTimeTest {

	@Test
	public void testName() throws JacksonException {
		LocalDateTime localDateTime = LocalDateTime.of(2019, 3, 13, 0, 0);

		ZonedDateTime java8ZonedDateTime = ZonedDateTime.of(localDateTime, ZoneId.of("Asia/Shanghai"));

		// Jackson 3: java.time 内建, 无需注册模块; disable 经 builder 链
		ObjectMapper objectMapper = JsonMapper.builder().disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS).build();

		System.out.println(objectMapper.writeValueAsString(java8ZonedDateTime));
	}
}
