package com.awesomecopilot.json.jackson.deserializer;

import com.awesomecopilot.common.lang.utils.DateUtils;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

import java.io.IOException;
import java.time.LocalDateTime;

/**
 * <p>
 * Copyright: Copyright (c) 2020-05-10 15:55
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class MillisToLocalDateTimeDeserializer extends ValueDeserializer<LocalDateTime> {
	
	@Override
	public LocalDateTime deserialize(JsonParser jsonParser, DeserializationContext ctxt) throws JacksonException {
		long millis = jsonParser.getLongValue();
		return DateUtils.toLocalDateTime(millis);
	}
}