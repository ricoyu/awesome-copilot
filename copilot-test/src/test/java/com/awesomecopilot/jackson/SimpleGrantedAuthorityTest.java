package com.awesomecopilot.jackson;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.module.SimpleModule;
import com.awesomecopilot.common.lang.utils.IOUtils;
import com.awesomecopilot.jackson.deserializer.SimpleGrantedAuthority;
import com.awesomecopilot.jackson.deserializer.SimpleGrantedAuthorityDeserializer;
import org.junit.jupiter.api.Test;

/**
 * <p>
 * Copyright: (C), 2020-08-14 13:38
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class SimpleGrantedAuthorityTest {
	
	@Test
	public void testDeserializer() throws JacksonException {
		String json = IOUtils.readClassPathFileAsString("authorities.json");
		ObjectMapper objectMapper = new ObjectMapper();
		objectMapper = objectMapper.rebuild().addModule(new SimpleModule().addDeserializer(SimpleGrantedAuthority.class, new SimpleGrantedAuthorityDeserializer())).build();
		SimpleGrantedAuthority simpleGrantedAuthority = objectMapper.readValue(json, SimpleGrantedAuthority.class);
		System.out.println(simpleGrantedAuthority.getAuthority());
		
		System.out.println(objectMapper.writeValueAsString(simpleGrantedAuthority));
	}
}
