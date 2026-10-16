package com.awesomecopilot.common.lang.utils;

import com.google.common.base.CharMatcher;
import com.google.common.base.Joiner;
import com.google.common.base.Splitter;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringEscapeUtils;
import org.apache.commons.lang3.text.StrSubstitutor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.text.MessageFormat;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static java.util.Optional.ofNullable;
import static java.util.stream.Collectors.*;
import static org.apache.commons.lang3.StringUtils.isBlank;
import static org.apache.commons.lang3.StringUtils.isEmpty;
import static org.apache.commons.lang3.StringUtils.isNotBlank;

public abstract class StringUtils {
	
	public static final String DEFAULT_CHARSET = "UTF-8";
	public static final Charset UTF8_CHARSET = Charset.forName(DEFAULT_CHARSET);

	private static final String FOLDER_SEPARATOR = "/";

	private static final char FOLDER_SEPARATOR_CHAR = '/';

	public static final String EMPTY_STRING = "";

	private static final String TOP_PATH = "..";

	private static final String[] EMPTY_STRING_ARRAY = {};

	private static final String CURRENT_PATH = ".";
	
	private static final Logger log = LoggerFactory.getLogger(StringUtils.class);
	
	/**
	 * 向url后追加参数，拼接时需要判断连s接符是? or &，同时需要对参数值进行编码
	 *
	 * @param origUrl
	 * @param parameterName
	 * @param parameterVal
	 * @return
	 */
	public static String appendUrlParameter(String origUrl, String parameterName, String parameterVal) {
		if (origUrl == null) {
			return null;
		}
		
		String bound = origUrl.contains("?") ? "&" : "?";
		try {
			return origUrl + bound + parameterName + "=" + URLEncoder.encode(parameterVal, "utf-8");
		} catch (UnsupportedEncodingException e) {
			return null;
		}
	}
	
	public static String join(CharSequence... elements) {
		return String.join("", elements);
	}
	
	public static String joinWith(String spliter, CharSequence... elements) {
		return joinInternal(defaultString(spliter, EMPTY_STRING), elements);
	}
	
	public static String joinWith(String spliter, Object... elements) {
		return joinInternal(defaultString(spliter, EMPTY_STRING), elements);
	}
	
	/**
	 * 拼接 List（含嵌套 List 时递归展开到标量, 见下方 Iterable 版本说明）。
	 *
	 * @param separator the separator character to use, null treated as ""
	 * @param objects   the list providing the values to join together. {@code null} elements are
	 *                  treated as ""
	 * @return the joined String, {@code null} 入参返回 null
	 */
	public static String joinWith(final String separator, final List<?> objects) {
		return joinWith(separator, (Iterable<?>) objects);
	}
	
	/**
	 * 拼接任意集合（Set、Queue 等非 List 的 Iterable）。
	 * <p>
	 * 没有本重载时, 集合实参会被 {@link #joinWith(String, Object...)} 当成可变参数的单个元素,
	 * 调 toString 得到 "[a, b]" 这种带方括号的值（评审报告 P0-1 指出的可变参数陷阱）。
	 * <p>
	 * 元素本身还是 Iterable（嵌套集合）时递归展开到标量再拼, 保证
	 * joinWith(sep, list) 与 joinWith(sep, (Object) list) 结果一致。
	 * 注意: 基本类型数组（如 char[]、int[]）不是 Iterable, 无法展开, 仍会输出 toString
	 * 形式（"[C@1a2b3c"）; 需要拼数组请用 String[]（命中 CharSequence... 重载）或 Integer[] 等包装类型数组配合 Arrays.asList。
	 *
	 * @param separator 分隔符, null 按空字符串处理
	 * @param elements  待拼接的集合, null 时返回 null
	 * @return 拼接结果
	 */
	public static String joinWith(final String separator, final Iterable<?> elements) {
		if (elements == null) {
			return null;
		}
		List<Object> scalars = new ArrayList<>();
		for (Object element : elements) {
			flatten(scalars, element);
		}
		return joinScalars(defaultString(separator, EMPTY_STRING), scalars);
	}
	
	/**
	 * joinWith 系列的统一实现: 先把可变参数里的嵌套集合递归展开到标量, 再逐元素拼接,
	 * null 元素按空字符串处理, 保证 joinWith(",", asList("a","b"))
	 * 与 joinWith(",", (Iterable) set) 都得到 "a,b" 而不是 "[a, b]"。
	 */
	private static String joinInternal(String separator, Object... elements) {
		List<Object> scalars = new ArrayList<>();
		for (Object element : elements) {
			flatten(scalars, element);
		}
		return joinScalars(separator, scalars);
	}
	
	private static void flatten(List<Object> scalars, Object element) {
		if (element instanceof Iterable<?>) {
			for (Object item : (Iterable<?>) element) {
				flatten(scalars, item);
			}
		} else {
			scalars.add(element);
		}
	}
	
	private static String joinScalars(String separator, List<Object> scalars) {
		StringBuilder result = new StringBuilder();
		for (int i = 0; i < scalars.size(); i++) {
			if (i > 0) {
				result.append(separator);
			}
			result.append(Objects.toString(scalars.get(i), EMPTY_STRING));
		}
		return result.toString();
	}
	
	public static String join(String spliter, Collection<?> elements) {
		return Joiner.on(spliter)
				.skipNulls()
				.join(elements);
	}
	
	/**
	 * 将字符串有某种编码转变成另一种编码
	 *
	 * @param string        编码的字符串
	 * @param originCharset 原始编码格式
	 * @param targetCharset 目标编码格式
	 * @return String 编码后的字符串
	 */
	public static String encodeString(String string, Charset originCharset, Charset targetCharset) {
		return string = new String(string.getBytes(originCharset), targetCharset);
	}
	
