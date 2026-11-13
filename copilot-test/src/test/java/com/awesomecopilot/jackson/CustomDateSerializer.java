package com.awesomecopilot.jackson;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;

import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.SerializationContext;

public class CustomDateSerializer extends ValueSerializer<Date> {
	private static SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

	@Override
	public void serialize(Date value, JsonGenerator gen, SerializationContext serializers)
			throws JacksonException {
		if (value == null) {
			return;
		}
		gen.writeString(format.format(value));
	}

}
