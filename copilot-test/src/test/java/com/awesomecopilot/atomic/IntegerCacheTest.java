package com.awesomecopilot.atomic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class IntegerCacheTest {

	@Test
	public void test() {
		Integer i = Integer.valueOf(128);
		int j = 128;
		Integer k = 128;
		assertTrue(i == j);
		assertTrue(k == j);
		assertFalse(i == k);
	}
}