	/**
	 * URL编码
	 *
	 * @param string  编码字符串
	 * @param charset 编码格式
	 * @return String
	 */
	public static String encodeUrl(String string, String charset) {
		if (null != charset && !charset.isEmpty()) {
			try {
				return URLEncoder.encode(string, charset);
			} catch (UnsupportedEncodingException e) {
				log.error(e.getMessage(), e);
			}
		}
		try {
			return URLEncoder.encode(string, DEFAULT_CHARSET);
		} catch (UnsupportedEncodingException e) {
			log.error(e.getMessage(), e);
		}
		
		return null;
	}
	
	/**
	 * URL编码
	 *
	 * @param string  解码字符串
	 * @param charset 解码格式
	 * @return String
	 */
	public static String decodeUrl(String string, String charset) {
		if (null != charset && !charset.isEmpty()) {
			try {
				return URLDecoder.decode(string, charset);
			} catch (UnsupportedEncodingException e) {
				// 库代码统一走 slf4j(与 encodeUrl 同型): 修复前 printStackTrace 直打标准错误,
				// 生产按日志文件采集时这条失败完全丢失
				log.error("decode url failed, unsupported charset: {}", charset, e);
				return null;
			}
		}
		try {
			return URLDecoder.decode(string, DEFAULT_CHARSET);
		} catch (UnsupportedEncodingException e) {
			log.error(e.getMessage(), e);
		}
		
		return null;
	}
	
	public static byte[] utf8Bytes(String data) {
		return data.getBytes(UTF8_CHARSET);
	}
	
	public static String utf8String(byte[] data) {
		return new String(data, UTF8_CHARSET);
	}
	
	/**
	 * 生成指定长度的随机字母数字串(默认 99 位). 用于会话令牌/幂等 token/验证码 ID 等场景.
	 *
	 * <p>2026-09-21 起随机源从 RandomStringUtils(底层 ThreadLocalRandom, 非密码学安全)
	 * 换成 SecureRandom: 这类值一旦可预测就等于交出对应会话/幂等凭证.
	 * ThreadLocalRandom 与 SecureRandom 都均匀取值, 单测统计上无法区分,
	 * 验证方式 = javap 确认字节码不再引用 RandomStringUtils + StringUtilsUniqueKeyTest 契约(长度/字符集/不重复).
	 *
	 * @return
	 */
	public static String uniqueKey() {
		return uniqueKey(99);
	}
	
	private static final SecureRandom SECURE_RANDOM = new SecureRandom();
	private static final char[] UNIQUE_KEY_ALPHABET =
			"0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray();
	
	public static String uniqueKey(int length) {
		StringBuilder sb = new StringBuilder(length);
		for (int i = 0; i < length; i++) {
			sb.append(UNIQUE_KEY_ALPHABET[SECURE_RANDOM.nextInt(UNIQUE_KEY_ALPHABET.length)]);
		}
		return sb.toString();
	}
	
	/**
	 * 通过Java API生成指定长度的随机字符串（a-z）。
	 * 用 SecureRandom（类内已有的 SECURE_RANDOM 共享实例）: java.util.Random 是线性同余,
	 * 观测到足够输出可反推内部状态预测后续值, 不适合做验证码/Token 这类凭证;
	 * SecureRandom 线程安全, 静态共享一份即可, 无需每次 new。
	 *
	 * @param targetStringLength
	 * @return
	 */
	public static String randomStr(int targetStringLength) {
		int leftLimit = 97; // letter 'a'
		int rightLimit = 122; // letter 'z'
		StringBuilder buffer = new StringBuilder(targetStringLength);
		for (int i = 0; i < targetStringLength; i++) {
			int randomLimitedInt = leftLimit + SECURE_RANDOM.nextInt(rightLimit - leftLimit + 1);
			buffer.append((char) randomLimitedInt);
		}
		return buffer.toString();
	}
	
	/**
	 * @param s1
	 * @param s2
	 * @return boolean
	 * @of 两个都是null认为不同<br />
	 * 一个null一个不为null认为不同<br/>
	 * 一个""一个" "认为相同<br/>
	 * 大小写敏感匹配
	 * @on
	 * @deprecated
	 */
	public static boolean stringEqual(String s1, String s2) {
		if (s1 == null) {
			return false;
		}
		
		if (s2 == null) {
			return false;
		}
		return s1.trim().equals(s2.trim());
	}

	/**
	 * <p>Compares two String, returning {@code true} if they represent
	 * equal sequences of characters.</p>
	 *
	 * <p>{@code null}s are handled without exceptions. Two {@code null}
	 * references are considered to be equal. The comparison is case sensitive.</p>
	 *
	 * <pre>
	 * StringUtils.equals(null, null)   = true
	 * StringUtils.equals(null, "abc")  = false
	 * StringUtils.equals("abc", null)  = false
	 * StringUtils.equals("abc", "abc") = true
	 * StringUtils.equals("abc", "abc ") = true
	 * StringUtils.equals("abc", "ABC") = false
	 * </pre>
	 *
	 * @param s1 the first CharSequence, may be {@code null}
	 * @param s2 the second CharSequence, may be {@code null}
	 * @return {@code true} if the String are equal (case-sensitive), or both {@code null}
	 * @see Object#equals(Object)
	 */
	public static boolean equalTo(String s1, String s2) {
		if (s1 == null && s2 == null) {
			return true;
		}
		if (s1 == null) {
			return false;
		}

		if (s2 == null) {
			return false;
		}
		return s1.trim().equals(s2.trim());
	}

