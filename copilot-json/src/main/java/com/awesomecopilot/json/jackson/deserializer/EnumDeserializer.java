package com.awesomecopilot.json.jackson.deserializer;

import com.awesomecopilot.common.lang.utils.EnumUtils;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.core.JacksonException;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

@SuppressWarnings("rawtypes")
public class EnumDeserializer extends ValueDeserializer<Enum> {

	private final Class<? extends Enum> enumType;
	private Set<String> enumProperties = new HashSet<>();
	private ValueDeserializer<?> deserializer;

	public EnumDeserializer(Class<? extends Enum> enumType) {
		this.enumType = enumType;
	}

	public EnumDeserializer(Class<? extends Enum> enumType, Set<String> enumProperties) {
		this.enumType = enumType;
		this.enumProperties = enumProperties;
	}

	public EnumDeserializer(Class<? extends Enum> enumType, Set<String> enumProperties, ValueDeserializer<?> deserializer) {
		this.enumType = enumType;
		this.enumProperties = enumProperties;
		this.deserializer = deserializer;
	}

	/**
	 * Because of costs associated with constructing Enum resolvers, let's cache
	 * instances by default.
	 */
	@Override
	public boolean isCachable() {
		return true;
	}

	@Override
	public Enum deserialize(JsonParser p, DeserializationContext ctxt) throws JacksonException {
		Enum result = toEnum(p, ctxt);
		if (result != null) {
			return result;
		}
		
		//1参/2参公开构造器下 deserializer 为 null(生产注册恒为3参), 未识别值走到这里必 NPE。
		//补齐 null 守卫: 无回退链时返回 null, 交回 Jackson 按其特性(如 READ_UNKNOWN_ENUM_VALUES_AS_NULL)处置
		if (deserializer == null) {
			return null;
		}
		return (Enum) deserializer.deserialize(p, ctxt);
	}
	
	private Enum toEnum(JsonParser p, DeserializationContext ctxt) throws JacksonException {
		Enum result;
		JsonToken curr = p.currentToken();
		
		// Usually should just get string value:
		if (curr == JsonToken.VALUE_STRING || curr == JsonToken.PROPERTY_NAME) {
			final String source = p.getText();
			result = EnumUtils.lookupEnum(enumType, source);
			if (result != null) {
				return result;
			}
			for (String property : enumProperties) {
				result = EnumUtils.lookupEnum(enumType, source, property);
				if (result != null) {
					return result;
				}
			}
			//字符串未命中时不能在此直接报错: @JsonValue 形态的枚举(如 ProtoType 的 "tcp(flow)")
			//靠下方原生 deserializer 回退链命中, 保持与修复前一致
		}
		// But let's consider int acceptable as well (if within ordinal range)
		if (curr == JsonToken.VALUE_NUMBER_INT) {
			// 不用 getIntValue() 取原值: 它把数字强转成 int, 超 int 范围时报的是 Jackson
			// 底层 coercion 错误("Numeric value ... out of range of int"), 与"该枚举无此 ordinal"
			// 不是一回事; 且截断防线落在上游库的宽严上。getNumberValue() 按 Integer/Long/BigInteger
			// 原值返回, ordinal 判界收口在 EnumUtils(各版已带负数拦截与越界返回 null 的契约)
			Number raw = p.getNumberValue();
			result = EnumUtils.lookupEnum(enumType, raw);
			if (result != null) {
				return result;
			}
			if (!(raw instanceof Integer)) {
				//超 int 的脏数字在本类内定论, 不回退原生 deserializer——原生对数字 token 仍走 getIntValue()
				//强转路径, 报错不带枚举类型与字段语义。reportInputMismatch 必抛 MismatchedInputException
				//(经 JacksonUtils 包成 JacksonException), 不返回值, 故不会被下方回退链覆盖
				return ctxt.reportInputMismatch(enumType, "no enum constant in %s with ordinal %s",
						enumType.getSimpleName(), raw);
			}
			//int 范围内未命中: 留给回退链, 由原生 EnumDeserializer 按序判界并遵循
			//READ_UNKNOWN_ENUM_VALUES_AS_NULL 等特性, 语义与修复前一致
		}
		return null;
	}
}
