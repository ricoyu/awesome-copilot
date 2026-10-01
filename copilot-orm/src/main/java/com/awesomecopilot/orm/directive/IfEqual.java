package com.awesomecopilot.orm.directive;

import org.apache.velocity.context.InternalContextAdapter;
import org.apache.velocity.exception.MethodInvocationException;
import org.apache.velocity.exception.ParseErrorException;
import org.apache.velocity.exception.ResourceNotFoundException;
import org.apache.velocity.runtime.directive.Directive;
import org.apache.velocity.runtime.directive.DirectiveConstants;
import org.apache.velocity.runtime.parser.node.Node;

import java.io.IOException;
import java.io.Writer;

/**
 * #ifEqual($param, $compareValue, "output sql if equal", "output sql if not equal")
 * 如果 param 与 compareValue 相等(用 equals 判断), 输出第 3 参的 SQL 片段,
 * 否则输出第 4 参。第 3/4 参必须是字符串字面量。
 * <p>
 * 参数个数或类型不合法时抛 ParseErrorException, 消息里带模板名和行号——评审2 P2-2:
 * 旧实现直接数组越界/类型转换异常, 从堆栈看不出是哪个模板写错了。
 * <p>
 * Copyright: Copyright (c) 2018-06-07 16:25
 * <p>
 * Company: DataSense
 * <p>
 * @author Rico Yu	ricoyu520@gmail.com
 * @version 1.0
 * @on
 */
public class IfEqual extends Directive {

	public String getName() {
		return "ifEqual";
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see org.apache.velocity.runtime.directive.Directive#getType()
	 */
	public int getType() {
		return DirectiveConstants.LINE;
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see
	 * org.apache.velocity.runtime.directive.Directive#render(org.apache.velocity.
	 * context.InternalContextAdapter, java.io.Writer,
	 * org.apache.velocity.runtime.parser.node.Node)
	 */
	public boolean render(InternalContextAdapter context, Writer writer,
			Node node) throws IOException, ResourceNotFoundException,
			ParseErrorException, MethodInvocationException {
		// 评审2 P2-2: 先校验参数——旧实现 3 参调用直接数组越界, 输出段传数字直接 ClassCastException,
		// 且堆栈里看不出是哪个模板
		int num = node.jjtGetNumChildren();
		if (num != 4) {
			throw new ParseErrorException("Velocity 指令 #ifEqual 需要 4 个参数"
					+ "(参数值, 比较值, 相等时输出, 不相等时输出), 实际 " + num + " 个"
					+ " (模板: " + context.getCurrentTemplateName() + ", 行: " + node.getLine() + ")");
		}
		Object paramValue = node.jjtGetChild(0).value(context);
		Object compareValue = node.jjtGetChild(1).value(context);
		Object out1 = node.jjtGetChild(2).value(context);
		Object out2 = node.jjtGetChild(3).value(context);
		if (!(out1 instanceof String) || !(out2 instanceof String)) {
			throw new ParseErrorException("Velocity 指令 #ifEqual 的第 3/4 参(输出 SQL 片段)必须是引号括起来的字符串,"
					+ " 实际: 第3参=" + describe(node.jjtGetChild(2)) + ", 第4参=" + describe(node.jjtGetChild(3))
					+ " (模板: " + context.getCurrentTemplateName() + ", 行: " + node.getLine() + ")");
		}

		if (paramValue != null && paramValue.equals(compareValue)) {
			writer.append((String) out1);
		} else {
			writer.append((String) out2);
		}
		return true;
	}

	private String describe(org.apache.velocity.runtime.parser.node.Node child) {
		String lit = child.literal();
		return child.getClass().getSimpleName() + (lit != null ? "[" + lit + "]" : "");
	}

}