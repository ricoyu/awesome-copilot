package com.awesomecopilot.json.jackson.serializer;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanProperty;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.SerializerProvider;

import java.io.IOException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoField;

/**
 * 序列化LocalTime 
 * <p>
 * Copyright: Copyright (c) 2019-10-15 9:59
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
/**
 * M9 修复(2026-10-18):
 * ① useTimestamp=true 输出毫秒/纳秒数而非组件数组 [h,m,s,nano];
 * ② 覆写 createContextual, 确保返回子类实例而非父类实例.
 */
public class LocalTimeSerializer extends com.fasterxml.jackson.datatype.jsr310.ser.LocalTimeSerializer {

	private static final long serialVersionUID = -1781796527684857415L;
	private boolean useTimestamp = false;
	private DateTimeFormatter formatter = null;
	public static final LocalTimeSerializer INSTANCE = new LocalTimeSerializer();

	protected LocalTimeSerializer() {
		this(null);
	}

	public LocalTimeSerializer(boolean useTimestamp, DateTimeFormatter formatter) {
		this.useTimestamp = useTimestamp;
		this.formatter = formatter;
	}

	public LocalTimeSerializer(DateTimeFormatter formatter) {
		this.formatter = formatter;
	}

	@Override
	public void serialize(LocalTime value, JsonGenerator g, SerializerProvider provider) throws IOException {
		if (useTimestamp) {
			// M9 修复: useTimestamp=true 输出从当日零点到当前时刻的毫秒数,
			// 不再输出组件数组 [h,m,s,nano] (叫 timestamp 却输出数组, 名不副实).
			// nano 分支与毫秒分支由同一开关产出互斥格式的问题一并消除.
			if (provider.isEnabled(SerializationFeature.WRITE_DATE_TIMESTAMPS_AS_NANOSECONDS)) {
				g.writeNumber(value.getLong(ChronoField.NANO_OF_DAY));
			} else {
				g.writeNumber(value.getLong(ChronoField.MILLI_OF_DAY));
			}
		} else {
			DateTimeFormatter dtf = formatter;
			if (dtf == null) {
				dtf = _defaultFormatter();
			}
			g.writeString(value.format(dtf));
		}
	}

	@Override
	protected DateTimeFormatter _defaultFormatter() {
		return DateTimeFormatter.ISO_LOCAL_TIME;
	}

	/**
	 * M9 修复: 覆写 createContextual, 确保返回子类实例而非父类实例.
	 * 父类 jsr310 LocalTimeSerializer.createContextual 返回的是父类实例,
	 * Jackson 随后调用父类 serialize (输出组件数组), 子类覆写被绕过.
	 */
	@Override
	public JsonSerializer<?> createContextual(SerializerProvider prov, BeanProperty property) throws JsonMappingException {
		if (property != null) {
			JsonFormat format = property.getAnnotation(JsonFormat.class);
			if (format != null && format.pattern() != null && !format.pattern().isEmpty()) {
				return new LocalTimeSerializer(false,
						DateTimeFormatter.ofPattern(format.pattern(), prov.getConfig().getLocale()));
			}
		}
		return this;
	}
}