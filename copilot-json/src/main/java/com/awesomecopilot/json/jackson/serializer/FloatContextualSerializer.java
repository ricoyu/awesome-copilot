package com.awesomecopilot.json.jackson.serializer;

import com.awesomecopilot.json.jackson.serializer.annotation.Precision;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.BeanProperty;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.ContextualSerializer;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * M5 修复(2026-10-18):
 * ① BigDecimal.valueOf(Float.toString) 避免 float→double 拓宽丢精度;
 * ② writeNumber(bd) 替代 floatValue() 保留补零语义;
 * ③ createContextual 判 property != null 防 NPE.
 */
public class FloatContextualSerializer extends JsonSerializer<Float> implements ContextualSerializer {

	private int precision = 0;

	public FloatContextualSerializer(int precision) {
		this.precision = precision;
	}

	public FloatContextualSerializer() {

	}

	@Override
	public void serialize(Float value, JsonGenerator gen, SerializerProvider serializers)
			throws IOException, JsonProcessingException {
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
	public JsonSerializer<?> createContextual(SerializerProvider prov, BeanProperty property)
			throws JsonMappingException {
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