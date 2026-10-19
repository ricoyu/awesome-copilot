package com.awesomecopilot.search8x;

import co.elastic.clients.elasticsearch._types.mapping.Property;
import co.elastic.clients.elasticsearch._types.mapping.TypeMapping;
import com.awesomecopilot.search8x.builder.admin.ElasticIndexBuilder;
import com.awesomecopilot.search8x.pojo.NestedTreeFixture;
import com.awesomecopilot.search8x.support.MappingSupport;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 注解推导 mapping 时, object/nested 的子字段必须一起进到 properties 里,
 * 否则建出来的索引只有外层字段名, 子对象的内容全部落进 dynamic 之外, 查不到也不报错
 */
public class MappingSubFieldTest {

	@SuppressWarnings("unchecked")
	private Map<String, Object> propertiesOf(Map<String, Object> mapping) {
		return (Map<String, Object>) mapping.get("properties");
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> child(Map<String, Object> node, String key) {
		return (Map<String, Object>) node.get(key);
	}

	@Test
	public void testObjectFieldCarriesSubProperties() {
		Map<String, Object> mapping = MappingSupport.extractIndexMapping(NestedTreeFixture.class);
		Map<String, Object> brand = child(propertiesOf(mapping), "brand");

		assertThat(brand).isNotNull();
		assertThat(String.valueOf(brand.get("type"))).isEqualTo("object");
		Map<String, Object> sub = child(brand, "properties");
		assertThat(sub).isNotNull();
		assertThat(sub).containsKeys("brandId", "brandName");
	}

	@Test
	public void testNestedCollectionCarriesSubProperties() {
		Map<String, Object> mapping = MappingSupport.extractIndexMapping(NestedTreeFixture.class);
		// @JsonProperty("sku") 决定 ES 里的字段名
		Map<String, Object> sku = child(propertiesOf(mapping), "sku");

		assertThat(sku).isNotNull();
		assertThat(String.valueOf(sku.get("type"))).isEqualTo("nested");
		Map<String, Object> sub = child(sku, "properties");
		assertThat(sub).isNotNull();
		// 子字段自己的 @Field 显式名与 Jackson 名同样生效
		assertThat(sub).containsKeys("sku_id", "skuPrice");
	}

	@Test
	public void testSelfReferenceStopsRecursing() {
		Map<String, Object> mapping = MappingSupport.extractIndexMapping(NestedTreeFixture.class);
		Map<String, Object> parent = child(propertiesOf(mapping), "parent");

		assertThat(parent).isNotNull();
		Map<String, Object> sub = child(parent, "properties");
		// 同一个类型已经展开过一层, 再往里就是无限递归, 必须停
		assertThat(sub == null || sub.isEmpty()).isTrue();
	}

	@Test
	public void testAnnotationDerivedMappingProducesRealNestedProperty() {
		Map<String, Object> mapping = MappingSupport.extractIndexMapping(NestedTreeFixture.class);
		TypeMapping typeMapping = ElasticIndexBuilder.buildTypeMapping(mapping);

		Property sku = typeMapping.properties().get("sku");
		assertThat(sku).isNotNull();
		assertThat(sku.isNested()).isTrue();
		assertThat(sku.nested().properties()).containsKeys("sku_id", "skuPrice");

		Property brand = typeMapping.properties().get("brand");
		assertThat(brand.isObject()).isTrue();
		assertThat(brand.object().properties()).containsKey("brandName");
	}
}
