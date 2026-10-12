package com.awesomecopilot.common.lang.utils;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.time.DayOfWeek;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ordinal 查找入口(lookup(Class,Long) / lookup(Class,BigInteger) / lookup(Class,Integer))
 * 的边界行为测试：三个同名入口统一契约——ordinal 为 null、为负数、或超出常量个数时一律
 * 返回 null，不抛异常，也不许命中错误的常量（BigInteger 入参截断成 int 后落进范围内的情况）。
 *
 * <p>Copyright: (C), 2026-10-11
 * Company: Information & Data Security Solutions Co., Ltd.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class EnumUtilsOrdinalLookupTest {

	// ---------------- Long ordinal 入口 ----------------

	@Test
	public void testLookupByLongNegativeOrdinalReturnsNull() {
		//ordinal < size 对负数同样成立，不加前置拦截时循环一次不跑，
		//iterator.next() 会把第 0 个常量返回出去——报文里的 -1 就变成了首个业务状态
		DayOfWeek result = EnumUtils.lookupEnum(DayOfWeek.class, -1L);
		assertThat(result)
				.as("负数 ordinal 必须返回 null")
				.isNull();
	}

	@Test
	public void testLookupByLongOrdinalBeyondSizeReturnsNull() {
		//DayOfWeek 共 7 个常量，ordinal=7 越界
		DayOfWeek result = EnumUtils.lookupEnum(DayOfWeek.class, 7L);
		assertThat(result).isNull();
	}

	@Test
	public void testLookupByLongOrdinalNotIntTruncated() {
		//2^32+1 超出常量个数，必须返回 null；判界与终校验都按 long 原值比，
		//不许先转 int 再比
		DayOfWeek result = EnumUtils.lookupEnum(DayOfWeek.class, 4294967297L);
		assertThat(result)
				.as("2^32+1 必须返回 null")
				.isNull();
	}

	@Test
	public void testLookupByLongValidOrdinalsStillWork() {
		//边界拦截不影响正常查找
		assertThat((DayOfWeek) EnumUtils.lookupEnum(DayOfWeek.class, 0L)).isEqualTo(DayOfWeek.MONDAY);
		assertThat((DayOfWeek) EnumUtils.lookupEnum(DayOfWeek.class, 6L)).isEqualTo(DayOfWeek.SUNDAY);
	}

	// ---------------- BigInteger ordinal 入口 ----------------

	@Test
	public void testLookupByBigIntegerNegativeOrdinalReturnsNull() {
		//负数经判界拦截直接返回 null
		DayOfWeek result = EnumUtils.lookupEnum(DayOfWeek.class, BigInteger.valueOf(-1));
		assertThat(result)
				.as("负数 BigInteger ordinal 必须返回 null")
				.isNull();
	}

	@Test
	public void testLookupByBigIntegerOrdinalNotIntTruncated() {
		//BigInteger.valueOf(4294967297L).intValue()==1，若判界/步进用截断值，
		//会命中 ordinal=1 的 TUESDAY——必须按 BigInteger 原值比较
		DayOfWeek result = EnumUtils.lookupEnum(DayOfWeek.class, BigInteger.valueOf(4294967297L));
		assertThat(result)
				.as("2^32+1 必须返回 null，不许截断成 1 误命中 TUESDAY")
				.isNull();
	}

	@Test
	public void testLookupByBigIntegerBeyondSizeReturnsNullNotThrow() {
		//越界返回 null，与 Integer/Long 版同名入口一致，不抛 IllegalArgumentException——
		//调用方(EnumDeserializer/JsonNodeUtils)按"查不到给 null"写判空，接不住异常
		DayOfWeek result = EnumUtils.lookupEnum(DayOfWeek.class, BigInteger.valueOf(7));
		assertThat(result)
				.as("越界 BigInteger ordinal 返回 null")
				.isNull();
	}

	@Test
	public void testLookupByBigIntegerValidOrdinalsStillWork() {
		assertThat((DayOfWeek) EnumUtils.lookupEnum(DayOfWeek.class, BigInteger.ZERO)).isEqualTo(DayOfWeek.MONDAY);
		assertThat((DayOfWeek) EnumUtils.lookupEnum(DayOfWeek.class, BigInteger.valueOf(6))).isEqualTo(DayOfWeek.SUNDAY);
	}

	// ---------------- Integer ordinal 入口(行为基准) ----------------

	@Test
	public void testLookupByIntegerNegativeOrdinalReturnsNull() {
		//Integer 版有 rval.ordinal()==ordinal 终校验，负数返回 null——
		//这是三个 ordinal 入口统一遵循的基准行为，本用例固定它不被改坏
		DayOfWeek result = EnumUtils.lookupEnum(DayOfWeek.class, -1);
		assertThat(result).isNull();
	}
}
