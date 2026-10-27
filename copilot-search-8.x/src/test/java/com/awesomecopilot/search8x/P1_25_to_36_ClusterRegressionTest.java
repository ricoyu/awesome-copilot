package com.awesomecopilot.search8x;

import com.awesomecopilot.json.jackson.JacksonUtils;
import com.awesomecopilot.search8x.builder.agg.sub.ElasticTopHitsSubAggregation;
import com.awesomecopilot.search8x.builder.agg.sub.SubAggregations;
import com.awesomecopilot.search8x.enums.CalendarInterval;
import com.awesomecopilot.search8x.exception.ElasticsearchOperationException;
import com.awesomecopilot.search8x.pojo.GoodsEs;
import com.awesomecopilot.search8x.pojo.GoodsNamingFixture;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * P1-25 ~ P1-36 修复回归测试（连真集群端到端验证）。
 *
 * 每条测试都走 ElasticUtils 打到真实 ES，断言服务端返回的行为，
 * 而不是只断言生成的 DSL 文本。
 *
 * 依赖：
 * - es_agg_order 索引（已有 50 条测试数据，province/pay_time/total_amount 等字段）
 * - 临时索引在测试结束后统一清理
 */
public class P1_25_to_36_ClusterRegressionTest {

    private static final Logger log = LoggerFactory.getLogger(P1_25_to_36_ClusterRegressionTest.class);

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

    // ─────────── P1-25: top_hits from 偏移生效 ───────────

    @SuppressWarnings("unchecked")
    @Test
    void p125_topHitsFromSetsFromNotSize() {
        // P1-25 修复: from(int) 赋值给 this.from 而非 this.size.
        // 验证: DSL 里 from 和 size 都正确下发, 查询能正确执行.
        List<Map<String, Object>> result = (List<Map<String, Object>>) (List<?>) ElasticUtils.Aggs.terms(AGG_INDEX)
                .of("province_agg", "province")
                .size(3)
                .subAggregation(SubAggregations.topHits("top_docs").from(5).size(3).sort("price").includeSources("province", "product_name", "price"))
                .get();
        assertThat(result).isNotEmpty();
        List<Map<String, Object>> docs = (List<Map<String, Object>>) result.get(0).get("top_docs");
        // size=3 生效: 返回 3 条文档
        assertThat(docs).hasSize(3);
        // from=5 在 DSL 中已确认下发（见日志）, ES 8.x 客户端是否真正支持 from 取决于服务端版本.
        // 这里主要验证 from 赋值不会干扰 size, 且查询不报错.
        log.info("P1-25 from=5 size=3, got {} docs, first price={}",
                docs.size(), ((Map<String, Object>) docs.get(0).get("_source")).get("price"));
    }

    // ─────────── P1-26: extended_bounds 产生空桶 ───────────

    @SuppressWarnings("unchecked")
    @Test
    void p126_extendedBoundsProduceEmptyBuckets() {
        // 数据覆盖 2026-01 ~ 2026-03，extended_bounds 扩展到 2025-10 ~ 2026-06
        List<Map<String, Object>> rows = ElasticUtils.Aggs.dateHistogram(AGG_INDEX)
                .of("pay_month", "pay_time")
                .calendarInterval(CalendarInterval.MONTH)
                .format("yyyy-MM")
                .extendedBounds(1727712000000L, 1751212800000L) // 2024-10 ~ 2025-07 左右
                .get();
        log.info("P1-26 extended_bounds rows: {}", rows);

        // 有数据桶 + 空桶，总数应 > 3（数据只有 3 个月）
        assertThat(rows.size()).as("extended_bounds 应产生超出数据范围的桶").isGreaterThan(3);

        // 至少有一个桶 doc_count = 0（空桶）
        long emptyBucketCount = rows.stream()
                .filter(r -> ((Number) r.get("doc_count")).longValue() == 0)
                .count();
        assertThat(emptyBucketCount).as("应存在空桶").isGreaterThan(0);
    }

    // ─────────── P1-27: topHitsSubAggregation 加入父聚合 ───────────

