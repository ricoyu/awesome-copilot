package com.awesomecopilot.common.lang.transformer;

import com.awesomecopilot.common.lang.transformer.ValueHandlerFactory.ShortValueHandler;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * M13 ShortValueHandler 裸强转回归测试。
 * <p>
 * 修复前 {@code convert(1, Short.class)} 走到方法末尾的 {@code return (Short) value} 直接
 * ClassCastException, 而 {@link Transformers#convert} 的 javadoc 承诺"无法转换抛
 * IllegalArgumentException"——统一异常层按 IAE 收 400 的约定失效, 实际对外返回 500。
 * <ol>
 * <li>整型家族互转必须可用: Integer/Long/Short/Byte/BigInteger/BigDecimal 之间按同族
 * （IntegerValueHandler/LongValueHandler）既有语义窄化, 不再是强转;</li>
 * <li>不可转换的入参抛 IllegalArgumentException（点名入参与目标类型）, 不抛 ClassCastException;</li>
 * <li>null 返回 null、Short 直通、数字字符串解析三条既有契约不漂移。</li>
 * </ol>
 * <p>
 * Copyright: Copyright (c) 2026-10-13
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class ShortValueHandlerM13Test {

	@Test
	public void testOtherNumberTypesConvertToShort() {
		// 修复前: 这四条全部 ClassCastException（末尾裸强转）
		assertThat(ValueHandlerFactory.convert(1, Short.class)).isEqualTo((short) 1);
		assertThat(ValueHandlerFactory.convert(1L, Short.class)).isEqualTo((short) 1);
		assertThat(ValueHandlerFactory.convert((byte) 5, Short.class)).isEqualTo((short) 5);
		assertThat(ValueHandlerFactory.convert(new BigInteger("3"), Short.class)).isEqualTo((short) 3);
		// Transformers 入口与工厂入口同语义（该入口 javadoc 承诺失败抛 IAE）
		assertThat(Transformers.convert(1, Short.class)).isEqualTo((short) 1);
		// 直接路由 handler 的调用方（ORM 行转对象走这条）同样受益
		assertThat(ShortValueHandler.INSTANCE.convert(1)).isEqualTo((short) 1);
	}

	@Test
	public void testUnconvertableInputThrowsIllegalArgumentNotClassCast() {
		// 核心契约: 失败形态必须是 IAE, 统一异常层才能收 400
		assertThatThrownBy(() -> ValueHandlerFactory.convert(new Object(), Short.class))
				.isInstanceOf(IllegalArgumentException.class)
				.isNotInstanceOf(ClassCastException.class)
				.hasMessageContaining("Unaware how to convert");
		assertThatThrownBy(() -> Transformers.convert(new Object(), Short.class))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	public void testInvalidAndOutOfRangeStringsFailAsIllegalArgument() {
		// NumberFormatException 是 IllegalArgumentException 子类, 修复前后都满足"收 400"约定;
		// 修复后统一为带上下文的 unknownConversion 消息
		assertThatThrownBy(() -> ValueHandlerFactory.convert("not-a-number", Short.class))
				.isInstanceOf(IllegalArgumentException.class);
		// 300000 超出 short 范围, 同样必须按 IAE 失败而不是静默截断成乱值
		assertThatThrownBy(() -> ValueHandlerFactory.convert("300000", Short.class))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	public void testExistingContractsUnchanged() {
		// 基准: null→null（P2-26 的教训）、Short 直通、数字字符串解析
		assertThat(ShortValueHandler.INSTANCE.convert(null)).isNull();
		assertThat(ValueHandlerFactory.convert(null, Short.class)).isNull();
		assertThat(ShortValueHandler.INSTANCE.convert((short) 7)).isEqualTo((short) 7);
		assertThat(ShortValueHandler.INSTANCE.convert("123")).isEqualTo((short) 123);
		assertThat(ValueHandlerFactory.convert((short) 7, Short.class)).isEqualTo((short) 7);
		// short 范围内的 BigDecimal 按同族语义窄化（截断小数部分）
		assertThat(ShortValueHandler.INSTANCE.convert(new BigDecimal("2.9"))).isEqualTo((short) 2);
	}
}
