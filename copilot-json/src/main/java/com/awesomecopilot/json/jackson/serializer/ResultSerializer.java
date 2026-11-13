package com.awesomecopilot.json.jackson.serializer;

import com.awesomecopilot.common.lang.vo.Result;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;
import tools.jackson.core.JacksonException;

import java.io.IOException;

import static org.apache.commons.lang3.StringUtils.isNotBlank;

/**
 * 序列化Result对象, 如果其中的page属性为null, 那么就不输出
 * <p>
 * Copyright: (C), 2020-11-03 17:54
 * <p>
 * <p>
 * Company: Information & Data Security Solutions Co., Ltd.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class ResultSerializer extends StdSerializer<Result> {

	public ResultSerializer() {
		this(null);
	}

	public ResultSerializer(Class t) {
		super(t);
	}

	@Override
	public void serialize(Result value, JsonGenerator gen, SerializationContext provider) throws JacksonException {
		gen.writeStartObject();
		//0 成功 非0 失败
		gen.writeName("code").writeString(value.getCode());
		gen.writeName("status").writeString(value.getStatus());
		if (value.getMessage()!= null && isNotBlank(value.getMessage().toString())) {
			gen.writePOJOProperty("message", value.getMessage());
		}

		//不是分页查询就不输出page字段
		if (value.getPage() != null) {
			gen.writePOJOProperty("page", value.getPage());
		}

		//成功状态才有数据返回, 否则data字段都不输出
		if ("0".equals(value.getCode())) {
			gen.writePOJOProperty("data", value.getData());
		}
		gen.writeEndObject();
	}
}
