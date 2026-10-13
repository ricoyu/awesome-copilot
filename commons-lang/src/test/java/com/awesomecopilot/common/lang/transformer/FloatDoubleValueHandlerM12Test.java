package com.awesomecopilot.common.lang.transformer;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * M12 Float/Double 数值类型转换矩阵回归测试。
 *
 * @author Rico Yu ricoyu520@gmail.com
 */
public class FloatDoubleValueHandlerM12Test {

	@Test
	public void testDoubleHandlerAcceptsNumbersAndNumericStrings() {
		assertThat(ValueHandlerFactory.convert(1, Double.class)).isEqualTo(1.0d);
		assertThat(ValueHandlerFactory.convert(1.5f, Double.class)).isEqualTo(1.5d);
		assertThat(ValueHandlerFactory.convert(new BigDecimal("2.75"), Double.class)).isEqualTo(2.75d);
		assertThat(ValueHandlerFactory.convert(new BigInteger("3"), Double.class)).isEqualTo(3.0d);
		assertThat(ValueHandlerFactory.convert(" 1.5 ", Double.class)).isEqualTo(1.5d);
		assertThat(Transformers.convert("1.5", Double.class)).isEqualTo(1.5d);
		assertThat(ValueHandlerFactory.convert(null, Double.class)).isNull();
	}

	@Test
	public void testFloatHandlerAcceptsNumbersAndNumericStrings() {
		assertThat(ValueHandlerFactory.convert(1, Float.class)).isEqualTo(1.0f);
		assertThat(ValueHandlerFactory.convert(1.5d, Float.class)).isEqualTo(1.5f);
		assertThat(ValueHandlerFactory.convert(new BigDecimal("2.75"), Float.class)).isEqualTo(2.75f);
		assertThat(ValueHandlerFactory.convert(new BigInteger("3"), Float.class)).isEqualTo(3.0f);
		assertThat(ValueHandlerFactory.convert(" 1.5 ", Float.class)).isEqualTo(1.5f);
		assertThat(Transformers.convert(1.5d, Float.class)).isEqualTo(1.5f);
		assertThat(ValueHandlerFactory.convert(null, Float.class)).isNull();
	}

	@Test
	public void testInvalidInputsKeepConversionFailureContract() {
		assertThatThrownBy(() -> ValueHandlerFactory.convert("not-a-number", Double.class))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("java.lang.Double");
		assertThatThrownBy(() -> ValueHandlerFactory.convert(new Object(), Float.class))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("java.lang.Float");
	}
}