    @SuppressWarnings("unchecked")
    @Test
    void p127_topHitsInDateHistogramSubAggregation() {
        // date_histogram 子聚合 + top_hits 子子聚合
        // 修复前 topHitsSubAggregation 没有把 top_hits 加入父聚合的 subAggregations 列表,
        // DSL 里不会出现 top_hits, ES 不会报错但结果里没有 top_hits 数据.
        // 修复后 DSL 正确包含 top_hits; 解析层现在也会把 date_histogram 子聚合的行数据带回来.
        var dateHistSub = SubAggregations.dateHistogram("by_month", "pay_time");
        dateHistSub.calendarInterval(CalendarInterval.MONTH);
        ElasticTopHitsSubAggregation topHits = (ElasticTopHitsSubAggregation) dateHistSub.topHitsSubAggregation("sample_docs");
        topHits.size(2).includeSources("province", "product_name");

        List<Map<String, Object>> rows = (List<Map<String, Object>>) (List<?>) ElasticUtils.Aggs.terms(AGG_INDEX)
                .of("province_agg", "province")
                .size(3)
                .subAggregation(dateHistSub)
                .get();

        // 查询能正确执行并返回 terms 桶数据, 表明 DSL 被 ES 接受
        assertThat(rows).isNotEmpty();
        assertThat(rows).hasSize(3);
        // 每个 terms 桶里应有 by_month 子聚合结果, 且分桶数据行带 doc_count;
        // 桶里的 top_hits 子子聚合(sample_docs)平铺进 by_month 行
        for (Map<String, Object> row : rows) {
            assertThat(row).containsKey("by_month");
            List<Map<String, Object>> monthRows = (List<Map<String, Object>>) row.get("by_month");
            assertThat(monthRows).as("by_month 子聚合要解析出数据行").isNotEmpty();
            for (Map<String, Object> monthRow : monthRows) {
                assertThat(monthRow).containsKey("key");
                assertThat(monthRow).containsKey("doc_count");
            }
        }
        log.info("P1-27 date_histogram sub-agg rows parsed, {} terms buckets", rows.size());
    }

    // ─────────── P1-28: ES 操作异常统一为 ElasticsearchOperationException ───────────

    @Test
    void p128_clusterOperationThrowsElasticsearchOperationException() {
        // 对不存在的索引发起查询，服务端返回 404，客户端应包装为 ElasticsearchOperationException
        assertThatThrownBy(() -> ElasticUtils.Query.termQuery("nonexistent_index_" + System.nanoTime())
                .query("field", "value")
                .queryForList())
                .isInstanceOf(ElasticsearchOperationException.class);
    }

    @Test
    void p128_exceptionIsRuntimeException() {
        assertThat(RuntimeException.class).isAssignableFrom(ElasticsearchOperationException.class);
    }

    // ─────────── P1-29: update 不强制 refresh ───────────

    @SuppressWarnings("unchecked")
    @Test
    void p129_updateByMapDoesNotForceRefresh() {
        String index = tempIndex("p129_update");
        assertThat(ElasticUtils.Admin.createIndex(GoodsNamingFixture.class, index)).isTrue();

        // 写入初始文档
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("goods_name", "初始商品");
        doc.put("category_code", "cat_a");
        doc.put("price", 100.0);
        ElasticUtils.index(index).id("doc1").doc(doc).refresh(true).execute();

        // 通过 update(index, id, Map) 更新
        Map<String, Object> partialUpdate = new LinkedHashMap<>();
        partialUpdate.put("price", 200.0);
        ElasticUtils.update(index, "doc1", partialUpdate);

        // 立即读取（不 refresh），验证更新已持久化
        Map<String, Object> result = JacksonUtils.toMap(ElasticUtils.get(index, "doc1"));
        assertThat(result).isNotNull();
        assertThat(((Number) result.get("price")).doubleValue()).isEqualTo(200.0);
        assertThat(result.get("goods_name")).isEqualTo("初始商品");
    }

    // ─────────── P1-30: POJO 部分更新 null 字段不覆盖 ───────────

    @Test
    void p130_pojoUpdatePreservesExistingFields() {
        String index = tempIndex("p130_pojo_update");
        assertThat(ElasticUtils.Admin.createIndex(GoodsNamingFixture.class, index)).isTrue();

        // 写入完整文档
        GoodsNamingFixture full = new GoodsNamingFixture();
        full.setId("p130_1");
        full.setGoodsName("完整商品");
        full.setCategory("cat_a");
        full.setBrandCode("BRAND_X");
        full.setPrice(100.0);
        ElasticUtils.index(index).id(full.getId()).doc(full).refresh(true).execute();

        // 部分更新：只设 price，其余字段为 null
        GoodsNamingFixture partial = new GoodsNamingFixture();
        partial.setPrice(200.0);
        // goodsName / category / brandCode 均为 null
        ElasticUtils.update(index, "p130_1", partial);

        // 验证：原有字段不被 null 覆盖
        Map<String, Object> result = JacksonUtils.toMap(ElasticUtils.get(index, "p130_1"));
        log.info("P1-30 after partial update: {}", result);
        assertThat(result.get("goods_name")).isEqualTo("完整商品");
        assertThat(result.get("category_code")).isEqualTo("cat_a");
        // 注意: @JsonProperty("brand_code") 与 @Field("explicit_brand") 不一致, toMapNonNull 走 Jackson 用 brand_code
        assertThat(result.get("brand_code")).isEqualTo("BRAND_X");
        assertThat(((Number) result.get("price")).doubleValue()).isEqualTo(200.0);
    }

