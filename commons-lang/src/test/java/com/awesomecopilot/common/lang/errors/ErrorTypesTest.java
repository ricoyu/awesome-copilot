package com.awesomecopilot.common.lang.errors;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ErrorTypes 错误码体系的契约测试：码值唯一、除保留码外一律 5 位定长
 * （3 位 HTTP status 前缀 + 2 位段内序号）、前缀与所在分组注释一致、
 * 国际化模板 key 不与相邻枚举复制混淆、文案与枚举名语义一致。
 * <p>
 * Copyright: Copyright (c) 2020-06-14 11:03
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class ErrorTypesTest {

	/**
	 * 每个枚举的码值必须唯一
	 */
	@Test
	public void testCodesAreUnique() {
		Set<String> seen = new HashSet<>();
		for (ErrorTypes t : ErrorTypes.values()) {
			assertTrue(seen.add(t.code()), "码值 " + t.code() + " 被 " + t.name() + " 重复定义");
		}
	}

	/**
	 * 除保留码 SUCCESS("0") 与 FAIL("1") 外, 码值必须是 5 位数字,
	 * 且前 3 位是体系内允许的 HTTP status 前缀
	 */
	@Test
	public void testCodeIsFiveDigitWithHttpPrefix() {
		Set<String> allowedPrefixes = Set.of("400", "401", "403", "404", "405", "429", "500", "504");
		for (ErrorTypes t : ErrorTypes.values()) {
			if (t == ErrorTypes.SUCCESS || t == ErrorTypes.FAIL) {
				continue;
			}
			String code = t.code();
			assertTrue(code.length() == 5 && code.chars().allMatch(Character::isDigit),
					t.name() + " 的码值 " + code + " 必须是 5 位数字");
			assertTrue(allowedPrefixes.contains(code.substring(0, 3)),
					t.name() + " 的码值 " + code + " 前 3 位不是允许的 HTTP status 前缀");
		}
	}

	/**
	 * 每个码值的前 3 位必须与其所在分组注释声明的 HTTP status 一致,
	 * 47 个枚举必须全部登记, 新增枚举漏登记会直接失败
	 */
	@Test
	public void testCodePrefixMatchesGroup() {
		Map<ErrorTypes, String> expectedPrefix = new HashMap<>();
		// 400 段: 请求本身不合法
		expectedPrefix.put(ErrorTypes.BAD_REQUEST, "400");
		expectedPrefix.put(ErrorTypes.VALIDATION_FAIL, "400");
		expectedPrefix.put(ErrorTypes.DUPLICATE_SUBMISSION, "400");
		expectedPrefix.put(ErrorTypes.MAX_UPLOAD_SIZE_EXCEEDED, "400");
		expectedPrefix.put(ErrorTypes.MISSING_TENANT_ID, "400");
		// 401 段: 认证/凭证失败
		expectedPrefix.put(ErrorTypes.TOKEN_MISSING, "401");
		expectedPrefix.put(ErrorTypes.TOKEN_INVALID, "401");
		expectedPrefix.put(ErrorTypes.OAUTH2_GET_TOKENKEY_ERROR, "401");
		expectedPrefix.put(ErrorTypes.TOKEN_EXPIRED, "401");
		expectedPrefix.put(ErrorTypes.MISSING_IDEMPOTENT_TOKEN, "401");
		expectedPrefix.put(ErrorTypes.USERNAME_PASSWORD_MISMATCH, "401");
		expectedPrefix.put(ErrorTypes.ACCOUNT_LOCKED, "401");
		expectedPrefix.put(ErrorTypes.ACCOUNT_DISABLED, "401");
		expectedPrefix.put(ErrorTypes.ACCOUNT_EXPIRED, "401");
		expectedPrefix.put(ErrorTypes.PASSWORD_EXPIRED, "401");
		expectedPrefix.put(ErrorTypes.ALREADY_LOGIN, "401");
		expectedPrefix.put(ErrorTypes.FIRST_LOGIN, "401");
		expectedPrefix.put(ErrorTypes.MISSING_AUTHORIZATION, "401");
		expectedPrefix.put(ErrorTypes.RSA_DECRYPT_FAIL, "401");
		expectedPrefix.put(ErrorTypes.TIMESTAMP_MISSING, "401");
		expectedPrefix.put(ErrorTypes.TIMESTAMP_INVALID, "401");
		expectedPrefix.put(ErrorTypes.INVALID_URI_ACCESS, "401");
		expectedPrefix.put(ErrorTypes.TIMESTAMP_MISMATCH, "401");
		expectedPrefix.put(ErrorTypes.SMS_CODE_NOT_FOUND, "401");
		expectedPrefix.put(ErrorTypes.SMS_CODE_EXPIRED, "401");
		expectedPrefix.put(ErrorTypes.API_SIGN_FAILED, "401");
		expectedPrefix.put(ErrorTypes.SMS_CODE_MISMATCH, "401");
		// 403 段: 已认证但无权限
		expectedPrefix.put(ErrorTypes.ACCESS_DENIED, "403");
		// 404 段: 资源不存在
		expectedPrefix.put(ErrorTypes.NOT_FOUND, "404");
		expectedPrefix.put(ErrorTypes.GATEWAY_NOT_FOUND_SERVICE, "404");
		// 405 段: 方法不对
		expectedPrefix.put(ErrorTypes.METHOD_NOT_ALLOWED, "405");
		// 429 段: 限流/熔断
		expectedPrefix.put(ErrorTypes.TOO_MANY_REQUESTS, "429");
		expectedPrefix.put(ErrorTypes.FLOW_EXCEPTION, "429");
		expectedPrefix.put(ErrorTypes.DEGRADE_EXCEPTION, "429");
		expectedPrefix.put(ErrorTypes.HOT_PARAM_BLOCK_EXCEPTION, "429");
		expectedPrefix.put(ErrorTypes.SYSTEM_BLOCK_EXCEPTION, "429");
		expectedPrefix.put(ErrorTypes.AUTHORITY_BLOCK_EXCEPTION, "429");
		expectedPrefix.put(ErrorTypes.GATEWAY_FLOW_EXCEPTION, "429");
		expectedPrefix.put(ErrorTypes.GATEWAY_DEGRADE_EXCEPTION, "429");
		// 500 段: 服务端内部故障(含依赖组件写失败)
		expectedPrefix.put(ErrorTypes.INTERNAL_SERVER_ERROR, "500");
		expectedPrefix.put(ErrorTypes.CREATE_INDEX_FAIL, "500");
		expectedPrefix.put(ErrorTypes.BULK_INDEX_FAIL, "500");
		expectedPrefix.put(ErrorTypes.INSERT_DOC_FAIL, "500");
		// 504 段: 服务端调用下游超时
		expectedPrefix.put(ErrorTypes.CONNECT_TIMEOUT, "504");
		expectedPrefix.put(ErrorTypes.READ_TIMEOUT, "504");

		for (ErrorTypes t : ErrorTypes.values()) {
			assertTrue(expectedPrefix.containsKey(t) || t == ErrorTypes.SUCCESS || t == ErrorTypes.FAIL,
					t.name() + " 未登记预期分段前缀");
			if (expectedPrefix.containsKey(t)) {
				assertTrue(t.code().startsWith(expectedPrefix.get(t)),
						t.name() + " 的码值 " + t.code() + " 应以 " + expectedPrefix.get(t) + " 开头");
			}
		}
	}

	/**
	 * 统一为 5 位定长后的关键码值快照: 补零位、换段位都要与此对账, 防止再次漂移
	 */
	@Test
	public void testMigratedCodeValues() {
		assertEquals("40001", ErrorTypes.BAD_REQUEST.code());
		assertEquals("40002", ErrorTypes.VALIDATION_FAIL.code());
		assertEquals("40003", ErrorTypes.DUPLICATE_SUBMISSION.code());
		assertEquals("40005", ErrorTypes.MAX_UPLOAD_SIZE_EXCEEDED.code());
		assertEquals("40006", ErrorTypes.MISSING_TENANT_ID.code());
		assertEquals("40101", ErrorTypes.TOKEN_MISSING.code());
		assertEquals("40102", ErrorTypes.TOKEN_INVALID.code());
		assertEquals("40109", ErrorTypes.ACCOUNT_EXPIRED.code());
		assertEquals("40110", ErrorTypes.PASSWORD_EXPIRED.code());
		assertEquals("40122", ErrorTypes.SMS_CODE_MISMATCH.code());
		assertEquals("40301", ErrorTypes.ACCESS_DENIED.code());
		assertEquals("40401", ErrorTypes.NOT_FOUND.code());
		assertEquals("40402", ErrorTypes.GATEWAY_NOT_FOUND_SERVICE.code());
		assertEquals("40501", ErrorTypes.METHOD_NOT_ALLOWED.code());
		assertEquals("42900", ErrorTypes.TOO_MANY_REQUESTS.code());
		assertEquals("50001", ErrorTypes.INTERNAL_SERVER_ERROR.code());
		assertEquals("50002", ErrorTypes.CREATE_INDEX_FAIL.code());
		assertEquals("50003", ErrorTypes.BULK_INDEX_FAIL.code());
		assertEquals("50004", ErrorTypes.INSERT_DOC_FAIL.code());
		assertEquals("50401", ErrorTypes.CONNECT_TIMEOUT.code());
		assertEquals("50402", ErrorTypes.READ_TIMEOUT.code());
	}

	/**
	 * 创建索引失败的模板 key 不应与批量写入文档共用批量写入的 key
	 */
	@Test
	public void testCreateIndexFailHasOwnTemplate() {
		assertEquals("template.create.index.fail", ErrorTypes.CREATE_INDEX_FAIL.msgTemplate());
	}

	/**
	 * 授权规则限流的模板 key 中 authority 不应拼错
	 */
	@Test
	public void testAuthorityBlockTemplateSpelledCorrectly() {
		assertEquals("template.authority.control", ErrorTypes.AUTHORITY_BLOCK_EXCEPTION.msgTemplate());
	}

	/**
	 * 文案"验证码已过期"的枚举名应为 SMS_CODE_EXPIRED, 不应是否定形式;
	 * 同时应存在"验证码错误"枚举
	 */
	@Test
	public void testSmsCodeEnumNamesMatchMessages() {
		ErrorTypes expired = ErrorTypes.valueOf("SMS_CODE_EXPIRED");
		assertEquals("验证码已过期", expired.message());
		ErrorTypes mismatch = ErrorTypes.valueOf("SMS_CODE_MISMATCH");
		assertEquals("验证码错误", mismatch.message());
	}

	/**
	 * 成功码固定为 0
	 */
	@Test
	public void testSuccessCodeIsZero() {
		assertEquals("0", ErrorTypes.SUCCESS.code());
	}
}
