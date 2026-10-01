package com.awesomecopilot.orm.directive;

import org.apache.velocity.context.InternalContextAdapter;
import org.apache.velocity.exception.MethodInvocationException;
import org.apache.velocity.exception.ParseErrorException;
import org.apache.velocity.exception.ResourceNotFoundException;
import org.apache.velocity.runtime.directive.Directive;
import org.apache.velocity.runtime.directive.DirectiveConstants;
import org.apache.velocity.runtime.parser.node.ASTReference;
import org.apache.velocity.runtime.parser.node.Node;

import java.io.IOException;
import java.io.Writer;

/**
 * #between("column_name", $lowBound, $upperBound)
 * "column_name" 是表的字段名, 记得一定要用引号括起来, 否则会报错
 * 如果给了lowBound, upperBound, 则生成的SQL是: column_name BETWEEN :lowBound AND :upperBound
 * 如果只给了lowBound, 则生成的SQL是: column_name >= :lowBound
 * 如果只给了upperBound, 则生成的SQL是: column_name <= :upperBound
 * <p>
 * 边界值除了 $var 引用, 也接受字面量(如 #between('price', 70, 100) 或 '2018-01-01'):
 * 字面量原样内联进 SQL(字符串值自动补引号); $var/${var}/$!var 引用转成命名绑定 :var。
 * 参数个数或类型不合法时抛 ParseErrorException, 消息里带模板名和行号——评审2 P2-2:
 * 旧实现直接 NPE/数组越界/类型转换异常, 从堆栈看不出是哪个模板写错了。
 * <p>
 * Copyright: Copyright (c) 2018-06-07 16:25
 * <p>
 * Company: DataSense
 * <p>
 * @author Rico Yu	ricoyu520@gmail.com
 * @version 1.0
 * @on
 */
public class Between extends Directive {

	public String getName() {
		return "between";
	}

	public int getType() {
		return DirectiveConstants.LINE;
	}

	public boolean render(InternalContextAdapter context, Writer writer,
			Node node) throws IOException, ResourceNotFoundException,
			ParseErrorException, MethodInvocationException {
		int num = node.jjtGetNumChildren();
		// 评审2 P2-2: 先校验参数个数——旧实现直接 jjtGetChild(2), 两参调用数组越界
		if (num < 3 || num > 4) {
			throw parseError(node, context,
					"#between 需要 3 或 4 个参数(列名, 下界, 上界[, 连接符]), 实际 " + num + " 个");
		}
		Object column = node.jjtGetChild(0).value(context);
		if (!(column instanceof String)) {
			throw parseError(node, context,
					"#between 第 1 个参数必须是引号括起来的列名字符串(如 'price'), 实际: "
							+ describe(node.jjtGetChild(0)));
		}
		// 两个边界值，如 2018-01-01 11:11:11
		Object leftValue = node.jjtGetChild(1).value(context);
		Object rightValue = node.jjtGetChild(2).value(context);
		String operator = "AND";
		if (num == 4) {
			Object op = node.jjtGetChild(3).value(context);
			// 评审2 P2-2: 旧实现 (String) 强转, 连接符传数字直接 ClassCastException
			if (!(op instanceof String)) {
				throw parseError(node, context,
							"#between 第 4 个参数(连接符)必须是字符串(如 'AND'/'OR'), 实际: "
									+ describe(node.jjtGetChild(3)));
			}
			operator = (String) op;
		}
		operator += " ";

		// $var 引用转命名绑定 :var; 字面量按值内联。评审2 P2-2: 旧实现只认 $var——
		// 数字字面量的 literal() 为 null 直接 NPE, ${low} 会拼出 ":{low}" 非法绑定名
		String left = boundExpression(node.jjtGetChild(1), leftValue);
		String right = boundExpression(node.jjtGetChild(2), rightValue);

		if (leftValue != null && rightValue != null) {
			writer.append(operator + column + " BETWEEN " + left + " AND " + right);
		} else if (leftValue != null && rightValue == null) {
			writer.append(operator + column + " >= " + left);
		} else if (leftValue == null && rightValue != null) {
			writer.append(operator + column + " <= " + right);
		}
		return true;
	}

	/**
	 * 边界参数 → SQL 片段: $x/${x}/$!x 简单变量引用取变量名转 :x;
	 * 字面量或其他复杂引用(方法调用等)按当前值内联。
	 */
	private String boundExpression(Node child, Object value) {
		if (child instanceof ASTReference) {
			String name = child.literal();
			if (name != null) {
				// ${low} / $!low 先剥掉引用符号, 只剩变量名本体
				String bare = name.replaceAll("[${}!]", "");
				if (bare.matches("[A-Za-z_][A-Za-z0-9_]*")) {
					return ":" + bare;
				}
			}
			// $a.b() 这类给不出绑定名的复杂引用, 按值内联
		}
		if (value instanceof String) {
			// 字符串值内联要补引号, 内部单引号翻倍, 否则拼出的 SQL 语法就错了
			return "'" + ((String) value).replace("'", "''") + "'";
		}
		return String.valueOf(value);
	}

	private String describe(Node child) {
		String lit = child.literal();
		return child.getClass().getSimpleName() + (lit != null ? "[" + lit + "]" : "");
	}

	private ParseErrorException parseError(Node node, InternalContextAdapter context, String detail) {
		// 模板名+行号: 让"哪个模板哪一行写错了"直接可见(评审2 P2-2 的核心诉求)
		return new ParseErrorException("Velocity 指令 #between 参数不合法: " + detail
				+ " (模板: " + context.getCurrentTemplateName() + ", 行: " + node.getLine() + ")");
	}

}
