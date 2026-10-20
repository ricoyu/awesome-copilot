package com.awesomecopilot.search8x;

import com.awesomecopilot.json.jackson.JacksonUtils;
import com.awesomecopilot.search8x.builder.agg.sub.SubAggregations;
import com.awesomecopilot.search8x.pojo.GoodsNamingFixture;
import com.awesomecopilot.search8x.pojo.NestedTreeFixture;
import com.awesomecopilot.search8x.vo.ElasticPage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 在真实 Elasticsearch 上验证注解推导与聚合封装的服务端结果(不是只断言生成的 DSL):
 * 建完索引从服务端读回 mapping、写入文档后真正搜索命中、跑聚合看返回的桶
 */
public class ClusterBehaviorVerificationTest {

	private static final Logger log = LoggerFactory.getLogger(ClusterBehaviorVerificationTest.class);

	private static final List<String> createdIndices = new ArrayList<>();

	private static final String AGG_INDEX = "es_agg_order";

	@AfterAll
	public static void cleanUp() {
		for (String index : createdIndices) {
			try {
				ElasticUtils.Admin.deleteIndex(index);
			} catch (Exception e) {
				log.warn("临时索引 {} 删除失败, 需要手工清理: {}", index, e.getMessage());
			}
		}
	}

	private String tempIndex(String prefix) {
		String index = prefix + "_" + System.nanoTime();
		createdIndices.add(index);
		return index;
	}
	/**
	 * 从服务端读某个字段的 mapping 定义。
	 * 整体版 Mappings.getMapping(index) 目前恒返回空 Map(已按缺陷记录), 所以走字段级重载
	 */
	@SuppressWarnings("unchecked")
	private Map<String, Object> serverFieldMapping(String index, String field) {
		Map<String, Map<String, Object>> result = ElasticUtils.Mappings.getMapping(index, field);
		Map<String, Object> byName = result.get(field);
		if (byName == null) {
			return null;
		}
		// 返回结构是 {字段路径: {末级字段名: 属性定义}}
		Object definition = byName.values().stream().findFirst().orElse(null);
		return definition instanceof Map ? (Map<String, Object>) definition : null;
	}

	private boolean flag(Map<String, Object> property, String name) {
		return property != null && Boolean.TRUE.equals(property.get(name));
	}
	private GoodsNamingFixture fixture(String id, String name, String categoryCode) {
		GoodsNamingFixture doc = new GoodsNamingFixture();
		doc.setId(id);
		doc.setGoodsName(name);
		doc.setCategory(categoryCode);
		doc.setBrandCode("B-1");
		doc.setPrice(1999.0);
		return doc;
	}

	@Test
	public void testServerMappingUsesDocumentFieldNames() {
		String index = tempIndex("p0_2_field_name");
		assertThat(ElasticUtils.Admin.createIndex(GoodsNamingFixture.class, index)).isTrue();

		// @JsonProperty 的蛇形名要真的成为索引字段名, Java 字段名不能再出现在 mapping 里
		assertThat(serverFieldMapping(index, "goods_name")).as("goods_name 应进 mapping").isNotNull();
		assertThat(serverFieldMapping(index, "category_code")).as("category_code 应进 mapping").isNotNull();
		assertThat(serverFieldMapping(index, "explicit_brand")).as("@Field 显式名应优先于 @JsonProperty").isNotNull();
		assertThat(serverFieldMapping(index, "price")).as("price 应进 mapping").isNotNull();
		assertThat(serverFieldMapping(index, "goodsName")).as("Java 字段名不该成为索引字段").isNull();
		assertThat(flag(serverFieldMapping(index, "goods_name"), "text")).isTrue();
		assertThat(flag(serverFieldMapping(index, "category_code"), "keyword")).isTrue();
	}
	@Test
	public void testDocumentWrittenByJacksonIsSearchable() {
		String index = tempIndex("p0_2_write_search");
		assertThat(ElasticUtils.Admin.createIndex(GoodsNamingFixture.class, index)).isTrue();

		ElasticUtils.index(index).doc(fixture("n1", "华为Mate70 手机", "phone")).refresh(true).execute();

		List<GoodsNamingFixture> hits = ElasticUtils.Query.termQuery(index)
				.query("category_code", "phone")
				.resultType(GoodsNamingFixture.class)
				.queryForList();
		log.info("term 命中 {} 条", hits.size());
		assertThat(hits).hasSize(1);
		assertThat(hits.get(0).getGoodsName()).isEqualTo("华为Mate70 手机");
	}

