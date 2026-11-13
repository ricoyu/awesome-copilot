package com.awesomecopilot.jackson.core;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

public class JacksonModulesStudyTest {

	@Test
	public void testAllRegistedModules() {
		ObjectMapper mapper = new ObjectMapper();
		mapper = mapper.rebuild().findAndAddModules().build();
	}
}
