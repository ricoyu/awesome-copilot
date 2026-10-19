package com.awesomecopilot.search8x.builder.admin;

import co.elastic.clients.elasticsearch._types.mapping.Property;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * mapping 的 type 定义必须落到 Elasticsearch 对应的字段类型上:
 * 已声明但没实现的类型要补上, 认不出来的类型要报错, 不能一律降级成 keyword;
 * object/nested 的子字段与多字段(fields)要一起带过去; 转换逻辑只留一份实现
 */
public class BuildPropertyTypeSupportTest {

	private Map<String, Object> typeOnly(String type) {
		Map<String, Object> def = new LinkedHashMap<>();
		def.put("type", type);
		return def;
	}

	private Map<String, Object> child(String name, Map<String, Object> childDef) {
		Map<String, Object> children = new LinkedHashMap<>();
		children.put(name, childDef);
		return children;
	}

	@Test
	public void testCompletionTypeMapsToCompletionProperty() {
		Property property = ElasticIndexBuilder.buildProperty(typeOnly("completion"));
		assertThat(property.isCompletion()).isTrue();
	}

	@Test
	public void testSearchAsYouTypeMapsToItsOwnProperty() {
		Property property = ElasticIndexBuilder.buildProperty(typeOnly("search_as_you_type"));
		assertThat(property.isSearchAsYouType()).isTrue();
	}

	@Test
	public void testBinaryTypeMapsToBinaryProperty() {
		Property property = ElasticIndexBuilder.buildProperty(typeOnly("binary"));
		assertThat(property.isBinary()).isTrue();
	}

	@Test
	public void testJoinTypeMapsToJoinProperty() {
		Map<String, Object> def = typeOnly("join");
		Map<String, List<String>> relations = new LinkedHashMap<>();
		relations.put("question", Arrays.asList("answer"));
		def.put("relations", relations);

		Property property = ElasticIndexBuilder.buildProperty(def);
		assertThat(property.isJoin()).isTrue();
		assertThat(property.join().relations()).containsKey("question");
	}

	@Test
	public void testIpAndGeoPointStillKeepTheirTypes() {
		assertThat(ElasticIndexBuilder.buildProperty(typeOnly("ip")).isIp()).isTrue();
		assertThat(ElasticIndexBuilder.buildProperty(typeOnly("geo_point")).isGeoPoint()).isTrue();
	}

	@Test
	public void testUnknownTypeIsRejectedInsteadOfSilentlyKeyword() {
		assertThatThrownBy(() -> ElasticIndexBuilder.buildProperty(typeOnly("mystery")))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("mystery");
	}

	@Test
	public void testMissingTypeWithSubFieldsIsObjectNotKeyword() {
		Map<String, Object> def = new LinkedHashMap<>();
		def.put("properties", child("inner", typeOnly("keyword")));

		Property property = ElasticIndexBuilder.buildProperty(def);
		assertThat(property.isObject()).isTrue();
		assertThat(property.object().properties()).containsKey("inner");
	}

	@Test
	public void testMissingTypeWithoutSubFieldsIsObject() {
		Property property = ElasticIndexBuilder.buildProperty(new LinkedHashMap<>());
		assertThat(property.isObject()).isTrue();
	}

	@Test
	public void testNestedKeepsSubProperties() {
		Map<String, Object> def = typeOnly("nested");
		def.put("properties", child("sku_id", typeOnly("keyword")));

		Property property = ElasticIndexBuilder.buildProperty(def);
		assertThat(property.isNested()).isTrue();
		assertThat(property.nested().properties()).containsKey("sku_id");
	}

	@Test
	public void testMultiFieldsAreCarriedOver() {
		Map<String, Object> def = typeOnly("text");
		def.put("fields", child("keyword", typeOnly("keyword")));

		Property property = ElasticIndexBuilder.buildProperty(def);
		assertThat(property.isText()).isTrue();
		assertThat(property.text().fields()).containsKey("keyword");
	}

	@Test
	public void testNestedSubFieldKeepsItsOwnOptions() {
		Map<String, Object> skuPrice = typeOnly("double");
		Map<String, Object> nestedDef = typeOnly("nested");
		nestedDef.put("properties", child("sku_price", skuPrice));

		Property property = ElasticIndexBuilder.buildProperty(nestedDef);
		Property child = property.nested().properties().get("sku_price");
		assertThat(child.isDouble()).isTrue();
	}

	@Test
	public void testNoSecondCopyOfTheConversionLogic() throws Exception {
		// 同一套 type->Property 的转换此前有 Admin 与 ElasticIndexBuilder 两份已漂移的副本
		assertThat(hasDeclared("com.awesomecopilot.search8x.ElasticUtils$Admin", "buildProperty")).isFalse();
		assertThat(hasDeclared("com.awesomecopilot.search8x.ElasticUtils$Admin", "buildTypeMapping")).isFalse();
		assertThat(hasDeclared("com.awesomecopilot.search8x.builder.admin.ElasticIndexTemplateBuilder", "buildProperty")).isFalse();
	}

	private boolean hasDeclared(String className, String methodName) throws Exception {
		Class<?> clazz = Class.forName(className);
		for (java.lang.reflect.Method method : clazz.getDeclaredMethods()) {
			if (method.getName().equals(methodName)) {
				return true;
			}
		}
		return false;
	}
}