	@Test
	public void testNewFieldIsIndexedAndSearchableByDefault() {
		String index = tempIndex("p0_3_dynamic");
		assertThat(ElasticUtils.Admin.createIndex(GoodsNamingFixture.class, index)).isTrue();

		Map<String, Object> doc = new LinkedHashMap<>();
		doc.put("goods_name", "新字段探针");
		doc.put("category_code", "probe");
		doc.put("extra_note", "dynamic_probe_value");
		ElasticUtils.index(index).doc(doc).refresh(true).execute();

		List<Object> hits = ElasticUtils.Query.termQuery(index)
				.query("extra_note", "dynamic_probe_value")
				.queryForList();
		assertThat(hits).as("dynamic 默认 true 时新增字段应可搜索").hasSize(1);
		// 建索引时 mapping 里没有 extra_note, 服务端自动建出该字段才算 dynamic 真的生效
		assertThat(serverFieldMapping(index, "extra_note")).as("dynamic 应把新字段带进 mapping").isNotNull();
	}
	@Test
	public void testNestedSubPropertiesExistOnServer() {
		String index = tempIndex("p0_4_nested");
		assertThat(ElasticUtils.Admin.createIndex(NestedTreeFixture.class, index)).isTrue();

		// 子字段要真的进 nested 的 properties, 不能只留一个空的 nested 壳等运行时动态推断
		Map<String, Object> skuId = serverFieldMapping(index, "sku.sku_id");
		assertThat(skuId).as("nested 的子字段必须一起进 mapping").isNotNull();
		assertThat(flag(skuId, "keyword")).as("子字段类型按注解走").isTrue();
		// SkuNode.skuPrice 没有 @JsonProperty, 所以索引里的字段名就是 Java 字段名
		assertThat(flag(serverFieldMapping(index, "sku.skuPrice"), "double")).isTrue();
		assertThat(flag(serverFieldMapping(index, "brand.brandId"), "keyword")).isTrue();
		assertThat(flag(serverFieldMapping(index, "brand.brandName"), "text")).isTrue();
	}

	@Test
	public void testNestedSubFieldQueryHits() {
		String index = tempIndex("p0_4_nested_query");
		assertThat(ElasticUtils.Admin.createIndex(NestedTreeFixture.class, index)).isTrue();

		// 用 mapping 里的字段名写文档: sku_id 是 @Field 显式名, skuPrice 是默认 Java 字段名
		Map<String, Object> skuA = new LinkedHashMap<>();
		skuA.put("sku_id", "SKU-A");
		skuA.put("skuPrice", 2199.0);
		Map<String, Object> skuB = new LinkedHashMap<>();
		skuB.put("sku_id", "SKU-B");
		skuB.put("skuPrice", 2999.0);
		Map<String, Object> brand = new LinkedHashMap<>();
		brand.put("brandId", "B001");
		brand.put("brandName", "华为");
		Map<String, Object> doc = new LinkedHashMap<>();
		doc.put("goodsId", "G001");
		doc.put("brand", brand);
		doc.put("sku", Arrays.asList(skuA, skuB));

		ElasticUtils.index(index).doc(doc).refresh(true).execute();

		List<Object> hits = ElasticUtils.Query.termQuery(index)
				.query("sku.sku_id", "SKU-B")
				.nestedPath("sku")
				.queryForList();
		assertThat(hits).as("nested 子字段应能按子文档精确命中").hasSize(1);

		List<Object> otherChild = ElasticUtils.Query.termQuery(index)
				.query("sku.sku_id", "SKU-A")
				.nestedPath("sku")
				.queryForList();
		assertThat(otherChild).hasSize(1);
	}

