package com.awesomecopilot.common.spring.aspect;

import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.annotation.Pointcut;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * <p>
 * Copyright: (C), 2020/4/11 17:43
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
@Aspect
@Component
public class SmartLoggerAspect {

	private static final Logger log = LoggerFactory.getLogger(SmartLoggerAspect.class);

	private final ObjectMapper objectMapper = JsonMapper.builder()
		.enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_PROPERTIES)
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.enable(JsonReadFeature.ALLOW_SINGLE_QUOTES)
		.enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
		.build();
	
	@Pointcut("@annotation(com.awesomecopilot.common.spring.annotation.SmartLogger)")
	public void pointcut() {
	}
	
	@Before("pointcut()")
	public void before(JoinPoint joinPoint) {
		log.info("方法名: {}", joinPoint.getSignature().getName());
		try {
			log.info("参数: {}", objectMapper.writeValueAsString(joinPoint.getArgs()));
		} catch (JacksonException e) {
			log.error("序列化方法参数失败: ", e);
		}
	}
	
}