	public static boolean equalTo(String s1, Object s2) {
		if (s1 == null && s2 == null) {
			return true;
		}
		if (s1 == null) {
			return false;
		}

		if (s2 == null) {
			return false;
		}
		return s1.trim().equals(s2.toString());
	}

	/**
	 * source equals targets钟任何一个即返回true
	 *
	 * @param source
	 * @param targets
	 * @return boolean
	 */
	public static boolean equalsAny(String source, String... targets) {
		if (source == null) {
			return false;
		}
		
		if (targets == null) {
			return false;
		}
		
		boolean isEqual = false;
		for (int i = 0; i < targets.length; i++) {
			String target = targets[i];
			if (target == null) {
				continue;
			}
			if (equalTo(source, target)) {
				isEqual = true;
				break;
			}
		}
		return isEqual;
	}
	
	/**
	 * source与targets中任何一个euqals即返回true,不区分大小写
	 *
	 * @param source
	 * @param targets
	 * @return boolean
	 */
	public static boolean equalsIgAny(String source, String... targets) {
		if (source == null) {
			return false;
		}
		
		if (targets == null) {
			return false;
		}
		
		boolean isEqual = false;
		for (int i = 0; i < targets.length; i++) {
			String target = targets[i];
			if (target == null) {
				continue;
			}
			if (equalsIgCase(source, target)) {
				isEqual = true;
				break;
			}
		}
		return isEqual;
	}
	
	/**
	 * <blockquote><pre>
	 * beCompared 为null 认为不同
	 * beCompared与comparetors任意一个equal 认为相同
	 *
	 * 一个"" 一个" "			认为相同
	 * 不区分大小写
	 * </pre></blockquote>
	 *
	 * @param beCompared
	 * @param comparetors
	 * @return boolean
	 */
	public static boolean equalsIgCase(String beCompared, String... comparetors) {
		if (beCompared == null) {
			return false;
		}
		
		if (comparetors == null || comparetors.length == 0) {
			return false;
		}
		
		boolean equals = false;
		for (int i = 0; i < comparetors.length; i++) {
			String comparetor = comparetors[i];
			if (comparetor != null) {
				if (beCompared.trim().equalsIgnoreCase(comparetor.trim())) {
					return equals = true;
				}
			}
			
		}
		return equals;
	}
	
	/**
	 * 返回由surroundStr包裹target之新字符串<br/>
	 * target empty 则直接返回target<br/>
	 * surroundStr empty 则直接返回target<br/>
	 *
	 * @param target      目标字符串
	 * @param surroundStr 包裹目标字符串的字符串
	 * @return String
	 */
	public static String suroundWith(String target, String surroundStr) {
		if (isBlank(target)) {
			return target;
		}
		if (isBlank(surroundStr)) {
			return target;
		}
		return surroundStr + target + surroundStr;
	}
	
	/**
	 * 如果value为null，返回""，否则返回value。同时trim两边空格
	 *
	 * @param value
	 * @return String
	 */
	public static String escapeNull(String value) {
		if (isEmpty(value)) {
			return "";
		}
		return value.trim();
	}

	/**
	 * 转义HTML标签, 但是保留人民币符号。
	 * <p>
	 * 幂等: 已转义的输入再次转义结果不变 (先 unescape 还原再统一 escape, 避免
	 * {@code &lt;} 变 {@code &amp;lt;} 的二次转义问题)。
	 * 额外转义单引号 ({@code '} → {@code &#39;}), HTML4 实体表不含单引号,
	 * 不补则 {@code onclick='alert(1)'} 类单引号属性上下文注入穿透。
	 * @param html
	 * @return
	 */
	public static String escapeHtml4(String html) {
		if (html == null) {
			return null;
		}
		// 先反转义, 让已转义的输入回到原始字符, 再统一转义 → 幂等
		String unescaped = StringEscapeUtils.unescapeHtml4(html);
		String escaped = StringEscapeUtils.escapeHtml4(unescaped);
		// 还原人民币符号
		escaped = escaped.replace("&yen;", "¥");
		// HTML4 实体表不含单引号, 补 &#39;
		escaped = escaped.replace("'", "&#39;");
		return escaped;
	}
	
	/**
	 * 测试str是否以prefix开头
	 *
	 * @param str
	 * @param prefix
	 * @return boolean
	 */
	public static boolean startsWith(String str, String prefix) {
		if (str == null) {
			return false;
		}
		
		if (prefix == null) {
			return false;
		}
		
		return str.startsWith(prefix);
	}
	
	/**
	 * 测试str是否以endWith指定的任何字符结尾
	 * <blockquote><pre>
	 * str为null则返回false
	 * endWith为null或者长度为0，返回false
	 * </pre></blockquote>
	 *
	 * @param str
	 * @param endWith
	 * @return boolean
	 * @on
	 */
	public static boolean endWith(String str, String... endWith) {
		if (null == str) {
			return false;
		}
		
		if (null == endWith) {
			return false;
		}
		
		if (endWith.length == 0) {
			return false;
		}
		
		for (int i = 0; i < endWith.length; i++) {
			String suffix = endWith[i];
			if (str.endsWith(suffix)) {
				return true;
			}
		}
		return false;
	}
	
	/**
	 * 截取子串
	 * <blockquote><pre>
	 * 如果s为null则返回null
	 * 如果s为空字符串或者只包含空格，则返回""
	 * 如果beginIndex为负数，表示从后截取
	 * </pre></blockquote>
	 *
	 * @param s
	 * @param beginIndex
	 * @param endIndex
	 * @return
	 * @on
	 */
	public static String subStr(String s, int beginIndex, int endIndex) {
		if (null == s) {
			return null;
		}
		
		if (beginIndex < 0) {
			beginIndex = s.length() + beginIndex;
		}
		if (endIndex < 0) {
			endIndex = s.length() + endIndex;
		}
		try {
			return s.substring(beginIndex, endIndex);
		} catch (IndexOutOfBoundsException e) {
			log.error("", e);
			return null;
		}
	}
	
