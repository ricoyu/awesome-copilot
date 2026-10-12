package com.awesomecopilot.common.lang.transformer;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Transformers.convert 与 ValueHandlerFactory.convert 两个转换入口的一致性测试。
 * <p/>
 * 固定两条契约:
 * <ol>
 * <li>值已经是目标类型(或其子类型)时, 两个入口都直通返回原值, 不进 handler 路由
 * ——否则反射按字段类型调用的路径(ORM/ES 行转对象)遇到字段类型恰为业务类的场景会误报"无法转换";</li>
 * <li>List 目标: Collection 入参逐元素转换(String 元素转字符串 / Integer 元素转数字, 元素为
 * null 保留 null); 非 String 非 Collection 的入参显式抛 IllegalArgumentException,
 * 不再返回 null 了事——下游会把 null 当成"转换结果是空值", 数据丢失且查不到原因。</li>
 * </ol>
 * <p>
 * Copyright: Copyright (c) 2026-10-12
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class TransformersEntryPointConsistencyTest {

	/** 测试用业务类: 模拟"字段类型恰好是业务类"的反射转换场景 */
	static class Money {
		private final String amount;

		Money(String amount) {
			this.amount = amount;
		}
	}

	// ---------------- 契约1: 已是目标类型直通 ----------------

	@Test
	public void testTransformersReturnsValueAlreadyOfTargetType() {
		Money m = new Money("12.5");
		// 修复前实测: determineAppropriateHandler(Money.class) 返回 null, 这里抛 NoSuitableValueHandlerException
		assertThat(Transformers.convert(m, Money.class)).isSameAs(m);
	}

	@Test
	public void testTransformersReturnsValueForSupertypeTarget() {
		// 目标类型是值类型的父接口时也直通: List.class ← ArrayList 实例
		List<String> list = new ArrayList<>(Arrays.asList("a"));
		assertThat(Transformers.convert(list, List.class)).isSameAs(list);
	}

	@Test
	public void testFactoryConvertSameInstanceBaseline() {
		// 工厂入口已有直通捷径, 作基准防止修复反向破坏
		Money m = new Money("1");
		assertThat(ValueHandlerFactory.convert(m, Money.class)).isSameAs(m);
	}

	// ---------------- 契约2: List 目标的 Collection 入参 ----------------

	@Test
	public void testTransformersConvertListToSameList() {
		// 修复前实测: 路由 StringListValueHandler, 非 String 入参不报错直接返回 null
		List<String> src = Arrays.asList("a", "b");
		assertThat(Transformers.convert(src, List.class)).containsExactly("a", "b");
	}

	@Test
	public void testFactoryConvertSetToList() {
		// 修复前实测: Set 不是 List 子类型走 handler, 非 String 入参不报错直接返回 null
		assertThat(ValueHandlerFactory.convert(new LinkedHashSet<>(Arrays.asList("a", "b")), List.class))
				.containsExactly("a", "b");
	}

	@Test
	public void testStringListHandlerConvertsCollectionElementWise() {
		// 数字元素转其字符串形式, null 元素保留 null
		assertThat(ValueHandlerFactory.StringListValueHandler.INSTANCE.convert(Arrays.asList(1, "b", null)))
				.containsExactly("1", "b", null);
	}

	@Test
	public void testIntegerListHandlerConvertsCollectionElementWise() {
		// String/Long 元素走 IntegerValueHandler 同语义, null 元素保留 null
		assertThat(ValueHandlerFactory.IntegerListValueHandler.INSTANCE.convert(Arrays.asList("1", 2L, null)))
				.containsExactly(1, 2, null);
	}

	@Test
	public void testListHandlersRejectUnknownInputExplicitly() {
		// 修复前实测: 两个 handler 对不认识的入参都不报错直接 return null
		assertThatThrownBy(() -> ValueHandlerFactory.StringListValueHandler.INSTANCE.convert(123))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("java.lang.Integer");
		assertThatThrownBy(() -> ValueHandlerFactory.IntegerListValueHandler.INSTANCE.convert(1.5d))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("java.lang.Double");
	}

	// ---------------- 基准: 既有语义不漂移 ----------------

	@Test
	public void testStringPathAndNullUnchanged() {
		// String 入参走原有的去括号+split 路径(与 TransformerP2FixTest 同基准)
		assertThat(ValueHandlerFactory.StringListValueHandler.INSTANCE.convert("[a, b, c]"))
				.containsExactly("a", "b", "c");
		assertThat(ValueHandlerFactory.IntegerListValueHandler.INSTANCE.convert("[1,2]"))
				.containsExactly(1, 2);
		// null 入参仍返回 null(与全库 handler 的 null 语义一致)
		assertThat(ValueHandlerFactory.StringListValueHandler.INSTANCE.convert(null)).isNull();
		assertThat(ValueHandlerFactory.IntegerListValueHandler.INSTANCE.convert(null)).isNull();
	}
}
