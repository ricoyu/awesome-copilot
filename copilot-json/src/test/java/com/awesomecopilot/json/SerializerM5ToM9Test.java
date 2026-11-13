package com.awesomecopilot.json;

import com.awesomecopilot.json.jackson.serializer.DoubleContextualSerializer;
import com.awesomecopilot.json.jackson.serializer.FloatContextualSerializer;
import com.awesomecopilot.json.jackson.serializer.LocalDateTimeSerializer;
import com.awesomecopilot.json.jackson.serializer.MoneySerializer;
import com.awesomecopilot.json.jackson.serializer.annotation.Precision;
import com.fasterxml.jackson.annotation.JsonFormat;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.BeanProperty;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.module.SimpleModule;
import lombok.Data;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * M5–M9 序列化器修复回归测试 (2026-10-18).
 * <p>
 * M5: DoubleContextualSerializer / FloatContextualSerializer —
 *     ① BigDecimal.valueOf 替代 new BigDecimal(double) 避免二进制展开;
 *     ② writeNumber(bd) 替代 doubleValue() 保留补零;
 *     ③ createContextual 判 property != null 防 NPE.
 * M6: MoneySerializer — Locale.US + HALF_UP + ThreadLocal 复用 DecimalFormat.
 * M7: LocalDateSerializer — useTimestamp 输出数字而非字符串; createContextual 保留 useTimestamp.
 * M8: LocalDateTimeSerializer — 改继承 jsr310, 支持 @JsonFormat(pattern=...).
 * M9: LocalTimeSerializer — useTimestamp 输出毫秒数而非组件数组.
 */
public class SerializerM5ToM9Test {

	// ==================== M5: DoubleContextualSerializer ====================

	@Data
	public static class DoubleHolder {
		@Precision(precision = 2)
		private Double value;
	}

	/**
	 * M5-①: BigDecimal.valueOf 走 String 规范表示, 2.675d 应输出 2.68 (四舍五入),
	 * 而非旧实现的 2.67 (二进制精确展开 2.6749999... → HALF_UP 得 2.67).
	 */
	@Test
	public void m5_double_precision_usesValueOfNotNewBigDecimal() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(Double.class, new DoubleContextualSerializer());
		mapper = mapper.rebuild().addModule(module).build();

		DoubleHolder holder = new DoubleHolder();
		holder.setValue(2.675d);