	/**
	 * 如果s为null则返回null，否则从beginIndex开始截取子串
	 * <blockquote><pre>
	 *  	"unhappy".substring(2) returns "happy"
	 *  	"Harbison".substring(3) returns "bison"
	 * 		"emptiness".substring(9) returns "" (an empty string)
	 *  </pre></blockquote>
	 *
	 * @param s
	 * @param beginIndex
	 * @return
	 * @on
	 */
	public static String subStr(String s, int beginIndex) {
		if (null == s) {
			return null;
		}
		
		if (beginIndex < 0) {
			beginIndex = s.length() + beginIndex;
		}
		try {
			return s.substring(beginIndex);
		} catch (IndexOutOfBoundsException e) {
			log.error("", e);
			return null;
		}
	}
	
	/**
	 * 用空格连接每个字符串，如果字符串为null或者空字符串，则忽略之
	 *
	 * @param args
	 * @return String
	 */
	public static String concatSpace(String... args) {
		return asList(args).stream()
				.filter(s -> isNotBlank(s))
				.collect(joining(" "));
	}
	
	/**
	 * 连接每个字符串，如果字符串为null或者空字符串，则忽略之
	 *
	 * @param args
	 * @return String
	 */
	public static String concat(String... args) {
		return asList(args).stream()
				.filter(s -> isNotBlank(s))
				.collect(joining());
	}
	
	/**
	 * 连接每个字符串，如果字符串为null或者空字符串，则忽略之
	 *
	 * @param args
	 * @return String
	 */
	public static String concatWith(String delimiter, String... args) {
		return asList(args).stream()
				.filter(s -> isNotBlank(s))
				.collect(joining(delimiter));
	}
	
	/**
	 * 先调用参数的toString()方法将其转成字符串，null则为"" 然后连接起来
	 *
	 * @param args
	 * @return String
	 */
	public static String concat(Object... args) {
		return asList(args).stream()
				.map((arg) -> {
					if (arg == null) {
						return "";
					}
					return arg.toString();
				})
				.filter(s -> isNotBlank(s))
				.collect(joining());
	}
	
	/**
	 * 先调用参数的toString()方法将其转成字符串，null则为"" 然后连接起来
	 *
	 * @param args
	 * @return String
	 */
	public static String concatWith(String delimiter, Object... args) {
		return asList(args).stream()
				.map((arg) -> {
					if (arg == null) {
						return "";
					}
					return arg.toString();
				})
				.filter(s -> isNotBlank(s))
				.collect(joining(delimiter));
	}
	
	/**
	 * 如果str为null或者"", " ", 则返回alternate, 否则返回str
	 *
	 * @param str
	 * @param alternate
	 * @return String
	 */
	public static String ifEmpty(String str, String alternate) {
		if (isBlank(str)) {
			return alternate;
		}
		return str;
	}
	
	/**
	 * 检查source字符串是否包含target子串，大小写敏感
	 * <blockquote><pre>
	 * source   target   结果
	 * null             false
	 * 不为null  null    false
	 * "AbCde"  ""      true
	 * "AbCde"  " "     false
	 * "AbCde"  "b"     true
	 * AbCde"   "c"     false
	 * </pre></blockquote>
	 *
	 * @param source
	 * @param target
	 * @return boolean
	 * @on
	 */
	public static boolean contains(String source, String target) {
		if (source == null) {
			return false;
		}
		
		if (target == null) {
			return false;
		}
		
		return source.indexOf(target) != -1;
	}
	
	public static boolean containsAny(String source, String... targets) {
		if (source == null) {
			return false;
		}
		
		if (targets == null) {
			return false;
		}
		
		boolean contains = false;
		for (int i = 0; i < targets.length; i++) {
			String target = targets[i];
			if (target == null) {
				continue;
			}
			if (source.indexOf(target) != -1) {
				contains = true;
				break;
			}
		}
		return contains;
	}
	
	/**
	 * 检查source字符串是否包含target子串，大小写敏感
	 * <blockquote><pre>
	 * source   target   结果
	 * null             false
	 * 不为null  null    false
	 * "AbCde"  ""      true
	 * "AbCde"  " "     false
	 * "AbCde"  "b"     true
	 * AbCde"   "c"     true
	 * </pre></blockquote>
	 *
	 * @param source
	 * @param target
	 * @return boolean
	 * @on
	 */
	public static boolean containsIgCase(String source, String target) {
		if (source == null) {
			return false;
		}
		
		if (target == null) {
			return false;
		}
		
		// Locale.ROOT: 无参 toLowerCase 用 JVM 默认 Locale, 土耳其语下 'I'→'ı'(无点),
		// "TITLE" 里找不到 "i" —— 大小写不敏感比较必须固定英文规则
		return source.toLowerCase(Locale.ROOT).indexOf(target.toLowerCase(Locale.ROOT)) != -1;
	}
	
	public static boolean containsAnyIgCase(String source, String... targets) {
		if (source == null) {
			return false;
		}
		
		if (targets == null) {
			return false;
		}
		
		boolean contains = false;
		for (int i = 0; i < targets.length; i++) {
			String target = targets[i];
			if (target == null) {
				continue;
			}
			if (source.toLowerCase(Locale.ROOT).indexOf(target.toLowerCase(Locale.ROOT)) != -1) {
				contains = true;
				break;
			}
		}
		return contains;
	}
	
