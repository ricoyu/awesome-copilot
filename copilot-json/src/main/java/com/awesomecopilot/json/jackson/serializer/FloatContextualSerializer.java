package com.awesomecopilot.json.jackson.serializer;

import com.awesomecopilot.json.jackson.serializer.annotation.Precision;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.BeanProperty;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.SerializationContext;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * M5 修复(2026-10-18):
 * ① BigDecimal.valueOf(Float.toString) 避免 float→double 拓宽丢精度;
 * ② writeNumber(bd) 替代 floatValue() 保留补零语义;
 * ③ createContextual 判 property != null 防 NPE.
 */
public class FloatContextualSerializer extends ValueSerializer<Float> {

	private int precision = 0;

	public FloatContextualSerializer(int precision) {
		this.precision = precision;
	}

	public FloatContextualSerializer() {

	}

	@Override
	public void serialize(Float value, JsonGenerator gen, SerializationContext serializers)
			throws JacksonException {
		if (precision == 0) {
			gen.writeNumber(value.floatValue());
		} else {
			// M5-① 修复: Float.toString 走 String 规范表示, 避免 float→double 拓宽丢精度
			// (BigDecimal.valueOf(float) 不存在, Java 拓宽到 double 后 2.675f 变 2.67500004...)
			BigDecimal bd = new BigDecimal(Float.toString(value));
			bd = bd.setScale(precision, RoundingMode.HALF_UP);
			// M5-② 修复: 直接写 BigDecimal, 保留 scale 补零语义 (1.00 不丢成 1.0)
			gen.writeNumber(bd);
		}

	}

	@Override
	public ValueSerializer<?> createContextual(SerializationContext prov, BeanProperty property)
			throws DatabindException {
		// M5-③ 修复: 根值/List 元素/Map value 上下文 Jackson 传 null, 不判空即 NPE
		if (property != null) {
			Precision precision = property.getAnnotation(Precision.class);
			if (precision != null) {
				return new FloatContextualSerializer(precision.precision());
			}
		}
		return this;
	}
}