package com.awesomecopilot.json.jackson.deserializer;

import com.awesomecopilot.common.lang.utils.DateUtils;
import com.fasterxml.jackson.annotation.JsonFormat;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.ext.javatime.deser.JSR310DateTimeDeserializerBase;
import tools.jackson.core.JacksonException;

import java.io.IOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Date;

/**
 * Deserializer for Java 8 temporal {@link LocalDate}s.
 * <p>
 * Copyright: Copyright (c) 2019-10-15 9:21
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class LocalDateDeserializer extends JSR310DateTimeDeserializerBase<LocalDate> {
	private static final long serialVersionUID = 1L;

	private static final DateTimeFormatter DEFAULT_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE;

	public static final LocalDateDeserializer INSTANCE = new LocalDateDeserializer();

	public LocalDateDeserializer() {
		this(DEFAULT_FORMATTER);
	}

	public LocalDateDeserializer(DateTimeFormatter dtf) {
		super(LocalDate.class, dtf);
	}
	
	public LocalDateDeserializer(LocalDateDeserializer deserializer, Boolean leniency) {
		super(deserializer, leniency);
	}
	
	protected LocalDateDeserializer(LocalDateDeserializer base, JsonFormat.Shape shape) {
		super(base, shape);
	}

	@Override
	protected JSR310DateTimeDeserializerBase<LocalDate> withDateFormat(DateTimeFormatter dtf) {
		return new LocalDateDeserializer(dtf);
	}
	
	@Override
	protected JSR310DateTimeDeserializerBase<LocalDate> withLeniency(Boolean leniency) {
		return new LocalDateDeserializer(this, leniency);
	}
	
	@Override
	protected JSR310DateTimeDeserializerBase<LocalDate> withShape(JsonFormat.Shape shape) {
		return new LocalDateDeserializer(this, shape);
	}
	
	
	@Override
	public LocalDate deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
		if (parser.hasToken(JsonToken.VALUE_STRING)) {
			String string = parser.getText().trim();
			if (string.length() == 0) {
				return null;
			}
			// M10修复: @JsonFormat(pattern=...) 设置后 _formatter 非 DEFAULT_FORMATTER,
			// 直接用定制 formatter 解析, 不再走 DateUtils.toLocalDate 自动识别
			DateTimeFormatter format = _formatter;
			if (format != null && format != DEFAULT_FORMATTER) {
				try {
					return LocalDate.parse(string, format);
				} catch (DateTimeException e) {
					throw DatabindException.from(parser,
						"Failed to parse LocalDate value '" + string + "' with formatter '"
								+ format + "': " + e.getMessage(),
						e);
				}
			}
			// as per [datatype-jsr310#37], only check for optional (and, incorrect...) time
			// marker 'T'
			// if we are using default formatter
			try {
				if (format == DEFAULT_FORMATTER) {
					// JavaScript by default includes time in JSON serialized Dates (UTC/ISO instant
					// format).
					if (string.length() > 10 && string.charAt(10) == 'T') {
						if (string.endsWith("Z")) {
							// H6修复: 原走 ZoneOffset.UTC 取 UTC 墙钟日期, 与数字路径(+8)在 UTC 16:00 后
							// 同瞬间给出不同日期。现统一换算到 +8 再取日期, 与 LocalDateSerializer /
							// DateUtils.ZONE_ID_SHANG_HAI / 数字路径同一时区实现
							return LocalDateTime.ofInstant(Instant.parse(string), ZoneOffset.ofHours(8)).toLocalDate();
						} else {
							return LocalDate.parse(string, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
						}
					}
				}
				return DateUtils.toLocalDate(string);
			} catch (DateTimeException e) {
				throw DatabindException.from(parser,
					"Failed to parse LocalDate value '" + string + "': " + e.getMessage(),
					e);
			}
		}
		if (parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
			long milis = parser.getLongValue();
			return Instant.ofEpochMilli(milis).atOffset(ZoneOffset.ofHours(8)).toLocalDate();
		}
		if (parser.isExpectedStartArrayToken()) {
			if (parser.nextToken() == JsonToken.END_ARRAY) {
				return null;
			}
			int year = parser.getIntValue();
			int month = parser.nextIntValue(-1);
			int day = parser.nextIntValue(-1);

			if (parser.nextToken() != JsonToken.END_ARRAY) {
				throw context.wrongTokenException(parser, Date.class, JsonToken.END_ARRAY, "Expected array to end.");
			}
			return LocalDate.of(year, month, day);
		}
		if (parser.hasToken(JsonToken.VALUE_EMBEDDED_OBJECT)) {
			return (LocalDate) parser.getEmbeddedObject();
		}

		throw context.wrongTokenException(parser, Date.class, JsonToken.VALUE_STRING, "Expected array or string.");
	}
}