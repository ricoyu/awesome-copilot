package com.awesomecopilot.json;

import com.awesomecopilot.common.lang.utils.DateUtils;
import com.awesomecopilot.json.jackson.JacksonUtils;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 评审 H6 项配套测试: LocalDateTime / LocalDate 反序列化器时区三重标准
 * <p>
 * 修复前同一绝对时刻经三条入口产出不同的 LocalDateTime:
 * <ul>
 *   <li>Z 串 "2021-05-22T02:01:43.003Z" → DateUtils.toZonedDateTime 解析后直接 toLocalDateTime(),
 *       丢时区取 UTC 墙钟 02:01:43</li>
 *   <li>数字 1621648903003 → DateUtils.toLocalDateTime(long) 按 +8 换算 → 墙钟 10:01:43</li>
 *   <li>java.util.Date → DateUtils.toLocalDateTime(Date) 用 ZoneId.systemDefault(),
 *       容器常为 UTC → 02:01:43(与 Z 串同, 与数字差 8 小时)</li>
 * </ul>
 * 再经 LocalDateTimeSerializer(+8) 写回 epoch 时, Z 串来源的值整体静默偏移 8 小时。
 * LocalDateDeserializer 同病: UTC 日 16:00 后同一瞬间两种入口相差一天。
 * <p>
 * 修复后三入口统一换算到 +8(与 LocalDateTimeSerializer / MillisToLocalDateTimeDeserializer /
 * DateUtils.ZONE_ID_SHANG_HAI 同一时区实现)。
 * <p>
 * Copyright: (C), 2026-10-15
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class LocalDateTimeTimezoneConsistencyTest {

	/**
	 * 强制 JVM 默认时区为 UTC, 让 DateUtils.toLocalDateTime(Date) 的
	 * ZoneId.systemDefault() 路径暴露 bug(否则开发者机器 +8 下 bug 被掩盖, 测试假绿)
	 */
	private static TimeZone originalTz;

	@BeforeAll
	public static void forceUtc() {
		originalTz = TimeZone.getDefault();
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
	}

	@AfterAll
	public static void restoreTz() {
		TimeZone.setDefault(originalTz);
	}

	/**
	 * 同一绝对时刻 1621648903003 = 2021-05-22T02:01:43.003Z = 2021-05-22T10:01:43.003+08:00
	 * 修复前: Z 串 → 02:01:43, 数字 → 10:01:43
	 * 修复后: 两入口统一 +8, 全部 10:01:43
	 */
	@Test
	public void sameInstantZStringAndNumberProduceSameLocalDateTime() throws IOException {
		long millis = 1621648903003L;
		String zString = "\"2021-05-22T02:01:43.003Z\"";
		String number = String.valueOf(millis);

		LocalDateTime fromZ = JacksonUtils.toObject("{\"t\":" + zString + "}", LocalDateTimeHolder.class).getT();
		LocalDateTime fromNumber = JacksonUtils.toObject("{\"t\":" + number + "}", LocalDateTimeHolder.class).getT();

		assertThat(fromZ).isEqualTo(fromNumber);
		assertThat(fromZ.getHour()).isEqualTo(10);
		assertThat(fromZ).isEqualTo(LocalDateTime.of(2021, 5, 22, 10, 1, 43, 3_000_000));
	}

	/**
	 * Date 路径: DateUtils.toLocalDateTime(Date) 修复前用 ZoneId.systemDefault()
	 * 测试直接调底层方法, 锁定"Date → LocalDateTime 必须按 +8"的契约
	 */
	@Test
	public void dateToLocalDateTimeMustUsePlus8() {
		Date date = new Date(1621648903003L);
		LocalDateTime ldt = DateUtils.toLocalDateTime(date);

		assertThat(ldt).isEqualTo(LocalDateTime.of(2021, 5, 22, 10, 1, 43, 3_000_000));
	}

	/**
	 * 往返对称: toJson → toObject 同一 LocalDateTime 不应静默偏移 8 小时
	 * 用整秒值避开序列化器 formatter(yyyy-MM-dd HH:mm:ss) 不写毫秒的既有精度限制
	 */
	@Test
	public void roundTripLocalDateTimeDoesNotShift8Hours() throws IOException {
		LocalDateTime original = LocalDateTime.of(2021, 5, 22, 10, 1, 43);
		String json = JacksonUtils.toJson(new LocalDateTimeHolder(original));
		LocalDateTime roundTripped = JacksonUtils.toObject(json, LocalDateTimeHolder.class).getT();

		assertThat(roundTripped).isEqualTo(original);
	}

	/**
	 * 跨日边界: UTC 18:00 = +8 次日 02:00, 两种入口必须给出同一日期
	 * 1621706400000 = 2021-05-22T18:00:00Z = 2021-05-23T02:00:00+08:00
	 * 修复前: Z 串入口 → 5-22(UTC 墙钟), 数字入口 → 5-23(+8), 同瞬间两种答案
	 */
	@Test
	public void sameInstantZStringAndNumberProduceSameLocalDate() throws IOException {
		long millis = 1621706400000L;
		String zString = "\"2021-05-22T18:00:00.000Z\"";
		String number = String.valueOf(millis);

		LocalDate fromZ = JacksonUtils.toObject("{\"d\":" + zString + "}", LocalDateHolder.class).getD();
		LocalDate fromNumber = JacksonUtils.toObject("{\"d\":" + number + "}", LocalDateHolder.class).getD();

		assertThat(fromZ).isEqualTo(fromNumber);
		assertThat(fromZ).isEqualTo(LocalDate.of(2021, 5, 23));
	}

	/**
	 * Date → LocalDate 路径: DateUtils.toLocalDate(Date) 修复前用 ZoneId.systemDefault()
	 * 锁定"Date → LocalDate 必须按 +8"的契约
	 */
	@Test
	public void dateToLocalDateMustUsePlus8() {
		Date date = new Date(1621706400000L);
		LocalDate ld = DateUtils.toLocalDate(date);

		assertThat(ld).isEqualTo(LocalDate.of(2021, 5, 23));
	}

	/**
	 * H6 附带修复: formatToRfc(LocalDateTime) 原用 ZoneId.systemDefault(), 容器 UTC 时
	 * 同瞬间换算出的 GMT 值差 8 小时。现统一视为 +8
	 * 2021-05-22T10:01:43+08 = 2021-05-22T02:01:43 GMT
	 */
	@Test
	public void formatToRfcLocalDateTimeMustUsePlus8() {
		LocalDateTime ldt = LocalDateTime.of(2021, 5, 22, 10, 1, 43);
		String rfc = DateUtils.formatToRfc(ldt);

		// 10:01:43+08 = 02:01:43 GMT, 日期同为 2021-05-22(周六)
		assertThat(rfc).isEqualTo("Sat, 22 May 2021 02:01:43 GMT");
	}

	/**
	 * H6 附带修复: toLocalDateTime(LocalDate) 原用 ZoneId.systemDefault(), 容器 UTC 时
	 * 零点换算出的 epoch 与 +8 约定不一致。现统一 +8
	 * 2021-05-22 零点+8 = 2021-05-21T16:00:00Z = epoch 1621612800000
	 */
	@Test
	public void localDateToLocalDateTimeMustUsePlus8() {
		LocalDate ld = LocalDate.of(2021, 5, 22);
		LocalDateTime ldt = DateUtils.toLocalDateTime(ld);

		assertThat(ldt).isEqualTo(LocalDateTime.of(2021, 5, 22, 0, 0, 0));
	}

	/**
	 * H6 附带修复: toDate(LocalDateTime) 原用 ZoneId.systemDefault(), 容器 UTC 时
	 * 同字面量换算出的 epoch 与 +8 约定不一致。现统一 +8
	 * 2021-05-22T10:01:43+08 = epoch 1621648903000
	 */
	@Test
	public void toDateLocalDateTimeMustUsePlus8() {
		LocalDateTime ldt = LocalDateTime.of(2021, 5, 22, 10, 1, 43);
		Date date = DateUtils.toDate(ldt);

		assertThat(date.getTime()).isEqualTo(1621648903000L);
	}

	/**
	 * H6 附带修复: toEpochMilis(LocalDateTime) 原用 ZoneId.systemDefault(), 容器 UTC 时
	 * 同字面量换算出的 epoch 与 +8 约定不一致。现统一 +8
	 */
	@Test
	public void toEpochMilisLocalDateTimeMustUsePlus8() {
		LocalDateTime ldt = LocalDateTime.of(2021, 5, 22, 10, 1, 43);
		Long millis = DateUtils.toEpochMilis(ldt);

		assertThat(millis).isEqualTo(1621648903000L);
	}

	@lombok.Data
	private static class LocalDateTimeHolder {
		private LocalDateTime t;

		public LocalDateTimeHolder() {
		}

		public LocalDateTimeHolder(LocalDateTime t) {
			this.t = t;
		}
	}

	@lombok.Data
	private static class LocalDateHolder {
		private LocalDate d;
	}
}