	/**
	 * 检查source是否包含targets的所有元素
	 * <blockquote><pre>
	 * source	null	false
	 * targets	null	false
	 * targets任何元素为null返回 false
	 * </pre></blockquote>
	 *
	 * @param source
	 * @param targets
	 * @return
	 * @on
	 */
	public static boolean containsAll(String source, String... targets) {
		if (source == null) {
			return false;
		}
		
		if (targets == null) {
			return false;
		}
		
		for (int i = 0; i < targets.length; i++) {
			String target = targets[i];
			if (target == null) {
				continue;
			}
			if (source.indexOf(target) == -1) {
				return false;
			}
		}
		return true;
	}
	
	public static boolean containsAllIgCase(String source, String... targets) {
		if (source == null) {
			return false;
		}
		
		if (targets == null) {
			return false;
		}
		
		for (int i = 0; i < targets.length; i++) {
			String target = targets[i];
			if (target == null) {
				continue;
			}
			if (source.toLowerCase(Locale.ROOT).indexOf(target.toLowerCase(Locale.ROOT)) == -1) {
				return false;
			}
		}
		return true;
	}
	
	/**
	 * 安装字母顺序区分大小写比较
	 * null 和 "", "  " 认为是相等的
	 *
	 * <ul>
	 * <li>-1 prev < next
	 * <li>0 prev == next
	 * <li>1 prev > next
	 * </ul>
	 *
	 * @param prev
	 * @param next
	 * @return int
	 * @on
	 */
	public static int compareTo(String prev, String next) {
		if (isBlank(prev) && isBlank(next)) {
			return 0;
		}
		if (isBlank(prev) && !isBlank(next)) {
			return -1;
		}
		if (!isBlank(prev) && isBlank(next)) {
			return 1;
		}
		return prev.compareTo(next);
	}
	
	/**
	 * 安装字母顺序不区分大小写比较
	 * null 和 "", "  " 认为是相等的
	 *
	 * <ul>
	 * <li>-1 prev < next
	 * <li>0 prev == next
	 * <li>1 prev > next
	 * </ul>
	 *
	 * @param prev
	 * @param next
	 * @return int
	 * @on
	 */
	public static int compareToIgnoreCase(String prev, String next) {
		if (isBlank(prev) && isBlank(next)) {
			return 0;
		}
		if (isBlank(prev) && !isBlank(next)) {
			return -1;
		}
		if (!isBlank(prev) && isBlank(next)) {
			return 1;
		}
		return prev.compareToIgnoreCase(next);
	}
	
	/**
	 * 如果str为null或者"", " ", 则返回alternate, 否则返回str
	 *
	 * @param source
	 * @param replacement
	 * @return String
	 */
	public static String orElse(String source, String replacement) {
		return ofNullable(source).orElse(replacement);
	}
	
	/**
	 * 去掉str开头和结尾处的空白符
	 * @param str
	 * @return String
	 */
	public static String trim(String str) {
		if (str == null) {
			return null;
		}
		
		return str.trim();
	}
	
	/**
	 * 去掉str中的所有空白符，包括开头、结尾及中间任何位置
	 *
	 * @param str
	 * @return String
	 */
	public static String trimAll(String str) {
		if (str == null) {
			return str;
		}
		return CharMatcher.whitespace().removeFrom(str);
	}
	
	/**
	 * 去掉source中出现的所有trimStr
	 * 如果source为null，返回null
	 * 如果trimStr为null，返回source
	 * 同时首尾的空格也会去掉
	 * <p>
	 * 注意如果要去掉source中的.号，传入的trimStr应该是\\.
	 *
	 * @param source
	 * @param trimStrs
	 * @return String
	 */
	public static String trimAll(String source, String... trimStrs) {
		if (source == null) {
			return null;
		}
		
		if (trimStrs == null || trimStrs.length == 0) {
			return source;
		}
		
		for (int i = 0; i < trimStrs.length; i++) {
			String trimStr = trimStrs[i];
			source = source.replaceAll(trimStr, "");
		}
		
		return source.trim();
	}
	
	/**
	 * 移除开头结尾的所有空格、单引号、双引号
	 *
	 * @param source
	 * @return String
	 */
	public static String trimQuote(String source) {
		if (source == null) {
			return null;
		}
		source = source.trim();
		
		boolean found = false;
		if (source.startsWith("\"") || source.startsWith("'")) {
			source = source.substring(1, source.length());
			found = true;
		}
		if (source.endsWith("\"") || source.endsWith("'")) {
			source = source.substring(0, source.length() - 1);
			found = true;
		}
		if (found) {
			return trimQuote(source);
		}
		return source;
	}

	/**
	 * 去掉字符串中所有的双引号, 不管是转义还是非转义的
	 * @param str
	 * @return
	 */
	public static String removeAllQuotes(String str) {
		if (str == null) {
			return null;
		}

		// P2-22(CODE_REVIEW_REPORT): 修复前用字符类一次删除——把反斜杠也一起删了,
		// 实测 removeAllQuotes("C:\data\x") 返回 "C:datax"(Windows 路径分隔符全丢)。
		// 现分两步: 先删转义引号(反斜杠+引号两个字符), 再删未转义的引号; 其余反斜杠不动。
		return str.replace("\\\"", "").replace("\"", "");
	}
	
	/**
	 * 移除尾部字符串
	 *
	 * @param str
	 * @param trailingStr
	 * @return String
	 */
	public static String trimTrailingCharacter(String str, String trailingStr) {
		return CharMatcher.anyOf(trailingStr).trimTrailingFrom(str);
	}
	
