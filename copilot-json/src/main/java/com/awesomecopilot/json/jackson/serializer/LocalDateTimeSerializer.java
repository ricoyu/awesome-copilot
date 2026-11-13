package com.awesomecopilot.json.jackson.serializer;

import com.fasterxml.jackson.annotation.JsonFormat;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.BeanProperty;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.SerializationContext;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.cfg.DateTimeFeature;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * M8 修复(2026-10-18): 改为继承 jsr310 LocalDateTimeSerializer, 支持 @JsonFormat(pattern=...).
 * 旧实现继承 StdSerializer, 纯 Contextual 缺失, 所有标了 @JsonFormat 的字段仍输出毫秒数字,
 * 注解静默被忽略, 绕过 setDateFormat 与 WRITE_DATES_AS_TIMESTAMPS.
 * <p>
 * 默认行为保持: 无 @JsonFormat 时输出 epoch 毫秒数字 (与 +8 时区对称, 这点是对的).
 */
public class LocalDateTimeSerializer extends tools.jackson.databind.ext.javatime.ser.LocalDateTimeSerializer {
	private static final long serialVersionUID = 1L;

	private ZoneOffset zoneOffset = ZoneOffset.ofHours(8);

	/**
	 * 标记: 本实例是否由 @JsonFormat(pattern=...) 创建.
	 * true 时 serialize 走父类字符串输出; false 时输出 epoch 毫秒.
	 */
	private boolean hasCustomFormat = false;

	public LocalDateTimeSerializer() {
		super();
	}

	public LocalDateTimeSerializer(ZoneOffset zoneOffset) {
		super();
		this.zoneOffset = zoneOffset;
	}

	/**
	 * 内部构造: @JsonFormat 命中时创建, 带 formatter 且标记 hasCustomFormat=true.
	 */
	private LocalDateTimeSerializer(DateTimeFormatter formatter, ZoneOffset zoneOffset) {
		super(formatter);
		this.zoneOffset = zoneOffset;
		this.hasCustomFormat = true;
	}

	@Override
	public void serialize(LocalDateTime date, JsonGenerator generator, SerializationContext provider) throws JacksonException {
		if (!hasCustomFormat) {
			// 默认: 输出 epoch 毫秒数字 (保持旧行为)
			generator.writeNumber(date.atZone(zoneOffset).toInstant().toEpochMilli());
		} else {
			// @JsonFormat(pattern=...) 命中: 走父类字符串输出
			super.serialize(date, generator, provider);
		}
	}

	/**
	 * M8 核心修复: 覆写 createContextual, 识别 @JsonFormat(pattern=...).
	 * 有 pattern 时返回带 formatter 的新实例 (hasCustomFormat=true), serialize 走字符串;
	 * 无 pattern 时返回 this, serialize 走 epoch 毫秒.
	 */
	@Override
	public ValueSerializer<?> createContextual(SerializationContext prov, BeanProperty property) throws DatabindException {
		if (property != null) {
			JsonFormat format = property.getAnnotation(JsonFormat.class);
			if (format != null && format.pattern() != null && !format.pattern().isEmpty()) {
				return new LocalDateTimeSerializer(
						DateTimeFormatter.ofPattern(format.pattern(), prov.getConfig().getLocale()),
						zoneOffset);
			}
		}
		return this;
	}
}
