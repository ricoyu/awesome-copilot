package com.awesomecopilot.search8x.pojo;

import com.awesomecopilot.search8x.annotation.DocId;
import com.awesomecopilot.search8x.annotation.Index;
import com.awesomecopilot.search8x.annotation.Field;
import com.awesomecopilot.search8x.enums.FieldType;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 带 object/nested 子对象结构的实体, 用于检查注解推导是否把子字段一起生成 mapping
 */
@Data
@Index("nested_tree_fixture")
public class NestedTreeFixture {

	@DocId
	private String id;

	@Field(type = FieldType.KEYWORD)
	private String goodsId;

	/** 普通 object: 子字段应出现在 brand.properties 下 */
	@Field(type = FieldType.OBJECT)
	@JsonProperty("brand")
	private BrandNode brand;

	/** nested 集合: 子字段应出现在 sku.properties 下 */
	@Field(type = FieldType.NESTED)
	@JsonProperty("sku")
	private List<SkuNode> skuList;

	/** 自引用: 递归要有停止条件, 不能无限展开 */
	@Field(type = FieldType.OBJECT)
	private NestedTreeFixture parent;

	@Data
	public static class BrandNode {
		@Field(type = FieldType.KEYWORD)
		private String brandId;

		@Field(type = FieldType.TEXT)
		private String brandName;
	}

	@Data
	public static class SkuNode {
		@Field(value = "sku_id", type = FieldType.KEYWORD)
		private String skuId;

		@Field(type = FieldType.DOUBLE)
		private Double skuPrice;
	}
}
