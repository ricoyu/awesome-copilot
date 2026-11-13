package com.awesomecopilot.json;

import com.awesomecopilot.common.lang.resource.PropertyReader;
import com.awesomecopilot.common.lang.vo.Page;
import com.awesomecopilot.common.lang.vo.Result;
import com.awesomecopilot.json.jackson.deserializer.DateDeserializer;
import com.awesomecopilot.json.jackson.deserializer.DateStr2LongDeserializer;
import com.awesomecopilot.json.jackson.deserializer.EnumDeserializer;
import com.awesomecopilot.json.jackson.deserializer.LocalDateDeserializer;
import com.awesomecopilot.json.jackson.deserializer.LocalDateTimeDeserializer;
import com.awesomecopilot.json.jackson.deserializer.PageDeserializer;
import com.awesomecopilot.json.jackson.serializer.HtmlEscapeStringSerializer;
import com.awesomecopilot.json.jackson.serializer.LocalDateTimeSerializer;
import com.awesomecopilot.json.jackson.serializer.ResultSerializer;
import com.fasterxml.jackson.annotation.JsonAutoDetect;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.DeserializationConfig;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.deser.ValueDeserializerModifier;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.cfg.DateTimeFeature;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.SignStyle;
import java.time.temporal.ChronoField;
import java.util.Date;
import java.util.Set;

import static java.time.format.DateTimeFormatter.ofPattern;

