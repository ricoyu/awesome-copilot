package com.awesomecopilot.json.jackson.serializer;

import tools.jackson.databind.JavaType;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.jsontype.TypeSerializer;

import java.util.HashSet;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 *  
 * <p>
 * Copyright: Copyright (c) 2019-10-15 9:59
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class MapSerializer extends tools.jackson.databind.ser.jdk.MapSerializer {

	private static final long serialVersionUID = -1612513641809387300L;

	public MapSerializer(HashSet<String> ignoredEntries,
			JavaType keyType, JavaType valueType, boolean valueTypeIsStatic,
			TypeSerializer vts,
			ValueSerializer<?> keySerializer, ValueSerializer<?> valueSerializer) {
		super(ignoredEntries, java.util.Collections.emptySet(), keyType, valueType, valueTypeIsStatic, vts, keySerializer, valueSerializer);
	}

	public Map<?, ?> _orderEntries(Map<?, ?> input) {
		// minor optimization: may already be sorted?
		if (input instanceof SortedMap<?, ?>) {
			return input;
		}
		TreeMap<Object, Object> sorted = new TreeMap<>(new KeyComparator());
		sorted.putAll(input);
		return sorted;
	}

}
