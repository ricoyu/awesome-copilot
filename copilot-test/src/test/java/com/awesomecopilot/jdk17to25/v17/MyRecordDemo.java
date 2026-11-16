package com.awesomecopilot.jdk17to25.v17;

/**
 * record 启动器小样例。
 * 版本沿革: 预览引入 JDK 14(JEP 359) → 二预览 JDK 15(JEP 384) → 定稿 JDK 16(JEP 395)。
 */
public class MyRecordDemo {
	
	static void main() {
		MyRecord record = new MyRecord("1", "2");
		System.out.println(record.getTenentUserId());
	}
}
