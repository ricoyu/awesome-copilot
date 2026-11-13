package com.awesomecopilot.jackson.customserializer;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

import java.io.IOException;

/**
 * <p>
 * Copyright: (C), 2020-09-17 10:20
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class CustomCarSerializer extends StdSerializer<Car> {
	
	public CustomCarSerializer() {
		this(null);
	}
	
	public CustomCarSerializer(Class clazz) {
		super(clazz);
	}
	
	@Override
	public void serialize(Car car, JsonGenerator gen, SerializationContext provider) throws JacksonException {
		gen.writeStartObject();
		gen.writeName("car_brand").writeString(car.getType());
		gen.writeEndObject();
	}
}