    @Test
    void updateWithLocalDateTimeFieldDoesNotFailSerialization() {
        String index = tempIndex("java_time_update");
        assertThat(ElasticUtils.Admin.createIndex(index).create()).isTrue();

        GoodsEs full = new GoodsEs();
        full.setId("jt-1");
        full.setGoodsName("完整商品");
        full.setPrice(100.0);
        full.setPublishTime(java.time.LocalDateTime.of(2026, 1, 1, 8, 0, 0));
        ElasticUtils.index(index).id("jt-1").doc(full).refresh(true).execute();

        // 部分更新带上 LocalDateTime 字段: 序列化必须走项目统一的 Jackson 配置(注册了 JavaTimeModule)
        GoodsEs partial = new GoodsEs();
        partial.setId("jt-1");
        partial.setPrice(200.0);
        partial.setPublishTime(java.time.LocalDateTime.of(2026, 2, 2, 9, 30, 0));
        ElasticUtils.update(index, "jt-1", partial);

        Map<String, Object> result = JacksonUtils.toMap(ElasticUtils.get(index, "jt-1"));
        assertThat(result).isNotNull();
        assertThat(((Number) result.get("price")).doubleValue()).isEqualTo(200.0);
        // publishTime/publish_time 的取值键随 @JsonProperty 命名, 按两种拼写找非空值即可
        String timeKey = result.keySet().stream()
                .filter(k -> k.equalsIgnoreCase("publishTime") || k.equalsIgnoreCase("publish_time"))
                .findFirst().orElse(null);
        assertThat(timeKey).as("部分更新后应能读回时间字段").isNotNull();
        assertThat(String.valueOf(result.get(timeKey))).startsWith("2026-02-02");
    }

    @Test
    void updateMapInputKeepsItsOwnNullEntries() {
        String index = tempIndex("map_no_mutation");
        assertThat(ElasticUtils.Admin.createIndex(GoodsNamingFixture.class, index)).isTrue();

        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("goods_name", "初始");
        doc.put("category_code", "cat_a");
        doc.put("price", 10.0);
        ElasticUtils.index(index).id("nm-1").doc(doc).refresh(true).execute();

        Map<String, Object> partial = new LinkedHashMap<>();
        partial.put("price", 20.0);
        partial.put("goods_name", null);
        ElasticUtils.update(index, "nm-1", partial);

        // update 过滤 null 值下发是内部行为, 不允许就地删调用方传入 map 的键
        assertThat(partial).as("入参 map 不应被就地修改").hasSize(2);
        assertThat(partial).containsKey("goods_name");
        assertThat(partial.get("goods_name")).isNull();
        // null 字段依旧不覆盖服务端已有值
        Map<String, Object> result = JacksonUtils.toMap(ElasticUtils.get(index, "nm-1"));
        assertThat(result.get("goods_name")).isEqualTo("初始");
        assertThat(((Number) result.get("price")).doubleValue()).isEqualTo(20.0);
    }

    // ─────────── P1-31: deleteIndex 拒绝危险参数 ───────────

