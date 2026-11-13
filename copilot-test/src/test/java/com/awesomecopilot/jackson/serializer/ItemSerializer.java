package com.awesomecopilot.jackson.serializer;

import java.io.IOException;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * Now, let’s simplify the JSON output above by only serializing the id of the User,
 * not the entire User object; we’d like to get the following, simpler JSON:
 * 
 * @author Rico Yu ricoyu520@gmail.com
 * @since 2017-08-08 15:19
 * @version 1.0
 *
 */
public class ItemSerializer extends StdSerializer<Item> {

	public ItemSerializer() {
		this(null);
	}

	public ItemSerializer(Class<Item> t) {
		super(t);
	}

	private static final long serialVersionUID = 6817170336184808574L;

	@Override
	public void serialize(Item value, JsonGenerator gen, SerializationContext provider) throws JacksonException {
		gen.writeStartObject();
		gen.writeName("id").writeNumber(value.id);
		gen.writeName("itemName").writeString(value.itemName);
		gen.writeName("owner").writeNumber(value.owner.id);
		gen.writeEndObject();
	}

}
