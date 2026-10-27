package com.awesomecopilot.search8x.vo;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * ES 原生 composite 聚合的一页结果:
 * rows 是本页的桶行(每行含各源字段值、doc_count 与平铺的子聚合),
 * afterKey 是续页凭据 —— 下一次请求把它传给 after 参数即可接着往下翻。
 * afterKey 为 null/空表示已经取完(ES 在最后一页不带 after_key)。
 */
public class CompositeResult {

	private final List<Map<String, Object>> rows;
	private final Map<String, Object> afterKey;

	public CompositeResult(List<Map<String, Object>> rows, Map<String, Object> afterKey) {
		this.rows = rows != null ? rows : Collections.emptyList();
		this.afterKey = afterKey;
	}

	public List<Map<String, Object>> getRows() {
		return rows;
	}

	public Map<String, Object> getAfterKey() {
		return afterKey;
	}

	/** 是否还有下一页: ES 只在还有后续桶时返回 after_key */
	public boolean hasNextPage() {
		return afterKey != null && !afterKey.isEmpty();
	}

	@Override
	public String toString() {
		return "CompositeResult{rows=" + rows.size() + ", afterKey=" + afterKey + "}";
	}
}