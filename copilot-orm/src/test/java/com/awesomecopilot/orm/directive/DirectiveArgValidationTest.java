package com.awesomecopilot.orm.directive;

import org.apache.velocity.VelocityContext;
import org.apache.velocity.app.VelocityEngine;
import org.apache.velocity.exception.ParseErrorException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.StringWriter;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * #between / #ifEqual 指令的参数校验回归（评审2 P2-2）。
 * <p>
 * 原缺陷：参数写法稍有不合规（数字字面量、${var} 形式、参数个数不对、第4参传数字），
 * 渲染时抛 NPE / 数组越界 / 类型转换异常，堆栈里看不出是哪个模板哪一行，使用者排查动态 SQL
 * 模板只能逐个文件试。修复后要求：
 * ① 数字/字符串字面量边界值按值内联（不再要求必须 $var）；
 * ② ${var}/$!var 引用取绑定名时剥掉 $、!、{}；
 * ③ 参数个数或类型不合法抛 ParseErrorException，消息带模板名和行号。
 */
class DirectiveArgValidationTest {

	private static VelocityEngine engine;

	@BeforeAll
	static void initEngine() {
		Properties p = new Properties();
		p.setProperty("userdirective",
				"com.awesomecopilot.orm.directive.IfNotNull,"
						+ "com.awesomecopilot.orm.directive.IfNull,"
						+ "com.awesomecopilot.orm.directive.Between,"
						+ "com.awesomecopilot.orm.directive.IfEqual,"
						+ "com.awesomecopilot.orm.directive.IfPresent");
		engine = new VelocityEngine(p);
		engine.init();
	}

	private String render(String templateName, String template, Map<String, Object> vars) {
		VelocityContext ctx = new VelocityContext();
		vars.forEach(ctx::put);
		StringWriter out = new StringWriter();
		engine.evaluate(ctx, out, templateName, template);
		return out.toString();
	}

	@Test
	@DisplayName("P2-2: #between 边界给数字字面量时按值内联, 不再 NPE")
	void betweenNumericLiteralsInlined() {
		Map<String, Object> vars = new HashMap<>();
		String out = render("brand.sql", "select * from book where 1=1 #between('price', 70, 100)", vars);
		assertTrue(out.contains("price BETWEEN 70 AND 100"), "数字字面量应直接内联进 SQL: " + out);
	}

	@Test
	@DisplayName("P2-2: #between 边界给 ${var} 形式时绑定名剥掉大括号")
	void betweenDollarBraceResolvesBindingName() {
		Map<String, Object> vars = new HashMap<>();
		vars.put("low", 10);
		vars.put("high", 20);
		String out = render("brand.sql", "select * from book where 1=1 #between('price', ${low}, ${high})", vars);
		assertTrue(out.contains(":low") && out.contains(":high"),
				"绑定名应为 :low/:high, 不能带 ${}: " + out);
		assertTrue(!out.contains(":{"), "绑定名里混进了大括号: " + out);
	}

	@Test
	@DisplayName("P2-2: #between 只给两个参数时抛带模板名和行号的 ParseErrorException")
	void betweenTooFewArgsThrowsParseError() {
		Map<String, Object> vars = new HashMap<>();
		vars.put("low", 10);
		ParseErrorException e = assertThrows(ParseErrorException.class,
				() -> render("attr.sql", "select * from book where 1=1 #between('price', $low)", vars));
		assertTrue(e.getMessage().contains("attr.sql"), "异常消息缺模板名: " + e.getMessage());
	}

	@Test
	@DisplayName("P2-2: #between 第4参(连接符)传数字时抛带模板名的 ParseErrorException")
	void betweenOperatorMustBeString() {
		Map<String, Object> vars = new HashMap<>();
		vars.put("low", 10);
		vars.put("high", 20);
		ParseErrorException e = assertThrows(ParseErrorException.class,
				() -> render("attr.sql", "select * from book where 1=1 #between('price', $low, $high, 5)", vars));
		assertTrue(e.getMessage().contains("attr.sql"), "异常消息缺模板名: " + e.getMessage());
	}

	@Test
	@DisplayName("P2-2: #ifEqual 输出段传数字时抛带模板名的 ParseErrorException")
	void ifEqualOutputMustBeString() {
		Map<String, Object> vars = new HashMap<>();
		vars.put("status", 1);
		ParseErrorException e = assertThrows(ParseErrorException.class,
				() -> render("order.sql", "select * from book where 1=1 #ifEqual($status, 1, 42, 0)", vars));
		assertTrue(e.getMessage().contains("order.sql"), "异常消息缺模板名: " + e.getMessage());
	}

	@Test
	@DisplayName("P2-2: #ifEqual 只给三个参数时抛带模板名的 ParseErrorException(此前数组越界)")
	void ifEqualTooFewArgsThrowsParseError() {
		Map<String, Object> vars = new HashMap<>();
		vars.put("status", 1);
		ParseErrorException e = assertThrows(ParseErrorException.class,
				() -> render("order.sql", "select * from book where 1=1 #ifEqual($status, 1, ' and a = 1')", vars));
		assertTrue(e.getMessage().contains("order.sql"), "异常消息缺模板名: " + e.getMessage());
	}

	@Test
	@DisplayName("回归: #between 常规 $var 用法不受影响")
	void betweenNormalUsageKeepsWorking() {
		Map<String, Object> vars = new HashMap<>();
		vars.put("low", 10);
		vars.put("high", null);
		String out = render("brand.sql", "select * from book where 1=1 #between('price', $low, $high)", vars);
		assertEquals("select * from book where 1=1 AND price >= :low", out.trim());
	}

	@Test
	@DisplayName("回归: #ifEqual 常规用法不受影响")
	void ifEqualNormalUsageKeepsWorking() {
		Map<String, Object> vars = new HashMap<>();
		vars.put("status", 1);
		String out = render("brand.sql",
				"select * from book where 1=1 #ifEqual($status, 1, ' and on_sale = 1', ' and on_sale = 0')", vars);
		assertTrue(out.contains("and on_sale = 1"), out);
	}
}
