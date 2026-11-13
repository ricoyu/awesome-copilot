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
 * Copyright: (C), 2020/5/10 15:13
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class SecondsToLocalDateTimeDeserializer extends ValueDeserializer<LocalDateTime> {
	
	@Override
	public LocalDateTime deserialize(JsonParser jsonParser, DeserializationContext ctxt) throws JacksonException {
		long seconds = jsonParser.getLongValue();
		return DateUtils.secondsToLocalDateTime(seconds);
	}
}