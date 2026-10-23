package com.awesomecopilot.search8x.support;

import com.awesomecopilot.search8x.enums.ContextType;
import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Elasticsearch 的 Context Suggester 需要在Mapping中加入Context信息
 * <p>
 * Copyright: (C), 2021-02-15 10:17
 * <p>
 * <p>
 * Company: Information & Data Security Solutions Co., Ltd.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
@Data
public class FieldContext {
	
	private ContextType type;
	
	private String name;
	
	/**
	 * Geo context 专用: 指定从哪个字段获取地理坐标, 例如 "location.pin"
	 */
	private String path;
	
	/**
	 * Geo context 专用: 精度, 例如 "1km", "10m"
	 */
	private String precision;
	
	public FieldContext(ContextType type, String name) {
		this.type = type;
		this.name = name;
	}
	
	public FieldContext(ContextType type, String name, String path, String precision) {
		this.type = type;
		this.name = name;
		this.path = path;
		this.precision = precision;
	}
	
	/**
	 * 输出 ES mapping 中单个 context 的定义对象, 形如:
	 * <pre>{@code
	 * { "type": "category" }
	 * { "type": "geo", "path": "location.pin", "precision": "1km" }
	 * }</pre>
	 */
	public Map<String, Object> toContextDef() {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("type", type.toString());
		if (path != null) {
			map.put("path", path);
		}
		if (precision != null) {
			map.put("precision", precision);
		}
		return map;
	}
}
