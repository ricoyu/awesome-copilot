package com.awesomecopilot.common.lang.transformer;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * M14 LocalDate/LocalDateTime/LocalTime handler 不支持时静默 return null 回归测试。
 * <p>
 * 修复前 {@code convert("2026-10-11", LocalDateTime.class)}（纯日期转 datetime 最常见）静默返回 null，
 * 与"源值本身为 null"无法区分；而 Date/Integer/Long handler 对不支持入参抛异常，同一体系两种失败策略。
 * <ol>
 * <li>纯日期字符串转 LocalDateTime 必须成功（当天零点），不再返回 null;</li>
 * <li>三个 handler 不支持入参时统一抛 IllegalArgumentException（点名入参与目标类型），与 Date/Integer/Long 一致;</li>
 * <li>LocalDate ↔ LocalDateTime 天然互转可用;</li>
 * <li>null → null、目标类型直通、日期/时间字符串解析三条既有契约不漂移。</li>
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
public class TemporalValueHandlerM14Test {

	@Test
	public void testPureDateStringConvertsToLocalDateTime() {
		// 核心回归: 修复前返回 null
		assertThat(ValueHandlerFactory.convert("2026-10-11", LocalDateTime.class))
				.isEqualTo(LocalDateTime.of(2026, 10, 11, 0, 0));
	}

	@Test
	public void testUnsupportedSourceThrowsIllegalArgumentNotNull() {
		// 失败策略统一为 IAE, 与 Date/Integer/Long handler 一致, 不再静默 null
		assertThatThrownBy(() -> ValueHandlerFactory.convert(new Object(), LocalDateTime.class))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("Unaware how to convert");
		assertThatThrownBy(() -> ValueHandlerFactory.convert(new Object(), LocalDate.class))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ValueHandlerFactory.convert(new Object(), LocalTime.class))
				.isInstanceOf(IllegalArgumentException.class);
		// 数字既不是日期也不是时间字符串, 同样必须按 IAE 失败
		assertThatThrownBy(() -> ValueHandlerFactory.convert(123L, LocalDateTime.class))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	public void testTemporalFamilyCrossConversion() {
		// LocalDate → LocalDateTime(当天零点)、LocalDateTime → LocalDate(取日期)
		assertThat(ValueHandlerFactory.convert(LocalDate.of(2026, 10, 11), LocalDateTime.class))
				.isEqualTo(LocalDateTime.of(2026, 10, 11, 0, 0));
		assertThat(ValueHandlerFactory.convert(LocalDateTime.of(2026, 10, 11, 12, 30), LocalDate.class))
				.isEqualTo(LocalDate.of(2026, 10, 11));
	}

	@Test
	public void testExistingContractsUnchanged() {
		// null → null、目标类型直通、日期/时间字符串解析
		assertThat(ValueHandlerFactory.convert(null, LocalDateTime.class)).isNull();
		assertThat(ValueHandlerFactory.convert(null, LocalDate.class)).isNull();
		assertThat(ValueHandlerFactory.convert(null, LocalTime.class)).isNull();
		LocalDateTime now = LocalDateTime.of(2026, 10, 11, 12, 30, 45);
		assertThat(ValueHandlerFactory.convert(now, LocalDateTime.class)).isEqualTo(now);
		assertThat(ValueHandlerFactory.convert("12:30:45", LocalTime.class))
				.isEqualTo(LocalTime.of(12, 30, 45));
		assertThat(ValueHandlerFactory.convert("2026-10-11", LocalDate.class))
				.isEqualTo(LocalDate.of(2026, 10, 11));
	}
}
