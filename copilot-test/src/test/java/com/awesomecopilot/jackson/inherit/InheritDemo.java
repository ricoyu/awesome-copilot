package com.awesomecopilot.jackson.inherit;

import com.awesomecopilot.json.jackson.JacksonUtils;
import tools.jackson.core.*;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import tools.jackson.databind.jsontype.PolymorphicTypeValidator;

import java.util.*;

/**
 * <p>
 * Copyright: (C), 2021-01-17 19:34
 * <p>
 * <p>
 * Company: Information & Data Security Solutions Co., Ltd.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class InheritDemo {
	
	public static void main(String[] args) throws JacksonException {
		PolymorphicTypeValidator ptv = BasicPolymorphicTypeValidator.builder()
				.allowIfSubType(Vehicle.class)
				.build();
		ObjectMapper mapper = JsonMapper.builder()
				.activateDefaultTyping(ptv, DefaultTyping.OBJECT_AND_NON_CONCRETE)
				.build();
		
		Car car = new Car("Mercedes-Benz", "S500", 5, 250.0);
		Truck truck = new Truck("Isuzu", "NQR", 7500.0);
		
		List<Vehicle> vehicles = new ArrayList<>();
		vehicles.add(car);
		vehicles.add(truck);
		
		Fleet serializedFleet = new Fleet();
		serializedFleet.setVehicles(vehicles);
		
		String jsonDataString = mapper.writeValueAsString(serializedFleet);
		System.out.println(jsonDataString);
		
		Fleet deserializedFleet = mapper.readValue(jsonDataString, Fleet.class);
		
		JacksonUtils.toJson(deserializedFleet.getVehicles());
	}
}
