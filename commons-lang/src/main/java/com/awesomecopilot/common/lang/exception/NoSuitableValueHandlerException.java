package com.awesomecopilot.common.lang.exception;

/**
 * 找不到对应的类型转换器时抛出该异常
 * <p>
 * Copyright: (C), 2020-12-05 15:46
 * <p>
 * <p>
 * Company: Information & Data Security Solutions Co., Ltd.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
//M15(CODE_REVIEW_REPORT): 修复前继承 RuntimeException, 而 Transformers.convert 的 javadoc 承诺
//"无法转换抛 IllegalArgumentException"——按文档 catch (IllegalArgumentException) 的调用方对最常见失败
//(UUID/Map 等不支持目标) 毫无防护。改为继承 IllegalArgumentException(其父类仍是 RuntimeException,
//既有的 catch (RuntimeException) 不受影响), 使文档承诺与真实失败形态一致。
public class NoSuitableValueHandlerException extends IllegalArgumentException {
	private static final long serialVersionUID = 1L;

	
	public NoSuitableValueHandlerException() {
	}
	
	public NoSuitableValueHandlerException(String message) {
		super(message);
	}
	
	public NoSuitableValueHandlerException(String message, Throwable cause) {
		super(message, cause);
	}
	
	public NoSuitableValueHandlerException(Throwable cause) {
		super(cause);
	}
}
