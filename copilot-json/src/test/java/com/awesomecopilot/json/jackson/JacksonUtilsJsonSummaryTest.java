package com.awesomecopilot.json.jackson;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * M19 回归测试（2026-10-18）。
 * <p>
 * 锁定 JacksonUtils.jsonSummary 不再携带报文原文 preview，
 * 只输出 length + hash，避免 token/身份证/手机号等敏感信息进日志。
 * <p>
 * 判断标准：若把 jsonSummary 改回携带 preview 的旧实现，本类测试会变红。
 */
public class JacksonUtilsJsonSummaryTest {

    /**
     * null 输入返回 "null" 字符串。
     */
    @Test
    public void jsonSummaryNullReturnsNullString() {
        assertThat(JacksonUtils.jsonSummary(null)).isEqualTo("null");
    }

    /**
     * 短报文（&lt;= 旧 preview 长度 128）也不输出原文——M19 修复后一律不携带内容。
     */
    @Test
    public void jsonSummaryShortJsonDoesNotLeakContent() {
        String json = "{\"token\":\"sk-abc123secret\",\"userId\":\"42\"}";
        String summary = JacksonUtils.jsonSummary(json);

        // 摘要只含 length 和 hash，不含原文任何片段
        assertThat(summary).contains("length=" + json.length());
        assertThat(summary).contains("hash=");
        assertThat(summary).doesNotContain("sk-abc123secret");
        assertThat(summary).doesNotContain("token");
        assertThat(summary).doesNotContain("preview");
    }

    /**
     * 长报文（> 旧 preview 长度 128）不输出前 128 字符原文。
     */
    @Test
    public void jsonSummaryLongJsonDoesNotLeakContent() {
        // 构造一段含敏感信息的长报文
        StringBuilder sb = new StringBuilder("{\"data\":\"");
        for (int i = 0; i < 200; i++) {
            sb.append("x");
        }
        sb.append("\",\"idCard\":\"310101199001011234\"}");
        String json = sb.toString();

        String summary = JacksonUtils.jsonSummary(json);

        // 只含 length + hash，不含原文
        assertThat(summary).contains("length=" + json.length());
        assertThat(summary).contains("hash=");
        assertThat(summary).doesNotContain("310101199001011234");
        assertThat(summary).doesNotContain("idCard");
        assertThat(summary).doesNotContain("preview");
        assertThat(summary).doesNotContain("xxxx");
    }

    /**
     * 相同报文每次摘要的 hash 一致（确定性）。
     */
    @Test
    public void jsonSummarySameJsonSameHash() {
        String json = "{\"key\":\"value\"}";
        String first = JacksonUtils.jsonSummary(json);
        String second = JacksonUtils.jsonSummary(json);

        assertThat(first).isEqualTo(second);
    }

    /**
     * 不同报文的 hash 不同（区分度）。
     */
    @Test
    public void jsonSummaryDifferentJsonDifferentHash() {
        String json1 = "{\"a\":1}";
        String json2 = "{\"b\":2}";

        assertThat(JacksonUtils.jsonSummary(json1)).isNotEqualTo(JacksonUtils.jsonSummary(json2));
    }
}