/**
 * ObjectMapper装饰器
 * <p>
 * Jackson 3 起 mapper 不可变: decorate() 不再修改传入实例, 而是基于它的配置
 * rebuild 出装饰后的<b>新实例并返回</b>, 调用方必须接住返回值:
 * <pre>
 * ObjectMapperDecorator decorator = new ObjectMapperDecorator();
 * ObjectMapper mapper = decorator.decorate(objectMapper);
 * </pre>
 * 特例: JacksonUtils 全局 mapper 在静态块里完成装饰与替换, 使用方无感。
 * <p>
 * Copyright: (C), 2020/4/30 10:44
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class ObjectMapperDecorator {

	private static final Logger log = LoggerFactory.getLogger(ObjectMapperDecorator.class);

	/**
	 * 这里可以自定义Jackson的一些行为, 默认读取的是classpath根目录下的jackson.properties文件
	 * <p>
	 * #序列化/反序列化优先采用毫秒数方式还是日期字符串形式, false表示采用日期字符串
	 * jackson.epoch.date=false
	 */
	private static final PropertyReader propertyReader = new PropertyReader("jackson");
	private static Set<String> enumProperties = propertyReader.getStringAsSet("copilot.jackson.enum.properties");
	private static boolean epochBased = propertyReader.getBoolean("copilot.jackson.epochBased", false);
	private static boolean ignorePropertiesCase = propertyReader.getBoolean("copilot.jackson.ignore_case", false);
	private static boolean failOnUnknownProperties = propertyReader.getBoolean("copilot.jackson.fail.on.unknown.properties", false);
	private static boolean xssEnabled = propertyReader.getBoolean("copilot.filter.xss-enabled", false);

	// M4 修复(2026-10-18): 静态字段在类加载时一次性读完后不可变, 没有“实际读到了哪个文件/什么值”日志,
	// 配置不生效时排查困难. 这里打 INFO 记录快照, 启动日志里就能看到真实生效值.
	static {
		log.info("Jackson 配置快照: resourceFound={}, epochBased={}, ignoreCase={}, failOnUnknown={}, xssEnabled={}, enumProperties={}",
				propertyReader.resourceExists(), epochBased, ignorePropertiesCase,
				failOnUnknownProperties, xssEnabled, enumProperties);
	}

	public ObjectMapper decorate(ObjectMapper objectMapper) {
		JsonMapper.Builder builder;
		if (objectMapper instanceof JsonMapper jsonMapper) {
			builder = jsonMapper.rebuild();
		} else {
			// 非 JsonMapper 的自定义子类无法 rebuild 承接配置(Jackson 3 无此入口), 只能按默认配置装饰并提示差异
			log.warn("传入的 mapper 不是 JsonMapper({}), 其既有配置不会保留, 按 JsonMapper 默认配置装饰",
					objectMapper.getClass().getName());
			builder = JsonMapper.builder();
		}
		if (epochBased) {
			epochMilisBasedObjectMapper(builder);
		} else {
			stringBasedObjectMapper(builder);
		}

		//允许将空字符串强制转换为 null
		builder.enable(DeserializationFeature.ACCEPT_EMPTY_STRING_AS_NULL_OBJECT);

		/**
		 * EnumDeserializer支持反序列化字符串到Enum类型, 并且是大小写不敏感的
		 * 正常的话字符串"ASC" 可以反序列化成 Direction.ASC, 而字符串"asc"是不可以反序列化为Direction.ASC的
		 * 加上EnumDeserializer后, 就可以支持字符串大小写不敏感匹配了
		 *
		 * 如果指定了enumProperties, 那么可以根据指定enum的属性来反序列化为Enum类型, 默认根据ordinal 或者 name
		 *
		 * Jackson 3 里 BeanDeserializerModifier 更名为 ValueDeserializerModifier,
		 * modifyEnumDeserializer 的 beanDesc 参数类型改为 BeanDescription.Supplier
		 */
		SimpleModule customModule = new SimpleModule("copilot-custom");
		customModule.addSerializer(Result.class, new ResultSerializer());
		customModule.setDeserializerModifier(new ValueDeserializerModifier() {
			@SuppressWarnings({"unchecked", "rawtypes"})
			@Override
			public ValueDeserializer<?> modifyEnumDeserializer(DeserializationConfig config,
			                                                   JavaType type,
			                                                   BeanDescription.Supplier beanDesc,
			                                                   ValueDeserializer<?> deserializer) {
				return new EnumDeserializer((Class<Enum<?>>) type.getRawClass(), enumProperties, deserializer);
			}
		});
		//Page对象在序列化的时候不希望把order输出到json, 但是反序列化的时候要可以接收order
		customModule.addDeserializer(Page.class, new PageDeserializer(Page.class));
		customModule.addDeserializer(Long.class, new DateStr2LongDeserializer());
		builder.addModule(customModule);

		if (ignorePropertiesCase) {
			builder.enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_PROPERTIES);
		}
		// FAIL_ON_UNKNOWN_PROPERTIES 默认开启, false 时必须显式关闭(与 2.x 的 configure(x, false) 等价)
		if (failOnUnknownProperties) {
			builder.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
		} else {
			builder.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
		}
		//JSON字符串field允许使用单引号括起来, 标准JSON是不允许的, 只可以使用双引号
		// 2.x 的 JsonParser.Feature.ALLOW_SINGLE_QUOTES 迁到 JsonReadFeature
		builder.enable(JsonReadFeature.ALLOW_SINGLE_QUOTES);
		//对POJO字段排序
		builder.enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY);
		//对Map字段排序
		/*
		 * 如果开启了
		 * Map<Object, Object> params = new HashMap<>();
		 * params.put("one", "hello");
		 * params.put(1, "asd");
		 * String output = toJson(params);
		 * 会报错
		 */
		//builder.enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
		/*
		 * 处理没有默认构造函数的bean: POJO的有参构造函数需要标注@JsonCreator.
		 * 2.x 靠 ParameterNamesModule 读构造器参数名, Jackson 3 已内建该能力
		 * (模块 jackson-module-parameter-names 3.x 未发布), 前提是字节码带参数名——
		 * 根 pom 编译插件已开启 <parameters>true</parameters>, 不再需要注册模块。
		 */

		//注册xss序列化器, 默认关闭, 可通过jackson.properties中的copilot.filter.xss-enabled=true开启
		if (xssEnabled) {
			SimpleModule xssModule = new SimpleModule("XssStringJsonModule");
			xssModule.addSerializer(String.class, new HtmlEscapeStringSerializer());
			builder.addModule(xssModule);
		}

		return builder.build();
	}

	private void stringBasedObjectMapper(JsonMapper.Builder builder) {
		/*
		 * Jackson 3: java.time 支持内建(无 JavaTimeModule), 默认走 ISO 格式;
		 * 这里用 SimpleModule 覆盖成项目约定的 "yyyy-MM-dd HH:mm:ss" 等字符串格式。
		 * LocalDateTime 反序列化要同时吃 "yyyy-MM-dd HH:mm:ss" 字符串和 epoch 毫秒数字:
		 * 用自定义 LocalDateTimeDeserializer 默认构造(epoch毫秒formatter版)——数字token按毫秒解析,
		 * 字符串token内部走 DateUtils 自动识别, 两条路都通.
		 */
		SimpleModule javaTimeModule = new SimpleModule("copilot-javaTime-string");
		javaTimeModule.addSerializer(LocalDateTime.class,
				new tools.jackson.databind.ext.javatime.ser.LocalDateTimeSerializer(ofPattern("yyyy-MM-dd HH:mm:ss")));
		javaTimeModule.addDeserializer(LocalDateTime.class, new LocalDateTimeDeserializer());
		javaTimeModule.addSerializer(LocalDate.class,
				new tools.jackson.databind.ext.javatime.ser.LocalDateSerializer(ofPattern("yyyy-MM-dd")));
		javaTimeModule.addDeserializer(LocalDate.class, new LocalDateDeserializer());
		javaTimeModule.addDeserializer(Date.class, new DateDeserializer());
		javaTimeModule.addSerializer(LocalTime.class,
				new tools.jackson.databind.ext.javatime.ser.LocalTimeSerializer(ofPattern("HH:mm:ss")));
		javaTimeModule.addDeserializer(LocalTime.class,
				new tools.jackson.databind.ext.javatime.deser.LocalTimeDeserializer(ofPattern("HH:mm:ss")));
		builder.addModule(javaTimeModule);

		/*
		 * java.util.Date 序列化格式. 带 .SSS 毫秒段: 旧格式秒级精度会吃掉毫秒,
		 * toJson->toObject 往返一次时间静默偏移最多999ms(实测). 识别链已在
		 * SimpleDateFormatHolder/DateFormatterHolder 补了 yyyy-MM-dd HH:mm:ss.SSS 分支, 可原路解析.
		 */
		builder.defaultDateFormat(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS"));

		builder.disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS);
		builder.disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);
		// 2.x 的 IGNORE_DUPLICATE_MODULE_REGISTRATIONS 在 Jackson 3 已取消:
		// SimpleModule 按 getTypeId 去重, 这里给每个模块显式唯一名, 注册不会被当作重复吞掉.
		builder.changeDefaultVisibility(visibilityChecker -> visibilityChecker
				.withFieldVisibility(JsonAutoDetect.Visibility.NONE)
				.withGetterVisibility(JsonAutoDetect.Visibility.PUBLIC_ONLY)
				.withSetterVisibility(JsonAutoDetect.Visibility.PUBLIC_ONLY));
	}

	private void epochMilisBasedObjectMapper(JsonMapper.Builder builder) {
		// formatter that accepts an epoch millis value
		DateTimeFormatter epochMilisFormatter = epocMillisFormatter();

		SimpleModule module = new SimpleModule("copilot-javaTime-epoch");
		module.addSerializer(LocalDate.class,
				new tools.jackson.databind.ext.javatime.ser.LocalDateSerializer(ofPattern("yyyy-MM-dd")));
		module.addDeserializer(LocalDate.class, new LocalDateDeserializer());
		module.addDeserializer(Date.class, new DateDeserializer());
		// 工程自定义序列化器: LocalDateTime 输出 epoch 毫秒数
		module.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer());
		module.addDeserializer(LocalDateTime.class, new LocalDateTimeDeserializer(epochMilisFormatter));
		module.addSerializer(LocalTime.class,
				new tools.jackson.databind.ext.javatime.ser.LocalTimeSerializer(ofPattern("HH:mm:ss")));
		builder.addModule(module);

		builder.disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);
		builder.changeDefaultVisibility(visibilityChecker -> visibilityChecker
				.withFieldVisibility(JsonAutoDetect.Visibility.NONE)
				.withGetterVisibility(JsonAutoDetect.Visibility.PUBLIC_ONLY)
				.withSetterVisibility(JsonAutoDetect.Visibility.PUBLIC_ONLY));
	}

	private DateTimeFormatter epocMillisFormatter() {
		return new DateTimeFormatterBuilder()
				.appendValue(ChronoField.INSTANT_SECONDS, 1, 19, SignStyle.NEVER)
				.appendValue(ChronoField.MILLI_OF_SECOND, 3)
				.toFormatter().withZone(ZoneOffset.ofHours(8));
	}


	/*public Set<String> getEnumProperties() {
		return enumProperties;
	}

	public void setEnumProperties(Set<String> enumProperties) {
		this.enumProperties = enumProperties;
	}

	public boolean isEpochBased() {
		return epochBased;
	}

	public void setEpochBased(boolean epochBased) {
		this.epochBased = epochBased;
	}

	public boolean isIgnorePropertiesCase() {
		return ignorePropertiesCase;
	}

	public void setIgnorePropertiesCase(boolean ignorePropertiesCase) {
		this.ignorePropertiesCase = ignorePropertiesCase;
	}

	public boolean isFailOnUnknownProperties() {
		return failOnUnknownProperties;
	}

	public void setFailOnUnknownProperties(boolean failOnUnknownProperties) {
		this.failOnUnknownProperties = failOnUnknownProperties;
	}*/
}
