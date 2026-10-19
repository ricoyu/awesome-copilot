package com.awesomecopilot.search8x.builder.admin;

import co.elastic.clients.elasticsearch._types.mapping.DynamicMapping;
import co.elastic.clients.elasticsearch._types.mapping.TypeMapping;
import com.awesomecopilot.search8x.annotation.Index;
import com.awesomecopilot.search8x.enums.Dynamic;
import com.awesomecopilot.search8x.pojo.GoodsNamingFixture;
import com.awesomecopilot.search8x.support.MappingSupport;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * dynamic 语义测试: 注解默认值与 mapping 转换器都要跟随 ES 默认(dynamic=true),
 * 只有调用方显式声明 false/strict 时才写入该值; 转换器在 dynamic 键缺失时不得写入 false
 */
public class IndexDynamicMappingTest {

	private Map<String, Object> propertiesOnly() {
		Map<String, Object> field = new HashMap<>();
		field.put("type", "keyword");
		Map<String, Object> properties = new HashMap<>();
		properties.put("goods_name", field);
		Map<String, Object> mappingMap = new HashMap<>();
		mappingMap.put("properties", properties);
		return mappingMap;
	}

	@Test
	public void testIndexAnnotationDefaultDynamicIsTrue() {
		assertThat(GoodsNamingFixture.class.getAnnotation(Index.class).dynamic()).isEqualTo(Dynamic.TRUE);
	}

	@Test
	public void testExtractIndexMappingCarriesDynamicTrue() {
		Map<String, Object> mapping = MappingSupport.extractIndexMapping(GoodsNamingFixture.class);
		assertThat(mapping).isNotNull();
		assertThat(mapping.get("dynamic")).isEqualTo("true");
	}

	@Test
	public void testBuildTypeMappingLeavesDynamicUnsetWhenKeyMissing() {
		TypeMapping typeMapping = ElasticIndexBuilder.buildTypeMapping(propertiesOnly());
		// 键缺失时不下发 dynamic, 由 ES 用自身默认值(true); 写死 false 会让新字段不进索引且不报错
		assertThat(typeMapping.dynamic()).isNull();
	}

	@Test
	public void testBuildTypeMappingKeepsExplicitTrueValue() {
		Map<String, Object> mappingMap = propertiesOnly();
		mappingMap.put("dynamic", "true");
		assertThat(ElasticIndexBuilder.buildTypeMapping(mappingMap).dynamic()).isEqualTo(DynamicMapping.True);
	}

	@Test
	public void testBuildTypeMappingKeepsExplicitFalseValue() {
		Map<String, Object> mappingMap = propertiesOnly();
		mappingMap.put("dynamic", "false");
		assertThat(ElasticIndexBuilder.buildTypeMapping(mappingMap).dynamic()).isEqualTo(DynamicMapping.False);
	}

	@Test
	public void testBuildTypeMappingKeepsExplicitStrictValue() {
		Map<String, Object> mappingMap = propertiesOnly();
		mappingMap.put("dynamic", "strict");
		assertThat(ElasticIndexBuilder.buildTypeMapping(mappingMap).dynamic()).isEqualTo(DynamicMapping.Strict);
	}

	@Test
	public void testBuildTypeMappingRejectsUnrecognizedDynamicValue() {
		Map<String, Object> mappingMap = propertiesOnly();
		mappingMap.put("dynamic", "y");
		assertThatThrownBy(() -> ElasticIndexBuilder.buildTypeMapping(mappingMap))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("y");
	}
}
