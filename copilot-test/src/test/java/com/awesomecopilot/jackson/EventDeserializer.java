package com.awesomecopilot.jackson;

import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.time.LocalDateTime;

public class EventDeserializer {
	public String name;

	@JsonDeserialize(using = CustomDateDeserializer.class)
	@JsonProperty("eventDate")
	public LocalDateTime birthday;
}