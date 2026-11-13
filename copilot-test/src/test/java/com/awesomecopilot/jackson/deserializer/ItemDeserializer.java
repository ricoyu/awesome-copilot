package com.awesomecopilot.jackson.deserializer;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.node.IntNode;
import com.awesomecopilot.jackson.Item;
import com.awesomecopilot.jackson.User;

import java.io.IOException;
		
public class ItemDeserializer extends StdDeserializer<Item> {

	public ItemDeserializer() {
		this(null);
	}

	public ItemDeserializer(Class<?> vc) {
		super(vc);
	}

	@Override
	public Item deserialize(JsonParser jp, DeserializationContext ctxt)
			throws JacksonException {
		JsonNode node = jp.readValueAsTree();
		int id = (Integer) ((IntNode) node.get("id")).numberValue();
		String itemName = node.get("itemName").asText();
		int userId = (Integer) ((IntNode) node.get("createdBy")).numberValue();

		return new Item(id, itemName, new User(userId, null));
	}
}