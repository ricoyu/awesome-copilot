package com.awesomecopilot.json.jackson.serializer;

import java.util.Comparator;

/**
 * Map 序列化时按 key 排序的比较器。
 * <p>
 * 支持混合类型 key（如 {@code Map<Object,Object>} 同时含 String 和 Integer）：
 * 先按类名排序（同类 key 聚在一起），再按 toString 排序（同类内字母/数字序）。
 * 避免纯 toString 比较时不同类同 toString（如 {@code 1} 和 {@code "1"}）被 TreeMap
 * 视为相等而静默丢条目。
 */
public class KeyComparator implements Comparator<Object> {

	@Override
	public int compare(Object a, Object b) {
		if (a == null && b == null) {
			return 0;
		}
		if (a == null) {
			return 1;
		}
		if (b == null) {
			return -1;
		}
		int cmp = a.getClass().getName().compareTo(b.getClass().getName());
		if (cmp != 0) {
			return cmp;
		}
		return a.toString().compareTo(b.toString());
	}
}