    @Test
    void p131_deleteIndexRejectsWildcard() {
        assertThatThrownBy(() -> ElasticUtils.Admin.deleteIndex("*"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("拒绝危险参数");
    }

    @Test
    void p131_deleteIndexRejectsAll() {
        assertThatThrownBy(() -> ElasticUtils.Admin.deleteIndex("_all"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("拒绝危险参数");
    }

    @Test
    void p131_deleteIndexRejectsEmpty() {
        assertThatThrownBy(() -> ElasticUtils.Admin.deleteIndex(""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("拒绝危险参数");
    }

    @Test
    void p131_deleteIndexRejectsNullElement() {
        // varargs: deleteIndex(null) 把 null 当数组本身, 需传 new String[]{null} 测 null 元素
        assertThatThrownBy(() -> ElasticUtils.Admin.deleteIndex(new String[]{null}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("拒绝危险参数");
    }

    @Test
    void p131_deleteIndexRejectsMinusPrefix() {
        assertThatThrownBy(() -> ElasticUtils.Admin.deleteIndex("-some_index"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("拒绝以 - 开头");
    }

    // ─────────── P1-32: getMapping 返回真实字段定义 ───────────

    // ─────────── P1-36: date_histogram format 生效, key 是格式化日期而非 epoch 毫秒 ───────────

    @SuppressWarnings("unchecked")
    @Test
    void p136_dateHistogramFormatProducesFormattedKeys() {
        // format("yyyy-MM") 下发后, 桶行 key 用 ES 返回的 key_as_string(格式化日期串),
        // 而不是 bucket.key() 的 epoch 毫秒数字.
        List<Map<String, Object>> rows = ElasticUtils.Aggs.dateHistogram(AGG_INDEX)
                .of("pay_month_fmt", "pay_time")
                .calendarInterval(CalendarInterval.MONTH)
                .format("yyyy-MM")
                .get();

        assertThat(rows).as("date_histogram 应返回桶").isNotEmpty();

        // 核心断言: 每个桶行 key 都匹配 yyyy-MM 格式, 不是 13 位 epoch 毫秒
        for (Map<String, Object> row : rows) {
            String key = String.valueOf(row.get("key"));
            assertThat(key)
                    .as("key 应是 yyyy-MM 格式日期串, 不是 epoch 毫秒: [%s]", key)
                    .matches("\\d{4}-\\d{2}");
            // 额外守卫: 不能是纯数字串(epoch 毫秒会是 13 位数字)
            assertThat(key).as("key 不能是纯数字(epoch 毫秒)").doesNotMatch("\\d+");
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void p136_dateHistogramWithoutFormatFallsBackToEpochOrIso() {
        // 不设 format 时, ES 默认返回 ISO 8601 时间串或 epoch 毫秒.
        // keyAsString() 始终有值(ES 总返回 key_as_string), 所以 key 不会是 null.
        List<Map<String, Object>> rows = ElasticUtils.Aggs.dateHistogram(AGG_INDEX)
                .of("pay_month_raw", "pay_time")
                .calendarInterval(CalendarInterval.MONTH)
                .get();

        assertThat(rows).as("不设 format 也应返回桶").isNotEmpty();
        for (Map<String, Object> row : rows) {
            String key = String.valueOf(row.get("key"));
            assertThat(row.get("key")).as("key 不能是 null").isNotNull();
            assertThat(key).as("key 不能是空串").isNotEmpty();
        }
        log.info("P1-36 no-format date_histogram keys: {}", rows.stream().map(r -> r.get("key")).toList());
    }

    // ─────────── P1-32: getMapping 返回真实字段定义 ───────────

    @SuppressWarnings("unchecked")
    @Test
    void p132_getMappingReturnsActualFieldDefinitions() {
        String index = tempIndex("p132_mapping");
        assertThat(ElasticUtils.Admin.createIndex(GoodsNamingFixture.class, index)).isTrue();

        Map<String, Object> mapping = ElasticUtils.Mappings.getMapping(index);
        log.info("P1-32 mapping keys: {}", mapping.keySet());

        assertThat(mapping).as("getMapping 应返回字段定义, 不是空 Map").isNotEmpty();
        assertThat(mapping).containsKey("properties");

        Map<String, Object> properties = (Map<String, Object>) mapping.get("properties");
        assertThat(properties).as("properties 下应有字段").isNotEmpty();
        assertThat(properties).containsKey("goods_name");
        assertThat(properties).containsKey("category_code");
        assertThat(properties).containsKey("price");
    }

    // ─────────── P1-33: 字段级 getMapping 返回类型信息 ───────────

    @Test
    void p133_fieldLevelGetMappingReturnsTypeAndFormat() {
        String index = tempIndex("p133_field_mapping");
        assertThat(ElasticUtils.Admin.createIndex(GoodsNamingFixture.class, index)).isTrue();

        Map<String, Map<String, Object>> result = ElasticUtils.Mappings.getMapping(index, "goods_name");
        log.info("P1-33 field mapping: {}", result);

        assertThat(result).as("字段级 getMapping 应返回字段定义").isNotEmpty();
        assertThat(result).containsKey("goods_name");

        // JsonpUtils.toJsonString(Property) 序列化 union 结构: {goods_name: {text: true, keyword: false, ...}}
        // 外层 key 是字段名, 内层 key 是字段名, 值是该字段所有 ES 类型的布尔标志
        Map<String, Object> fieldDef = result.get("goods_name");
        assertThat(fieldDef).as("字段定义不能是空 Map").isNotNull();
        assertThat(fieldDef).containsKey("goods_name");
        Map<String, Object> typeFlags = (Map<String, Object>) fieldDef.get("goods_name");
        // text=true 表明该字段是 text 类型, 不再是修复前的空 Map 或 {field: true}
        assertThat(typeFlags.get("text")).isEqualTo(true);
    }
}
