package com.awesomecopilot.json.jackson.deserializer;

import com.awesomecopilot.common.lang.utils.StringUtils;
import com.awesomecopilot.json.jackson.annotation.UnescapeHtml;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.BeanProperty;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.deser.ContextualDeserializer;

import java.io.IOException;

/**
 * XSS 入参字符串清洗反序列化器。
 * <p>
 * 读入字符串时用 {@link StringUtils#escapeHtml4} 清洗, 防止 XSS 注入入库。
 * <p>
 * <b>豁免机制</b>: 实现 {@link ContextualDeserializer}, 在 {@link #createContextual} 阶段检查两级注解:
 * <ul>
 *   <li>字段级 {@link UnescapeHtml} — 仅该字段豁免清洗(富文本/密码字段)</li>
 *   <li>类级 {@link UnescapeHtml} — 该类所有字符串字段豁免</li>
 * </ul>
 * 与写侧 {@code HtmlEscapeStringSerializer} 的豁免判定对称, 避免同一字段读入清洗一次、写出转义一次
 * 造成双重转义({@code &amp;amp;amp;lt;})。
 * <p>
 * <b>接线方式</b>: 本反序列化器不会自动生效, 需业务方在 ObjectMapper 中显式注册(如通过 SimpleModule
 * 或 {@code @JsonDeserialize(using = XssStringJsonDeserializer.class)} 字段级标注),
 * 否则为死代码。
 *
 * <p>
 * Copyright: (C), 2020-7-22 0022 11:16
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class XssStringJsonDeserializer extends JsonDeserializer<String> implements ContextualDeserializer {
	
	/**
	 * 默认清洗实例
	 */
	public static final XssStringJsonDeserializer ESCAPE_INSTANCE = new XssStringJsonDeserializer(true);
	
	/**
	 * 豁免清洗实例(字段或类标注了 @UnescapeHtml)
	 */
	public static final XssStringJsonDeserializer NO_ESCAPE_INSTANCE = new XssStringJsonDeserializer(false);
	
	private final boolean escape;
	
	public XssStringJsonDeserializer() {
		this(true);
	}
	
	private XssStringJsonDeserializer(boolean escape) {
		this.escape = escape;
	}
	
	@Override
	public String deserialize(JsonParser jsonParser, DeserializationContext ctxt) throws IOException, JsonProcessingException {
		if (!escape) {
			return jsonParser.getText();
		}
		return StringUtils.escapeHtml4(jsonParser.getText());
	}
	
	@Override
	public JsonDeserializer<?> createContextual(DeserializationContext ctxt, BeanProperty property) throws JsonMappingException {
		if (property != null && hasUnescapeAnnotation(property)) {
			return NO_ESCAPE_INSTANCE;
		}
		return ESCAPE_INSTANCE;
	}
	
	private static boolean hasUnescapeAnnotation(BeanProperty property) {
		java.lang.reflect.AnnotatedElement member = property.getMember().getAnnotated();
		Class<?> declaringClass = property.getMember().getDeclaringClass();
		
		if (declaringClass.isAnnotationPresent(UnescapeHtml.class)) {
			return true;
		}
		
		if (member instanceof java.lang.reflect.Field) {
			return member.isAnnotationPresent(UnescapeHtml.class);
		}
		
		if (member instanceof java.lang.reflect.Method) {
			if (member.isAnnotationPresent(UnescapeHtml.class)) {
				return true;
			}
			java.lang.reflect.Field field = findFieldForGetter(declaringClass, (java.lang.reflect.Method) member);
			return field != null && field.isAnnotationPresent(UnescapeHtml.class);
		}
		
		return false;
	}
	
	private static java.lang.reflect.Field findFieldForGetter(Class<?> clazz, java.lang.reflect.Method getter) {
		String name = getter.getName();
		String fieldName = null;
		if (name.startsWith("get") && name.length() > 3) {
			fieldName = Character.toLowerCase(name.charAt(3)) + name.substring(4);
		} else if (name.startsWith("is") && name.length() > 2) {
			fieldName = Character.toLowerCase(name.charAt(2)) + name.substring(3);
		}
		if (fieldName == null) {
			return null;
		}
		try {
			return clazz.getDeclaredField(fieldName);
		} catch (NoSuchFieldException e) {
			return null;
		}
	}
}
