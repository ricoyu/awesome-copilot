package com.awesomecopilot.jackson.customdeserializer;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.deser.std.StdDeserializer;
import com.awesomecopilot.jackson.customserializer.Car;

import java.io.IOException;

/**
 * <p>
 * Copyright: (C), 2020-09-17 10:30
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class CustomCarDeserializer extends StdDeserializer<Car> {
	
	public CustomCarDeserializer() {
		this(null);
	}
	
	public CustomCarDeserializer(Class<?> clazz) {
		super(clazz);
	}
	
	@Override
	public Car deserialize(JsonParser parser, DeserializationContext ctxt) throws JacksonException {
		Car car = new Car();
		
		JsonNode node = parser.readValueAsTree();
		
		String color = node.get("color").asText();
		car.setColor(color);
		return car;
	}
}
