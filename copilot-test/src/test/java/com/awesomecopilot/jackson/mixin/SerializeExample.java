package com.awesomecopilot.jackson.mixin;

import tools.jackson.databind.ObjectMapper;
import com.awesomecopilot.common.lang.utils.FstUtils;
import lombok.SneakyThrows;

/**
 * <p>
 * Copyright: (C), 2020-08-14 15:43
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class SerializeExample {
	
	@SneakyThrows
	public static void main(String[] args) {
		ObjectMapper mapper = new ObjectMapper();
		mapper = mapper.rebuild().addMixIn(Bird.class, BirdMixIn.class).build();
		
		Bird bird = new Bird("scarlet Ibis");
		bird.setSound("eee");
		bird.setHabitat("water");
		
		System.out.println(mapper.writeValueAsString(bird));
		
		Bird bird1 = mapper.readValue("{\"name\":\"scarlet Ibis\",\"sound\":\"eee\",\"habitat\":\"water\"}", Bird.class);
		System.out.println(bird1);
		
		byte[] bytes = FstUtils.toBytes(bird);
		bird1 = FstUtils.toObject(bytes);
		System.out.println(bird1.getHabitat());
	}
}
