package com.awesomecopilot.jackson.listwithtypeinfomixin;

import tools.jackson.databind.ObjectMapper;
import lombok.SneakyThrows;

/**
 * <p>
 * Copyright: (C), 2020-08-14 15:17
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class DeserializeZoo {
	
	/**
	 * 会报错, 因为Jackson不知道animals具体的类型应该是什么
	 * @param args
	 */
	@SneakyThrows
	public static void main(String[] args) {
		//String json = "{\"name\":\"London Zoo\",\"city\":\"London\",\"animals\":[{\"@class\":\"com.awesomecopilot.jackson.listwithtypeinfo.Elephant\",\"name\":\"Manny\"},{\"@class\":\"com.awesomecopilot.jackson.listwithtypeinfo.Lion\",\"name\":\"Simba\"}]}";
		String json = "{\"name\":\"London Zoo\",\"city\":\"London\",\"animals\":[{\"@class\":\"com.awesomecopilot.jackson.listwithtypeinfomixin.Elephant\",\"name\":\"Manny\"},{\"@class\":\"com.awesomecopilot.jackson.listwithtypeinfomixin.Lion\",\"name\":\"Simba\"}]}";
		ObjectMapper mapper = new ObjectMapper();
		mapper = mapper.rebuild().addMixIn(Animal.class, AnimalMixIn.class).build();
		mapper = mapper.rebuild().addMixIn(Lion.class, LionMixIn.class).build();
		mapper = mapper.rebuild().addMixIn(Elephant.class, ElephantMixIn.class).build();
		mapper = mapper.rebuild().addMixIn(Zoo.class, ZooMixIn.class).build();
		Zoo zoo = mapper.readValue(json, Zoo.class);
		System.out.println(zoo.getName());
	}
}
