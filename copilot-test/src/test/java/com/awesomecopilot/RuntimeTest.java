package com.awesomecopilot;

import org.junit.jupiter.api.Test;

public class RuntimeTest {

	@Test
	public void testCPUCores() {
		System.out.println(Runtime.getRuntime().availableProcessors());
	}
}