	/**
	 * 移除头部的字符串
	 *
	 * @param str
	 * @param leadingStr
	 * @return String
	 */
	public static String trimLeadingCharacter(String str, String leadingStr) {
		return CharMatcher.anyOf(leadingStr).trimLeadingFrom(str);
	}
	
	/**
	 * Returns a 'cleaned' representation of the specified argument. 'Cleaned' is defined as the
	 * following:
	 * <p/>
	 * <ol>
	 * <li>If the specified <code>String</code> is <code>null</code>, return <code>null</code></li>
	 * <li>If not <code>null</code>, {@link String#trim() trim()} it.</li>
	 * <li>If the trimmed string is equal to the empty String (i.e. &quot;&quot;), return
	 * <code>null</code></li>
	 * <li>If the trimmed string is not the empty string, return the trimmed version</li>.
	 * </ol>
	 * <p/>
	 * Therefore this method always ensures that any given string has trimmed text, and if it
	 * doesn't, <code>null</code> is returned.
	 *
	 * @param in the input String to clean.
	 * @return a populated-but-trimmed String or <code>null</code> otherwise
	 */
	public static String clean(String in) {
		String out = in;
		
		if (in != null) {
			out = in.trim();
			if (out.equals(EMPTY_STRING)) {
				out = null;
			}
		}
		
		return out;
	}
	
	/**
	 * 在clean(in)的基础上，如果字符串两头有引号("),那么把引号去掉
	 *
	 * @param in the input String to clean.
	 * @return string
	 * @on
	 */
	public static String cleanQuotationMark(String in) {
		String result = clean(in);
		if (result != null) {
			while ("\"".equals(result.substring(0, 1))) {
				result = result.substring(1);
				if (result.length() == 0) {
					return result;
				}
			}
			
			if ("\"".equals(result.substring(result.length() - 1, result.length()))) {
				result = result.substring(0, result.length() - 1);
				if (result.length() == 0) {
					return result;
				}
			}
		}
		
		return result;
	}
	
	public static String toLowerCase(String str) {
		if (str == null) {
			return str;
		}
		// Locale.ROOT: 固定英文规则, 不随 JVM 默认 Locale(如土耳其语的 i/İ 差异)变化
		return str.toLowerCase(Locale.ROOT);
	}
	
	public static String toUpperCase(String str) {
		if (str == null) {
			return str;
		}
		return str.toUpperCase(Locale.ROOT);
	}
	
	/**
	 * 如果s不为null，调用func并返回值，否则返回null
	 *
	 * @param s
	 * @param altinate
	 * @return
	 */
	public static String ifNotNull(String s, Function<String, String> altinate) {
		if (s == null) {
			return null;
		}
		return altinate.apply(s);
	}
	
	/**
	 * 返回第一个不为null也不为空字符串的参数，否则返回null
	 *
	 * @param args
	 * @return String
	 */
	public static String firstNonNull(String... args) {
		if (args == null || args.length == 0) {
			return null;
		}
		for (int i = 0; i < args.length; i++) {
			if (isNotBlank(args[i])) {
				return args[i];
			}
		}
		return null;
	}
	
	/**
	 * bytes 转 UTF8 编码字符串
	 *
	 * @param bytes
	 * @return String
	 */
	public static String toString(byte[] bytes) {
		return toString(bytes, UTF_8);
	}
	
	/**
	 * bytes 转 指定编码字符串
	 *
	 * @param bytes
	 * @return String
	 */
	public static String toString(byte[] bytes, Charset charset) {
		if (bytes == null || bytes.length == 0) {
			return null;
		}
		return new String(bytes, charset);
	}
	
	public static String toString(Object value) {
		return value == null ? null : value.toString();
	}
	
	/**
	 * 获取最后N个字符
	 *
	 * @param source
	 * @param n
	 * @return String
	 */
	public static String lastN(String source, int n) {
		if (source == null) {
			return null;
		}
		// P2-22(CODE_REVIEW_REPORT): 修复前直接 source.substring(length - n), n>长度 或
		// n<0 实测抛 StringIndexOutOfBoundsException: Range [-2, 3)。现与同类 subStr
		// 的宽容约定一致: n<=0 返回空串, n>=length 返回原串。
		if (n <= 0) {
			return "";
		}
		if (n >= source.length()) {
			return source;
		}
		return source.substring(source.length() - n);
	}
	
	/**
	 * <p>
	 * Returns either the passed in String, or if the String is {@code null}, the value of
	 * {@code defaultStr}.
	 * </p>
	 *
	 * <pre>
	 * StringUtils.defaultString(null, "NULL")  = "NULL"
	 * StringUtils.defaultString("", "NULL")    = ""
	 * StringUtils.defaultString("bat", "NULL") = "bat"
	 * </pre>
	 *
	 * @param str        the String to check, may be null
	 * @param defaultStr the default String to return if the input is {@code null}, may be null
	 * @return the passed in String, or the default if it was {@code null}
	 * @see ObjectUtils#toString(Object, String)
	 * @see String#valueOf(Object)
	 */
	public static String defaultString(final String str, final String defaultStr) {
		return str == null ? defaultStr : str;
	}
	
	/**
	 * 采用MessageFormat格式化template, 占位符为: {0}, {1} ...
	 *
	 * @param template
	 * @param values
	 * @return
	 */
	public static String format(final String template, final Object... values) {
		Assert.notNull(template, "template can not be null");
		Assert.notNull(values, "values can not be null!");
		Object[] replacements = new Object[values.length];
		for (int i = 0; i < values.length; i++) {
			Object value = values[i];
			// P2-22(CODE_REVIEW_REPORT): 修复前只对 Long 做 toString, Integer/BigDecimal 等
			// 仍交给 MessageFormat 本地化——实测 format("计数:{0}", 1234) 输出 "计数:1,234",
			// 拼订单号/ID 时数字被加千分位改写。现所有 Number 统一 toString()。
			if (value instanceof Number) {
				replacements[i] = value.toString();
			} else {
				replacements[i] = value;
			}
		}
		return MessageFormat.format(template, replacements);
	}
	
