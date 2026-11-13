package com.awesomecopilot.kryo;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.module.SimpleModule;
import com.awesomecopilot.common.lang.utils.IOUtils;
import com.awesomecopilot.common.lang.utils.KryoUtils;
import com.awesomecopilot.jackson.nested.Product;
import com.awesomecopilot.jackson.nested.ProductDeserializer;
import lombok.SneakyThrows;
import org.junit.jupiter.api.Test;

/**
 * <p>
 * Copyright: (C), 2021-01-19 20:49
 * <p>
 * <p>
 * Company: Information & Data Security Solutions Co., Ltd.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class KryoUtilsTest {
	
	@SneakyThrows
	@Test
	public void test() {
		ObjectMapper objectMapper = new ObjectMapper();
		SimpleModule simpleModule = new SimpleModule();
		simpleModule.addDeserializer(Product.class, new ProductDeserializer());
		objectMapper = objectMapper.rebuild().addModule(simpleModule).build();
		
		String json = IOUtils.readClassPathFileAsString("nested-json.json");
		Product product = objectMapper.readValue(json, Product.class);
		
		byte[] bytes = KryoUtils.toBytes(product);
		product = KryoUtils.toObject(bytes);
		System.out.println(product.getName());
	}
}
