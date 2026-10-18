package com.awesomecopilot.json.jackson;

import com.awesomecopilot.json.ObjectMapperDecorator;
import com.awesomecopilot.json.exception.JacksonException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.type.CollectionType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Writer;
import java.util.List;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Collections.emptyList;
import static org.apache.commons.lang3.StringUtils.isBlank;

/**
 * Jackson工具类
 * <p>
 * Copyright: Copyright (c) 2017-10-30 13:13
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public final class JacksonUtils {
	
	private static final Logger log = LoggerFactory.getLogger(JacksonUtils.class);
	
	private static ObjectMapper objectMapper = null;

	/**
	 * M3 修复(2026-10-18): isValidJson 专用的严格 ObjectMapper.
	 * 全局 mapper 开了 ALLOW_SINGLE_QUOTES(Decorator L115), 单引号 JSON 也判 true,
	 * 下游严格解析器(JSON.parse/网关)拒绝——校验通过反而误导排障.
	 * 这里用默认配置的裸 mapper, 不允许单引号/注释/尾随垃圾, 只做纯 RFC 8259 校验.
	 * FAIL_ON_TRAILING_TOKENS 确保 {"a":1}garbage 这类尾随垃圾也判 false.
	 */
	private static final ObjectMapper strictMapper = new ObjectMapper()
			.configure(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, true);
	
	/**
	 * 美化输出用的 ObjectWriter. ObjectWriter 是不可变的线程安全对象, 复用避免每次 writeValue 都新建;
	 * 惰性初始化: 全局 mapper 在 static 块中才装配完, 类加载期直接 writerWithDefaultPrettyPrinter() 会拿到未装饰的实例.
	 */
	private static volatile ObjectWriter prettyWriter;
	
	static {
		ObjectMapperDecorator decorator = new ObjectMapperDecorator();
		objectMapper = ObjectMapperFactory.createOrFromBeanFactory();
		decorator.decorate(objectMapper);
	}
	
	private static ObjectWriter prettyWriter() {
		ObjectWriter w = prettyWriter;
		if (w == null) {
			synchronized (JacksonUtils.class) {
				if (prettyWriter == null) {
					prettyWriter = objectMapper.writerWithDefaultPrettyPrinter();
				}
				w = prettyWriter;
			}
		}
		return w;
	}
	
	/**
	 * 日志里引用JSON报文用的摘要: 长度 + hashCode.
	 * M19 修复(2026-10-18): 不再携带报文前 128 字符原文——失败日志可能含 token/身份证/手机号,
	 * 进日志系统即泄险面。长度 + hashCode 足够定位与去重。
	 */
	static String jsonSummary(String json) {
		if (json == null) {
			return "null";
		}
		return "length=" + json.length()
				+ ", hash=" + Integer.toHexString(json.hashCode());
	}
	
	/**
	 * 将json字符串转成指定对象
	 *
	 * @param json
	 * @param clazz
	 * @return T
	 */
	public static <T> T toObject(String json, Class<T> clazz) {
		if (isBlank(json)) {
			return null;
		}
		
		try {
			return objectMapper.readValue(json, clazz);
		} catch (IOException e) {
			log.error("将JSON串[{}]转成{}失败", jsonSummary(json), clazz.getName(), e);
			throw new JacksonException(e);
		}
	}
	
	public static <T> T toObject(byte[] src, Class<T> clazz) {
		// 空输入契约与 String 版一致: null/零长字节数组返回 null,
		// 否则 null 入参时 Jackson 直接抛的 IllegalArgumentException 会漏出方法外(catch(IOException)拦不住它), 空数组则抛内容缺失异常
		if (src == null || src.length == 0) {
			return null;
		}
		try {
			return objectMapper.readValue(src, clazz);
		} catch (IOException e) {
			log.error("将JSON字节数组转成{}失败", clazz.getName(), e);
			throw new JacksonException(e);
		}
	}
	
	/**
	 * Map转POJO
	 *
	 * @param map
	 * @param clazz
	 * @param <T>
	 * @return
	 */
	public static <T> T mapToPojo(Map map, Class<T> clazz) {
		return objectMapper.convertValue(map, clazz);
	}
	
	/**
	 * JSON字符串转MAP
	 * <p>
	 * 注意: 泛型参数只是摆设——Jackson拿不到运行期的 T, value 实际类型由JSON内容决定
	 * (嵌套对象是 LinkedHashMap, 数组是 ArrayList). {@code Map<String, User> users = toMap(json)}
	 * 编译能过, 取出来强转 User 会 ClassCastException. 需要具体类型请用
	 * {@code toObject(json, objectMapper.getTypeFactory().constructMapType(...))} 或扩展本方法收 TypeReference.
	 *
	 * @param json
	 * @return
	 */
	public static <T> Map<String, T> toMap(String json) {
		if (isBlank(json)) {
			return null;
		}
		try {
			return objectMapper.readValue(json, new TypeReference<Map<String, T>>() {
			});
		} catch (IOException e) {
			log.error("将JSON串[{}]转成Map失败", jsonSummary(json), e);
			throw new JacksonException(e);
		}
	}
	
	/**
	 * POJO转Map
	 *
	 * @param pojo
	 * @param <T>
	 * @return
	 */
	public static <T> Map<String, T> pojoToMap(Object pojo) {
		return objectMapper.convertValue(pojo, new TypeReference<Map<String, T>>() {
		});
	}
	
	/**
	 * JSON字符串转MAP
	 * <p>
	 * 注意: 同 {@link #toMap(String)}, K/V 泛型参数是摆设, 实际返回的 Map 键永远是 String(JSON规范),
	 * 值是 Jackson 按内容推断的 LinkedHashMap/ArrayList/String/Number/Boolean/null.
	 *
	 * @param json
	 * @return
	 */
	public static <K, V> Map<K, V> toGenericMap(String json) {
		// 空输入契约与 toObject/toMap 一致: blank 返回 null(修复前返回 emptyMap, 五个入口三种形态)
		if (isBlank(json)) {
			return null;
		}
		try {
			return objectMapper.readValue(json, new TypeReference<Map<K, V>>() {
			});
		} catch (IOException e) {
			log.error("将JSON串[{}]转成Map失败", jsonSummary(json), e);
			throw new JacksonException(e);
		}
	}
	
	public static <T> List<T> toList(String jsonArray, Class<T> clazz) {
		if (isBlank(jsonArray)) {
			return emptyList();
		}
		CollectionType javaType = objectMapper.getTypeFactory()
				.constructCollectionType(List.class, clazz);
		try {
			return objectMapper.readValue(jsonArray, javaType);
		} catch (IOException e) {
			log.error("Parse json array [{}] to List of type {} failed", jsonSummary(jsonArray), clazz, e);
			throw new JacksonException(e);
		}
	}
	
	/**
	 * 将对象转成 json 串。
	 * <p>
	 * <b>String 入参原样透传</b>（M2 显式声明）：{@code toJson("abc")} 返回 {@code abc}，
	 * 不是合法 JSON 片段。这是缓存/预序列化直通场景的刚需（UnMarshaller 闭环已复核），
	 * 但手工拼报文 {@code "{\"k\":\"" + toJson(userInput) + "\"}"} 遇含引号/反斜杠输入
	 * 会产出非法 JSON。需要把任意字符串安全嵌入 JSON 值位请用 {@link #formatJsonString(String)}，
	 * 它走 Jackson 一次转义，输出带双引号包裹的合法 JSON 字符串字面量。
	 *
	 * @param object
	 * @param <T>
	 * @return json 字符串；null 入参返回 null；String 入参原样返回
	 */
	public static <T> String toJson(T object) {
		if (object == null) {
			return null;
		}
		if (object instanceof String) {
			return (String) object;
		}
		try {
			return objectMapper.writeValueAsString(object);
		} catch (JsonProcessingException e) {
			log.error("对象{}序列化成JSON失败", object.getClass().getName(), e);
			throw new JacksonException(e);
		}
	}
	
	/**
	 * 将对象序列化成 JSON 字节数组。
	 * <p>
	 * <b>String 入参原样透传</b>（M2 显式声明，与 {@link #toJson(Object)} 一致）：
	 * {@code toBytes("abc")} 返回 {@code "abc".getBytes(UTF_8)}，不做 JSON 转义。
	 * 需要安全嵌入 JSON 值位请用 {@link #formatJsonString(String)}。
	 *
	 * @param object
	 * @return JSON 字节数组；null 入参返回 null；String 入参按 UTF-8 原样转字节
	 */
	public static byte[] toBytes(Object object) {
		if (object == null) {
			return null;
		}
		if (object instanceof String) {
			return ((String) object).getBytes(UTF_8);
		}
		try {
			return objectMapper.writeValueAsBytes(object);
		} catch (JsonProcessingException e) {
			log.error("对象{}序列化成字节数组失败", object.getClass().getName(), e);
			throw new JacksonException(e);
		}
	}
	
	/**
	 * 美化输出. 大对象慎用: 结果整串驻留内存, 内部还有树转换, 实测10万元素列表堆放大约11倍;
	 * 要输出大对象请走流式 {@link #writeValue(Writer, Object)}.
	 */
	public static <T> String toPrettyJson(T object) {
		if (object == null) {
			return null;
		}
		
		try {
			if (object instanceof String) {
				// 原来用 org.json 全量 parse 再 toString(2): 同一份数据树+字符串多份驻留,
				// 且坏串抛 org.json.JSONException, 与本类其余方法的 JacksonException 不一致.
				// 改走全局 mapper: readTree -> 缓存的 prettyWriter, 异常类型统一.
				JsonNode node = objectMapper.readTree((String) object);
				return prettyWriter().writeValueAsString(node);
			}
			return prettyWriter().writeValueAsString(object);
		} catch (JsonProcessingException e) {
			log.error("美化输出JSON失败", e);
			throw new JacksonException(e);
		}
	}
	
	public static void writeValue(Writer writer, Object value) {
		try {
			objectMapper.writeValue(writer, value);
		} catch (IOException e) {
			log.error("流式写出JSON失败", e);
			throw new JacksonException(e);
		}
	}
	
	/**
	 * 构建 JSON 对象（对标 Fastjson JSONObject）, 用法示例:
	 * <pre>
	 * ObjectNode json = JacksonUtils.createJsonObject();
	 * json.put("name", "三少爷");
	 * json.put("age", 18);
	 * System.out.println(JacksonUtils.toJson(json));
	 * </pre>
	 * @return ObjectNode
	 */
	public static ObjectNode createJsonObject() {
		return objectMapper.createObjectNode();
	}
	
	/**
	 * 根据JSON字符串生成ObjectNode
	 * <p>
	 * 空输入契约与 {@link #toObject(String, Class)} 一致: null/blank 返回 null;
	 * 解析失败或顶层不是对象抛 {@link JacksonException}, 与门面其余入口统一.
	 *
	 * @param jsonStr
	 * @return ObjectNode, 入参 blank 时为 null
	 */
	public static ObjectNode toJsonNode(String jsonStr) {
		if (isBlank(jsonStr)) {
			return null;
		}
		try {
			JsonNode jsonNode = objectMapper.readTree(jsonStr);
			// 校验顶层是否为对象，防止数组/基础类型报错
			if (!jsonNode.isObject()) {
				throw new JacksonException("传入JSON顶层不是对象，无法转为ObjectNode: " + jsonSummary(jsonStr));
			}
			return (ObjectNode) jsonNode;
		} catch (IOException e) {
			log.error("将JSON串[{}]转成ObjectNode失败", jsonSummary(jsonStr), e);
			throw new JacksonException(e);
		}
	}

	/**
	 * 将JSON字符串解析成 ObjectNode JSON对象
	 * <p>
	 * 空输入契约与 {@link #toObject(String, Class)} 一致: null/blank 返回 null;
	 * 解析失败或顶层不是对象抛 {@link JacksonException}(修复前抛出的是未包装的 RuntimeException,
	 * 调用方 catch JacksonException 拦不住).
	 * @param json
	 * @return ObjectNode, 入参 blank 时为 null
	 */
	public static ObjectNode parseObject(String json) {
		if (isBlank(json)) {
			return null;
		}
		try {
			ObjectNode node = objectMapper.readValue(json, ObjectNode.class);
			// readValue 对 "[1,2]" 这类顶层非对象内容会直接抛 MismatchedInputException(IOException 子类),
			// 走下方统一包装; 这里再显式判空一次, 覆盖绑定结果为 null 的情况
			if (node == null) {
				throw new JacksonException("传入JSON顶层不是对象，无法转为ObjectNode: " + jsonSummary(json));
			}
			return node;
		} catch (IOException e) {
			log.error("将JSON串[{}]转成ObjectNode失败", jsonSummary(json), e);
			throw new JacksonException(e);
		}
	}
	
	/**
	 * 将JSON对象读取成一个JsonNode对象
	 * @param json
	 * @return JsonNode
	 */
	public static JsonNode readTree(String json) {
		try {
			return objectMapper.readTree(json);
		} catch (IOException e) {
			log.error("JSON解析成树失败, json=[{}]", jsonSummary(json), e);
			throw new JacksonException(e);
		}
	}

	/**
	 * 判断一个字符串是否是合法的 JSON 字符串。
	 * <p>
	 * M3 修复(2026-10-18): 改用严格 mapper 校验, 不受全局 ALLOW_SINGLE_QUOTES 影响.
	 * 单引号 JSON、含尾随垃圾的 {@code {...}垃圾后缀} 均返回 false, 与 RFC 8259 一致.
	 *
	 * @param json 待校验字符串
	 * @return true 当且仅当 json 是合法 JSON
	 */
	public static boolean isValidJson(String json) {
		if (isBlank(json)) {
			return false;
		}
        try {
			strictMapper.readTree(json);
			return true;
        } catch (JsonProcessingException e) {
			// 调用方要的就是布尔结果, 非法JSON是业务常态(校验失败), 打整串堆栈是纯噪音;
			// 排查需要时开DEBUG看摘要.
			if (log.isDebugEnabled()) {
				log.debug("非法JSON, json=[{}], 原因: {}", jsonSummary(json), e.getOriginalMessage());
			}
			return false;
		}
    }
	
	public static ObjectMapper objectMapper() {
		return objectMapper;
	}
	
	/**
	 * 运行时动态添加 MixIn。
	 * <p>
	 * 注意：该方法直接修改共享的 {@code objectMapper}，且 {@link ObjectMapper#addMixIn(Class, Class)}
	 * 内部通过复制 AnnotationIntrospector 实现，<b>不保证并发安全</b>。请勿在高并发场景下频繁调用，
	 * 建议在应用启动阶段一次性完成所有 MixIn 注册。
	 *
	 * @param target      目标类型
	 * @param mixinSource MixIn 源类型
	 */
	public static void addMixIn(Class target, Class mixinSource) {
		objectMapper.addMixIn(target, mixinSource);
	}

	/**
	 * 将给定的 JSON 字符串处理为最外层加上双引号，并且字符串内部的每个双引号前都加上一个反斜杠转义符。
	 * <p>
	 * 实现改为 {@code objectMapper.writeValueAsString}, 转义交给Jackson一次完成:
	 * 旧版手工 replace 有两个洞——反斜杠不转义(输入 {@code a\b} 产出非法JSON),
	 * 换行符是直接删掉的(内容丢失), 现在会转义成 \n 保留.
	 * <p>
	 * null 入参返回字符串 "null"(旧版是 NPE), 与 JSON 规范的 null 字面量一致.
	 *
	 * @param jsonStr 原始 JSON 字符串
	 * @return 转换后的字符串
	 */
	public static String formatJsonString(String jsonStr) {
		try {
			return objectMapper.writeValueAsString(jsonStr);
		} catch (JsonProcessingException e) {
			// String 序列化实测不会失败, 这个分支只是接口契约要求, 真进了就抛出不吞
			log.error("转义JSON字符串失败, json=[{}]", jsonSummary(jsonStr), e);
			throw new JacksonException(e);
		}
	}
}
