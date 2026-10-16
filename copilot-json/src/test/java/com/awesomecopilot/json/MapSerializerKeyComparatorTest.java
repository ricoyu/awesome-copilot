package com.awesomecopilot.json;

import com.awesomecopilot.json.jackson.serializer.KeyComparator;
import com.awesomecopilot.json.jackson.serializer.MapSerializer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 评审 H10 项配套测试：MapSerializer._orderEntries 丢条目 + KeyComparator 违反 Comparator 契约。
 * <p>
 * 修复内容：
 * ① {@code _orderEntries} 构造 TreeMap 后补 {@code putAll(input)}，修复前只传比较器不放入条目，
 *    序列化输出 {@code \{\}}（数据全丢无异常）。
 * ② {@code KeyComparator.compare(null,null)} 返回 0（修复前返回 1，违反自反一致契约）。
 * ③ {@code KeyComparator} 先按类名排序再按 toString 排序，避免混合类型 key 同 toString
 *    （如 Integer 1 与 String "1"）被 TreeMap 视为相等而静默丢条目。
 * ④ 删除死字段 {@code map}（构造参数存而不用）。
 * <p>
 * Copyright: (C), 2026-10-16
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 */
public class MapSerializerKeyComparatorTest {

	// ========== KeyComparator 契约 ==========

	@Test
	public void compare_nullNull_returnsZero() {
		// 修复前：compare(null, null) 返回 1，违反自反一致契约
		Comparator<Object> cmp = new KeyComparator();
		assertThat(cmp.compare(null, null)).isEqualTo(0);
	}

	@Test
	public void compare_nullFirst_returnsPositive() {
		Comparator<Object> cmp = new KeyComparator();
		assertThat(cmp.compare(null, "a")).isPositive();
	}

	@Test
	public void compare_nullSecond_returnsNegative() {
		Comparator<Object> cmp = new KeyComparator();
		assertThat(cmp.compare("a", null)).isNegative();
	}

	@Test
	public void compare_sameString_returnsZero() {
		Comparator<Object> cmp = new KeyComparator();
		assertThat(cmp.compare("abc", "abc")).isEqualTo(0);
	}

	@Test
	public void compare_differentStrings_consistentOrder() {
		Comparator<Object> cmp = new KeyComparator();
		assertThat(cmp.compare("a", "b")).isNegative();
		assertThat(cmp.compare("b", "a")).isPositive();
	}

	@Test
	public void compare_mixedTypes_sameToString_notEqual() {
		// 修复前：Integer(1).toString() == String("1").toString() → compare 返回 0
		// → TreeMap 视为相等，静默丢一条
		Comparator<Object> cmp = new KeyComparator();
		int result = cmp.compare(1, "1");
		assertThat(result).isNotEqualTo(0);
	}

	@Test
	public void compare_mixedTypes_antiSymmetric() {
		Comparator<Object> cmp = new KeyComparator();
		int ab = cmp.compare(1, "1");
		int ba = cmp.compare("1", 1);
		assertThat(Integer.signum(ab)).isEqualTo(-Integer.signum(ba));
	}

	// ========== TreeMap 行为验证 ==========

	@Test
	public void treeMap_mixedTypeKeys_noEntryLost() {
		// 修复前：Integer 1 与 String "1" 被 TreeMap 视为相等，put 第二条时覆盖第一条
		TreeMap<Object, String> map = new TreeMap<>(new KeyComparator());
		map.put(1, "int-one");
		map.put("1", "str-one");
		map.put("a", "str-a");

		assertThat(map).hasSize(3);
		assertThat(map.get(1)).isEqualTo("int-one");
		assertThat(map.get("1")).isEqualTo("str-one");
		assertThat(map.get("a")).isEqualTo("str-a");
	}

	@Test
	public void treeMap_nullKey_notThrow() {
		TreeMap<Object, String> map = new TreeMap<>(new KeyComparator());
		map.put(null, "null-value");
		map.put("a", "a-value");

		assertThat(map).hasSize(2);
		assertThat(map.get(null)).isEqualTo("null-value");
	}

	// ========== MapSerializer._orderEntries ==========

	@Test
	public void orderEntries_allEntriesPreserved() throws Exception {
		MapSerializer serializer = new MapSerializer(null, null, null, false, null, null, null);
		Method orderEntries = MapSerializer.class.getDeclaredMethod("_orderEntries", Map.class);
		orderEntries.setAccessible(true);

		Map<String, String> input = new LinkedHashMap<>();
		input.put("c", "3");
		input.put("a", "1");
		input.put("b", "2");

		@SuppressWarnings("unchecked")
		Map<Object, Object> result = (Map<Object, Object>) orderEntries.invoke(serializer, input);

		assertThat(result).hasSize(3);
		assertThat(result).containsEntry("a", "1");
		assertThat(result).containsEntry("b", "2");
		assertThat(result).containsEntry("c", "3");
	}

	@Test
	public void orderEntries_sortedByKey() throws Exception {
		MapSerializer serializer = new MapSerializer(null, null, null, false, null, null, null);
		Method orderEntries = MapSerializer.class.getDeclaredMethod("_orderEntries", Map.class);
		orderEntries.setAccessible(true);

		Map<String, String> input = new LinkedHashMap<>();
		input.put("c", "3");
		input.put("a", "1");
		input.put("b", "2");

		@SuppressWarnings("unchecked")
		Map<Object, Object> result = (Map<Object, Object>) orderEntries.invoke(serializer, input);

		// TreeMap 迭代序即排序序
		assertThat(result.keySet()).containsExactly("a", "b", "c");
	}

	@Test
	public void orderEntries_sortedMapReturnedAsIs() throws Exception {
		MapSerializer serializer = new MapSerializer(null, null, null, false, null, null, null);
		Method orderEntries = MapSerializer.class.getDeclaredMethod("_orderEntries", Map.class);
		orderEntries.setAccessible(true);

		TreeMap<String, String> input = new TreeMap<>();
		input.put("b", "2");
		input.put("a", "1");

		@SuppressWarnings("unchecked")
		Map<Object, Object> result = (Map<Object, Object>) orderEntries.invoke(serializer, input);

		assertThat(result).isSameAs(input);
	}

	@Test
	public void orderEntries_mixedTypeKeys_noEntryLost() throws Exception {
		MapSerializer serializer = new MapSerializer(null, null, null, false, null, null, null);
		Method orderEntries = MapSerializer.class.getDeclaredMethod("_orderEntries", Map.class);
		orderEntries.setAccessible(true);

		Map<Object, String> input = new HashMap<>();
		input.put(1, "int-one");
		input.put("1", "str-one");
		input.put("a", "str-a");

		@SuppressWarnings("unchecked")
		Map<Object, Object> result = (Map<Object, Object>) orderEntries.invoke(serializer, input);

		assertThat(result).hasSize(3);
		assertThat(result).containsEntry(1, "int-one");
		assertThat(result).containsEntry("1", "str-one");
		assertThat(result).containsEntry("a", "str-a");
	}

	@Test
	public void orderEntries_emptyMap() throws Exception {
		MapSerializer serializer = new MapSerializer(null, null, null, false, null, null, null);
		Method orderEntries = MapSerializer.class.getDeclaredMethod("_orderEntries", Map.class);
		orderEntries.setAccessible(true);

		@SuppressWarnings("unchecked")
		Map<Object, Object> result = (Map<Object, Object>) orderEntries.invoke(serializer, new HashMap<>());

		assertThat(result).isEmpty();
	}
}
