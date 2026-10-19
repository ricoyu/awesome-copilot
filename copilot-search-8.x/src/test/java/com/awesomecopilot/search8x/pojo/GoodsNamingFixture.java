package com.awesomecopilot.search8x.pojo;

import com.awesomecopilot.search8x.annotation.DocId;
import com.awesomecopilot.search8x.annotation.Field;
import com.awesomecopilot.search8x.annotation.Index;
import com.awesomecopilot.search8x.enums.FieldType;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * mapping 字段名与文档字段名一致性测试用的夹具:
 * 文档端靠 @JsonProperty 定义蛇形名, 注解端用 @Field 但不写名字
 */
@Data
@Index(value = "goods_naming_fixture", numberOfShards = 1, numberOfReplicas = 0)
public class GoodsNamingFixture {

	@DocId
	private String id;

	/** @Field 未写 value, ES 字段名应与文档里的 goods_name 一致 */
	@Field(type = FieldType.TEXT)
	@JsonProperty("goods_name")
	private String goodsName;

	/** @Field 未写 value, Java 字段名与 @JsonProperty 名不同 */
	@Field(type = FieldType.KEYWORD)
	@JsonProperty("category_code")
	private String category;

	/** @Field 显式写了 value, 优先于 @JsonProperty */
	@Field(value = "explicit_brand", type = FieldType.KEYWORD)
	@JsonProperty("brand_code")
	private String brandCode;

	/** 既没有 @JsonProperty 也不需要显式名, 取 Java 字段名 */
	@Field(type = FieldType.DOUBLE)
	private Double price;
}
