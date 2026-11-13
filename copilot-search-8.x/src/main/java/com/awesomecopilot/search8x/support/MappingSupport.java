package com.awesomecopilot.search8x.support;

import com.awesomecopilot.common.lang.utils.ReflectionUtils;
import com.awesomecopilot.json.jackson.JacksonUtils;
import com.awesomecopilot.search8x.annotation.Field;
import com.awesomecopilot.search8x.annotation.Index;
import com.awesomecopilot.search8x.enums.Analyzer;
import com.awesomecopilot.search8x.enums.FieldType;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.PropertyName;
import tools.jackson.databind.introspect.AnnotatedMember;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.introspect.AnnotatedMethod;
import tools.jackson.databind.introspect.BeanPropertyDefinition;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.apache.commons.lang3.StringUtils.isBlank;
import static com.awesomecopilot.search8x.enums.FieldType.NESTED;
import static com.awesomecopilot.search8x.enums.FieldType.OBJECT;
import static com.awesomecopilot.search8x.enums.FieldType.TEXT;

/**
 * 从Entity上的@Index和@Field注解抽取Mapping信息
 * <p>
 * Copyright: (C), 2021-05-06 14:09
 * <p>
 * Company: Information & Data Security Solutions Co., Ltd.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public final class MappingSupport {
	
	/**
	 * 从Entity上的@Index和@Field注解抽取Mapping信息
	 *
	 * @param entity 标注了@Index注解的POJO
	 * @return Map<String, Object> 包含dynamic, _source, properties等mapping信息
	 */
	public static Map<String, Object> extractIndexMapping(Class entity) {
		if (entity == null) {
			return null;
		}
		
		Index index = (Index) entity.getAnnotation(Index.class);
		if (index == null) {
			return null;
		}
		
		// 索引级别Mapping设置
		String dynamic = index.dynamic().toString();
		boolean sourceEnabled = index.sourceEnabled();
		
		Map<String, Object> mapping = new HashMap<>();
		mapping.put("dynamic", dynamic);
		
		Map<String, Object> source = new HashMap<>();
		source.put("enabled", sourceEnabled);
		mapping.put("_source", source);
		
		// 字段级 mapping 与子对象递归共用同一套命名规则; 根类自身先进入 ancestors, 自引用类型才停得下来
		Set<Class<?>> ancestors = new java.util.LinkedHashSet<>();
		ancestors.add(entity);
		mapping.put("properties", collectProperties(entity, ancestors));
		return mapping;
	}
	
	/**
	 * 收集实体类里所有 @Field 字段的 mapping 定义; type 是 object/nested 的字段继续往里收集子字段
	 *
	 * @param ancestors 这条链上已经展开过的类型, 用来阻止自引用类型无限递归
	 */
	private static Map<String, Object> collectProperties(Class<?> entity, Set<Class<?>> ancestors) {
		// 获取字段级别的Mapping设置
		Map<String, Object> properties = new HashMap<>();
		// 文档写进 ES 的字段名由 Jackson 决定(认 @JsonProperty), mapping 必须用同一套名字,
		// 否则注解建出来的字段永远没有数据
		Map<String, String> serializedNames = jacksonSerializedNames(entity);
		Set<java.lang.reflect.Field> fields = ReflectionUtils.filterFieldByAnnotation(entity, Field.class);
		for (java.lang.reflect.Field field : fields) {
			Field annotation = field.getAnnotation(Field.class);
			// ES中的字段名: @Field 显式写的名字优先
			String fieldName = annotation.value();
			// 没写名字时, 取 Jackson 为该字段计算出的实际序列化字段名
			if (isBlank(fieldName)) {
				fieldName = serializedNames.get(field.getName());
			}
			// Jackson 也认不出这个属性时(例如没参与序列化的字段), 退回 Java 字段名
			if (isBlank(fieldName)) {
				fieldName = field.getName();
			}
			FieldType fieldType = determineFieldType(annotation.type(), field);
			
			Map<String, Object> fieldMapping = new HashMap<>();
			fieldMapping.put("type", fieldType.toString());
			
			// 只有TEXT类型的字段才需要分词
			if (fieldType == TEXT) {
				Analyzer analyzer = annotation.analyzer();
				Analyzer searchAnalyzer = annotation.searchAnalyzer();
				if (analyzer != null && analyzer != Analyzer.STANDARD) {
					fieldMapping.put("analyzer", analyzer.toString());
				}
				if (searchAnalyzer != null && searchAnalyzer != Analyzer.STANDARD) {
					fieldMapping.put("search_analyzer", searchAnalyzer.toString());
				}
			}
			
			String copyTo = annotation.copyTo();
			if (isNotBlank(copyTo)) {
				fieldMapping.put("copy_to", copyTo);
			}
			
			boolean eagerGlobalOrdinals = annotation.eagerGlobalOrdinals();
			if (eagerGlobalOrdinals) {
				fieldMapping.put("eager_global_ordinals", true);
			}
			
			boolean enabled = annotation.enabled();
			if (!enabled) {
				fieldMapping.put("enabled", false);
			}
			
			boolean enableIndex = annotation.index();
			if (!enableIndex) {
				fieldMapping.put("index", false);
			}
			
			String nullValue = annotation.nullValue();
			if (isNotBlank(nullValue)) {
				fieldMapping.put("null_value", nullValue);
			}
			
			boolean store = annotation.store();
			if (store) {
				fieldMapping.put("store", true);
			}
			
			String format = annotation.format();
			if (isNotBlank(format)) {
				fieldMapping.put("format", format);
			} else if (fieldType == FieldType.DATE && fieldType.getProperty() != null) {
				// P1-22: DATE 类型未指定 format 时使用 FieldType.DATE 携带的默认格式串,
				// 避免 ES 默认 strict_date_optional_time 与 Jackson 侧输出格式不匹配导致写入被拒
				fieldMapping.put("format", fieldType.getProperty().toString());
			}
			
			// object/nested 还要把子字段一起写进 mapping, 否则建出来的索引只有外层字段名,
			// 子对象内容落在 dynamic 之外, 查不到也不会报错
			if (fieldType == OBJECT || fieldType == NESTED) {
				Class<?> elementType = elementType(field);
				if (!isLeafType(elementType) && !ancestors.contains(elementType)) {
					Set<Class<?>> chain = new java.util.LinkedHashSet<>(ancestors);
					chain.add(elementType);
					Map<String, Object> subProperties = collectProperties(elementType, chain);
					if (!subProperties.isEmpty()) {
						fieldMapping.put("properties", subProperties);
					}
				}
			}
			
			properties.put(fieldName, fieldMapping);
		}
		
		return properties;
	}
	
	/**
	 * 取字段的文档对象类型: List<SkuEs> 得到 SkuEs, 数组取组件类型, 其余用声明类型
	 */
	private static Class<?> elementType(java.lang.reflect.Field field) {
		Class<?> declared = field.getType();
		if (declared.isArray()) {
			return declared.getComponentType();
		}
		java.lang.reflect.Type generic = field.getGenericType();
		if (generic instanceof java.lang.reflect.ParameterizedType) {
			java.lang.reflect.Type[] args = ((java.lang.reflect.ParameterizedType) generic).getActualTypeArguments();
			if (args.length >= 1 && args[args.length - 1] instanceof Class) {
				Class<?> candidate = (Class<?>) args[args.length - 1];
				if (!isLeafType(candidate)) {
					return candidate;
				}
			}
		}
		return declared;
	}
	
	/**
	 * 不需要再往里展开的类型: 值类型、JDK 自带类型、Map/Collection 本身
	 */
	private static boolean isLeafType(Class<?> type) {
		String name = type.getName();
		return type.isPrimitive() || type.isEnum()
				|| CharSequence.class.isAssignableFrom(type)
				|| Number.class.isAssignableFrom(type)
				|| type == Boolean.class || type == Character.class
				|| java.util.Map.class.isAssignableFrom(type)
				|| java.util.Collection.class.isAssignableFrom(type)
				|| name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jakarta.");
	}

	
	/**
	 * 读取 Jackson 为该实体算出的属性名, 返回 Java 成员名 -> 实际序列化字段名
	 */
	private static Map<String, String> jacksonSerializedNames(Class entity) {
		Map<String, String> names = new HashMap<>();
		ObjectMapper mapper = JacksonUtils.objectMapper();
		// Jackson 3 删除了 SerializationConfig.introspect(JavaType), 等价链路经 ClassIntrospector:
		// forOperation 绑定配置, introspectForSerialization 需要类注解的 AnnotatedClass 作入参。
		tools.jackson.databind.JavaType javaType = mapper.constructType(entity);
		tools.jackson.databind.SerializationConfig serConfig = mapper.serializationConfig();
		tools.jackson.databind.introspect.ClassIntrospector classIntrospector =
				serConfig.classIntrospectorInstance().forOperation(serConfig);
		BeanDescription description = classIntrospector.introspectForSerialization(
				javaType, classIntrospector.introspectClassAnnotations(javaType));
		for (BeanPropertyDefinition property : description.findProperties()) {
			PropertyName fullName = property.getFullName();
			String serialized = (fullName != null && fullName.getSimpleName() != null)
					? fullName.getSimpleName()
					: property.getName();
			AnnotatedMember primaryMember = property.getPrimaryMember();
			if (primaryMember == null) {
				continue;
			}
			// 注解标在字段上时成员名就是 Java 字段名; 标在 getter 上时按 JavaBean 规则反推字段名
			names.putIfAbsent(primaryMember.getName(), serialized);
			if (primaryMember instanceof AnnotatedMethod) {
				String beanName = toBeanName(primaryMember.getName());
				if (beanName != null) {
					names.putIfAbsent(beanName, serialized);
				}
			}
		}
		return names;
	}

	/**
	 * getXxx / isXxx 反推成 xxx
	 */
	private static String toBeanName(String methodName) {
		String stripped = null;
		if (methodName.startsWith("get") && methodName.length() > 3) {
			stripped = methodName.substring(3);
		} else if (methodName.startsWith("is") && methodName.length() > 2) {
			stripped = methodName.substring(2);
		}
		if (stripped == null) {
			return null;
		}
		return Character.toLowerCase(stripped.charAt(0)) + stripped.substring(1);
	}

	private static boolean isNotBlank(String str) {
		return str != null && !str.trim().isEmpty();
	}
	
	private static FieldType determineFieldType(FieldType fieldType, java.lang.reflect.Field field) {
		// 因为FieldType.TEXT是默认值, 如果拿到的fieldType不是TEXT类型, 说明显式设置过, 不需要动态判断
		if (fieldType != TEXT) {
			return fieldType;
		}
		
		// 如果fieldType是TEXT类型, 并且字段是String类型, 那么不需要动态判断
		if (field.getType() == String.class) {
			return fieldType;
		}
		
		Class<?> type = field.getType();
		if (type == Integer.class) {
			return FieldType.INTEGER;
		}
		
		if (type == Long.class) {
			return FieldType.LONG;
		}
		
		if (type == LocalDateTime.class || type == Date.class) {
			return FieldType.DATE;
		}
		
		if (type == Double.class) {
			return FieldType.DOUBLE;
		}
		
		return FieldType.KEYWORD;
	}
}
