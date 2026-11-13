package com.awesomecopilot.jackson;

import java.util.Date;

import tools.jackson.databind.annotation.JsonSerialize;

public class Event {
	public String name;

	@JsonSerialize(using = CustomDateSerializer.class)
	public Date eventDate;

	public Event(String name, Date eventDate) {
		this.name = name;
		this.eventDate = eventDate;
	}
	
}