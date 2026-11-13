package com.awesomecopilot.workbook.utils;

import org.junit.jupiter.api.Test;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SimpleBindingResult 双列表同步契约:
 * add()/带 FieldError 的构造器写入子类 fieldErrors 的同时, 必须同步进
 * AbstractBindingResult 内部 errors 列表——否则 BindException/hasErrors()/getAllErrors()
 * 读父类列表恒为空, 出现"0 errors 却抛校验异常"的误导信息。
 */
public class ValidationUtilsBindingResultTest {

	@Test
	public void testAddVisibleToSpringApis() {
		ValidationUtils.SimpleBindingResult bindingResult = new ValidationUtils.SimpleBindingResult("settlementItem");
		bindingResult.add(new FieldError("settlementItem", "supplier", null, false, null, null, "供应商名称不能为为空"));

		assertTrue(bindingResult.hasErrors(), "add 后 hasErrors 必须为 true");
		assertEquals(1, bindingResult.getAllErrors().size(), "getAllErrors 走父类列表, 必须与 getFieldErrors 同步");
		assertEquals(1, bindingResult.getFieldErrors().size());

		// 异常消息同样能看到错误(旧缺陷是 "0 errors")
		BindException ex = new BindException(bindingResult);
		assertTrue(ex.getAllErrors().size() == 1, "BindException 聚合结果应含 1 条错误");
	}

	@Test
	public void testConstructorWithFieldErrorSynced() {
		FieldError fieldError = new FieldError("faPiao", "billNo", null, false, null, null, "单据编号不能为空");
		ValidationUtils.SimpleBindingResult bindingResult =
				new ValidationUtils.SimpleBindingResult("faPiao", new Object(), fieldError);
		assertEquals(1, bindingResult.getAllErrors().size());
		assertTrue(bindingResult.hasErrors());
	}
}
