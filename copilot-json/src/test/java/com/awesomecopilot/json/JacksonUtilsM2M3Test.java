package com.awesomecopilot.json;

import com.awesomecopilot.json.jackson.JacksonUtils;
import org.junit.jupiter.api.Test;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * M2/M3 修复回归测试（2026-10-18）。
 * <p>
 * M2: toJson/toBytes 对 String 入参原样透传，javadoc 已显式声明双语义。
 * 本类锁定透传行为不变，同时验证 formatJsonString 是安全嵌入 JSON 值位的正确选择。
 * <p>
 * M3: isValidJson 改用严格 mapper，不受全局 ALLOW_SINGLE_QUOTES 影响。
 * 单引号 JSON、尾随垃圾均返回 false。
 */
public class JacksonUtilsM2M3Test {

    // ============================== M2: toJson/toBytes String 透传 ==============================

    /**
     * toJson 对 String 入参原样透传，不做 JSON 转义。
     */
    @Test
    public void toJsonStringPassThrough() {
        assertThat(JacksonUtils.toJson("abc")).isEqualTo("abc");
    }

    /**
     * toJson 对含引号的 String 也原样透传——这是 javadoc 显式声明的行为，不是 bug。
     */
    @Test
    public void toJsonStringWithQuotesPassThrough() {
        String input = "He said \"hello\"";
        assertThat(JacksonUtils.toJson(input)).isEqualTo(input);
    }

    /**
     * toJson(null) 返回 null。
     */
    @Test
    public void toJsonNullReturnsNull() {
        assertThat(JacksonUtils.toJson(null)).isNull();
    }

    /**
     * toBytes 对 String 入参按 UTF-8 原样转字节，不做 JSON 转义。
     */
    @Test
    public void toBytesStringPassThrough() {
        String input = "abc";
        assertThat(JacksonUtils.toBytes(input)).isEqualTo(input.getBytes(UTF_8));
    }

    /**
     * toBytes(null) 返回 null。
     */
    @Test
    public void toBytesNullReturnsNull() {
        assertThat(JacksonUtils.toBytes(null)).isNull();
    }

    /**
     * formatJsonString 是安全嵌入 JSON 值位的正确选择——输出带双引号包裹、内部转义。
     */
    @Test
    public void formatJsonStringSafelyEscapes() {
        // 含引号、反斜杠、换行的输入都能正确转义
        assertThat(JacksonUtils.formatJsonString("abc")).isEqualTo("\"abc\"");
        assertThat(JacksonUtils.formatJsonString("He said \"hello\"")).isEqualTo("\"He said \\\"hello\\\"\"");
        assertThat(JacksonUtils.formatJsonString("line1\nline2")).isEqualTo("\"line1\\nline2\"");
        assertThat(JacksonUtils.formatJsonString("back\\slash")).isEqualTo("\"back\\\\slash\"");
    }

    /**
     * 演示 javadoc 中警告的场景：手工拼报文用 toJson 嵌入用户输入会产出非法 JSON，
     * 而用 formatJsonString 则安全。
     */
    @Test
    public void manualJsonConstructionDemonstration() {
        String userInput = "value with \"quotes\"";

        // toJson 透传 → 手工拼出的报文非法
        String unsafe = "{\"key\":\"" + JacksonUtils.toJson(userInput) + "\"}";
        assertThat(unsafe).isEqualTo("{\"key\":\"value with \"quotes\"\"}");
        assertThat(JacksonUtils.isValidJson(unsafe)).isFalse();

        // formatJsonString 安全转义 → 拼出的报文合法（但注意 formatJsonString 输出已含双引号）
        String safe = "{\"key\":" + JacksonUtils.formatJsonString(userInput) + "}";
        assertThat(JacksonUtils.isValidJson(safe)).isTrue();
    }

    // ============================== M3: isValidJson 严格校验 ==============================

    /**
     * 标准双引号 JSON 判 true。
     */
    @Test
    public void isValidJsonAcceptsStandardJson() {
        assertThat(JacksonUtils.isValidJson("{\"name\":\"Rico\"}")).isTrue();
        assertThat(JacksonUtils.isValidJson("[1,2,3]")).isTrue();
        assertThat(JacksonUtils.isValidJson("\"hello\"")).isTrue();
        assertThat(JacksonUtils.isValidJson("42")).isTrue();
        assertThat(JacksonUtils.isValidJson("true")).isTrue();
        assertThat(JacksonUtils.isValidJson("null")).isTrue();
    }

    /**
     * 单引号 JSON 判 false——M3 修复前返回 true（全局 ALLOW_SINGLE_QUOTES 导致假阳性）。
     */
    @Test
    public void isValidJsonRejectsSingleQuotedJson() {
        assertThat(JacksonUtils.isValidJson("{'name':'Rico'}")).isFalse();
        assertThat(JacksonUtils.isValidJson("{'key':'value'}")).isFalse();
    }

    /**
     * 尾随垃圾判 false——严格校验不允许合法 JSON 后有多余内容。
     */
    @Test
    public void isValidJsonRejectsTrailingGarbage() {
        assertThat(JacksonUtils.isValidJson("{\"a\":1}garbage")).isFalse();
        assertThat(JacksonUtils.isValidJson("[1,2]xxx")).isFalse();
    }

    /**
     * null/blank 判 false。
     */
    @Test
    public void isValidJsonRejectsNullAndBlank() {
        assertThat(JacksonUtils.isValidJson(null)).isFalse();
        assertThat(JacksonUtils.isValidJson("")).isFalse();
        assertThat(JacksonUtils.isValidJson("   ")).isFalse();
    }

    /**
     * 明显非法 JSON 判 false。
     */
    @Test
    public void isValidJsonRejectsInvalidJson() {
        assertThat(JacksonUtils.isValidJson("{invalid}")).isFalse();
        assertThat(JacksonUtils.isValidJson("not json at all")).isFalse();
        assertThat(JacksonUtils.isValidJson("{key: value}")).isFalse();
    }
}
