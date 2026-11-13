package com.awesomecopilot.json.jackson.serializer;

import com.fasterxml.jackson.annotation.JsonFormat;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.BeanProperty;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.SerializationContext;
import tools.jackson.core.JacksonException;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * M7 修复(2026-10-18):
 * ① useTimestamp=true 输出数字而非字符串, 与 LocalDateTimeSerializer 保持一致;
 * ② 覆写 createContextual, 处理 @JsonFormat 时保留 useTimestamp.
 */
public class LocalDateSerializer extends tools.jackson.databind.ext.javatime.ser.LocalDateSerializer {
	private static final long serialVersionUID = 1L;

	private ZoneOffset zoneOffset = ZoneOffset.ofHours(+8);
	private boolean useTimestamp = false;

	public LocalDateSerializer() {
	}

	/**
	 * 是否序列化成EPOCH 毫秒数，当前时区为东八区。默认序列化成yyy-MM-dd
	 * @param useTimestamp
	 */
	public LocalDateSerializer(boolean useTimestamp) {
		this.useTimestamp = useTimestamp;
	}
	
	/**
	 * 是否序列化成EPOCH 毫秒数，同时指定当前时区。默认序列化成yyy-MM-dd
	 * @param useTimestamp
	 */
	public LocalDateSerializer(boolean useTimestamp, ZoneOffset zoneOffset) {
		this.useTimestamp = useTimestamp;
		this.zoneOffset = zoneOffset;
	}

	/**
	 * 内部构造: 同时指定 formatter、useTimestamp 和 zoneOffset.
	 * createContextual 处理 @JsonFormat 时使用.
	 */
	private LocalDateSerializer(DateTimeFormatter formatter, boolean useTimestamp, ZoneOffset zoneOffset) {
		super(formatter);
		this.useTimestamp = useTimestamp;
		this.zoneOffset = zoneOffset;
	}

	@Override
	public void serialize(LocalDate date, JsonGenerator g, SerializationContext provider) throws JacksonException {
		if (useTimestamp) {
			// M7-① 修复: 输出数字而非字符串, 与 LocalDateTimeSerializer 保持一致
			// (前端按类型分支解析, 字符串/数字互斥必踩)
			g.writeNumber(date.atStartOfDay(zoneOffset).toInstant().toEpochMilli());
		} else {
			g.writeString((_formatter == null) ? date.toString() : date.format(_formatter));
		}
	}

	/**
	 * M7-② 修复: 覆写 createContextual, 处理 @JsonFormat 时保留 useTimestamp.
	 * 未覆写时: 字段带 @JsonFormat 走 jsr310 父类分支, 返回父类实例, useTimestamp 静默失效.
	 */
	@Override
	public ValueSerializer<?> createContextual(SerializationContext prov, BeanProperty property) throws DatabindException {
		if (property != null) {
			JsonFormat format = property.getAnnotation(JsonFormat.class);
			if (format != null && format.pattern() != null && !format.pattern().isEmpty()) {
				return new LocalDateSerializer(
						DateTimeFormatter.ofPattern(format.pattern(), prov.getConfig().getLocale()),
						false, zoneOffset);
			}
		}
		return this;
	}

}