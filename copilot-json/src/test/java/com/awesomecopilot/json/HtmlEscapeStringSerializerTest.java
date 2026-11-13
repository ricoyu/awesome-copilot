package com.awesomecopilot.json;

import com.awesomecopilot.common.lang.utils.StringUtils;
import com.awesomecopilot.json.jackson.annotation.UnescapeHtml;
import com.awesomecopilot.json.jackson.serializer.HtmlEscapeStringSerializer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.module.SimpleModule;
import lombok.Data;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 评审 H8 项配套测试：HtmlEscapeStringSerializer 三项修复。
 * <p>
 * ① 单引号不转义：HTML4 实体表不含单引号，{@code '} 需补 {@code &#39;}，
 *    否则 {@code onclick='alert(1)'} 类单引号属性上下文注入穿透。
 * ② 二次转义：已转义输入 {@code &lt;} 再转义变 {@code &amp;lt;}，
 *    改为 unescape-then-escape 幂等实现。
 * ③ 豁免粒度过粗：{@code @UnescapeHtml} 仅 TYPE 级，补 FIELD 级支持。
 * <p>
 * Copyright: (C), 2026-10-16
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 */
public class HtmlEscapeStringSerializerTest {

	private ObjectMapper mapperWithXss() {
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(String.class, new HtmlEscapeStringSerializer());
		mapper = mapper.rebuild().addModule(module).build();
		return mapper;
	}

	// ========== H8-① 单引号转义 ==========

	@Test
	public void escapeHtml4_singleQuote_escapedToApos() {
		assertThat(StringUtils.escapeHtml4("'")).isEqualTo("&#39;");
	}

	@Test
	public void escapeHtml4_singleQuoteAttributeContext_blocked() {
		// 修复前：' onmouseover='alert(1) 原样穿过，单引号属性上下文注入
		String input = "' onmouseover='alert(1)'";
		String escaped = StringUtils.escapeHtml4(input);
		assertThat(escaped).doesNotContain("'");
		assertThat(escaped).contains("&#39;");
	}

	@Test
	public void serializer_singleQuoteEscaped() throws Exception {
		ObjectMapper mapper = mapperWithXss();
		Holder holder = new Holder();
		holder.value = "it's a test";

		String json = mapper.writeValueAsString(holder);
		assertThat(json).contains("it&#39;s a test");
		assertThat(json).doesNotContain("it's a test");
	}

	// ========== H8-② 幂等（不再二次转义） ==========

	@Test
	public void escapeHtml4_idempotent_alreadyEscapedLt() {
		// 修复前：&lt; → &amp;lt;（二次转义）
		String input = "&lt;script&gt;";
		String result = StringUtils.escapeHtml4(input);
		assertThat(result).isEqualTo("&lt;script&gt;");
	}

	@Test
	public void escapeHtml4_idempotent_alreadyEscapedAmp() {
		String input = "&amp;lt;";
		String result = StringUtils.escapeHtml4(input);
		assertThat(result).isEqualTo("&amp;lt;");
	}

	@Test
	public void escapeHtml4_idempotent_alreadyEscapedQuot() {
		String input = "&quot;hello&quot;";
		String result = StringUtils.escapeHtml4(input);
		assertThat(result).isEqualTo("&quot;hello&quot;");
	}

	@Test
	public void escapeHtml4_idempotent_alreadyEscapedApos() {
		String input = "&#39;hello&#39;";
		String result = StringUtils.escapeHtml4(input);
		assertThat(result).isEqualTo("&#39;hello&#39;");
	}

	@Test
	public void escapeHtml4_idempotent_doubleEscape() {
		// 两次调用结果与一次调用相同
		String input = "<script>alert('xss')</script>";
		String once = StringUtils.escapeHtml4(input);
		String twice = StringUtils.escapeHtml4(once);
		assertThat(twice).isEqualTo(once);
	}

	@Test
	public void escapeHtml4_rawInput_stillEscaped() {
		// 幂等不能改废原始转义能力
		String input = "<script>alert('xss')</script>";
		String escaped = StringUtils.escapeHtml4(input);
		assertThat(escaped).contains("&lt;script&gt;");
		assertThat(escaped).contains("&#39;");
		assertThat(escaped).doesNotContain("<script>");
	}

	// ========== H8-③ 字段级 @UnescapeHtml ==========

	@Data
	public static class FieldLevelExempt {
		@UnescapeHtml
		private String htmlContent;
		private String name;
	}

	@Test
	public void fieldLevelExempt_onlyAnnotatedFieldSkipped() throws Exception {
		ObjectMapper mapper = mapperWithXss();
		FieldLevelExempt obj = new FieldLevelExempt();
		obj.setHtmlContent("<b>bold</b>");
		obj.setName("<script>alert(1)</script>");

		String json = mapper.writeValueAsString(obj);
		// 标注了 @UnescapeHtml 的字段原样输出
		assertThat(json).contains("<b>bold</b>");
		// 未标注的字段照常转义
		assertThat(json).contains("&lt;script&gt;");
	}

	@Data
	@UnescapeHtml
	public static class ClassLevelExempt {
		private String htmlContent;
		private String name;
	}

	@Test
	public void classLevelExempt_allFieldsSkipped() throws Exception {
		ObjectMapper mapper = mapperWithXss();
		ClassLevelExempt obj = new ClassLevelExempt();
		obj.setHtmlContent("<b>bold</b>");
		obj.setName("<script>alert(1)</script>");

		String json = mapper.writeValueAsString(obj);
		assertThat(json).contains("<b>bold</b>");
		assertThat(json).contains("<script>alert(1)</script>");
	}

	@Data
	public static class NoExempt {
		private String name;
	}

	@Test
	public void noExempt_allFieldsEscaped() throws Exception {
		ObjectMapper mapper = mapperWithXss();
		NoExempt obj = new NoExempt();
		obj.setName("<script>alert(1)</script>");

		String json = mapper.writeValueAsString(obj);
		assertThat(json).contains("&lt;script&gt;");
		assertThat(json).doesNotContain("<script>");
	}

	// ========== 既有行为基准 ==========

	@Test
	public void escapeHtml4_rmbSign_preserved() {
		assertThat(StringUtils.escapeHtml4("¥259.00")).isEqualTo("¥259.00");
	}

	@Test
	public void escapeHtml4_null_returnsNull() {
		assertThat(StringUtils.escapeHtml4(null)).isNull();
	}

	@Data
	public static class Holder {
		private String value;
	}
}
