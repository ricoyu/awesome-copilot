package com.awesomecopilot.algorithm;

import java.util.Scanner;

public class CharCount3 {
	
	/**
	 * 计算字符个数
	 * 写出一个程序，接受一个由字母和数字组成的字符串，和一个字符，然后输出输入字符串中含有该字符的个数。不区分大小写。
	 */
	public static void main(String[] args) {
		Scanner scanner = new Scanner(System.in);
		String str1 = scanner.nextLine();
		String str2 = scanner.nextLine();
		System.out.println(str1);
		System.out.println(str2);
		int count = 0;
		for (int i = 0; i < str1.length(); i++) {
			if (str2.equals(str1.substring(i, i + 1))) {
				count++;
			}
		}
		System.out.println(count);
	}
}
