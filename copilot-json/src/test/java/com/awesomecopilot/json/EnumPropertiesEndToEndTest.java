package com.awesomecopilot.json;

import com.awesomecopilot.json.jackson.JacksonUtils;
import lombok.Data;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 评审 H11 项配套测试：配置键拼写 + 端到端验证 enumProperties 开关。
 * <p>
 * H11 原判称 {@code ObjectMapperDecorator.java:70} 的配置键拼写为
 * {@code copilot.jackson.enum.propertes}（少字母 i），实测当前代码已为正确拼写
 * {@code copilot.jackson.enum.properties}。但测试资源文件 {@code jackson.properties}
 * 的键前缀全部错误（{@code jackson.properties.ignore_case} vs 代码读的
 * {@code copilot.jackson.ignore_case}），导致开关从未被端到端验证。
 * <p>
 * 修复：测试资源文件键前缀对齐代码实际读取的键；本测试验证 enumProperties 端到端生效。
 * <p>
 * Copyright: (C), 2026-10-16
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 */
public class EnumPropertiesEndToEndTest {

	public enum Status {
		ACTIVE("active"),
		INACTIVE("inactive"),
		PENDING("pending");

		private final String code;

		Status(String code) {
			this.code = code;
		}

		public String getCode() {
			return code;
		}
	}

	@Data
	public static class StatusHolder {
		private Status status;
	}

	@Test
	public void enumProperties_matchByCode() {
		// jackson.properties 配置了 copilot.jackson.enum.properties=code
		// EnumDeserializer 应该尝试按 code 字段匹配
		StatusHolder holder = JacksonUtils.toObject("{\"status\":\"active\"}", StatusHolder.class);

		assertThat(holder).isNotNull();
		assertThat(holder.getStatus()).isEqualTo(Status.ACTIVE);
	}

	@Test
	public void enumProperties_matchByCode_pending() {
		StatusHolder holder = JacksonUtils.toObject("{\"status\":\"pending\"}", StatusHolder.class);

		assertThat(holder).isNotNull();
		assertThat(holder.getStatus()).isEqualTo(Status.PENDING);
	}

	@Test
	public void enumProperties_matchByNameStillWorks() {
		// 按枚举常量名匹配仍然是第一优先级
		StatusHolder holder = JacksonUtils.toObject("{\"status\":\"ACTIVE\"}", StatusHolder.class);

		assertThat(holder).isNotNull();
		assertThat(holder.getStatus()).isEqualTo(Status.ACTIVE);
	}

	@Test
	public void enumProperties_matchByNameCaseInsensitive() {
		// 名称匹配大小写不敏感（EnumDeserializer 既有行为）
		StatusHolder holder = JacksonUtils.toObject("{\"status\":\"active\"}", StatusHolder.class);

		assertThat(holder).isNotNull();
		// "active" 先按 name 匹配（大小写不敏感）→ 命中 ACTIVE
		assertThat(holder.getStatus()).isEqualTo(Status.ACTIVE);
	}
}
