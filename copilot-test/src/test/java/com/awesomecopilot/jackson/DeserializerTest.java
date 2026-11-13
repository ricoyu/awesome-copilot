package com.awesomecopilot.jackson;

import tools.jackson.core.JacksonException;
import static org.junit.jupiter.api.Assertions.assertThrows;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.exc.UnrecognizedPropertyException;
import tools.jackson.databind.module.SimpleModule;
import com.awesomecopilot.jackson.deserializer.ItemDeserializer;
import org.junit.jupiter.api.Test;

import java.io.IOException;

public class DeserializerTest {

	public String json = "{\"id\": 1,\"itemName\": \"theItem\",\"owner\": {\"id\": 2,\"name\": \"theUser\"}}";

	public static void main(String[] args) throws JacksonException, IOException {
		String json = args[0];
		DeserializerTest test = new DeserializerTest();
		Item item = new ObjectMapper().readValue(json, Item.class);
		System.out.println(item);
	}

	@Test
	public void testDefaultDeserializer() throws IOException {
		Item item = new ObjectMapper().readValue(json, Item.class);
		System.out.println(item);
	}

	@Test
	public void testDeserializerUser() throws IOException {
		String userStr = "{\"id\": \"2\",\"name\": \"theUser\"}";
		User user = new ObjectMapper().readValue(userStr, User.class);
		System.out.println(user);
	}

	@Test
	public void testCustomDeserializer() {
		String json = "{\"id\": 1,\"itemName\": \"theItem\",\"createdBy\": 2}";
		assertThrows(UnrecognizedPropertyException.class, () -> new ObjectMapper().readValue(json, Item.class));
	}
	
	@Test
	public void testCustomDeserializer2() throws IOException {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addDeserializer(Item.class, new ItemDeserializer());
		mapper = mapper.rebuild().addModule(module).build();
		 
		Item item = mapper.readValue(json, Item.class);
		System.out.println(item);
	}
}
