package com.awesomecopilot.algorithm.hwod;

import org.apache.commons.lang3.StringUtils;

import java.util.Scanner;

import static com.awesomecopilot.common.lang.utils.StringUtils.split;
import static org.apache.commons.lang3.StringUtils.isNotBlank;

/**
 * IPv4地址转换成整数
 * <p>
 * 一、题目描述
 * <p>
 * 存在一种虚拟 IPv4 地址，由4小节组成，每节的范围为0~255，以#号间隔，虚拟 IPv4 地址可以转换为一个32位的整数，例如： 128#0#255#255，
 * 转换为32位整数的结果为2147549183（0x8000FFFF） 1#0#0#0，转换为 32 位整数的结果为16777216（0x01000000）
 * 现以字符串形式给出一个虚拟 IPv4 地址，限制第1小节的范围为1~128， 即每一节范围分别为(1~128)#(0~255)#(0~255)#(0~255)，
 * 要求每个 IPv4 地址只能对应到唯一的整数上。 如果是非法 IPv4，返回invalid IP
 * <p>
 * 备注： 输入不能确保是合法的 IPv4 地址， 需要对非法 IPv4（空串，含有 IP 地址中不存在的字符， 非合法的#分十进制，十进制整数不在合法区间内）进行识别，返回特定错误
 * <p>
 * 二、输入描述 <p>
 * 输入一行，虚拟 IPv4 地址格式字符串。
 * <p>
 * 三、输出描述
 * 输出以上，按照要求输出整型或者特定字符。
 * <pre>
 * 测试用例1
 * 1、输入
 * 128#0#255#255
 *
 * 2、输出
 * 2147549183
 * </pre>
 * <pre>
 * 测试用例2
 * 1、输入
 * 1#0#0#0
 *
 * 2、输出
 * 16777216
 * </pre>
 * <p/>
 * Copyright: Copyright (c) 2025-06-16 8:38
 * <p/>
 * Company: Sexy Uncle Inc.
 * <p/>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class VirtualIPv4Converter2 {
	
	public static void main(String[] args) {
		Scanner scanner = new Scanner(System.in);
		System.out.print("请输入虚拟 IPv4 地址, 输入exit退出: ");
		String input = scanner.nextLine().trim();
		while (isNotBlank(input)) {
			if ("exit".equalsIgnoreCase(input)) {
				break;
			}
			System.out.println(convertToInteger(input));
			System.out.print("请输入虚拟 IPv4 地址, 输入exit退出: ");
			input = scanner.nextLine().trim();
		}
		scanner.close();
	}
	
	public static String convertToInteger(String input) {
		if (StringUtils.isBlank(input)) {
			return "invalid IP";
		}
		if (split(input, "#").length != 4) {
			return "invalid IP";
		}
		
		String[] split = split(input, "#");
		long result = 0;
		int shift = 3;
		for (int i = 0; i < split.length; i++) {
			try {
				long temp = Long.parseLong(split[i]);
				if (temp < 0 || temp > 255) {
					return "invalid IP";
				}
				/*
				 * * 8 不是数学上的"乘以8"，而是算位移量：每个小节占 8 个 bit（一个字节），
				 * 所以第 i 节的比特偏移 = 它右边还剩几节 × 8，即 (3 - i) * 8。
				 * 节0 偏 24 位、节1 偏 16 位……就是这个式子算出来的。
				 */
				result += temp << (shift-- * 8);
			} catch (NumberFormatException e) {
				return "invalid IP";
			}
		}
		return String.valueOf(result);
	}
	
}
