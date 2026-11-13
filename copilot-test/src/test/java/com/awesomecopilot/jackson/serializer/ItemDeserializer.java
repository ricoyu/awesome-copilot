package com.awesomecopilot.jackson.serializer;

import java.io.IOException;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.node.IntNode;

public class ItemDeserializer extends StdDeserializer<Item> {

	private static final long serialVersionUID = 1817593957526692385L;

	public ItemDeserializer() {
		this(null);
	}

	public ItemDeserializer(Class<?> vc) {
		super(vc);
	}

	/**
	 * As you can see, the deserializer is working with the standard Jackson
	 * representation of JSON – the JsonNode. Once the input JSON is represented as a
	 * JsonNode, we can now extract the relevant information from it and construct our
	 * own Item entity.
	 */
	@Override
	public Item deserialize(JsonParser p, DeserializationContext ctxt) throws JacksonException {
		JsonNode node = p.readValueAsTree();
		int id = (Integer) ((IntNode) node.get("id")).numberValue();
		String itemName = node.get("itemName").asText();
		int userId = (Integer) ((IntNode) node.get("createdBy")).numberValue();
		return new Item(id, itemName, new User(userId, null));
	}

}
