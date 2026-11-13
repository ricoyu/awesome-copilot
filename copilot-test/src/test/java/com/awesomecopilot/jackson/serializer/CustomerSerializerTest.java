package com.awesomecopilot.jackson.serializer;

import org.junit.jupiter.api.Test;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.module.SimpleModule;

public class CustomerSerializerTest {

	@Test
	public void testSerializer() {
		Item myItem = new Item(1, "theItem", new User(2, "theUser"));
		String serialized = null;
		try {
			serialized = new ObjectMapper().writeValueAsString(myItem);
		} catch (JacksonException e) {
			e.printStackTrace();
		}
		System.out.println(serialized);
	}

	/*
	 * Now, let’s simplify the JSON output above by only serializing the id of the
	 * User, not the entire User object; we’d like to get the following, simpler JSON:
	 * 
	 * Now, we need to register this custom serializer with the ObjectMapper for the
	 * Item class, and perform the serialization:
	 * 
	 * 或者可以直接在类上标注注解
	 * @JsonSerialize(using = ItemSerializer.class)
	 * 
	 * @on
	 */
	@Test
	public void testCustomerSerializer() {
		Item myItem = new Item(1, "theItem", new User(2, "theUser"));
		ObjectMapper mapper = new ObjectMapper();
		
		SimpleModule simpleModule = new SimpleModule();
		simpleModule.addSerializer(Item.class, new ItemSerializer());
		mapper = mapper.rebuild().addModule(simpleModule).build();
		
		try {
			String serialized = mapper.writeValueAsString(myItem);
			System.out.println(serialized);
		} catch (JacksonException e) {
			e.printStackTrace();
		}
	}

}
