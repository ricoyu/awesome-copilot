package com.awesomecopilot.json.jackson.deserializer;

import com.awesomecopilot.common.lang.utils.DateUtils;
import com.fasterxml.jackson.annotation.JsonFormat;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.JsonTokenId;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.ext.javatime.deser.JSR310DateTimeDeserializerBase;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.cfg.DateTimeFeature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.SignStyle;
import java.time.temporal.ChronoField;

import static java.time.format.DateTimeFormatter.ofPattern;

/**
 * 将日期字符串反序列化成LocalDateTime对象
 * <p>
 * Copyright: Copyright (c) 2019-10-15 9:49
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class LocalDateTimeDeserializer extends JSR310DateTimeDeserializerBase<LocalDateTime> {
	private static final long serialVersionUID = 1L;
	
	private static final Logger logger = LoggerFactory.getLogger(LocalDateTimeDeserializer.class);
	
	private static final DateTimeFormatter DEFAULT_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
	
	public static final LocalDateTimeDeserializer INSTANCE = new LocalDateTimeDeserializer();
	
	private static final DateTimeFormatter formatter1 = ofPattern("yyyy-MM-dd").withZone(ZoneOffset.ofHours(8));
	private static final DateTimeFormatter formatter2 = ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.ofHours(8));
	private static final DateTimeFormatter formatter3 = ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.ofHours(8));
	private static final DateTimeFormatter formatter4 = ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(ZoneOffset.ofHours(8));
	
	private static final DateTimeFormatter UTC_EPOC_HMILIS_FORMATER = new DateTimeFormatterBuilder()
			.appendValue(ChronoField.INSTANT_SECONDS, 1, 19, SignStyle.NEVER)
			.appendValue(ChronoField.MILLI_OF_SECOND, 3)
			.toFormatter().withZone(ZoneOffset.ofHours(8));
	
	// M10修复: 标记 _formatter 是否由 @JsonFormat(pattern=...) 显式设置。
	// 默认构造器将 _formatter 设为 UTC_EPOC_HMILIS_FORMATER(非 null),
	// 仅靠 _formatter != null 无法区分"默认值"与"用户定制", 故用此标志位
	private final boolean _customFormatSet;
	
	public LocalDateTimeDeserializer() {
		this(UTC_EPOC_HMILIS_FORMATER);
	}
	
	public LocalDateTimeDeserializer(DateTimeFormatter formatter) {
		super(LocalDateTime.class, formatter);
		this._customFormatSet = false;
	}
	
	private LocalDateTimeDeserializer(DateTimeFormatter formatter, boolean customFormatSet) {
		super(LocalDateTime.class, formatter);
		this._customFormatSet = customFormatSet;
	}
	
	@Override
	protected LocalDateTimeDeserializer withShape(JsonFormat.Shape shape) {
		return this;
	}
	
	@Override
	protected JSR310DateTimeDeserializerBase<LocalDateTime> withDateFormat(DateTimeFormatter formatter) {
		// 基类 createContextual 检测到 @JsonFormat(pattern=...) 时调用此方法,
		// 标记 customFormatSet=true, 使 deserialize 时走定制 formatter 路径
		return new LocalDateTimeDeserializer(formatter, true);
	}
	
	@Override
	protected JSR310DateTimeDeserializerBase<LocalDateTime> withLeniency(Boolean leniency) {
		return new LocalDateTimeDeserializer(this, leniency);
	}
	
	protected LocalDateTimeDeserializer(LocalDateTimeDeserializer base, Boolean leniency) {
		super(base, leniency);
		this._customFormatSet = base._customFormatSet;
	}
	
	@Override
	public LocalDateTime deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
		//数字类型的毫秒数形式：1520007540000
		// 按毫秒数+东八区直接换算: 相邻值 formatter(INSTANT_SECONDS 定宽段)解析不了
		// "0"/"500"/"-1000" 这类位数不足或带负号的数字串(实测直接抛 DateTimeParseException),
		// 换算时区与 MillisToLocalDateTimeDeserializer/LocalDateTimeSerializer 一致(+8)
		if (parser.hasTokenId(JsonTokenId.ID_NUMBER_INT)) {
			return DateUtils.toLocalDateTime(parser.getLongValue());
		}
		
		if (parser.hasTokenId(JsonTokenId.ID_STRING)) {
			String string = parser.getText().trim();
			if (string.length() == 0) {
				return null;
			}
			
			// M10修复: 仅当 @JsonFormat(pattern=...) 显式设置了定制 formatter 时,
			// 才用 _formatter 解析; 否则走 DateUtils.toLocalDateTime 自动识别
			if (_customFormatSet && _formatter != null) {
				try {
					return LocalDateTime.parse(string, _formatter);
				} catch (Exception e) {
					throw DatabindException.from(parser,
						"Failed to parse LocalDateTime value '" + string + "' with formatter '"
								+ _formatter + "': " + e.getMessage(),
						e);
				}
			}
			
			try {
				// H6: 时区换算收口在 DateUtils.toLocalDateTime(String) 内, 带时区指示的串
				// (Z / +08:00 等) 统一换算到 +8 墙钟, 与数字路径 / LocalDateTimeSerializer 同一时区实现
				return DateUtils.toLocalDateTime(string);
			} catch (Exception e) {
				throw DatabindException.from(parser,
					"Failed to parse LocalDateTime value '" + string + "': " + e.getMessage(),
					e);
			}
		}
		
		
		if (parser.isExpectedStartArrayToken()) {
			if (parser.nextToken() == JsonToken.END_ARRAY) {
				return null;
			}
			int year = parser.getIntValue();
			int month = parser.nextIntValue(-1);
			int day = parser.nextIntValue(-1);
			int hour = parser.nextIntValue(-1);
			int minute = parser.nextIntValue(-1);
			
			if (parser.nextToken() != JsonToken.END_ARRAY) {
				int second = parser.getIntValue();
				
				if (parser.nextToken() != JsonToken.END_ARRAY) {
					int partialSecond = parser.getIntValue();
					if (partialSecond < 1_000 &&
							!context.isEnabled(DateTimeFeature.READ_DATE_TIMESTAMPS_AS_NANOSECONDS)) {
						partialSecond *= 1_000_000;
					}
					if (parser.nextToken() != JsonToken.END_ARRAY) {
						throw context.wrongTokenException(parser, LocalDateTime.class, JsonToken.END_ARRAY, "Expected array to end.");
					}
					return LocalDateTime.of(year, month, day, hour, minute, second, partialSecond);
				}
				return LocalDateTime.of(year, month, day, hour, minute, second);
			}
			return LocalDateTime.of(year, month, day, hour, minute);
		}
		if (parser.hasToken(JsonToken.VALUE_EMBEDDED_OBJECT)) {
			Object embedded = parser.getEmbeddedObject();
			if (embedded instanceof java.util.Date) {
				// H6修复: Date 路径原走 DateUtils.toLocalDateTime(Date) 用 ZoneId.systemDefault(),
				// 容器常为 UTC → 与数字路径(+8)差 8 小时。现统一用 +8(与 toLocalDateTime(long) 一致)
				return DateUtils.toLocalDateTimeCTT((java.util.Date) embedded);
			}
			return (LocalDateTime) embedded;
		}
		
		throw context.wrongTokenException(parser, LocalDateTime.class, JsonToken.VALUE_STRING, "Expected array or string.");
	}
	
	private LocalDateTime parse(String string) {
		int length = string.length();
		switch (length) {
			case 10:
				long milis = LocalDate.parse(string, formatter1).atStartOfDay(ZoneOffset.ofHours(8)).toInstant().toEpochMilli();
				return LocalDateTime.ofInstant(Instant.ofEpochMilli(milis), ZoneOffset.ofHours(8));
			case 16:
				return LocalDateTime.parse(string, formatter2);
			case 19:
				return LocalDateTime.parse(string, formatter3);
			case 23:
				return LocalDateTime.parse(string, formatter4);
			default:
				break;
		}
		
		return LocalDateTime.parse(string, DEFAULT_FORMATTER);
	}
}
