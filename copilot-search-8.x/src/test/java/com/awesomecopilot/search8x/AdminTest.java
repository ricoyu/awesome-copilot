package com.awesomecopilot.search8x;

import co.elastic.clients.elasticsearch.indices.IndexTemplate;
import com.awesomecopilot.common.lang.utils.IOUtils;
import com.awesomecopilot.search8x.builder.admin.AbstractMappingBuilder;
import com.awesomecopilot.search8x.builder.admin.ElasticIndexMappingBuilder;
import com.awesomecopilot.search8x.enums.FieldType;
import com.awesomecopilot.search8x.pojo.Movie;
import com.awesomecopilot.search8x.vo.Index;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import static com.awesomecopilot.search8x.builder.admin.FieldDefBuilder.*;
import static com.awesomecopilot.search8x.enums.Analyzer.ENGLISH;
import static com.awesomecopilot.search8x.enums.FieldType.KEYWORD;
import static com.awesomecopilot.search8x.enums.FieldType.TEXT;
import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ElasticUtils.Admin 单元测试类
 * 从 copilot-search 模块迁移而来,测试 ES 8.x Admin API
 * <p>
 * 包含 Admin 内部类下的所有接口测试:
 * - deleteIndex / existsIndex / listIndexNames
 * - createIndex / createIndexAlias / deleteIndexAlias
 * - deleteIndexTemplate / putIndexTemplate / getIndexTemplate
 */
@Slf4j
public class AdminTest {
    
    static {
        // 把 JUnit Platform 的 discovery 日志级别调到 WARNING 或更高
        Logger.getLogger("org.junit.platform.launcher.core.EngineDiscoveryOrchestrator")
                .setLevel(Level.WARNING);
        
        // 可选：同时处理其他常见 noisy logger
        Logger.getLogger("org.junit.platform").setLevel(Level.WARNING);
    }
    
    // ==================== deleteIndex() 相关测试 ====================
    
    /**
     * 测试删除索引 - 从 copilot-search 迁移
     * 对应原版 testDeleteIndex()
     */
    @Test
    public void testDeleteIndex() {
        try {
            boolean deleted = ElasticUtils.Admin.deleteIndex("boduo");
            log.info("Delete index result: {}", deleted);
        } catch (Exception e) {
            log.error("Failed to delete index", e);
        }
    }
    
    // ==================== createIndex() 相关测试 ====================
    
    /**
     * 测试创建索引 - 从 copilot-search 迁移
     * 对应原版 testCreateIndex()
     */
    @Test
    public void testCreateIndex() {
        try {
            ElasticUtils.Admin.deleteIndex("movie");
            boolean created = ElasticUtils.Admin.createIndex(Movie.class);
            assertTrue(created);
        } catch (Exception e) {
            log.error("Failed to test create index", e);
        }
    }
    
    /**
     * 测试基于注解创建索引 - 从 copilot-search 迁移
     * 对应原版 ElasticUtilsIndexTest.testCreateIndexByAnnotation()
     */
    @Test
    public void testCreateIndexByAnnotation() {
        try {
            ElasticUtils.Admin.deleteIndex("movie");
            boolean created = ElasticUtils.Admin.createIndex(Movie.class);
            assertTrue(created);
        } catch (Exception e) {
            log.error("Failed to create index from annotation", e);
        }
    }
    
    /**
     * 测试基于注解创建索引并指定索引名 - 从 copilot-search 迁移
     * 对应原版 createIndex(Class, String)
     */
    @Test
    public void testCreateIndexByAnnotationWithExplicitName() {
        try {
            String explicitIndex = "movie_explicit";
            ElasticUtils.Admin.deleteIndex(explicitIndex);
            boolean created = ElasticUtils.Admin.createIndex(Movie.class, explicitIndex);
            assertTrue(created);
            // 清理
            ElasticUtils.Admin.deleteIndex(explicitIndex);
        } catch (Exception e) {
            log.error("Failed to create index with explicit name", e);
        }
    }
    
    @Test
    public void testCreateIndexwithBuilder() {
        boolean exists = ElasticUtils.Admin.existsIndex("articles");
        if (exists) {
            boolean deldeted = ElasticUtils.Admin.deleteIndex("articles");
            assertTrue(deldeted);
        }
        boolean created = ElasticUtils.Admin.createIndex("articles")
                .mapping()
                .field("title_completion", FieldType.COMPLETION)
                .thenCreate();
        assertTrue(created);
    }
    // ==================== existsIndex() 相关测试 ====================
    
