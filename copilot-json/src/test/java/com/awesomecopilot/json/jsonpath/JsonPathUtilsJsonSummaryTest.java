package com.awesomecopilot.json.jsonpath;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * M19 回归测试（2026-10-18）。
 * <p>
 * 锁定 JsonPathUtils.jsonSummary 不再携带报文原文 preview，
 * 只输出 length + hash，避免 token/身份证/手机号等敏感信息进日志。
 * <p>
 * 判断标准：若把 jsonSummary 改回携带 preview 的旧实现，本类测试会变红。
 */
public class JsonPathUtilsJsonSummaryTest {

    /**
     * null 输入返回 "null" 字符串。
     */
    @Test
    public void jsonSummaryNullReturnsNullString() {
        assertThat(JsonPathUtils.jsonSummary(null)).isEqualTo("null");
    }

    /**
     * 短报文也不输出原文——M19 修复后一律不携带内容。
     */
    @Test
    public void jsonSummaryShortJsonDoesNotLeakContent() {
        String json = "{\"phone\":\"13812345678\",\"name\":\"张三\"}";
        String summary = JsonPathUtils.jsonSummary(json);

        assertThat(summary).contains("length=" + json.length());
        assertThat(summary).contains("hash=");
        assertThat(summary).doesNotContain("13812345678");
        assertThat(summary).doesNotContain("phone");
        assertThat(summary).doesNotContain("preview");
    }

    /**
     * 长报文不输出前 128 字符原文。
     */
    @Test
    public void jsonSummaryLongJsonDoesNotLeakContent() {
        StringBuilder sb = new StringBuilder("{\"accessToken\":\"Bearer eyJhbGciOi");
        for (int i = 0; i < 200; i++) {
            sb.append("A");
        }
        sb.append("\"}");
        String json = sb.toString();

        String summary = JsonPathUtils.jsonSummary(json);

        assertThat(summary).contains("length=" + json.length());
        assertThat(summary).contains("hash=");
        assertThat(summary).doesNotContain("eyJhbGciOi");
        assertThat(summary).doesNotContain("accessToken");
        assertThat(summary).doesNotContain("preview");
        assertThat(summary).doesNotContain("AAAA");
    }

    /**
     * 相同报文每次摘要结果一致（确定性）。
     */
    @Test
    public void jsonSummarySameJsonSameResult() {
        String json = "{\"key\":\"value\"}";
        assertThat(JsonPathUtils.jsonSummary(json)).isEqualTo(JsonPathUtils.jsonSummary(json));
    }

    /**
     * 不同报文摘要不同（区分度）。
     */
    @Test
    public void jsonSummaryDifferentJsonDifferentResult() {
        assertThat(JsonPathUtils.jsonSummary("{\"a\":1}"))
                .isNotEqualTo(JsonPathUtils.jsonSummary("{\"b\":2}"));
    }
}