	/**
	 * 采用Apache commons-lang3的StrSubstitutor格式化模板, 占位符为{name}, {age}...
	 *
	 * @param template
	 * @param params
	 * @return
	 */
	public static String format(final String template, final Map<String, Object> params) {
		Assert.notNull(template, "template can not be null");
		Assert.notNull(params, "params can not be null!");
		
		return StrSubstitutor.replace(template, params);
	}
	
	/**
	 * 用逗号对字符串分割, 每个子串都去除两边空格后返回
	 *
	 * @param s
	 * @return String[]
	 */
	public static String[] split(String s) {
		return split(s, ",");
	}
	
	/**
	 * 用逗号对字符串分割, 每个子串都去除两边空格后返回
	 * @param s
	 * @return List<String>
	 */
	public static List<String> split2List(String s) {
		return split2List(s, ",");
	}
	
	/**
	 * 用spliter对字符串分割, 每个子串都去除两边空格后返回
	 *
	 * @param s
	 * @param spliter
	 * @return String[]
	 */
	public static String[] split(String s, String spliter) {
		if (isBlank(s)) {
			return new String[0];
		}
		
		if (spliter == null) {
			return new String[]{s};
		}
		
		String[] tempResultArr = s.split(spliter);
		String[] resultArr = new String[tempResultArr.length];
		for (int i = 0; i < tempResultArr.length; i++) {
			resultArr[i] = tempResultArr[i].trim();
		}
		
		return resultArr;
	}
	
	/**
	 * 用separator对字符串分割, 每个子串都去除两边空格后返回
	 *
	 * @param s
	 * @param separator
	 * @return
	 */
	public static List<String> split2List(String s, String separator) {
		if (isBlank(s)) {
			return emptyList();
		}
		
		return Splitter.on(separator)
				.trimResults()
				.omitEmptyStrings()
				.splitToList(s);
	}

	/**
	 * 如果str的长度不足len, 那么在左侧追加"0"补足len长度
	 * P2-22(CODE_REVIEW_REPORT): 修复前是右补零(padStringWithZeros("123",6) 实测返回
	 * 123000——数值放大 1000 倍), 与方法名"padZeros(补零)"的常规需求(保持数值不变)相反。
	 * 现改为左补零: "123"→"000123"。仓库内原零调用, 契约变更无存量影响。
	 * @param str
	 * @param len
	 * @return String
	 */
	public static String padStringWithZeros(String str, int len) {
		if (str == null) {
			throw new IllegalArgumentException("The input string cannot be null");
		}
		if (len < 0) {
			throw new IllegalArgumentException("The length cannot be negative");
		}

		StringBuilder sb = new StringBuilder();
		for (int i = str.length(); i < len; i++) {
			sb.append('0'); //P2-22: 左补
		}
		sb.append(str);

		return sb.toString();
	}

	/**
	 * 判断这串字符串是否是数字
	 * @param str
	 * @return boolean
	 */
	public static boolean isNumeric(String str) {
		if (str == null || str.isEmpty()) {
			return false;
		}
		for (char c : str.toCharArray()) {
			if (!Character.isDigit(c)) {
				return false;
			}
		}
		return true;
	}

	public static boolean hasText(String str) {
		return (str != null && !str.isBlank());
	}

	public static boolean hasLength(String str) {
		return (str != null && !str.isEmpty());
	}

	public static String uncapitalizeAsProperty(String str) {
		if (!hasLength(str) || (str.length() > 1 && Character.isUpperCase(str.charAt(0)) &&
				Character.isUpperCase(str.charAt(1)))) {
			return str;
		}
		return changeFirstCharacterCase(str, false);
	}

	private static String changeFirstCharacterCase(String str, boolean capitalize) {
		if (!hasLength(str)) {
			return str;
		}

		char baseChar = str.charAt(0);
		char updatedChar;
		if (capitalize) {
			updatedChar = Character.toUpperCase(baseChar);
		}
		else {
			updatedChar = Character.toLowerCase(baseChar);
		}
		if (baseChar == updatedChar) {
			return str;
		}

		char[] chars = str.toCharArray();
		chars[0] = updatedChar;
		return new String(chars);
	}

