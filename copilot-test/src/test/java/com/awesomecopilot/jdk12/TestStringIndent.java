package com.awesomecopilot.jdk12;

import org.junit.jupiter.api.Test;

public class TestStringIndent {

	@Test
	public void test() {
		String result = "Java\nGolang\nMCA".indent(3);
		System.out.println(result);
	}
}
