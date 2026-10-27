package com.awesomecopilot.search8x.testhelper;

import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.json.JsonpUtils;
import com.awesomecopilot.search8x.ElasticUtils;
import com.awesomecopilot.search8x.builder.query.BaseQueryBuilder;

import java.lang.reflect.Method;

/**
 * 反射 buildQuery 后经客户端 JSON 管线输出 wire 形态。
 * 用于断言值的真实 JSON 类型: Query.toString 是调试格式(JsonData 分支会给值带引号), 不能作为类型证据。
 */
public final class DslWire {

	private DslWire() {
	}

	/** buildQuery 得到的 Query 序列化成真实请求 JSON */
	public static String toWireJson(BaseQueryBuilder builder) throws Exception {
		Method buildQuery = BaseQueryBuilder.class.getDeclaredMethod("buildQuery");
		buildQuery.setAccessible(true);
		Query query = (Query) buildQuery.invoke(builder);
		return JsonpUtils.toJsonString(query, ElasticUtils.QUERY_CLIENT._transport().jsonpMapper());
	}
}
