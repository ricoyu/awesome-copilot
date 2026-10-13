package com.awesomecopilot.common.lang.transformer;

import com.awesomecopilot.common.lang.transformer.ValueHandlerFactory.BooleanValueHandler;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * BooleanValueHandler 数值入参的布尔语义测试, 固定三条规则:
 * <ol>
 * <li>判零必须精确: Long/BigInteger 按其真实值判零, 不允许先截断到 int 再判
 * （4294967296L 截断低 32 位恰为 0, 截断判零会把非零值误判成 false）;</li>
 * <li>null 返回 null: 与同文件其余 handler 一致, "未知"不伪装成 false;</li>
 * <li>Byte 与 Integer/Long 统一"非 0 即 true", 不单独只认 1。</li>
 * </ol>
 * <p>
 * Copyright: Copyright (c) 2026-10-11
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class BooleanValueHandlerTest {

	@Test
	public void testLongMultipleOfTwoPow32IsTrue() {
		// 2^32: intValue() 截断后恰为 0, 精确判零应为 true
		assertThat(BooleanValueHandler.INSTANCE.convert(4294967296L)).isTrue();
		// 工厂入口(非 Boolean 值路由到 handler)同样必须得到 true
		assertThat(ValueHandlerFactory.convert(4294967296L, Boolean.class)).isTrue();
	}

	@Test
	public void testBigIntegerBeyondLongRangeIsTrue() {
		// 2^64: 低 32 位为 0, 截断判零误判 false; signum 精确判零为 true
		assertThat(BooleanValueHandler.INSTANCE.convert(new BigInteger("18446744073709551616"))).isTrue();
		// BigInteger 负数同样非零即 true
		assertThat(BooleanValueHandler.INSTANCE.convert(new BigInteger("-1"))).isTrue();
	}

	@Test
	public void testNullReturnsNullNotFalse() {
		// handler 直接调用路径(工厂两个入口自带 null 前置守卫, 测不到这里)
		assertThat(BooleanValueHandler.INSTANCE.convert(null)).isNull();
	}

	@Test
	public void testByteNonZeroIsTrue() {
		// 与 Integer/Long 统一"非 0 即 true": 2 和 -1 都必须是 true
		assertThat(BooleanValueHandler.INSTANCE.convert((byte) 2)).isTrue();
		assertThat(BooleanValueHandler.INSTANCE.convert((byte) -1)).isTrue();
		assertThat(BooleanValueHandler.INSTANCE.convert((byte) 0)).isFalse();
	}

	@Test
	public void testShortConvertsLikeOtherIntegers() {
		// Short 此前没有分支, 落到末尾 (Boolean) value 强转直接 ClassCastException;
		// tinyint/smallint 列都是布尔标志位的常见存储类型, 与 Integer 同语义
		assertThat(BooleanValueHandler.INSTANCE.convert((short) 0)).isFalse();
		assertThat(BooleanValueHandler.INSTANCE.convert((short) 1)).isTrue();
		assertThat(BooleanValueHandler.INSTANCE.convert((short) -1)).isTrue();
	}

	@Test
	public void testOrdinaryNumericSemanticsUnchanged() {
		// 基准: 常规值的判定不因修复漂移
		assertThat(BooleanValueHandler.INSTANCE.convert(0)).isFalse();
		assertThat(BooleanValueHandler.INSTANCE.convert(5)).isTrue();
		assertThat(BooleanValueHandler.INSTANCE.convert(-1)).isTrue();
		assertThat(BooleanValueHandler.INSTANCE.convert(0L)).isFalse();
		assertThat(BooleanValueHandler.INSTANCE.convert(-7L)).isTrue();
		assertThat(BooleanValueHandler.INSTANCE.convert(BigInteger.ZERO)).isFalse();
		assertThat(BooleanValueHandler.INSTANCE.convert(BigInteger.ONE)).isTrue();
	}

	@Test
	public void testBooleanAndStringPathsUnchanged() {
		assertThat(BooleanValueHandler.INSTANCE.convert(Boolean.TRUE)).isTrue();
		assertThat(BooleanValueHandler.INSTANCE.convert(Boolean.FALSE)).isFalse();
		assertThat(BooleanValueHandler.INSTANCE.convert("true")).isTrue();
		assertThat(BooleanValueHandler.INSTANCE.convert(" TRUE ")).isTrue();
		assertThat(BooleanValueHandler.INSTANCE.convert("yes")).isFalse();
	}

	@Test
	public void testUnsupportedInputFailsAsIllegalArgument() {
		// M13 同族补漏: 末尾此前是裸强转 (Boolean) value, 未被前面分支覆盖的入参一律
		// ClassCastException——统一异常层按 IAE 收 400 的约定失效。现在显式抛 IAE。
		assertThatThrownBy(() -> BooleanValueHandler.INSTANCE.convert(1.5d))
				.isInstanceOf(IllegalArgumentException.class)
				.isNotInstanceOf(ClassCastException.class)
				.hasMessageContaining("Unaware how to convert");
		assertThatThrownBy(() -> ValueHandlerFactory.convert(new BigDecimal("1"), Boolean.class))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ValueHandlerFactory.convert(new Object(), Boolean.class))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