    /**
     * 测试检查索引是否存在 - 从 copilot-search 迁移
     * 对应原版 testExistsIndex()
     */
    @Test
    public void testExistsIndex() {
        try {
            // 测试一个可能不存在的索引
            boolean exists = ElasticUtils.Admin.existsIndex("test_nonexistent_index");
            log.info("Index 'test_nonexistent_index' exists: {}", exists);
            assertFalse(exists);
        } catch (Exception e) {
            // ES 未运行时这里会抛异常,属于正常情况
            log.warn("ES not running, skip this test", e);
        }
    }
    
    /**
     * 测试检查索引是否存在(已存在的索引) - 从 copilot-search 迁移
     * 对应原版 ElasticUtilsIndexTest.testExistsIndex()
     */
    @Test
    public void testExistsIndexDynamicMapping() {
        // 防御性清理: 上次测试失败可能残留该索引
        ElasticUtils.Admin.deleteIndex("dynamic_mapping_test");

        ElasticUtils.Admin.createIndex("dynamic_mapping_test").create();
        boolean exists = ElasticUtils.Admin.existsIndex("dynamic_mapping_test");
        assertTrue(exists);

        // 清理
        ElasticUtils.Admin.deleteIndex("dynamic_mapping_test");
    }
    
    // ==================== listIndexNames() / listIndices() 相关测试 ====================
    
    /**
     * 测试列出所有索引 - 从 copilot-search 迁移
     * 对应原版 testListAllIndices()
     */
    @Test
    public void testListAllIndices() {
        try {
            List<String> indices = ElasticUtils.Admin.listIndexNames();
            log.info("Total indices: {}", indices.size());
            indices.forEach(index -> log.info("Index: {}", index));
            
            assertThat(indices).isNotNull();
        } catch (Exception e) {
            log.error("Failed to list indices", e);
        }
    }
    
    /**
     * 测试列出所有索引详情 - 从 copilot-search 迁移
     * 对应原版 IndexTest.testListIndices()
     */
    @Test
    public void testListIndices() {
        List<String> indices = ElasticUtils.Admin.listIndexNames();
        indices.forEach(System.out::println);

        List<Index> indices2 = ElasticUtils.Admin.listIndices();
        indices2.forEach(System.out::println);
    }
    
    // ==================== createIndexAlias() 相关测试 ====================
    
    /**
     * 测试创建和删除别名 - 从 copilot-search 迁移
     * 对应原版 testCreateDelteAlias()
     */
    @Test
    public void testCreateDeleteAlias() {
        try {
            boolean exists = ElasticUtils.Admin.existsIndex("test");
            if (exists) {
                ElasticUtils.Admin.deleteIndex("test");
                ElasticUtils.Admin.deleteIndexAlias("test-2021-01-28", "test");
            }
            boolean indexDeleted = ElasticUtils.Admin.deleteIndex("test-2021-01-28");
            log.info("Index deleted: {}", indexDeleted);
            
            boolean indexCreated = ElasticUtils.Admin.createIndex("test-2021-01-28").create();
            assertTrue(indexCreated);
            boolean created = ElasticUtils.Admin.createIndexAlias("test-2021-01-28", "test");
            assertTrue(created);
            log.info("Alias created: {}", created);
            boolean deleted = ElasticUtils.Admin.deleteIndexAlias("test-2021-01-28", "test");
            assertTrue(deleted);
            log.info("Alias deleted: {}", deleted);
            
        } catch (Exception e) {
            log.error("Failed to test alias operations", e);
        }
    }
    
    // ==================== IndexTemplate 相关测试 ====================
    
    
    @Test
    public void testCreateIndexTemplate() {
        boolean created = ElasticUtils.Admin.putIndexTemplate("template_default")
                // 模式不能用 "*" + order 0: 集群内置 .monitoring-* 等模板同为 priority 0 且匹配同一批索引,
                // ES 规定多个模板同时匹配会拒绝注册; 这里用专属前缀与更高 order
                .patterns("template_default_probe*")
                .order(30)
                .version(1)
                .settings(1)
                .numberOfReplicas(1)
                .thenCreate();
        assertTrue(created);
    }
    
    /**
     * 设定index template, 指定索引的名字以test开头的自动匹配
     * 等价于
     * <pre>
     * PUT _template/tempalate_test
     * {
     *   "index_patterns": ["test*"],
     *   "order": 1,
     *   "settings": {
     *     "number_of_shards": 1,
     *     "number_of_replicas": 2
     *   },
     *   "mappings": {
     *     #关闭日期自动探测
     *     "date_detection": false,
     *     "numeric_detection": true
     *   }
     * }
     * </pre>
     */
    @Test
    public void testCreateIndexTemplateTest() {
        ElasticUtils.Admin.putIndexTemplate("tempalate_test")
                .patterns("test*")
                .order(1)
                .settings(1)
                .numberOfReplicas(1)
                .and()
                .mappings()
                .sourceEnabled(true)
                .dateDetection(false)
                .numericDetection(true)
                .thenCreate();
    }
    
