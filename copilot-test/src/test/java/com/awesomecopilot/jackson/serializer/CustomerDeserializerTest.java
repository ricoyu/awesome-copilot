package com.awesomecopilot.jackson.serializer;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.module.SimpleModule;
import com.awesomecopilot.common.lang.utils.IOUtils;
import org.junit.jupiter.api.Test;

import java.io.IOException;

public class CustomerDeserializerTest {

	@Test
	public void testDeserializer() {
		try {
			Item itemWithOwner = new ObjectMapper().readValue(IOUtils.readClasspathFileAsInputStream("deserializer.json"), Item.class);
			System.out.println(itemWithOwner);
		} catch (JacksonException e) {
			e.printStackTrace();
		}
	}
	
	/*
	 * 也可以在类上标注
	 * @JsonDeserialize(using = ItemDeserializer.class)
	 * 
	 * @on
	 */
	@Test
	public void testCustomDeserializer() {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addDeserializer(Item.class, new ItemDeserializer());
		mapper = mapper.rebuild().addModule(module).build();
		 
		try {
			Item readValue = mapper.readValue(IOUtils.readClassPathFileAsString("deserializer2.json"), Item.class);
			System.out.println(readValue);
		} catch (JacksonException e) {
			e.printStackTrace();
		}
	}
}
