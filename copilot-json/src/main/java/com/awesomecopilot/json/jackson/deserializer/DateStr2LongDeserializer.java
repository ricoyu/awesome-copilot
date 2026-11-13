package com.awesomecopilot.json.jackson.deserializer;

import com.awesomecopilot.common.lang.utils.DateUtils;
import com.awesomecopilot.common.lang.utils.StringUtils;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.core.JacksonException;

import java.io.IOException;
import java.util.Date;

/**
 * 日期字符串反序列化成Long类型, 默认时区是+8
 * <p>
 * Copyright: (C), 2021-05-17 14:54
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class DateStr2LongDeserializer extends ValueDeserializer<Long> {
	
	@Override
	public boolean isCachable() {
		return true;
	}
	
	@Override
	public Long deserialize(JsonParser p, DeserializationContext ctxt) throws JacksonException {
		JsonToken curr = p.currentToken();
		
		// Usually should just get string value:
		if (curr == JsonToken.VALUE_STRING || curr == JsonToken.PROPERTY_NAME) {
			final String source = p.getText();
			boolean isNumber = StringUtils.isNumeric(source);
			if (isNumber) {
				return Long.parseLong(source);
			}
			Date date = DateUtils.parse(source);
			if (date == null) {
				return null;
			}
			
			return date.getTime();
		}
		// But let's consider int acceptable as well (if within ordinal range)
		if (curr == JsonToken.VALUE_NUMBER_INT) {
			return p.getLongValue();
		}
		return null;
	}
}
