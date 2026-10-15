package com.awesomecopilot.json;

import com.awesomecopilot.common.lang.enums.Gender;
import com.awesomecopilot.json.exception.JacksonException;
import com.awesomecopilot.json.jackson.JacksonUtils;
import com.awesomecopilot.json.jackson.deserializer.EnumDeserializer;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 评审 H5 项配套测试：EnumDeserializer 数字路径的取值与判界
 * <p>
 * 实测校正（按 pom 指定 jackson-core/databind 2.18.2 运行探针）：
 * {@code JsonParser.getIntValue()} 对超 int 范围的值**不静默截断**，而是抛
 * {@code InputCoercionException: Numeric value (4294967297) out of range of int}。
 * 所以 H5 原判的"脏数字静默命中错误枚举常量入库"在生产路径上不成立——脏数字本来就会被拒。
 * <p>
 * 仍然成立并修复的两点：
 * ① 数字原值的取值与判界不该依赖上游库的宽严：改为 getNumberValue() 按
 * Integer/Long/BigInteger 原值取，ordinal 判界收口给 EnumUtils；超 int 的脏数字在本类内
 * 用 reportInputMismatch 定论，报错从 Jackson 底层 coercion 消息（不带枚举类型/字段语义）
 * 收口为"该枚举无此 ordinal"。
 * ② 1 参/2 参公开构造器下 deserializer 为 null，未识别值走到回退链必 NPE——补 null 守卫。
 * ③ 合法 ordinal 与字符串/@JsonValue 匹配路径行为不变（基准用例锁住）。
 * <p>
 * Copyright: (C), 2026-10-15
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class EnumDeserializerDirtyNumberTest {

	/**
	 * 基准：合法 ordinal 数字照常命中，修复不能改废既有能力
	 */
	@Test
	public void inRangeOrdinalStillResolves() throws IOException {
		assertThat(JacksonUtils.toObject("{\"gender\":0}", Holder.class).getGender()).isEqualTo(Gender.FEMALE);
		assertThat(JacksonUtils.toObject("{\"gender\":1}", Holder.class).getGender()).isEqualTo(Gender.MALE);
		assertThat(JacksonUtils.toObject("{\"gender\":2}", Holder.class).getGender()).isEqualTo(Gender.UNKNOWN);
	}

	/**
	 * 基准：字符串按 name 匹配与大小写不敏感匹配不受数字改动影响
	 */
	@Test
	public void stringPathStillResolves() throws IOException {
		assertThat(JacksonUtils.toObject("{\"gender\":\"MALE\"}", Holder.class).getGender()).isEqualTo(Gender.MALE);
		assertThat(JacksonUtils.toObject("{\"gender\":\"male\"}", Holder.class).getGender()).isEqualTo(Gender.MALE);
	}

	/**
	 * 2^32+1：修复前后都必须是拒绝形态（绝不返回任何 Gender 常量）。
	 * 本条锁住"不静默入库"这条边界，防未来 Jackson 改成截断时无人报警
	 */
	@Test
	public void wrappedAroundNumberMustNotSilentlyHitWrongConstant() {
		assertThatThrownBy(() -> JacksonUtils.toObject("{\"gender\":4294967297}", Holder.class))
				.isInstanceOf(JacksonException.class);
	}

	/**
	 * ①的实际改动点：超 int 脏数字的报错语义从 Jackson 底层 coercion 消息
	 * 收口为"该枚举无此 ordinal"，带上枚举类型名与原值
	 */
	@Test
	public void beyondIntNumberReportsEnumSemantics() {
		assertThatThrownBy(() -> JacksonUtils.toObject("{\"gender\":4294967297}", Holder.class))
				.hasMessageContaining("no enum constant in Gender")
				.hasMessageContaining("4294967297");
	}

	/**
	 * 低 32 位截断后会落进合法区间的另一个脏数字（3000000000 → 截断成负数）：
	 * 同样按枚举语义拒绝，不依赖 Jackson 的强转宽严
	 */
	@Test
	public void anotherBeyondIntNumberReportsEnumSemantics() {
		assertThatThrownBy(() -> JacksonUtils.toObject("{\"gender\":3000000000}", Holder.class))
				.hasMessageContaining("no enum constant in Gender")
				.hasMessageContaining("3000000000");
	}

	/**
	 * 超 Long 范围的十进制字面量：getNumberValue() 返回 BigInteger，
	 * EnumUtils BigInteger 版判界不命中 → 同样按枚举语义拒绝
	 */
	@Test
	public void hugeNumberBeyondLongReportsEnumSemantics() {
		assertThatThrownBy(() -> JacksonUtils.toObject("{\"gender\":99999999999999999999}", Holder.class))
				.hasMessageContaining("no enum constant in Gender");
	}

	/**
	 * int 范围内的负数：语义保持修复前形态——由原生 EnumDeserializer 按 ordinal 判界拒绝
	 */
	@Test
	public void negativeNumberStillRejected() {
		assertThatThrownBy(() -> JacksonUtils.toObject("{\"gender\":-1}", Holder.class))
				.isInstanceOf(JacksonException.class);
	}

	/**
	 * ②真实缺陷：1 参公开构造器下 deserializer 为 null，未识别的字符串值走到回退链——
	 * 修复前 NPE，修复后返回 null 交回 Jackson 处置
	 */
	@Test
	public void missingFallbackDeserializerReturnsNullInsteadOfNpe() throws IOException {
		EnumDeserializer deserializer = new EnumDeserializer(Gender.class);

		JsonParser p = mock(JsonParser.class);
		when(p.getCurrentToken()).thenReturn(JsonToken.VALUE_STRING);
		when(p.getText()).thenReturn("NOT_A_GENDER");

		Enum result = deserializer.deserialize(p, null);

		assertThat(result).isNull();
	}

	@lombok.Data
	private static class Holder {
		private Gender gender;
	}
}
