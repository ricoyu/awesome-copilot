package com.awesomecopilot.search8x.builder.admin;

import co.elastic.clients.elasticsearch._types.mapping.Property;
import co.elastic.clients.elasticsearch._types.mapping.PropertyBase;
import java.util.Arrays;
import java.util.List;
import co.elastic.clients.elasticsearch._types.mapping.TypeMapping;
import co.elastic.clients.elasticsearch._types.mapping.DynamicMapping;
import co.elastic.clients.elasticsearch.indices.CreateIndexRequest;
import co.elastic.clients.elasticsearch.indices.CreateIndexResponse;
import co.elastic.clients.elasticsearch.indices.IndexSettings;
import co.elastic.clients.json.JsonData;
import com.awesomecopilot.search8x.ElasticUtils;
import com.awesomecopilot.search8x.enums.Dynamic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import com.awesomecopilot.search8x.exception.ElasticsearchOperationException;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * <p>
 * Copyright: (C), 2021-01-03 14:41
 * <p>
 * <p>
 * Company: Information & Data Security Solutions Co., Ltd.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public final class ElasticIndexBuilder {
	
	private static final Logger log = LoggerFactory.getLogger(ElasticIndexBuilder.class);
	
	private String index;
	
	private AbstractMappingBuilder mappingBuilder;
	
	private ElasticSettingsBuilder settings;
	
	public ElasticIndexBuilder(String index) {
		this.index = index;
	}
	
	/**
	 * 通过MappingBuilder设置Index的Mapping, 默认dynamic为true
	 *
	 * @return IndexBuilder
	 */
	public ElasticIndexMappingBuilder mapping() {
		ElasticIndexMappingBuilder builder = new ElasticIndexMappingBuilder(this, Dynamic.TRUE);
		this.mappingBuilder = builder;
		return builder;
	}
	
	/**
	 * 通过MappingBuilder设置Index的Mapping
	 *
	 * @param dynamic
	 * @return IndexBuilder
	 */
	public ElasticIndexMappingBuilder mapping(Dynamic dynamic) {
		ElasticIndexMappingBuilder builder = new ElasticIndexMappingBuilder(this, dynamic);
		this.mappingBuilder = builder;
		return builder;
	}
	
	/**
	 * 通过MappingBuilder设置Index的Mapping
	 *
	 * @param mappingBuilder
	 * @return IndexBuilder
	 */
	public ElasticIndexBuilder mapping(AbstractMappingBuilder mappingBuilder) {
		this.mappingBuilder = mappingBuilder;
		return this;
	}
	
	/**
	 * 设置Index的Settings
	 *
	 * @param settings
	 * @return IndexBuilder
	 */
	public ElasticIndexBuilder settings(ElasticSettingsBuilder settings) {
		this.settings = settings;
		return this;
	}
	
	/**
	 * 设置Index的主分片数
	 *
	 * @return IndexBuilder
	 */
	public ElasticIndexSettingsBuilder settings() {
		ElasticIndexSettingsBuilder elasticSettingsBuilder = new ElasticIndexSettingsBuilder(this);
		elasticSettingsBuilder.numberOfShards(1);
		return elasticSettingsBuilder;
	}
	
	/**
	 * 创建index
	 *
	 * @return
	 */
	public boolean create() {
		try {
			CreateIndexRequest.Builder reqBuilder = new CreateIndexRequest.Builder();
			reqBuilder.index(index);
			
			if (mappingBuilder != null) {
				Map<String, Object> mappingMap = mappingBuilder.build();
				TypeMapping typeMapping = buildTypeMapping(mappingMap);
				reqBuilder.mappings(typeMapping);
			}
			
			if (settings != null) {
				Map<String, Object> settingsMap = settings.build();
				IndexSettings indexSettings = buildIndexSettings(settingsMap);
				reqBuilder.settings(indexSettings);
			}
			
			CreateIndexRequest request = reqBuilder.build();
			CreateIndexResponse response = ElasticUtils.QUERY_CLIENT.indices().create(request);
			return response.acknowledged();
		} catch (IOException | ElasticsearchException e) {
			throw new ElasticsearchOperationException("Failed to create index: " + index, e);
		}
	}
	
	@SuppressWarnings("unchecked")
	public static TypeMapping buildTypeMapping(Map<String, Object> mappingMap) {
		return TypeMapping.of(b -> {
			if (mappingMap == null) {
				return b;
			}
			// dynamic 未声明时不下发该设置, 交给 Elasticsearch 用自身默认值(true)
			Object dynamicValue = mappingMap.get("dynamic");
			if (dynamicValue != null) {
				String dynamic = String.valueOf(dynamicValue);
				if ("true".equals(dynamic)) {
					b.dynamic(DynamicMapping.True);
				} else if ("false".equals(dynamic)) {
					b.dynamic(DynamicMapping.False);
				} else if ("strict".equals(dynamic)) {
					b.dynamic(DynamicMapping.Strict);
				} else {
					throw new IllegalArgumentException("Unrecognized dynamic value [" + dynamic + "], expected one of true/false/strict");
				}
			}
			
			Map<String, Object> source = (Map<String, Object>) mappingMap.get("_source");
			if (source != null && Boolean.FALSE.equals(source.get("enabled"))) {
				b.source(s -> s.enabled(false));
			}
			
			Map<String, Object> propsMap = (Map<String, Object>) mappingMap.get("properties");
			if (propsMap != null) {
				for (Map.Entry<String, Object> entry : propsMap.entrySet()) {
					Map<String, Object> fieldMapping = (Map<String, Object>) entry.getValue();
					b.properties(entry.getKey(), buildProperty(fieldMapping));
				}
			}
			return b;
		});
	}
	
	/**
	 * mapping 定义里支持的字段类型, 与 Elasticsearch 的 type 名称一致
	 */
	private static final List<String> SUPPORTED_MAPPING_TYPES = Arrays.asList(
			"text", "keyword", "long", "integer", "float", "double", "date", "boolean",
			"object", "nested", "ip", "geo_point", "binary", "join", "completion", "search_as_you_type");
	
	/**
	 * 把注解/模板推导出的 mapping 定义转成客户端的字段类型对象
	 */
	@SuppressWarnings("unchecked")
	public static Property buildProperty(Map<String, Object> fieldMapping) {
		String type = (String) fieldMapping.get("type");
		if (type == null) {
			// 没写 type 的字段定义就是对象结构(注解推导路径下 object/nested 的子字段是这个形态),
			// 以前在这里兜底成 keyword, 会把整棵子字段变成一个字符串字段
			type = "object";
		}
		switch (type) {
			case "text":
				return Property.of(p -> p.text(t -> {
					if (fieldMapping.containsKey("analyzer")) {
						t.analyzer(fieldMapping.get("analyzer").toString());
					}
					if (fieldMapping.containsKey("search_analyzer")) {
						t.searchAnalyzer(fieldMapping.get("search_analyzer").toString());
					}
					if (fieldMapping.containsKey("copy_to")) {
						t.copyTo(Collections.singletonList(fieldMapping.get("copy_to").toString()));
					}
					if (Boolean.TRUE.equals(fieldMapping.get("eager_global_ordinals"))) {
						t.eagerGlobalOrdinals(true);
					}
					if (Boolean.FALSE.equals(fieldMapping.get("index"))) {
						t.index(false);
					}
					if (Boolean.TRUE.equals(fieldMapping.get("store"))) {
						t.store(true);
					}
					applySubFields(t, fieldMapping);
					return t;
				}));
			case "keyword":
				return Property.of(p -> p.keyword(k -> {
					if (fieldMapping.containsKey("null_value")) {
						k.nullValue(fieldMapping.get("null_value").toString());
					}
					if (Boolean.TRUE.equals(fieldMapping.get("eager_global_ordinals"))) {
						k.eagerGlobalOrdinals(true);
					}
					if (Boolean.FALSE.equals(fieldMapping.get("index"))) {
						k.index(false);
					}
					if (fieldMapping.containsKey("copy_to")) {
						k.copyTo(Collections.singletonList(fieldMapping.get("copy_to").toString()));
					}
					if (Boolean.TRUE.equals(fieldMapping.get("store"))) {
						k.store(true);
					}
					applySubFields(k, fieldMapping);
					return k;
				}));
			case "long":
				return Property.of(p -> p.long_(l -> {
					if (fieldMapping.containsKey("null_value")) {
						l.nullValue(Long.parseLong(fieldMapping.get("null_value").toString()));
					}
					if (Boolean.FALSE.equals(fieldMapping.get("index"))){
						l.index(false);
					}
					if (Boolean.TRUE.equals(fieldMapping.get("store"))) {
						l.store(true);
					}
					applySubFields(l, fieldMapping);
					return l;
				}));
			case "integer":
				return Property.of(p -> p.integer(i -> {
					if (fieldMapping.containsKey("null_value")) {
						i.nullValue(Integer.parseInt(fieldMapping.get("null_value").toString()));
					}
					if (Boolean.FALSE.equals(fieldMapping.get("index"))) {
						i.index(false);
					}
					if (Boolean.TRUE.equals(fieldMapping.get("store"))) {
						i.store(true);
					}
					applySubFields(i, fieldMapping);
					return i;
				}));
			case "double":
				return Property.of(p -> p.double_(d -> {
					if (fieldMapping.containsKey("null_value")) {
						d.nullValue(Double.parseDouble(fieldMapping.get("null_value").toString()));
					}
					if (Boolean.FALSE.equals(fieldMapping.get("index"))) {
						d.index(false);
					}
					if (Boolean.TRUE.equals(fieldMapping.get("store"))) {
						d.store(true);
					}
					applySubFields(d, fieldMapping);
					return d;
				}));
			case "float":
				return Property.of(p -> p.float_(f -> {
					if (fieldMapping.containsKey("null_value")) {
						f.nullValue(Float.parseFloat(fieldMapping.get("null_value").toString()));
					}
					if (Boolean.FALSE.equals(fieldMapping.get("index"))) {
						f.index(false);
					}
					if (Boolean.TRUE.equals(fieldMapping.get("store"))) {
						f.store(true);
					}
					applySubFields(f, fieldMapping);
					return f;
				}));
			case "date":
				return Property.of(p -> p.date(dd -> {
					if (fieldMapping.containsKey("format")) {
						dd.format(fieldMapping.get("format").toString());
					}
					if (Boolean.FALSE.equals(fieldMapping.get("index"))) {
						dd.index(false);
					}
					if (Boolean.TRUE.equals(fieldMapping.get("store"))) {
						dd.store(true);
					}
					applySubFields(dd, fieldMapping);
					return dd;
				}));
			case "boolean":
				return Property.of(p -> p.boolean_(b -> {
					if (Boolean.FALSE.equals(fieldMapping.get("index"))) {
						b.index(false);
					}
					if (Boolean.TRUE.equals(fieldMapping.get("store"))) {
						b.store(true);
					}
					applySubFields(b, fieldMapping);
					return b;
				}));
			case "object":
				return Property.of(p -> p.object(o -> {
					if (fieldMapping.containsKey("enabled")) {
						o.enabled(Boolean.TRUE.equals(fieldMapping.get("enabled")));
					}
					applySubFields(o, fieldMapping);
					return o;
				}));
			case "nested":
				return Property.of(p -> p.nested(n -> {
					if (fieldMapping.containsKey("enabled")) {
						n.enabled(Boolean.TRUE.equals(fieldMapping.get("enabled")));
					}
					if (Boolean.TRUE.equals(fieldMapping.get("include_in_parent"))) {
						n.includeInParent(true);
					}
					applySubFields(n, fieldMapping);
					return n;
				}));
			case "ip":
				return Property.of(p -> p.ip(i -> {
					if (Boolean.FALSE.equals(fieldMapping.get("index"))) {
						i.index(false);
					}
					if (Boolean.TRUE.equals(fieldMapping.get("store"))) {
						i.store(true);
					}
					applySubFields(i, fieldMapping);
					return i;
				}));
			case "geo_point":
				return Property.of(p -> p.geoPoint(g -> {
					if (Boolean.TRUE.equals(fieldMapping.get("ignore_malformed"))) {
						g.ignoreMalformed(true);
					}
					applySubFields(g, fieldMapping);
					return g;
				}));
			case "completion":
				return Property.of(p -> p.completion(c -> {
					if (fieldMapping.containsKey("analyzer")) {
						c.analyzer(fieldMapping.get("analyzer").toString());
					}
					if (fieldMapping.containsKey("search_analyzer")) {
						c.searchAnalyzer(fieldMapping.get("search_analyzer").toString());
					}
					if (fieldMapping.containsKey("max_input_length")) {
						c.maxInputLength(Integer.parseInt(fieldMapping.get("max_input_length").toString()));
					}
					return c;
				}));
			case "search_as_you_type":
				return Property.of(p -> p.searchAsYouType(s -> {
					if (fieldMapping.containsKey("analyzer")) {
						s.analyzer(fieldMapping.get("analyzer").toString());
					}
					if (fieldMapping.containsKey("search_analyzer")) {
						s.searchAnalyzer(fieldMapping.get("search_analyzer").toString());
					}
					if (fieldMapping.containsKey("max_shingle_size")) {
						s.maxShingleSize(Integer.parseInt(fieldMapping.get("max_shingle_size").toString()));
					}
					if (Boolean.FALSE.equals(fieldMapping.get("index"))) {
						s.index(false);
					}
					applySubFields(s, fieldMapping);
					return s;
				}));
			case "binary":
				return Property.of(p -> p.binary(b -> b));
			case "join":
				Object relationsDef = fieldMapping.get("relations");
				if (!(relationsDef instanceof Map)) {
					throw new IllegalArgumentException("join field requires [relations], current mapping is " + fieldMapping);
				}
				Map<String, List<String>> relations = (Map<String, List<String>>) relationsDef;
				return Property.of(p -> p.join(j -> j.relations(relations)));
			default:
				throw new IllegalArgumentException("Unsupported mapping type [" + type + "], supported types " + SUPPORTED_MAPPING_TYPES);
		}
	}
	
	/**
	 * 递归带上子字段(properties)与多字段(fields)。参数收 PropertyBase 的公共父类型,
	 * 因为每种字段类型都从它继承这两个设置
	 */
	@SuppressWarnings("unchecked")
	private static void applySubFields(PropertyBase.AbstractBuilder<?> builder, Map<String, Object> fieldMapping) {
		Map<String, Object> properties = (Map<String, Object>) fieldMapping.get("properties");
		if (properties != null) {
			for (Map.Entry<String, Object> entry : properties.entrySet()) {
				builder.properties(entry.getKey(), buildProperty((Map<String, Object>) entry.getValue()));
			}
		}
		Map<String, Object> fields = (Map<String, Object>) fieldMapping.get("fields");
		if (fields != null) {
			for (Map.Entry<String, Object> entry : fields.entrySet()) {
				builder.fields(entry.getKey(), buildProperty((Map<String, Object>) entry.getValue()));
			}
		}
	}
	
	static IndexSettings buildIndexSettings(Map<String, Object> settingsMap) {
		return IndexSettings.of(b -> {
			if (settingsMap != null) {
				if (settingsMap.containsKey("number_of_shards")) {
					b.numberOfShards(String.valueOf(settingsMap.get("number_of_shards")));
				}
				if (settingsMap.containsKey("number_of_replicas")) {
					b.numberOfReplicas(String.valueOf(settingsMap.get("number_of_replicas")));
				}
				if (settingsMap.containsKey("index.default_pipeline")) {
					b.defaultPipeline(settingsMap.get("index.default_pipeline").toString());
				}
				if (Boolean.TRUE.equals(settingsMap.get("index.blocks.write"))) {
					b.blocks(bl -> bl.write(true));
				}
				// routing allocation require settings
				Map<String, JsonData> otherSettings = new HashMap<>();
				for (Map.Entry<String, Object> entry : settingsMap.entrySet()) {
					if (entry.getKey().startsWith("index.routing.allocation.require.")) {
						otherSettings.put(entry.getKey(), JsonData.of(entry.getValue().toString()));
					}
				}
				if (!otherSettings.isEmpty()) {
					b.otherSettings(otherSettings);
				}
			}
			return b;
		});
	}
}
