package com.awesomecopilot.json;

import com.awesomecopilot.json.exception.JacksonException;
import com.awesomecopilot.json.jackson.JacksonUtils;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * JacksonUtils 门面契约回归测试:
 * 1) 空输入侧——所有 JSON 入参方法对 null/blank 统一返回 null(toList 按集合惯例返回空列表,
 *    下游 JedisUtils 直接遍历返回值, 返回 null 会当场 NPE);
 * 2) 失败侧——解析过程中的异常统一包成 JacksonException(cause 保留), 不允许
 *    IllegalArgumentException、未包装的 RuntimeException、受检 Exception 这三种形态外漏;
 * 3) toJsonNode 不再声明受检 throws Exception, 调用方无需被迫 catch/throws.
 */
public class JacksonUtilsContractTest {

	// ---- 基准侧: 用测试锁定"已经是正确形态"的既有行为, 防止统一改动时把它们改坏 ----

	@Test
	public void toObjectBlankStringReturnsNull() {
		assertThat(JacksonUtils.toObject((String) null, Person.class)).isNull();
		assertThat(JacksonUtils.toObject("  ", Person.class)).isNull();
	}

	@Test
	public void toMapBlankStringReturnsNull() {
		assertThat(JacksonUtils.toMap((String) null)).isNull();
		assertThat(JacksonUtils.toMap("")).isNull();
	}

	@Test
	public void toListBlankStringReturnsEmptyList() {
		assertThat(JacksonUtils.toList("", Person.class)).isEmpty();
		assertThat(JacksonUtils.toList(null, Person.class)).isEmpty();
	}

	@Test
	public void toObjectValidJsonStillWorks() {
		Person p = JacksonUtils.toObject("{\"name\":\"Tom\",\"age\":18}", Person.class);
		assertThat(p.getName()).isEqualTo("Tom");
		assertThat(p.getAge()).isEqualTo(18);
	}

	// ---- 空输入侧统一: 此前 toGenericMap 返回 emptyMap、parseObject/toJsonNode 直接抛错 ----

	@Test
	public void toGenericMapBlankStringReturnsNull() {
		assertThat(JacksonUtils.toGenericMap((String) null)).isNull();
		assertThat(JacksonUtils.toGenericMap(" ")).isNull();
	}

	@Test
	public void parseObjectBlankStringReturnsNull() {
		assertThat(JacksonUtils.parseObject(null)).isNull();
		assertThat(JacksonUtils.parseObject("")).isNull();
	}

	@Test
	public void toObjectNullBytesReturnsNull() {
		assertThat(JacksonUtils.toObject((byte[]) null, Person.class)).isNull();
	}

	@Test
	public void toObjectEmptyBytesReturnsNull() {
		assertThat(JacksonUtils.toObject(new byte[0], Person.class)).isNull();
	}

	@Test
	public void toJsonNodeBlankStringReturnsNull() throws Exception {
		// 修复前: null 入参由 Jackson 抛出未包装的 IllegalArgumentException, 空串走顶层校验抛 IllegalArgumentException
		ObjectNode node = JacksonUtils.toJsonNode("   ");
		assertThat(node).isNull();
		assertThat(JacksonUtils.toJsonNode(null)).isNull();
	}

	@Test
	public void toJsonNodeValidJsonStillWorks() throws Exception {
		ObjectNode node = JacksonUtils.toJsonNode("{\"a\":1}");
		assertThat(node.get("a").asInt()).isEqualTo(1);
	}

	// ---- 失败侧统一: 一律 JacksonException, cause 链保留原始异常 ----

	@Test
	public void parseObjectInvalidJsonThrowsJacksonException() {
		assertThatThrownBy(() -> JacksonUtils.parseObject("{bad json"))
				.isInstanceOf(JacksonException.class)
				.hasCauseInstanceOf(Exception.class);
	}

	@Test
	public void parseObjectTopLevelArrayThrowsJacksonException() {
		assertThatThrownBy(() -> JacksonUtils.parseObject("[1,2]"))
				.isInstanceOf(JacksonException.class);
	}

	@Test
	public void toJsonNodeTopLevelArrayThrowsJacksonException() {
		// 修复前: 抛出的是未经包装的 IllegalArgumentException; 顶层不是对象属于内容不匹配, 统一进 JacksonException
		assertThatThrownBy(() -> JacksonUtils.toJsonNode("[1,2]"))
				.isInstanceOf(JacksonException.class);
	}

	@Test
	public void toJsonNodeInvalidJsonThrowsJacksonException() {
		// 修复前: 受检 JsonProcessingException 沿 throws Exception 直接外漏
		assertThatThrownBy(() -> JacksonUtils.toJsonNode("{bad json"))
				.isInstanceOf(JacksonException.class)
				.hasCauseInstanceOf(Exception.class);
	}

	@Test
	public void toObjectDirtyJsonThrowsJacksonException() {
		// String 版本来就抛 JacksonException, 这条用例锁定它不被改坏
		assertThatThrownBy(() -> JacksonUtils.toObject("{bad json", Person.class))
				.isInstanceOf(JacksonException.class);
	}

	// 测试夹具: 带 getter/setter 的普通类(全局 mapper 只认标准访问器)
	public static class Person {
		private String name;
		private int age;

		public String getName() {
			return name;
		}

		public void setName(String name) {
			this.name = name;
		}

		public int getAge() {
			return age;
		}

		public void setAge(int age) {
			this.age = age;
		}
	}
}
