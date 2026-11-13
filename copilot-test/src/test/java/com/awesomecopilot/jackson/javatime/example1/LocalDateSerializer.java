package com.awesomecopilot.jackson.javatime.example1;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

public class LocalDateSerializer extends StdSerializer<LocalDate> {

	private static final long serialVersionUID = -2637209650248806384L;

	public LocalDateSerializer() {
		super(LocalDate.class);
	}

	@Override
	public void serialize(LocalDate value, JsonGenerator generator, SerializationContext provider) throws JacksonException {
		generator.writeString(value.format(DateTimeFormatter.ISO_LOCAL_DATE));
	}

}
