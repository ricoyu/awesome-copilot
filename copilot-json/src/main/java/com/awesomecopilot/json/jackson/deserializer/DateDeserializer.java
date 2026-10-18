package com.awesomecopilot.json.jackson.deserializer;

import com.awesomecopilot.common.lang.exception.DateParseException;
import com.awesomecopilot.common.lang.utils.DateUtils;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.datatype.jsr310.deser.JSR310DateTimeDeserializerBase;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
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
public class DateDeserializer extends JSR310DateTimeDeserializerBase<Date> {
	private static final long serialVersionUID = 1L;

	private static final DateTimeFormatter DEFAULT_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE;

	public static final DateDeserializer INSTANCE = new DateDeserializer();

	// M10修复: 标记 _formatter 是否由 @JsonFormat(pattern=...) 显式设置。
	// 默认构造器将 _formatter 设为 ISO_LOCAL_DATE(非 null),
	// 仅靠 _formatter != null 无法区分"默认值"与"用户定制", 故用此标志位
	private final boolean _customFormatSet;

	public DateDeserializer() {
		this(DEFAULT_FORMATTER);
	}

	public DateDeserializer(DateTimeFormatter dtf) {
		super(Date.class, dtf);
		this._customFormatSet = false;
	}

	private DateDeserializer(DateTimeFormatter dtf, boolean customFormatSet) {
		super(Date.class, dtf);
		this._customFormatSet = customFormatSet;
	}

	public DateDeserializer(DateDeserializer deserializer, Boolean leniency) {
		super(deserializer, leniency);
		this._customFormatSet = deserializer._customFormatSet;
	}

	protected DateDeserializer(DateDeserializer base, JsonFormat.Shape shape) {
		super(base, shape);
		this._customFormatSet = base._customFormatSet;
	}

	@Override
	protected JSR310DateTimeDeserializerBase<Date> withDateFormat(DateTimeFormatter dtf) {
		// 基类 createContextual 检测到 @JsonFormat(pattern=...) 时调用此方法,
		// 标记 customFormatSet=true, 使 deserialize 时走定制 formatter 路径
		return new DateDeserializer(dtf, true);
	}
	
	@Override
	protected JSR310DateTimeDeserializerBase<Date> withLeniency(Boolean leniency) {
		return new DateDeserializer(this, leniency);
	}
	
	@Override
	protected JSR310DateTimeDeserializerBase<Date> withShape(JsonFormat.Shape shape) {
		return new DateDeserializer(this, shape);
	}
	
	
	@Override
	public Date deserialize(JsonParser parser, DeserializationContext context) throws IOException {
		if (parser.hasToken(JsonToken.VALUE_STRING)) {
			String dateStr = parser.getText().trim();
			if (dateStr.length() == 0) {
				return null;
			}
			// M10修复: 仅当 @JsonFormat(pattern=...) 显式设置了定制 formatter 时,
			// 才用 _formatter 解析; 否则走 DateUtils.parse 自动识别
			if (_customFormatSet && _formatter != null) {
				try {
					// DateTimeFormatter 不暴露 toPattern(), 直接用其解析成 LocalDateTime 再转 Date
					LocalDateTime ldt = LocalDateTime.parse(dateStr, _formatter);
					return DateUtils.toDate(ldt);
				} catch (DateTimeParseException e) {
					throw JsonMappingException.from(parser,
						"Failed to parse Date value '" + dateStr + "' with formatter '"
								+ _formatter + "': " + e.getMessage(),
						e);
				}
			}
			try {
				Date result = DateUtils.parse(dateStr);
				// M11修复: DateUtils.parse 对无法匹配任何格式的垃圾串(如 "whenever")仅 warn 后返回 null,
				// 原代码静默返回 null, 与"畸形日期抛异常"两种结局不一致。现统一抛 JsonMappingException(IOE 子类),
				// 带原始输入值、字段名, Jackson catch(IOException) 可正常捕获并定位
				if (result == null) {
					throw JsonMappingException.from(parser,
						"Failed to parse Date value '" + dateStr
								+ "': not match any known date format");
				}
				return result;
			} catch (DateParseException e) {
				// M11修复: 原抛 UnsupportedOperationException(非 IOE) 且不带 cause,
				// Jackson catch(IOException) 接不住, 异常消息也不含输入值与字段名。
				// 现改抛 JsonMappingException, 带原始 cause、输入值, 由 Jackson 统一处理并定位字段
				throw JsonMappingException.from(parser,
					"Failed to parse Date value '" + dateStr + "': " + e.getMessage(),
					e);
			}
		}
		if (parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
			long milis = parser.getLongValue();
			return new Date(milis);
		}
		if (parser.hasToken(JsonToken.VALUE_EMBEDDED_OBJECT)) {
			return (Date) parser.getEmbeddedObject();
		}

		// M11修复: 原消息 "Expected array or string" 但类里根本没有数组分支, 改为准确描述
		throw context.wrongTokenException(parser, Date.class, JsonToken.VALUE_STRING,
			"Expected string or integer for Date.");
	}
}