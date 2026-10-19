package com.awesomecopilot.search8x;

import com.awesomecopilot.json.jackson.JacksonUtils;
import com.awesomecopilot.search8x.pojo.GoodsNamingFixture;
import com.awesomecopilot.search8x.support.MappingSupport;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MappingSupport 推导 ES 字段名时必须与 Jackson 写进文档的字段名一致:
 * @Field 显式名优先, 未写名字时取 @JsonProperty 的序列化名, 两者都没有才取 Java 字段名
 */
public class MappingFieldNameTest {

	@SuppressWarnings("unchecked")
	private Map<String, Object> properties() {
		Map<String, Object> mapping = MappingSupport.extractIndexMapping(GoodsNamingFixture.class);
		assertThat(mapping).isNotNull();
		return (Map<String, Object>) mapping.get("properties");
	}

	private Map<String, Object> documentJson() {
		GoodsNamingFixture fixture = new GoodsNamingFixture();
		fixture.setId("G1");
		fixture.setGoodsName("美的空调");
		fixture.setCategory("家电");
		fixture.setBrandCode("Midea");
		fixture.setPrice(2699.0);
		return JacksonUtils.toMap(JacksonUtils.toJson(fixture));
	}

	@Test
	public void testFieldWithoutNameUsesJsonPropertyNameFromDocument() {
		Map<String, Object> properties = properties();
		assertThat(properties).containsKey("goods_name");
		// 用 Java 驼峰名建字段等于建了一个永远没有数据的字段
		assertThat(properties).doesNotContainKey("goodsName");
	}

	@Test
	public void testFieldWithoutNameUsesJsonPropertyNameForRenamedField() {
		Map<String, Object> properties = properties();
		assertThat(properties).containsKey("category_code");
		assertThat(properties).doesNotContainKey("category");
	}

	@Test
	public void testExplicitFieldNameTakesPriorityOverJsonProperty() {
		Map<String, Object> properties = properties();
		assertThat(properties).containsKey("explicit_brand");
		assertThat(properties).doesNotContainKey("brandCode");
		assertThat(properties).doesNotContainKey("brand_code");
	}

	@Test
	public void testFieldWithoutJsonPropertyFallsBackToJavaFieldName() {
		assertThat(properties()).containsKey("price");
	}

	@Test
	public void testEveryMappedFieldNameExistsInWrittenDocument() {
		Map<String, Object> properties = properties();
		Map<String, Object> document = documentJson();
		// 除 @Field 显式改名的 explicit_brand 之外, mapping 里每个字段名都必须在文档 JSON 里真实出现,
		// 否则该字段建了也没数据, 查询与聚合命中 0 条
		for (String mappedName : properties.keySet()) {
			if ("explicit_brand".equals(mappedName)) {
				assertThat(document).doesNotContainKey(mappedName);
				continue;
			}
			assertThat(document)
					.as("mapping 字段 %s 在写入文档中不存在, 两套命名体系没对上", mappedName)
					.containsKey(mappedName);
		}
	}

	@Test
	public void testFieldDefinitionTypeFollowsAnnotation() {
		Map<String, Object> properties = properties();
		Map<String, Object> goodsName = (Map<String, Object>) properties.get("goods_name");
		assertThat(goodsName).isNotNull();
		assertThat(goodsName.get("type")).isEqualTo("text");
		Map<String, Object> price = (Map<String, Object>) properties.get("price");
		assertThat(price.get("type")).isEqualTo("double");
	}
}