	public static String cleanPath(String path) {
		if (!hasLength(path)) {
			return path;
		}

		String normalizedPath = replace(path,  "\\", "/");
		String pathToUse = normalizedPath;

		// Shortcut if there is no work to do
		if (pathToUse.indexOf('.') == -1) {
			return pathToUse;
		}

		// Strip prefix from path to analyze, to not treat it as part of the
		// first path element. This is necessary to correctly parse paths like
		// "file:core/../core/io/Resource.class", where the ".." should just
		// strip the first "core" directory while keeping the "file:" prefix.
		int prefixIndex = pathToUse.indexOf(':');
		String prefix = "";
		if (prefixIndex != -1) {
			prefix = pathToUse.substring(0, prefixIndex + 1);
			if (prefix.contains("/")) {
				prefix = "";
			}
			else {
				pathToUse = pathToUse.substring(prefixIndex + 1);
			}
		}
		if (pathToUse.startsWith("/")) {
			prefix = prefix + "/";
			pathToUse = pathToUse.substring(1);
		}

		String[] pathArray = delimitedListToStringArray(pathToUse, "/");
		// we never require more elements than pathArray and in the common case the same number
		Deque<String> pathElements = new ArrayDeque<>(pathArray.length);
		int tops = 0;

		for (int i = pathArray.length - 1; i >= 0; i--) {
			String element = pathArray[i];
			if (CURRENT_PATH.equals(element)) {
				// Points to current directory - drop it.
			}
			else if (TOP_PATH.equals(element)) {
				// Registering top path found.
				tops++;
			}
			else {
				if (tops > 0) {
					// Merging path element with element corresponding to top path.
					tops--;
				}
				else {
					// Normal path element found.
					pathElements.addFirst(element);
				}
			}
		}

		// All path elements stayed the same - shortcut
		if (pathArray.length == pathElements.size()) {
			return normalizedPath;
		}
		// Remaining top paths need to be retained.
		for (int i = 0; i < tops; i++) {
			pathElements.addFirst(TOP_PATH);
		}
		// If nothing else left, at least explicitly point to current path.
		if (pathElements.size() == 1 && pathElements.getLast().isEmpty() && !prefix.endsWith(FOLDER_SEPARATOR)) {
			pathElements.addFirst(CURRENT_PATH);
		}

		final String joined = collectionToDelimitedString(pathElements, FOLDER_SEPARATOR);
		// avoid string concatenation with empty prefix
		return prefix.isEmpty() ? joined : prefix + joined;
	}

	public static String replace(String inString, String oldPattern, String newPattern) {
		if (!hasLength(inString) || !hasLength(oldPattern) || newPattern == null) {
			return inString;
		}
		int index = inString.indexOf(oldPattern);
		if (index == -1) {
			// no occurrence -> can return input as-is
			return inString;
		}

		int capacity = inString.length();
		if (newPattern.length() > oldPattern.length()) {
			capacity += 16;
		}
		StringBuilder sb = new StringBuilder(capacity);

		int pos = 0;  // our position in the old string
		int patLen = oldPattern.length();
		while (index >= 0) {
			sb.append(inString, pos, index);
			sb.append(newPattern);
			pos = index + patLen;
			index = inString.indexOf(oldPattern, pos);
		}

		// append any characters to the right of a match
		sb.append(inString, pos, inString.length());
		return sb.toString();
	}

	public static String[] delimitedListToStringArray(String str, String delimiter) {
		return delimitedListToStringArray(str, delimiter, null);
	}

	public static String[] delimitedListToStringArray(
			String str, String delimiter, String charsToDelete) {

		if (str == null) {
			return EMPTY_STRING_ARRAY;
		}
		if (delimiter == null) {
			return new String[] {str};
		}

		List<String> result = new ArrayList<>();
		if (delimiter.isEmpty()) {
			for (int i = 0; i < str.length(); i++) {
				result.add(deleteAny(str.substring(i, i + 1), charsToDelete));
			}
		}
		else {
			int pos = 0;
			int delPos;
			while ((delPos = str.indexOf(delimiter, pos)) != -1) {
				result.add(deleteAny(str.substring(pos, delPos), charsToDelete));
				pos = delPos + delimiter.length();
			}
			if (str.length() > 0 && pos <= str.length()) {
				// Add rest of String, but not in case of empty input.
				result.add(deleteAny(str.substring(pos), charsToDelete));
			}
		}
		return toStringArray(result);
	}

	private static String deleteAny(String inString, String charsToDelete) {
		if (!hasLength(inString) || !hasLength(charsToDelete)) {
			return inString;
		}

		int lastCharIndex = 0;
		char[] result = new char[inString.length()];
		for (int i = 0; i < inString.length(); i++) {
			char c = inString.charAt(i);
			if (charsToDelete.indexOf(c) == -1) {
				result[lastCharIndex++] = c;
			}
		}
		if (lastCharIndex == inString.length()) {
			return inString;
		}
		return new String(result, 0, lastCharIndex);
	}

	public static String[] toStringArray(Collection<String> collection) {
		return (!CollectionUtils.isEmpty(collection) ? collection.toArray(EMPTY_STRING_ARRAY) : EMPTY_STRING_ARRAY);
	}

	public static String applyRelativePath(String path, String relativePath) {
		int separatorIndex = path.lastIndexOf(FOLDER_SEPARATOR_CHAR);
		if (separatorIndex != -1) {
			String newPath = path.substring(0, separatorIndex);
			if (!relativePath.startsWith(FOLDER_SEPARATOR)) {
				newPath += FOLDER_SEPARATOR_CHAR;
			}
			return newPath + relativePath;
		}
		else {
			return relativePath;
		}
	}

	public static String getFilename(String path) {
		if (path == null) {
			return null;
		}

		int separatorIndex = path.lastIndexOf(FOLDER_SEPARATOR_CHAR);
		return (separatorIndex != -1 ? path.substring(separatorIndex + 1) : path);
	}

	private static String collectionToDelimitedString(Collection<?> coll, String delim) {
		return collectionToDelimitedString(coll, delim, "", "");
	}

	private static String collectionToDelimitedString(
			Collection<?> coll, String delim, String prefix, String suffix) {

		if (CollectionUtils.isEmpty(coll)) {
			return "";
		}

		int totalLength = coll.size() * (prefix.length() + suffix.length()) + (coll.size() - 1) * delim.length();
		for (Object element : coll) {
			totalLength += String.valueOf(element).length();
		}

		StringBuilder sb = new StringBuilder(totalLength);
		Iterator<?> it = coll.iterator();
		while (it.hasNext()) {
			sb.append(prefix).append(it.next()).append(suffix);
			if (it.hasNext()) {
				sb.append(delim);
			}
		}
		return sb.toString();
	}

}