	@Test
	public void testTermsAggPageCarriesRows() {
		ElasticPage page = ElasticUtils.Aggs.terms(AGG_INDEX)
				.of("province_agg", "province")
				.subAggregation(SubAggregations.bucketSort("province_sort").paging(0, 3))
				.getPage();
		log.info("terms 分页: {} 行, 每页 {}", page.getResults() == null ? null : page.getResults().size(), page.getPageSize());

		assertThat(page.getResults()).as("聚合分页必须带回数据").isNotEmpty();
		assertThat(page.getResults()).hasSizeLessThanOrEqualTo(3);
		Map<String, Object> firstRow = (Map<String, Object>) page.getResults().get(0);
		assertThat(firstRow).containsKeys("key", "doc_count");
	}

	@Test
	public void testMultiTermsReturnsNativeKeyArray() {
		List<Map<String, Object>> rows = ElasticUtils.Aggs.multiTerms(AGG_INDEX)
				.of("multi_terms_agg", "province", "category")
				.size(10)
				.get();
		log.info("multi_terms 结果: {}", JacksonUtils.toJson(rows));

		assertThat(rows).as("原生 multi_terms 应返回桶").isNotEmpty();
		Object key = rows.get(0).get("key");
		assertThat(key).as("multi_terms 的 key 是每个分组字段一项的数组").isInstanceOf(List.class);
		assertThat((List<?>) key).hasSize(2);
		assertThat(((Number) rows.get(0).get("doc_count")).longValue()).isPositive();
	}

	@Test
	@SuppressWarnings("unchecked")
	public void testDoubleTermsBucketsAreParsedOnServer() {
		// price 是 double 字段, terms 聚合的结果类型是 dterms, 修复前解析层没有这个分支, 恒返回空列表
		List<Map<String, Object>> rows = ElasticUtils.Aggs.terms(AGG_INDEX)
				.of("price_agg", "price")
				.size(10)
				.get();
		log.info("dterms 桶: {}", JacksonUtils.toJson(rows));

		assertThat(rows).as("浮点字段的 terms 聚合应解析出桶").isNotEmpty();
		assertThat(rows).hasSizeLessThanOrEqualTo(10);
		Map<String, Object> first = rows.get(0);
		assertThat(first).containsKeys("key", "doc_count");
		assertThat(Double.parseDouble(String.valueOf(first.get("key")))).isPositive();
	}

	@Test
	@SuppressWarnings("unchecked")
	public void testTopHitsSubAggregationReturnsRealDocuments() {
		List<Map<String, Object>> rows = ElasticUtils.Aggs.terms(AGG_INDEX)
				.of("province_agg", "province")
				.size(3)
				.subAggregation(SubAggregations.topHits("top_docs").size(2).includeSources("province", "product_name"))
				.get();

		assertThat(rows).isNotEmpty();
		Object topDocs = rows.get(0).get("top_docs");
		assertThat(topDocs).as("top_hits 必须是文档列表, 不能是占位字符串").isInstanceOf(List.class);

		List<Map<String, Object>> docs = (List<Map<String, Object>>) topDocs;
		assertThat(docs).isNotEmpty();
		for (Map<String, Object> doc : docs) {
			assertThat(doc.get("_id")).as("每条命中都要有 _id").isNotNull();
			Map<String, Object> source = (Map<String, Object>) doc.get("_source");
			assertThat(source).isNotNull();
			assertThat(source.get("province")).isEqualTo(rows.get(0).get("key"));
		}
		log.info("top_hits 取回 {} 条, _id 示例: {}", docs.size(), docs.get(0).get("_id"));
	}
}
