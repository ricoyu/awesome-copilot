package com.awesomecopilot.jackson.deserializer;

import tools.jackson.databind.ObjectMapper;
import lombok.SneakyThrows;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 测试序列化/反序列化没有默认构造函数的POJO
 * <p>
 * Copyright: (C), 2020/4/29 18:47
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class DeserializeWithNoDefaultConstructorTest {
	
	private OAuth2Authentication oAuth2Authentication;
	
	@BeforeEach
	public void setup() {
		oAuth2Authentication = new OAuth2Authentication("三少爷", 38);
	}
	
	@SneakyThrows
	@Test
	public void testSerializeWithoutMixin() {
		ObjectMapper objectMapper = new ObjectMapper();
		String json = objectMapper.writeValueAsString(oAuth2Authentication);
		System.out.println(json);
		OAuth2Authentication auth = objectMapper.readValue(json, OAuth2Authentication.class);
		System.out.println(auth.getName());
	}
	
	@SneakyThrows
	@Test
	public void testSerializeWithMixin() {
		ObjectMapper objectMapper = new ObjectMapper();
		objectMapper = objectMapper.rebuild().addMixIn(OAuth2Authentication.class, OAuth2AuthenticationMinIn.class).build();
		String json = objectMapper.writeValueAsString(oAuth2Authentication);
		System.out.println(json);
		OAuth2Authentication auth = objectMapper.readValue(json, OAuth2Authentication.class);
		System.out.println(auth.getName());
	}
}
