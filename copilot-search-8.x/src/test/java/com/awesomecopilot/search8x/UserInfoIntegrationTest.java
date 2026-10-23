package com.awesomecopilot.search8x;

import com.awesomecopilot.json.jackson.JacksonUtils;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * user_info 索引集成测试
 * 测试数据：5条用户信息（张三、李四、张小三、王五、赵六）
 * 字段：name(text/ik), age(integer), city(text/ik), job(text/ik), salary(integer), create_time(date), tag(text)
 */
public class UserInfoIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(UserInfoIntegrationTest.class);
    private static final String IDX = "user_info";

    @Test
    public void testMatchQueryOnJob() {
        // job 字段使用 ik_max_word 索引 + ik_smart 搜索
        // 验证 match 查询能正确执行并返回包含 "后端" 的文档
        List<Object> docs = ElasticUtils.Query.matchQuery(IDX)
                .query("job", "后端")
                .size(10)
                .queryForList();
        
        log.info("Match job '后端': {} results", docs.size());
        assertThat(docs).as("match 查询 job='后端' 应返回至少一条结果").isNotEmpty();
        
        for (Object doc : docs) {
            log.info(JacksonUtils.toPrettyJson(doc));
        }
    }

    @Test
    public void testTermQueryOnCity() {
        // 精准匹配城市（city 是 text 类型，需要先分词）
        List<Object> docs = ElasticUtils.Query.termQuery(IDX)
                .query("city", "北京")
                .size(10)
                .queryForList();
        
        log.info("Term city '北京': {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isEqualTo(2); // 张三、张小三
    }

    @Test
    public void testRangeQueryOnAge() {
        // 查询年龄在 25-28 之间的用户
        List<Object> docs = ElasticUtils.Query.range(IDX)
                .field("age")
                .gte(25)
                .lte(28)
                .size(10)
                .queryForList();
        
        log.info("Range age 25-28: {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isEqualTo(3); // 张三(25)、李四(28)、赵六(26)
    }

    @Test
    public void testRangeQueryOnSalary() {
        // 查询薪资 >= 15000 的用户
        List<Object> docs = ElasticUtils.Query.range(IDX)
                .field("salary")
                .gte(15000)
                .size(10)
                .queryForList();
        
        log.info("Range salary >= 15000: {} results", docs.size());
        assertThat(docs).isNotEmpty();
        // 张三(15000)、李四(18000)、王五(30000)、赵六(16000) = 4 人
        assertThat(docs.size()).isEqualTo(4);
    }

    @Test
    public void testBoolQueryWithMustAndFilter() {
        // city 是 text/ik 字段，必须用 match 查询（term 不做分词，无法匹配 ik 索引词元）
        List<Object> docs = ElasticUtils.Query.bool(IDX)
                .match("city", "北京").must()
                .range("salary").gte(15000).filter()
                .size(10)
                .queryForList();
        
        log.info("Bool must city='北京' filter salary>=15000: {} results", docs.size());
        assertThat(docs).isNotEmpty();
        // 北京的用户：张三(15000)、张小三(10000)；薪资 >= 15000 的只有张三
        assertThat(docs.size()).isEqualTo(1);
    }

    @Test
    public void testQueryStringOnMultipleFields() {
        // 在 name 和 job 字段查询"开发"
        List<Object> docs = ElasticUtils.Query.queryString(IDX)
                .fields("name", "job")
                .query("开发")
                .size(10)
                .queryForList();
        
        log.info("QueryString '开发' in name,job: {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isGreaterThanOrEqualTo(2); // 张三、李四、赵六
    }

    @Test
    public void testQueryStringWithFieldPrefix() {
        // 使用字段前缀语法：city:北京
        List<Object> docs = ElasticUtils.Query.queryString(IDX)
                .query("city:北京")
                .size(10)
                .queryForList();
        
        log.info("QueryString 'city:北京': {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isEqualTo(2);
    }

    @Test
    public void testQueryStringWithAndOr() {
        // 查询 city:北京 OR city:上海
        List<Object> docs = ElasticUtils.Query.queryString(IDX)
                .query("city:北京 OR city:上海")
                .size(10)
                .queryForList();
        
        log.info("QueryString 'city:北京 OR city:上海': {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isEqualTo(3); // 张三、张小三、李四
    }

    @Test
    public void testQueryStringExactPhrase() {
        // 精准短语匹配："后端开发工程师"
        List<Object> docs = ElasticUtils.Query.queryString(IDX)
                .fields("name", "job", "city", "tag")
                .query("\"后端开发工程师\"")
                .size(10)
                .queryForList();
        
        log.info("QueryString exact phrase '后端开发工程师': {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isEqualTo(1); // 只有张三
    }

    @Test
    public void testMatchAllQuery() {
        // 查询所有用户
        List<Object> docs = ElasticUtils.Query.matchAllQuery(IDX)
                .size(10)
                .queryForList();
        
        log.info("MatchAll: {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isEqualTo(5);
    }

    @Test
    public void testExistsQuery() {
        // 查询存在 tag 字段的文档
        List<Object> docs = ElasticUtils.Query.exists(IDX)
                .field("tag")
                .size(10)
                .queryForList();
        
        log.info("Exists tag: {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isEqualTo(5); // 所有用户都有 tag
    }

    @Test
    public void testTermsQueryOnAge() {
        // 查询年龄为 25 或 28 的用户
        List<Object> docs = ElasticUtils.Query.termsQuery(IDX)
                .query("age", 25, 28)
                .size(10)
                .queryForList();
        
        log.info("Terms age in [25, 28]: {} results", docs.size());
        assertThat(docs).isNotEmpty();
        assertThat(docs.size()).isEqualTo(2);
    }
}
