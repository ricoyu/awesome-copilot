package com.awesomecopilot.common.lang.transformer;

import com.awesomecopilot.common.lang.exception.NoSuitableValueHandlerException;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * M15 Transformers.convert javadoc 承诺 IAE 回归测试。
 * <p>
 * 修复前 {@code Transformers.convert} 的 javadoc 承诺"无法转换抛 IllegalArgumentException"，
 * 但对 UUID/Map 等不支持目标实际抛 {@link NoSuitableValueHandlerException}（继承 RuntimeException，非 IAE），
 * 按文档 {@code catch (IllegalArgumentException)} 的调用方对最常见失败毫无防护。
 * <p>
 * 修复后 {@link NoSuitableValueHandlerException} 继承 IllegalArgumentException，异常类型本身不变，
 * 只是多了一层 IAE 父类——既有的 {@code catch (RuntimeException)} 不受影响。
 * <p>
 * Copyright: Copyright (c) 2026-10-13
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class TransformersM15Test {

	@Test
	public void testUnsupportedTargetThrowsIllegalArgument() {
		// 核心契约: 失败形态必须是 IAE, 统一异常层才能按文档收 400
		assertThatThrownBy(() -> Transformers.convert("abc", UUID.class))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("Cannot transform value");
		assertThatThrownBy(() -> Transformers.convert("abc", Map.class))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	public void testExceptionTypeIdentityUnchanged() {
		// 兼容既有调用方: 异常类型本身仍是 NoSuitableValueHandlerException, 只是多了一层 IAE 父类
		assertThatThrownBy(() -> Transformers.convert("abc", Map.class))
				.isInstanceOf(NoSuitableValueHandlerException.class);
	}
}
