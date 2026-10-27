package com.awesomecopilot.search8x;

import com.awesomecopilot.json.jackson.JacksonUtils;
import com.awesomecopilot.search8x.builder.agg.sub.SubAggregations;
import com.awesomecopilot.search8x.enums.CalendarInterval;
import com.awesomecopilot.search8x.support.StatsAggResult;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ecommerce_order / ecommerce_order_v2 索引集成测试
 * <p>
 * ecommerce_order: 200 条订单，字段 order_no(keyword), brand(keyword), category(keyword),
 * price(double), num(integer), create_time(date), pay_status(integer)
 * <p>
 * ecommerce_order_v2: 129 条订单，含 nested goods_detail, brand_desc(text/ik),
 * product_name(text/ik + keyword multi-field), shipping_location(geo_point), tags(keyword[]), discount(double)
 */
public class EcommerceIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(EcommerceIntegrationTest.class);

    // ═══════════════════════════════════════════════════════════════════
    //  ecommerce_order — 查询测试
    // ═══════════════════════════════════════════════════════════════════

    @Test
    public void termQuery_brandReturnsExactMatches() {
        // brand 是 keyword 字段，精准匹配
        List<Object> docs = ElasticUtils.Query.termQuery("ecommerce_order")
                .query("brand", "华为")
                .size(100)
                .queryForList();

        log.info("term brand='华为': {} results", docs.size());
        assertThat(docs).isNotEmpty();
        // 华为在 200 条数据中占约 1/10（10 个品牌循环），大约 20+ 条
        assertThat(docs.size()).isGreaterThanOrEqualTo(15);
    }

    @Test
    public void termsQuery_multipleBrands() {
        // 查询华为或苹果品牌的订单
        List<Object> docs = ElasticUtils.Query.termsQuery("ecommerce_order")
                .query("brand", "华为", "苹果")
                .size(100)
                .queryForList();

        log.info("terms brand in [华为, 苹果]: {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isGreaterThanOrEqualTo(30);
    }

    @Test
    public void rangeQuery_priceBetween() {
        // 查询价格在 3000-6000 之间的订单
        List<Object> docs = ElasticUtils.Query.range("ecommerce_order")
                .field("price")
                .gte(3000.0)
                .lte(6000.0)
                .size(100)
                .queryForList();

        log.info("range price 3000-6000: {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isGreaterThanOrEqualTo(10);
    }

    @Test
    public void boolQuery_brandAndCategoryFilter() {
        // 查询华为品牌 + 手机类目
        List<Object> docs = ElasticUtils.Query.bool("ecommerce_order")
                .term("brand", "华为").filter()
                .term("category", "手机").filter()
                .size(100)
                .queryForList();

        log.info("bool filter brand='华为' category='手机': {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isGreaterThanOrEqualTo(5);
    }

    @Test
    public void boolQuery_mustMatchAndFilter() {
        // 查询已支付(pay_status=1)且价格>3000 的订单
        List<Object> docs = ElasticUtils.Query.bool("ecommerce_order")
                .term("pay_status", 1).filter()
                .range("price").gt(3000.0).filter()
                .size(100)
                .queryForList();

        log.info("bool filter pay_status=1 price>3000: {} results", docs.size());
        assertThat(docs).isNotEmpty();
    }

    // ═══════════════════════════════════════════════════════════════════
    //  ecommerce_order — 聚合测试
    // ═══════════════════════════════════════════════════════════════════

    @SuppressWarnings("unchecked")
    @Test
    public void termsAgg_byBrand() {
        // 按品牌分组统计订单数
        List<Map<String, Object>> buckets = (List<Map<String, Object>>) (List<?>) ElasticUtils.Aggs.terms("ecommerce_order")
                .of("by_brand", "brand")
                .size(20)
                .get();

        log.info("terms agg by brand: {} buckets", buckets.size());
        assertThat(buckets).isNotEmpty();
        // 有 10 个品牌：华为、小米、苹果、vivo、OPPO、荣耀、一加
        assertThat(buckets.size()).isGreaterThanOrEqualTo(7);

        // 每个桶都有 key 和 doc_count
        for (Map<String, Object> bucket : buckets) {
            assertThat(bucket).containsKey("key");
            assertThat(((Number) bucket.get("doc_count")).longValue()).isPositive();
            log.info("  brand={}, count={}", bucket.get("key"), bucket.get("doc_count"));
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    public void termsAgg_byCategory() {
        // 按类目分组统计
        List<Map<String, Object>> buckets = (List<Map<String, Object>>) (List<?>) ElasticUtils.Aggs.terms("ecommerce_order")
                .of("by_category", "category")
                .size(10)
                .get();

        log.info("terms agg by category: {} buckets", buckets.size());
        assertThat(buckets).isNotEmpty();
        // 有 5 个类目：手机、平板、耳机、手表
        assertThat(buckets.size()).isGreaterThanOrEqualTo(4);
    }

    @Test
    public void avgAgg_onPrice() {
        // 计算平均价格
        Double avg = ElasticUtils.Aggs.avg("ecommerce_order")
                .of("avg_price", "price")
                .get();

        log.info("avg price: {}", avg);
        assertThat(avg).isNotNull().isPositive();
        assertThat(avg).isBetween(500.0, 10000.0);
    }

    @Test
    public void sumAgg_onNum() {
        // 计算总销量
        Double sum = ElasticUtils.Aggs.sum("ecommerce_order")
                .of("sum_num", "num")
                .get();

        log.info("sum num: {}", sum);
        assertThat(sum).isNotNull().isPositive();
    }

    @Test
    public void minMaxAgg_onPrice() {
        // 最低和最高价格
        Double min = ElasticUtils.Aggs.min("ecommerce_order")
                .of("min_price", "price")
                .get();
        Double max = ElasticUtils.Aggs.max("ecommerce_order")
                .of("max_price", "price")
                .get();

        log.info("price range: min={}, max={}", min, max);
        assertThat(min).isNotNull().isPositive();
        assertThat(max).isNotNull().isGreaterThan(min);
    }

    @Test
    public void statsAgg_onPrice() {
        // 价格统计
        StatsAggResult stats = ElasticUtils.Aggs.stats("ecommerce_order")
                .of("price_stats", "price")
                .get();

        log.info("stats price: count={}, min={}, max={}, avg={}, sum={}",
                stats.getCount(), stats.getMin(), stats.getMax(), stats.getAvg(), stats.getSum());
        assertThat(stats).isNotNull();
        assertThat(stats.getCount()).isEqualTo(200L);
        assertThat(stats.getMin()).isPositive();
        assertThat(stats.getMax()).isGreaterThan(stats.getMin());
        assertThat(stats.getAvg()).isBetween(stats.getMin(), stats.getMax());
    }

    @Test
    public void rangeAgg_onPrice() {
        // 价格区间分布
        List<Map<String, Object>> rows = ElasticUtils.Aggs.range("ecommerce_order")
                .of("price_range", "price")
                .addRange("low", 0, 1000)
                .addRange("mid", 1000, 3000)
                .addRange("high", 3000, 5000)
                .addUnboundedFrom("premium", 5000)
                .get();

        log.info("range agg price: {}", rows);
        assertThat(rows).isNotEmpty();
        assertThat(rows).extracting("key").contains("low", "mid", "high", "premium");

        long total = 0;
        for (Map<String, Object> row : rows) {
            total += ((Number) row.get("doc_count")).longValue();
        }
        assertThat(total).isEqualTo(200L);
    }

    @Test
    public void dateHistogramAgg_byMonth() {
        // 按月统计订单量
        List<Map<String, Object>> rows = ElasticUtils.Aggs.dateHistogram("ecommerce_order")
                .of("by_month", "create_time")
                .calendarInterval(CalendarInterval.MONTH)
                .format("yyyy-MM")
                .timezone("Asia/Shanghai")
                .get();

        log.info("dateHistogram by month: {} buckets", rows.size());
        assertThat(rows).isNotEmpty();
        // 数据覆盖 2026-01 到 2026-01（全在1月）
        assertThat(rows.size()).isGreaterThanOrEqualTo(1);
    }

    @Test
    public void cardinalityAgg_distinctBrands() {
        // 统计品牌去重数
        Long distinctBrands = ElasticUtils.Aggs.cardinality("ecommerce_order")
                .of("brand_cnt", "brand")
                .get();

        log.info("cardinality brand: {}", distinctBrands);
        assertThat(distinctBrands).isGreaterThanOrEqualTo(7L);
    }

    @SuppressWarnings("unchecked")
    @Test
    public void termsAggWithSubAgg_brandWithAvgPrice() {
        // 按品牌分组，计算每个品牌的平均价格
        List<Map<String, Object>> buckets = (List<Map<String, Object>>) (List<?>) ElasticUtils.Aggs.terms("ecommerce_order")
                .of("by_brand", "brand")
                .size(10)
                .subAggregation(SubAggregations.avg("avg_price", "price"))
                .get();

        log.info("terms agg by brand with sub-avg: {} buckets", buckets.size());
        assertThat(buckets).isNotEmpty();

        for (Map<String, Object> bucket : buckets) {
            assertThat(bucket).containsKey("avg_price");
            Double avgPrice = (Double) bucket.get("avg_price");
            assertThat(avgPrice).isPositive();
            log.info("  brand={}, avg_price={}", bucket.get("key"), avgPrice);
        }
    }

    @Test
    public void filterAgg_paidOrdersWithAvgPrice() {
        // 过滤已支付订单，计算平均价格
        Map<String, Object> result = ElasticUtils.Aggs.filter("ecommerce_order")
                .of("paid_orders")
                .filter(ElasticUtils.Query.termQuery("ecommerce_order").query("pay_status", 1))
                .subAggregation(SubAggregations.avg("avg_price", "price"))
                .get();

        log.info("filter agg paid orders: {}", result);
        assertThat(result).containsKey("doc_count");
        assertThat(((Number) result.get("doc_count")).longValue()).isPositive();
        assertThat(result).containsKey("avg_price");
    }

    // ═══════════════════════════════════════════════════════════════════
    //  ecommerce_order_v2 — 全文检索 + nested 查询
    // ═══════════════════════════════════════════════════════════════════

    @Test
    public void matchQueryOnProductName_ik() {
        // product_name 用 ik 分词，搜索"华为"
        List<Object> docs = ElasticUtils.Query.matchQuery("ecommerce_order_v2")
                .query("product_name", "华为")
                .size(100)
                .queryForList();

        log.info("match product_name '华为': {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isGreaterThanOrEqualTo(5);
    }

    @Test
    public void matchQueryOnBrandDesc_ik() {
        // brand_desc 用 ik 分词，搜索"鸿蒙"
        List<Object> docs = ElasticUtils.Query.matchQuery("ecommerce_order_v2")
                .query("brand_desc", "鸿蒙")
                .size(100)
                .queryForList();

        log.info("match brand_desc '鸿蒙': {} results", docs.size());
        assertThat(docs).isNotEmpty();
        // 华为的 brand_desc 包含"鸿蒙"
        assertThat(docs.size()).isGreaterThanOrEqualTo(5);
    }

    @Test
    public void multiMatchOnProductNameAndBrandDesc() {
        // 同时在 product_name 和 brand_desc 搜索"小米"
        List<Object> docs = ElasticUtils.Query.multiMatch("ecommerce_order_v2")
                .query("小米", "product_name", "brand_desc")
                .size(100)
                .queryForList();

        log.info("multiMatch '小米': {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isGreaterThanOrEqualTo(5);
    }

    @Test
    public void nestedQueryOnGoodsDetail() {
        // nested 查询 goods_detail 中的 sku_id
        List<Object> docs = ElasticUtils.Query.termQuery("ecommerce_order_v2")
                .nestedPath("goods_detail")
                .query("goods_detail.sku_id", "HW-M70-512-BLK")
                .size(10)
                .queryForList();

        log.info("nested term goods_detail.sku_id: {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isEqualTo(1); // O001
    }

    @Test
    public void nestedQueryOnGoodsDetailStock() {
        // nested 查询 goods_detail 中 stock > 2000
        List<Object> docs = ElasticUtils.Query.range("ecommerce_order_v2")
                .nestedPath("goods_detail")
                .field("goods_detail.stock")
                .gte(2000)
                .size(100)
                .queryForList();

        log.info("nested range goods_detail.stock >= 2000: {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isGreaterThanOrEqualTo(5);
    }

    @Test
    public void boolQuery_v2BrandAndPriceFilter() {
        // bool 查询：品牌=苹果 + 价格>5000
        List<Object> docs = ElasticUtils.Query.bool("ecommerce_order_v2")
                .term("brand", "苹果").filter()
                .range("price").gt(5000.0).filter()
                .size(100)
                .queryForList();

        log.info("bool v2 brand='苹果' price>5000: {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isGreaterThanOrEqualTo(3);
    }

    @Test
    public void termQueryOnTags() {
        // tags 是 keyword 数组，查询包含特定标签的订单
        List<Object> docs = ElasticUtils.Query.termQuery("ecommerce_order_v2")
                .query("tags", "降噪耳机")
                .size(100)
                .queryForList();

        log.info("term tags='降噪耳机': {} results", docs.size());
        assertThat(docs).isNotEmpty();
    }

    @SuppressWarnings("unchecked")
    @Test
    public void termsAgg_v2ByBrand() {
        // ecommerce_order_v2 按品牌分组
        List<Map<String, Object>> buckets = (List<Map<String, Object>>) (List<?>) ElasticUtils.Aggs.terms("ecommerce_order_v2")
                .of("by_brand", "brand")
                .size(20)
                .get();

        log.info("v2 terms agg by brand: {} buckets", buckets.size());
        assertThat(buckets).isNotEmpty();
        assertThat(buckets.size()).isGreaterThanOrEqualTo(7);
    }

    @Test
    public void avgAgg_v2Discount() {
        // 计算平均折扣
        Double avg = ElasticUtils.Aggs.avg("ecommerce_order_v2")
                .of("avg_discount", "discount")
                .get();

        log.info("v2 avg discount: {}", avg);
        assertThat(avg).isNotNull().isPositive();
    }

    @Test
    public void statsAgg_v2Price() {
        // v2 价格统计
        StatsAggResult stats = ElasticUtils.Aggs.stats("ecommerce_order_v2")
                .of("price_stats", "price")
                .get();

        log.info("v2 stats price: count={}, min={}, max={}, avg={}",
                stats.getCount(), stats.getMin(), stats.getMax(), stats.getAvg());
        assertThat(stats).isNotNull();
        assertThat(stats.getCount()).isGreaterThanOrEqualTo(100L);
        assertThat(stats.getMin()).isPositive();
        assertThat(stats.getMax()).isGreaterThan(stats.getMin());
    }
}