		String json = mapper.writeValueAsString(holder);
		// valueOf(2.675d) → BigDecimal("2.675") → setScale(2, HALF_UP) → 2.68
		assertThat(json).contains("2.68");
	}

	/**
	 * M5-②: writeNumber(bd) 保留 scale 补零语义, 1.00 不丢成 1.0.
	 */
	@Test
	public void m5_double_preservesTrailingZeros() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(Double.class, new DoubleContextualSerializer());
		mapper = mapper.rebuild().addModule(module).build();

		DoubleHolder holder = new DoubleHolder();
		holder.setValue(1.0d);

		String json = mapper.writeValueAsString(holder);
		// BigDecimal.valueOf(1.0).setScale(2) → "1.00", writeNumber(bd) 输出 1.00
		assertThat(json).contains("1.00");
	}

	/**
	 * M5-③: createContextual property == null 不抛 NPE.
	 * 根值/List 元素/Map value 上下文 Jackson 传 null.
	 */
	@Test
	public void m5_double_createContextual_handlesNullProperty() throws Exception {
		DoubleContextualSerializer serializer = new DoubleContextualSerializer();
		// 直接传 null property, 不应抛 NPE
		ObjectMapper mapper = new ObjectMapper();
		SerializationContext prov = mapper._serializationContext();

		Object result = serializer.createContextual(prov, null);
		assertThat(result).isSameAs(serializer);
	}

	/**
	 * M5-③ 补充: List 元素上下文 (property == null) 序列化不抛异常.
	 */
	@Test
	public void m5_double_listElement_noNpe() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(Double.class, new DoubleContextualSerializer());
		mapper = mapper.rebuild().addModule(module).build();

		List<Double> list = List.of(1.5, 2.5, 3.5);
		String json = mapper.writeValueAsString(list);
		assertThat(json).isEqualTo("[1.5,2.5,3.5]");
	}

	// ==================== M5: FloatContextualSerializer ====================

	@Data
	public static class FloatHolder {
		@Precision(precision = 2)
		private Float value;
	}

	@Test
	public void m5_float_precision_usesValueOf() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(Float.class, new FloatContextualSerializer());
		mapper = mapper.rebuild().addModule(module).build();

		FloatHolder holder = new FloatHolder();
		holder.setValue(2.675f);

		String json = mapper.writeValueAsString(holder);
		// valueOf(2.675f) → BigDecimal("2.675") → setScale(2, HALF_UP) → 2.68
		assertThat(json).contains("2.68");
	}

	@Test
	public void m5_float_preservesTrailingZeros() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(Float.class, new FloatContextualSerializer());
		mapper = mapper.rebuild().addModule(module).build();

		FloatHolder holder = new FloatHolder();
		holder.setValue(1.0f);

		String json = mapper.writeValueAsString(holder);
		assertThat(json).contains("1.00");
	}

	@Test
	public void m5_float_createContextual_handlesNullProperty() throws Exception {
		FloatContextualSerializer serializer = new FloatContextualSerializer();
		ObjectMapper mapper = new ObjectMapper();
		SerializationContext prov = mapper._serializationContext();

		Object result = serializer.createContextual(prov, null);
		assertThat(result).isSameAs(serializer);
	}

	// ==================== M6: MoneySerializer ====================

	/**
	 * M6: MoneySerializer 固定 Locale.US 符号, 不受 JVM 默认 Locale 影响.
	 * 模拟德语 Locale 环境: 旧实现会输出 "12.333,23", 修复后应为 "12,333.23".
	 */
	@Test
	public void m6_moneySerializer_usesUsLocaleNotJvmDefault() throws Exception {
		Locale originalLocale = Locale.getDefault();
		try {
			// 模拟德语环境
			Locale.setDefault(Locale.GERMANY);

			ObjectMapper mapper = new ObjectMapper();
			SimpleModule module = new SimpleModule();
			module.addSerializer(BigDecimal.class, new MoneySerializer());
			mapper = mapper.rebuild().addModule(module).build();

			String json = mapper.writeValueAsString(new BigDecimal("12333.23"));
			// 修复后: 固定 US 符号, 12,333.23 (不是 12.333,23)
			assertThat(json).isEqualTo("\"12,333.23\"");
		} finally {
			Locale.setDefault(originalLocale);
		}
	}

	/**
	 * M6: 舍入模式为 HALF_UP, 与 @Precision 口径一致.
	 * 2.675 → 2.68 (HALF_UP), 而非 2.68 (HALF_EVEN 也得 2.68, 但 2.685 → 2.69 vs 2.68).
	 */
	@Test
	public void m6_moneySerializer_usesHalfUpNotHalfEven() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(BigDecimal.class, new MoneySerializer());
		mapper = mapper.rebuild().addModule(module).build();

		// 2.245 → HALF_UP → 2.25; HALF_EVEN → 2.24
		String json = mapper.writeValueAsString(new BigDecimal("2.245"));
		assertThat(json).isEqualTo("\"2.25\"");
	}

	/**
	 * M6: null 值 Jackson 直接写 "null", 不调用 serialize().
	 * 验证序列化器注册后 null 行为不变.
	 */
	@Test
	public void m6_moneySerializer_handlesNull() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(BigDecimal.class, new MoneySerializer());
		mapper = mapper.rebuild().addModule(module).build();

		// Jackson 对 null 值直接写 null, 不调用自定义 serialize()
		String json = mapper.writeValueAsString((BigDecimal) null);
		assertThat(json).isEqualTo("null");
	}

	@Test
	public void m6_moneySerializer_smallValue() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(BigDecimal.class, new MoneySerializer());
		mapper = mapper.rebuild().addModule(module).build();

		// 旧实现 format2Currency(5,2) 曾输出 "005.00" (补前导零), 修复后不应
		String json = mapper.writeValueAsString(new BigDecimal("5"));
		assertThat(json).isEqualTo("\"5.00\"");
	}

	// ==================== M7: LocalDateSerializer ====================

	/**
	 * M7-①: useTimestamp=true 输出数字, 不输出字符串.
	 * 旧实现: g.writeString(epochMilli + "") → "1729000000000" (字符串)
	 * 修复后: g.writeNumber(epochMilli) → 1729000000000 (数字)
	 */
	@Test
	public void m7_localDate_useTimestamp_outputsNumberNotString() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		com.awesomecopilot.json.jackson.serializer.LocalDateSerializer serializer =
				new com.awesomecopilot.json.jackson.serializer.LocalDateSerializer(true);
		module.addSerializer(LocalDate.class, serializer);
		mapper = mapper.rebuild().addModule(module).build();

		LocalDate date = LocalDate.of(2024, 10, 15);
		String json = mapper.writeValueAsString(date);

		// 输出应为数字 (无引号), 不是字符串
		assertThat(json).doesNotStartWith("\"");
		assertThat(json).doesNotEndWith("\"");
		// 验证数值正确: 2024-10-15 +8 时区零点 epoch 毫秒
		long expectedMillis = date.atStartOfDay(ZoneOffset.ofHours(8)).toInstant().toEpochMilli();
		assertThat(json).isEqualTo(String.valueOf(expectedMillis));
	}

	/**
	 * M7-②: 字段带 @JsonFormat(pattern=...) 时, useTimestamp 不被静默丢弃.
	 * 旧实现: 未覆写 createContextual, 走 jsr310 父类返回父类实例, useTimestamp 丢失.
	 */
	@Data
	public static class LocalDateWithFormat {
		@JsonFormat(pattern = "yyyy/MM/dd")
		private LocalDate date;
	}

	@Test
	public void m7_localDate_jsonFormatPattern_respected() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		// 注册自定义 LocalDateSerializer (useTimestamp=false)
		module.addSerializer(LocalDate.class,
				new com.awesomecopilot.json.jackson.serializer.LocalDateSerializer(false));
		mapper = mapper.rebuild().addModule(module).build();

		LocalDateWithFormat obj = new LocalDateWithFormat();
		obj.setDate(LocalDate.of(2024, 10, 15));

		String json = mapper.writeValueAsString(obj);
		// @JsonFormat(pattern="yyyy/MM/dd") 应生效
		assertThat(json).contains("2024/10/15");
	}

	// ==================== M8: LocalDateTimeSerializer ====================

	/**
	 * M8: 默认行为 — 无 @JsonFormat 时输出 epoch 毫秒数字 (保持旧行为).
	 */
	@Test
	public void m8_localDateTime_default_outputsEpochMillis() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer());
		mapper = mapper.rebuild().addModule(module).build();

		// 2024-10-15T21:46:40.123 +8
		LocalDateTime dt = LocalDateTime.of(2024, 10, 15, 21, 46, 40, 123_000_000);
		String json = mapper.writeValueAsString(dt);

		long expectedMillis = dt.atZone(ZoneOffset.ofHours(8)).toInstant().toEpochMilli();
		assertThat(json).isEqualTo(String.valueOf(expectedMillis));
	}

	/**
	 * M8 核心修复: @JsonFormat(pattern=...) 不再被静默忽略.
	 * 旧实现: 纯 StdSerializer 非 Contextual, 注解无效, 仍输出毫秒数字.
	 * 修复后: 改继承 jsr310, createContextual 识别 pattern, 输出格式化字符串.
	 */
	@Data
	public static class LocalDateTimeWithFormat {
		@JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
		private LocalDateTime dateTime;
	}

	@Test
	public void m8_localDateTime_jsonFormatPattern_notIgnored() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer());
		mapper = mapper.rebuild().addModule(module).build();

		LocalDateTimeWithFormat obj = new LocalDateTimeWithFormat();
		obj.setDateTime(LocalDateTime.of(2024, 10, 15, 21, 46, 40));

		String json = mapper.writeValueAsString(obj);
		// @JsonFormat(pattern="yyyy-MM-dd HH:mm:ss") 应生效, 输出字符串
		assertThat(json).contains("2024-10-15 21:46:40");
		// 不应是纯数字
		assertThat(json).doesNotContain("\"dateTime\":1729");
	}

	/**
	 * M8 补充: 无 @JsonFormat 的字段仍输出毫秒数字, 不受其他字段注解影响.
	 */
	@Data
	public static class MixedLocalDateTime {
		@JsonFormat(pattern = "yyyy-MM-dd")
		private LocalDateTime formatted;
		private LocalDateTime raw;
	}

	@Test
	public void m8_localDateTime_mixedFields_patternOnlyAffectsAnnotated() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer());
		mapper = mapper.rebuild().addModule(module).build();

		MixedLocalDateTime obj = new MixedLocalDateTime();
		obj.setFormatted(LocalDateTime.of(2024, 10, 15, 0, 0));
		obj.setRaw(LocalDateTime.of(2024, 10, 15, 21, 46, 40));

		String json = mapper.writeValueAsString(obj);
		// formatted 字段: @JsonFormat 生效, 输出字符串
		assertThat(json).contains("\"formatted\":\"2024-10-15\"");
		// raw 字段: 无注解, 输出 epoch 毫秒
		long rawMillis = LocalDateTime.of(2024, 10, 15, 21, 46, 40)
				.atZone(ZoneOffset.ofHours(8)).toInstant().toEpochMilli();
		assertThat(json).contains("\"raw\":" + rawMillis);
	}

	// ==================== M9: LocalTimeSerializer ====================

	@Data
	public static class LocalTimeTimestampHolder {
		private LocalTime time;
	}

	/**
	 * M9: useTimestamp=true 输出毫秒数 (从当日零点到当前时刻), 不输出组件数组.
	 * 旧实现: [h, m, s, nano] 数组, 叫 timestamp 却输出数组, 名不副实.
	 */
	@Test
	public void m9_localTime_useTimestamp_outputsMillisNotArray() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		com.awesomecopilot.json.jackson.serializer.LocalTimeSerializer serializer =
				new com.awesomecopilot.json.jackson.serializer.LocalTimeSerializer(true, null);
		module.addSerializer(LocalTime.class, serializer);
		mapper = mapper.rebuild().addModule(module).build();

		LocalTimeTimestampHolder holder = new LocalTimeTimestampHolder();
		holder.setTime(LocalTime.of(14, 30, 45, 123_000_000));
		String json = mapper.writeValueAsString(holder);

		// 不应是数组
		assertThat(json).doesNotContain("[14");
		// 应为数字 (毫秒数从当日零点)
		// 14:30:45.123 → 14*3600000 + 30*60000 + 45*1000 + 123 = 52245123
		long expectedMillis = 14L * 3600_000 + 30L * 60_000 + 45L * 1_000 + 123;
		assertThat(json).contains(String.valueOf(expectedMillis));
	}

	/**
	 * M9 补充: useTimestamp=false 仍输出字符串格式.
	 * 注意: 需通过 POJO 字段注册, 避免 Jackson 模块注册冲突.
	 */
	@Data
	public static class LocalTimeStringHolder {
		private LocalTime time;
	}

	@Test
	public void m9_localTime_noTimestamp_outputsString() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(LocalTime.class,
				new com.awesomecopilot.json.jackson.serializer.LocalTimeSerializer(
						java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")));
		mapper = mapper.rebuild().addModule(module).build();

		LocalTimeStringHolder holder = new LocalTimeStringHolder();
		holder.setTime(LocalTime.of(14, 30, 45));
		String json = mapper.writeValueAsString(holder);
		assertThat(json).contains("\"14:30:45\"");
	}
}
