package com.awesomecopilot.jackson.listwithtypeinfomixin;

import tools.jackson.databind.ObjectMapper;
import lombok.SneakyThrows;

/**
 * <p>
 * Copyright: (C), 2020-08-14 15:09
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class SerializeZoo {
	
	@SneakyThrows
	public static void main(String[] args) {
		Zoo zoo = new Zoo("London Zoo", "London");
		Lion lion = new Lion("Simba");
		Elephant elephant = new Elephant("Manny");
		zoo.addAnimal(elephant).add(lion);
		
		ObjectMapper mapper = new ObjectMapper();
		mapper = mapper.rebuild().addMixIn(Animal.class, AnimalMixIn.class).build();
		mapper = mapper.rebuild().addMixIn(Lion.class, LionMixIn.class).build();
		mapper = mapper.rebuild().addMixIn(Elephant.class, ElephantMixIn.class).build();
		mapper = mapper.rebuild().addMixIn(Zoo.class, ZooMixIn.class).build();
		mapper.writeValue(System.out, zoo);
	}
}
