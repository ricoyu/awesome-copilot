package com.awesomecopilot.json.jackson.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 转义豁免注解。
 * <p>
 * 标注在 VO 类上 → 整个类的所有字符串字段序列化时原样输出（豁免 HTML 转义）。
 * 标注在单个字段上 → 仅该字段豁免，其余字段照常转义。
 * <p>
 * 未标注 → 全局默认自动转义（需开启 copilot.filter.xss-enabled=true）。
 */
@Target({ElementType.TYPE, ElementType.FIELD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface UnescapeHtml {
}