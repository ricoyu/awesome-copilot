package com.awesomecopilot.jackson;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

import java.io.IOException;
import java.time.LocalDateTime;

import static java.time.format.DateTimeFormatter.ofPattern;

public class CustomDateDeserializer extends ValueDeserializer<LocalDateTime> {

	@Override
	public LocalDateTime deserialize(JsonParser jsonParser, DeserializationContext ctxt)
			throws JacksonException {
		String date = jsonParser.getText();
		return LocalDateTime.parse(date, ofPattern("yyyy-MM-dd HH:mm:ss"));
	}

}
