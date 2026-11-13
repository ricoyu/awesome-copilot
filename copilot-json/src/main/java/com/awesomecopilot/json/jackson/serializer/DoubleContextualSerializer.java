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
 * ① BigDecimal.valueOf 替代 new BigDecimal(double) 避免二进制精确展开;
 * ② writeNumber(bd) 替代 doubleValue() 保留补零语义;
 * ③ createContextual 判 property != null 防 NPE.
 */
public class DoubleContextualSerializer extends ValueSerializer<Double> {

	private int precision = 0;

	public DoubleContextualSerializer(int precision) {
		this.precision = precision;
	}

	public DoubleContextualSerializer() {

	}

	@Override
	public void serialize(Double value, JsonGenerator gen, SerializationContext serializers)
			throws JacksonException {
		if (precision == 0) {
			gen.writeNumber(value.doubleValue());
		} else {
			// M5-① 修复: valueOf 走 String 规范表示, 避免 new BigDecimal(double) 二进制精确展开
			// (2.675d → 2.6749999... → scale 2 HALF_UP 得 2.67, 与"四舍五入"预期相反)
			BigDecimal bd = BigDecimal.valueOf(value);
			bd = bd.setScale(precision, RoundingMode.HALF_UP);
			// M5-② 修复: 直接写 BigDecimal, 保留 scale 补零语义 (1.00 不丢成 1.0)
			gen.writeNumber(bd);
		}

	}

	@Override
	public ValueSerializer<?> createContextual(SerializationContext prov, BeanProperty property)
			throws DatabindException {
		// M5-③ 修复: 根值/List 元素/Map value 上下文 Jackson 传 null, 不判空即 NPE
		// (对照: 同包 HtmlEscapeStringSerializer:62 判了, 口径统一)
		if (property != null) {
			Precision precision = property.getAnnotation(Precision.class);
			if (precision != null) {
				return new DoubleContextualSerializer(precision.precision());
			}
		}
		return this;
	}
}