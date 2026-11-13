package com.awesomecopilot.jackson.javatime.example2;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneOffset;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * Serializer for Java 8 temporal {@link LocalDate}s.
 *
 * @author Nick Williams
 * @since 2.2
 */
public class MyLocalDateSerializer extends StdSerializer<LocalDate> {
	private static final long serialVersionUID = 1L;

	public MyLocalDateSerializer() {
		super(LocalDate.class);
	}

	@Override
	public void serialize(LocalDate date, JsonGenerator generator, SerializationContext provider) throws JacksonException {
		generator.writeString(date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()+"");
	}
}