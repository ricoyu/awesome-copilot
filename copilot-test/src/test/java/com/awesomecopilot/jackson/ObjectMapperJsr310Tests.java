package com.awesomecopilot.jackson;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ext.javatime.ser.LocalDateTimeSerializer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;

/**
 * Created by izeye on 15. 10. 13..
 */
public class ObjectMapperJsr310Tests {

	@Test
	public void testDate() throws IOException {
		ObjectMapper mapper = JsonMapper.builder().defaultDateFormat(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss")).build();
		System.out.println(mapper.writeValueAsString(new Date()));
	}

	@Test
	public void testLocalDateTimeWithDateFormat() throws IOException {
		// Jackson 3: java.time 内建无需注册; mapper 不可变, 配置经 builder 一次性完成
		ObjectMapper mapper = JsonMapper.builder()
				.defaultDateFormat(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss"))
				.build();
		System.out.println(mapper.writeValueAsString(LocalDateTime.now()));
	}

	@Test
	public void testLocalDateTimeWithCustomSerializer() throws IOException {
		SimpleModule javaTimeModule = new SimpleModule();
		javaTimeModule.addSerializer(LocalDateTime.class,
				new LocalDateTimeSerializer(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
		ObjectMapper mapper = JsonMapper.builder().addModule(javaTimeModule).build();
		System.out.println(mapper.writeValueAsString(LocalDateTime.now()));
	}

}