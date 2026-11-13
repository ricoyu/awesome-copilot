package com.awesomecopilot.jackson.javatime.example1;

import java.time.LocalDate;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

public class Demo {

	public static void main(String[] args) throws JacksonException {
		Recording recording = new Recording(1L, "测试序列化成毫秒数", LocalDate.now());
		ObjectMapper objectMapper = new ObjectMapper();
		System.out.println(objectMapper.writeValueAsString(recording));
	}
}