    @Test
    public void testCreateIndexTemplateByRestAPI3() {
        boolean created = ElasticUtils.Admin.putIndexTemplate("event_template", IOUtils.readClassPathFileAsString("index_template.json"));
        assertTrue(created);
    }
    
    /**
     * 测试删除索引模板 - 从 copilot-search 迁移
     * 对应原版 ElasticUtilsIndexTemplateTest.testDeleteIndexTemplate()
     */
    @Test
    public void testDeleteIndexTemplate() {
        // 自带前置: 先建一个独立 pattern 的模板再删除; 不能复用 index_template.json(其 event_* 模式与集群既有 event_template 优先级冲突)
        ElasticUtils.Admin.putIndexTemplate("event_template2", "{\"index_patterns\":[\"event_template2_probe*\"],\"priority\":10,\"template\":{\"settings\":{\"number_of_shards\":1,\"number_of_replicas\":1}}}");
        boolean deleted = ElasticUtils.Admin.deleteIndexTemplate("event_template2");
        assertTrue(deleted);
    }
    
    
    /**
     * 测试通过REST API创建索引模板 - 从 copilot-search 迁移
     * 对应原版 ElasticUtilsIndexTemplateTest.testCreateIndexTemplateByRestAPI()
     */
    @Test
    public void testCreateIndexTemplateByRestAPI() {
        boolean created = ElasticUtils.Admin.putIndexTemplate("event_template",
                IOUtils.readClassPathFileAsString("index_template.json"));
        assertTrue(created);
    }
    
    @Test
    public void testDeleteIndexTemplate2() {
        // 自带前置: 先建一个独立 pattern 的模板再删除; 不能复用 index_template.json(其 event_* 模式与集群既有 event_template 优先级冲突)
        ElasticUtils.Admin.putIndexTemplate("event_template2", "{\"index_patterns\":[\"event_template2_probe*\"],\"priority\":10,\"template\":{\"settings\":{\"number_of_shards\":1,\"number_of_replicas\":1}}}");
        boolean deleted = ElasticUtils.Admin.deleteIndexTemplate("event_template2");
        assertTrue(deleted);
    }
    
    @Test
    public void testCreateIndexTemplateByRestAPI2() {
        boolean created = ElasticUtils.Admin.putIndexTemplate("event_template", IOUtils.readClassPathFileAsString("index_template.json"));
        assertTrue(created);
    }
    
    @Test
    public void testGetIndexTemplate2() {
        Map<String, IndexTemplate> eventTemplate = ElasticUtils.Admin.getIndexTemplate("event_template");
        System.out.println(eventTemplate);
    }
    
    /**
     * 测试获取索引模板 - 从 copilot-search 迁移
     * 对应原版 ElasticUtilsIndexTemplateTest.testGetIndexTemplate()
     */
    @Test
    public void testGetIndexTemplate() {
        Map<String, ?> eventTemplate = ElasticUtils.Admin.getIndexTemplate("event_template");
        log.info("Index template: {}", eventTemplate);
    }
    
    // ==================== reindex() 相关测试 ====================
    
    /**
     * 测试重建索引 - 从 copilot-search 迁移
     * 对应原版 ElasticUtilsTest.testReindex()
     */
    @Test
    public void testReindex() {
        try {
            ElasticUtils.Admin.deleteIndex("blogs_fix");
            AbstractMappingBuilder mappingBuilder = ElasticIndexMappingBuilder.newInstance()
                    .field("content", TEXT)
                    .fields(builder("english", TEXT).analyzer(ENGLISH))
                    .field("keyword", KEYWORD)
                    .and();
            
            boolean created = ElasticUtils.Admin.createIndex("blogs_fix")
                    .mapping(mappingBuilder)
                    .create();
            assertTrue(created);
            
            // 使用 ES 8.x Java Client API 直接构建 Query
	        var filter =
                    co.elastic.clients.elasticsearch._types.query_dsl.Query.of(q -> q
                            .match(m -> m
                                    .field("content")
                                    .query("Hadoop")
                            )
                    );
            
            var response = ElasticUtils.Admin.reindex("blogs", "blogs_fix")
                    .filter(filter)
                    .size(1000)
                    .slices(8)
                    .get();
            
            Thread.sleep(1000);
            
            List<Object> blogsFix = ElasticUtils.Query.query("blogs_fix").queryForList();
            blogsFix.forEach(System.out::println);
            
            log.info("Reindex completed: total={}, created={}, updated={}", 
                    response.total(), response.created(), response.updated());
        } catch (Exception e) {
            log.error("Failed to test reindex", e);
        }
    }
}
