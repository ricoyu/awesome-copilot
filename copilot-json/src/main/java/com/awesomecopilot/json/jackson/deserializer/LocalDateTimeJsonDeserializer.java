package com.awesomecopilot.json.jackson.deserializer;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

import java.io.IOException;
import java.time.LocalDateTime;

/**
 * LocalDateTime反序列化器
 * <p>
 * Copyright: Copyright (c) 2019-10-15 9:20
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class LocalDateTimeJsonDeserializer extends ValueDeserializer<LocalDateTime> {

	@Override
	public LocalDateTime deserialize(JsonParser p, DeserializationContext ctxt)
			throws JacksonException {
		return LocalDateTimeDeserializer.INSTANCE.deserialize(p, ctxt);
	}

}
