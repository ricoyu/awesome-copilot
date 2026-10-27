package com.awesomecopilot.search8x;

import com.awesomecopilot.search8x.pojo.GoodsInfo;
import com.awesomecopilot.search8x.pojo.NestedTreeFixture;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 写路径必须用 @DocId 的值作为 Elasticsearch 的 _id:
 * 同一份数据重复保存不产生重复文档, 业务 id 能直接 GET 到文档。
 * 这里既断言提取逻辑, 也在真集群上断言 _id、重复保存后的文档数、按 id 取回文档
 */
public class DocIdWritePathTest {

	private static final Logger log = LoggerFactory.getLogger(DocIdWritePathTest.class);

	private static final List<String> createdIndices = new ArrayList<>();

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

	private String tempIndex() {
		String index = "p0_1_docid_" + System.nanoTime();
		createdIndices.add(index);
		assertThat(ElasticUtils.Admin.createIndex(NestedTreeFixture.class, index)).isTrue();
		return index;
	}

	private NestedTreeFixture doc(String id, String goodsId) {
		NestedTreeFixture doc = new NestedTreeFixture();
		doc.setId(id);
		doc.setGoodsId(goodsId);
		return doc;
	}

	// ==================== 提取 @DocId 值 ====================

	@Test
	public void testExtractIdValueReturnsAnnotatedField() {
		assertThat(ElasticUtils.extractIdValue(doc("P001", "G001"))).isEqualTo("P001");
	}

	@Test
	public void testExtractIdValueConvertsNumericIdToString() {
		GoodsInfo goodsInfo = new GoodsInfo();
		goodsInfo.setId(7L);
		assertThat(ElasticUtils.extractIdValue(goodsInfo)).isEqualTo("7");
	}

	@Test
	public void testExtractIdValueReturnsNullWhenIdFieldIsNotSet() {
		assertThat(ElasticUtils.extractIdValue(doc(null, "G002"))).isNull();
	}

	@Test
	public void testExtractIdValueReturnsNullForMapDocument() {
		Map<String, Object> doc = new LinkedHashMap<>();
		doc.put("goodsId", "G003");
		assertThat(ElasticUtils.extractIdValue(doc)).isNull();
	}

	@Test
	public void testExtractIdValueReturnsNullWithoutDocIdAnnotation() {
		assertThat(ElasticUtils.extractIdValue(new com.awesomecopilot.search8x.pojo.BrandEs())).isNull();
	}

	// ==================== 真集群上的 _id 行为 ====================

	@Test
	public void testIndexUsesDocIdAsEsId() {
		String index = tempIndex();

		String returnedId = ElasticUtils.index(index, doc("docid-1", "G100"));
		// 2 参 API 走的是同一条提取逻辑, 这里只确认返回的就是 @DocId 值
		ElasticUtils.index(index).doc(doc("docid-2", "G101")).refresh(true).execute();

		assertThat(returnedId).as("index() 应返回文档里的 @DocId 值").isEqualTo("docid-1");
		// 按业务 id 能取回文档, 说明 _id 就是业务 id
		assertThat(ElasticUtils.get(index, "docid-1")).as("按 @DocId 应能 GET 到文档").isNotNull();
		assertThat(ElasticUtils.get(index, "docid-2")).as("builder 写入路径也要用 @DocId 当 _id").isNotNull();
	}

	@Test
	public void testRepeatedSaveDoesNotDuplicateDocument() {
		String index = tempIndex();
		NestedTreeFixture same = doc("docid-dup", "G200");

		ElasticUtils.index(index).doc(same).refresh(true).execute();
		ElasticUtils.index(index).doc(same).refresh(true).execute();
		ElasticUtils.index(index).doc(doc("docid-dup", "G201")).refresh(true).execute();

		assertThat(ElasticUtils.docCount(index)).as("同一业务 id 重复保存不应产生第二条文档").isEqualTo(1L);
	}

	@Test
	public void testBulkIndexUsesDocId() {
		String index = tempIndex();

		com.awesomecopilot.search8x.support.BulkResult bulkResult = ElasticUtils.bulkIndex(index)
				.docs(Arrays.asList(doc("bulk-1", "G300"), doc("bulk-2", "G301")))
				.refresh(true)
				.execute();
		assertThat(bulkResult.getFailCount()).isZero();

		assertThat(ElasticUtils.get(index, "bulk-1")).isNotNull();
		assertThat(ElasticUtils.get(index, "bulk-2")).isNotNull();
		assertThat(ElasticUtils.docCount(index)).isEqualTo(2L);
	}

	@Test
	public void testBulkIndexConcurrentUsesDocIdAsEsId() {
		String index = tempIndex();

		ElasticUtils.bulkIndexConcurrent(index, Arrays.asList(doc("cid-1", "G350"), doc("cid-2", "G351")));

		// GET 是实时的, 不依赖 refresh; _id 若不是 @DocId 值, 这里取不到文档
		// 实时 GET 命中即证明 _id 是业务 id; 同 id 重跑会覆盖而非新增
		assertThat(ElasticUtils.get(index, "cid-1")).as("bulkIndexConcurrent 应以 @DocId 值作 _id").isNotNull();
		assertThat(ElasticUtils.get(index, "cid-2")).isNotNull();
	}

	@Test
	public void testDocumentWithoutDocIdStillGetsAnId() {
		String index = tempIndex();
		Map<String, Object> doc = new LinkedHashMap<>();
		doc.put("goodsId", "G400");

		String generated = ElasticUtils.index(index, doc);

		// 没有 @DocId 时不该自造 UUID, 交给 Elasticsearch 生成, 返回的 id 要能取回文档
		assertThat(generated).isNotBlank();
		assertThat(ElasticUtils.get(index, generated)).isNotNull();
	}
}
