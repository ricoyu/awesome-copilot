package com.awesomecopilot.json;

import com.awesomecopilot.json.jsonpath.JsonPathUtils;
import com.awesomecopilot.json.jsonpath.context.DocumentContext;
import com.jayway.jsonpath.Option;
import com.jayway.jsonpath.ReadContext;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * JsonContext 写操作与 limit() 的配置隔离回归测试。
 * <p>
 * 本类同时覆盖两条边界, 防止任何一侧被改坏:
 * 1) 写操作(set/delete/add/put/renameKey)确实作用于当前文档 —— 不许为了"隔离"把写面改没;
 * 2) 写操作与 limit() 不改变 Configuration 共享实例的选项/监听器 —— 其他文档的读取
 *    结果不因某个 ctx 做过写操作而变化。
 * <p>
 * 依据: json-path 3.x 的 Configuration 是不可变对象(字段 final, options 为
 * Collections.unmodifiableSet), addOptions/setEvaluationListeners 均返回新实例;
 * JsonContext 各写方法丢弃返回值只取 modified 路径列表, 因此共享配置不受影响。
 * 若未来有人把 JsonContext 改成持有可变配置、或库升级改变该语义, 本类第 2 组用例会变红。
 */
public class JsonContextIsolationTest {

    private static final String JSON = "{\"a\":\"v1\",\"list\":[10,20,30,40,50],"
            + "\"obj\":{\"k\":\"old\"},\"tmp\":42}";

    private DocumentContext parse(String json) {
        return (DocumentContext) JsonPathUtils.parse(json);
    }

    // ---------- 第 1 组: 写操作本身生效 ----------

    @Test
    public void deleteRemovesNodeFromCurrentDocument() {
        DocumentContext ctx = parse(JSON);
        ctx.delete("$.tmp");
        assertThat((Object) ctx.read("$.a")).isEqualTo("v1");
        assertThat(JsonPathUtils.ifExists(ctx, "$.tmp")).isFalse();
    }

    @Test
    public void setAddPutRenameKeyAllApply() {
        DocumentContext ctx = parse(JSON);
        ctx.set("$.a", "v2");
        assertThat((Object) ctx.read("$.a")).isEqualTo("v2");

        ctx.add("$.list", 60);
        List<?> list = ctx.read("$.list");
        assertThat(list.size()).isEqualTo(6);
        assertThat(list.contains(60)).isTrue();

        ctx.put("$.obj", "k2", "v");
        assertThat((Object) ctx.read("$.obj.k2")).isEqualTo("v");

        ctx.renameKey("$.obj", "k", "kRenamed");
        assertThat((Object) ctx.read("$.obj.kRenamed")).isEqualTo("old");
    }

    // ---------- 第 2 组: 写操作/limit 不污染共享配置 ----------

    @Test
    public void writeOpsDoNotAddAsPathListOptionToSharedConfiguration() {
        DocumentContext ctx = parse(JSON);
        ctx.delete("$.tmp");
        ctx.set("$.a", "v2");
        ctx.add("$.list", 60);
        ctx.put("$.obj", "k2", "v");
        ctx.renameKey("$.obj", "k", "kRenamed");

        // 写操作若把 AS_PATH_LIST 追加进共享配置, 下面两个读取会拿到路径字符串列表而不是值
        assertThat(ctx.configuration().containsOption(Option.AS_PATH_LIST)).isFalse();
        assertThat((Object) ctx.read("$.a")).isEqualTo("v2");
        assertThat((Object) JsonPathUtils.readNode(JSON, "$.a")).isEqualTo("v1");
    }

    @Test
    public void typedEntryStillReturnsValueAfterWriteOp() {
        // ElasticUtils 错误处理走的就是这个入口: 若配置被污染, 这里会拿到列表而非字符串
        DocumentContext ctx = parse(JSON);
        ctx.delete("$.tmp");
        assertThat(JsonPathUtils.readNode(JSON, "$.a", String.class)).isEqualTo("v1");
        assertThat((Object) ctx.read("$.a", String.class)).isEqualTo("v1");
    }

    @Test
    public void limitAffectsOnlyTheReturnedContext() {
        DocumentContext original = parse(JSON);
        ReadContext limited = original.limit(2);

        List<Integer> truncated = limited.read("$.list[*]");
        assertThat(truncated).hasSize(2);
        // 原 ctx 与新建 ctx 都不受 limit 残留监听器影响
        assertThat(original.configuration().getEvaluationListeners()).isEmpty();
        List<Integer> full = parse(JSON).read("$.list[*]");
        assertThat(full).hasSize(5);
    }

    @Test
    public void concurrentWriteOpsKeepSharedReadsCorrect() throws InterruptedException {
        int threads = 8;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger failures = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            Thread t = new Thread(() -> {
                try {
                    start.await();
                    DocumentContext ctx = parse("{\"x\":1,\"d\":\"t\"}");
                    ctx.delete("$.x");
                    ctx.limit(1);
                    if (JsonPathUtils.ifExists(ctx, "$.x")) {
                        failures.incrementAndGet();
                    }
                } catch (Exception e) {
                    failures.incrementAndGet();
                } finally {
                    done.countDown();
                }
            }, "iso-test-" + i);
            t.setDaemon(true);
            t.start();
        }
        start.countDown();
        assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();

        // 并发写后, 全局入口读取仍返回正常值(不是路径列表, 不是被 limit 截断)
        assertThat(failures.get()).isZero();
        assertThat((Object) JsonPathUtils.readNode("{\"x\":1}", "$.x")).isEqualTo(1);
    }
}
