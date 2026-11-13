package com.awesomecopilot.json.escape;

import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectWriter;
import lombok.Builder;
import lombok.Data;
import lombok.SneakyThrows;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.core.json.JsonWriteFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * <p>
 * Copyright: (C), 2021-07-06 10:48
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class EscapeTest {
	
	@SneakyThrows
	@Test
	public void test() {
		ObjectMapper mapper = JsonMapper.builder(JsonFactory.builder()
				.characterEscapes(new CustomCharacterEscapes()).build()).build();
		ObjectWriter writer = mapper.writer();
		
		List<String> columns = new ArrayList<>();
		columns.add("name");
		columns.add("age");
		
		User user = User.builder()
				.columns(columns)
				.name("ricoyu")
				.age(28)
				.build();
		String jsonDataObject = mapper.writeValueAsString(user);
		System.out.println(jsonDataObject);
	}
	
	@SneakyThrows
	@Test
	public void testUnQuoteFieldName() {
		// v2 的 QUOTE_FIELD_NAMES/ALLOW_UNQUOTED_FIELD_NAMES 在 Jackson 3 更名为
		// JsonWriteFeature.QUOTE_PROPERTY_NAMES / JsonReadFeature.ALLOW_UNQUOTED_PROPERTY_NAMES
		final ObjectMapper mapper = JsonMapper.builder()
				.disable(JsonWriteFeature.QUOTE_PROPERTY_NAMES)
				.enable(JsonReadFeature.ALLOW_UNQUOTED_PROPERTY_NAMES)
				.build();
		List<String> columns = new ArrayList<>();
		columns.add("name");
		columns.add("age");
		
		User user = User.builder()
				.columns(columns)
				.name("ricoyu")
				.age(28)
				.build();
		
		String jsonUsers = mapper.writeValueAsString(user);
		
		System.out.println(jsonUsers);
	}
	
	@Data
	@Builder
	static class User {
		
		private String name;
		
		private Integer age;
		
		private List<String> columns;
	}
}