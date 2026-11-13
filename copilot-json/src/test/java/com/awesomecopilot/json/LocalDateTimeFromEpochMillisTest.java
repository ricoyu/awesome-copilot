package com.awesomecopilot.json;

import com.awesomecopilot.common.lang.utils.DateUtils;
import com.awesomecopilot.json.jackson.JacksonUtils;
import com.awesomecopilot.json.jackson.deserializer.LocalDateTimeDeserializer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LocalDateTime 反序列化的 epoch 毫秒数字路径测试。
 * <p>
 * 数字 token 路径此前走相邻值 formatter，对位数不足 4 位或带负号的毫秒数
 * （如 0/500/-1000）解析失败并直接抛 RuntimeException；
 * 正确形态与 MillisToLocalDateTimeDeserializer 相同：按 long 毫秒数 + 东八区换算墙钟。
 * 字符串路径(自动识别日期格式)是既有能力，本类同时基准一条用例防止修复把它改废。
 */
public class LocalDateTimeFromEpochMillisTest {

	public static class Event {
		private LocalDateTime time;

		public LocalDateTime getTime() {
			return time;
		}

		public void setTime(LocalDateTime time) {
			this.time = time;
		}
	}

	public static class PlainEvent {
		public LocalDateTime time;
	}

	/** 独立装配: 只注册被测反序列化器, 不依赖全局配置开关 */
	private ObjectMapper mapperWithUnderTest() {
		SimpleModule module = new SimpleModule();
		module.addDeserializer(LocalDateTime.class, new LocalDateTimeDeserializer());
		return JsonMapper.builder().addModule(module).build();
	}

	@Test
	public void numericEpochMillisDeserializesToShanghaiWallClock() {
		long millis = 1729000000123L;
		PlainEvent e = readIsolated("{\"time\":" + millis + "}");
		assertThat(e.time).isEqualTo(DateUtils.toLocalDateTime(millis));
		// 显式写出东八区墙钟的预期值(探针实测所得), 防止时区换算漂移
		assertThat(e.time).isEqualTo(LocalDateTime.of(2024, 10, 15, 21, 46, 40, 123_000_000));
	}

	@Test
	public void epochZeroMapsTo1970Plus8() {
		PlainEvent e = readIsolated("{\"time\":0}");
		assertThat(e.time).isEqualTo(LocalDateTime.of(1970, 1, 1, 8, 0, 0));
	}

	@Test
	public void subSecondEpochMillisDeserializes() {
		// 修复前实测: 0/500/999/-500 等位数不足(或带负号)的毫秒数
		// 喂给相邻值 formatter 直接 DateTimeParseException
		PlainEvent e = readIsolated("{\"time\":500}");
		assertThat(e.time).isEqualTo(LocalDateTime.of(1970, 1, 1, 8, 0, 0, 500_000_000));
	}

	@Test
	public void negativeEpochMillisBefore1970Deserializes() {
		PlainEvent e = readIsolated("{\"time\":-1000}");
		assertThat(e.time).isEqualTo(LocalDateTime.of(1970, 1, 1, 7, 59, 59));
	}

	@Test
	public void numericEpochWorksThroughGlobalJacksonUtils() {
		// JacksonUtils 全局 mapper 默认(stringBased)注册的正是默认构造的这个反序列化器
		long millis = 1729000000123L;
		Event e = JacksonUtils.toObject("{\"time\":" + millis + "}", Event.class);
		assertThat(e.getTime()).isEqualTo(DateUtils.toLocalDateTime(millis));
	}

	@Test
	public void stringDateAutoDetectionStillWorks() {
		// 基准: 字符串路径是既有正确能力, 修复前后都必须绿
		PlainEvent e = readIsolated("{\"time\":\"2020-07-23 14:12:22\"}");
		assertThat(e.time).isEqualTo(LocalDateTime.of(2020, 7, 23, 14, 12, 22));
	}

	@Test
	public void roundTripThroughJacksonUtilsKeepsSeconds() {
		// 全局 mapper 序列化写 "yyyy-MM-dd HH:mm:ss" 字符串, 读回须无损
		LocalDateTime now = LocalDateTime.of(2026, 10, 14, 9, 30, 5);
		Event src = new Event();
		src.setTime(now);
		String json = JacksonUtils.toJson(src);
		Event back = JacksonUtils.toObject(json, Event.class);
		assertThat(back.getTime()).isEqualTo(now);
	}

	private PlainEvent readIsolated(String json) {
		try {
			return mapperWithUnderTest().readValue(json, PlainEvent.class);
		} catch (Exception e) {
			throw new AssertionError("readValue failed: " + e, e);
		}
	}
}
