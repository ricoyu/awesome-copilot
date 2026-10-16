package com.awesomecopilot.json.jackson.serializer;

import com.awesomecopilot.common.lang.utils.StringUtils;
import com.awesomecopilot.json.jackson.annotation.UnescapeHtml;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanProperty;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.ContextualSerializer;
import com.fasterxml.jackson.databind.ser.std.StdScalarSerializer;

import java.io.IOException;

/**
 * 全局字符串 HTML 转义序列化器（唯一实现）。
 * <p>
 * 如果开启了 copilot.filter.xss-enabled, 后端在输出JSON结果给前端时, 会对输出的字符串进行HTML转义。
 * 转义统一走 {@link StringUtils#escapeHtml4(String)}, 幂等且额外转义单引号。
 * <p>
 * 豁免判定通过 {@link ContextualSerializer} 在 {@link #createContextual} 阶段检查两级注解:
 * ① 字段级 {@link UnescapeHtml} — 仅该字段豁免; ② 类级 {@link UnescapeHtml} — 该类所有字符串字段豁免。
 */
public class HtmlEscapeStringSerializer extends StdScalarSerializer<String> implements ContextualSerializer {

	/**
	 * 默认转义实例
	 */
	public static final HtmlEscapeStringSerializer ESCAPE_INSTANCE = new HtmlEscapeStringSerializer(true);

	/**
	 * 豁免转义实例（字段或类标注了 @UnescapeHtml）
	 */
	public static final HtmlEscapeStringSerializer NO_ESCAPE_INSTANCE = new HtmlEscapeStringSerializer(false);

	private final boolean escape;

	public HtmlEscapeStringSerializer() {
		this(true);
	}

	private HtmlEscapeStringSerializer(boolean escape) {
		super(String.class);
		this.escape = escape;
	}

	@Override
	public void serialize(String value, JsonGenerator gen, SerializerProvider provider) throws IOException {
		if (value == null) {
			gen.writeNull();
			return;
		}
		if (escape) {
			gen.writeString(StringUtils.escapeHtml4(value));
		} else {
			gen.writeString(value);
		}
	}

	@Override
	public JsonSerializer<?> createContextual(SerializerProvider prov, BeanProperty property) throws JsonMappingException {
		if (property != null && property.getMember() != null) {
			if (hasUnescapeAnnotation(property)) {
				return NO_ESCAPE_INSTANCE;
			}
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
