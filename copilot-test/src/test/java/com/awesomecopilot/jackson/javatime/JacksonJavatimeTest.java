package com.awesomecopilot.jackson.javatime;

import static org.hamcrest.MatcherAssert.assertThat;
import com.fasterxml.jackson.annotation.JsonFormat;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.annotation.JsonSerialize;
import com.awesomecopilot.jackson.CustomDateDeserializer;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class JacksonJavatimeTest {

	/**
	 * What’s important here is that Jackson will serialize the Date to a timestamp
	 * format by default (number of milliseconds since January 1st, 1970, UTC).
	 * 这个测试的重点是：Jackson默认会序列化Date为格林威治时间1970年1月1号以来的毫秒数
	 * 
	 * @throws JacksonException
	 * @throws ParseException
	 */
	@Test
	public void testSerializeToMiliseconds()
			throws JacksonException, ParseException {

		SimpleDateFormat df = new SimpleDateFormat("dd-MM-yyyy hh:mm");
		df.setTimeZone(TimeZone.getTimeZone("UTC"));

		Date date = df.parse("01-01-1970 01:00");
		Event event = new Event("party", date);

		ObjectMapper mapper = new ObjectMapper();
		String result = mapper.writeValueAsString(event);
		System.out.println(result);
	}

	/**
	 * Serializing to this terse timestamp format is not optimal. Let’s now serialize
	 * the Date to the ISO-8601 format: 
	 * 这次改为序列化Date成ISO格式的日期字符串
	 * 
	 * @throws ParseException
	 * @throws JacksonException
	 * @on
	 */
	@Test
	public void testSerializingDateToHumanReableDateStr() throws ParseException, JacksonException {
		SimpleDateFormat df = new SimpleDateFormat("dd-MM-yyyy hh:mm");
		df.setTimeZone(TimeZone.getTimeZone("UTC"));

		String toParse = "01-01-1970 02:30";
		Date date = df.parse(toParse);
		Event event = new Event("party", date);

		ObjectMapper mapper = JsonMapper.builder()
				.disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
				.defaultDateFormat(new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ"))
				.build();
		String result = mapper.writeValueAsString(event);
		System.out.println(result);
	}

	/**
	 * 测试用@JsonFormat注解来格式化json输出
	 * 
	 * @throws ParseException
	 * @throws JacksonException
	 */
	@Test
	public void testJsonFormatAnnotation() throws ParseException, JacksonException {
		SimpleDateFormat df = new SimpleDateFormat("dd-MM-yyyy hh:mm:ss");
		df.setTimeZone(TimeZone.getTimeZone("UTC"));

		String toParse = "20-12-2014 02:30:00";
		Date date = df.parse(toParse);
		Event2 event = new Event2("party", date);

		ObjectMapper mapper = new ObjectMapper();
		String result = mapper.writeValueAsString(event);
		assertThat(result, Matchers.containsString(toParse));
	}

	/**
	 * 测试用自定义的序列化器
	 * @throws ParseException
	 * @throws JacksonException
	 */
	@Test
	public void testCustomDateSerializer() throws ParseException, JacksonException {
		SimpleDateFormat df = new SimpleDateFormat("dd-MM-yyyy hh:mm:ss");

		String toParse = "20-12-2014 02:30:00";
		Date date = df.parse(toParse);
		Event3 event = new Event3("party", date);

		ObjectMapper mapper = new ObjectMapper();
		String result = mapper.writeValueAsString(event);
		assertThat(result, Matchers.containsString(toParse));
	}
	
	@Test
	public void testCustomDateDeserializer() throws JacksonException, IOException {
		String json = "{\"name\":\"party\",\"eventDate\":\"20-12-2014 02:30:00\"}";
		 
	    SimpleDateFormat df = new SimpleDateFormat("dd-MM-yyyy hh:mm:ss");
	    ObjectMapper mapper = new ObjectMapper();
	 
	    Event4 event = mapper.readerFor(Event4.class).readValue(json);
	    assertEquals("20-12-2014 02:30:00", df.format(event.eventDate));
	}
	
	@Test
	public void testSerializeLocalDate() throws JacksonException {
		LocalDateTime date = LocalDateTime.of(2014, 12, 20, 2, 30);
		 
	    // Jackson 3: java.time 内建; WRITE_DATES_AS_TIMESTAMPS 经 builder 关闭
	    ObjectMapper mapper = JsonMapper.builder().disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS).build();
	 
	    String result = mapper.writeValueAsString(date);
	    assertThat(result, Matchers.containsString("2014-12-20T02:30"));
	}

	private static class Event {
		public String name;

		public Date eventDate;

		public Event(String name, Date eventDate) {
			this.name = name;
			this.eventDate = eventDate;
		}

	};

	private static class Event2 {
		public String name;

		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "dd-MM-yyyy hh:mm:ss")
		public Date eventDate;

		public Event2(String name, Date eventDate) {
			this.name = name;
			this.eventDate = eventDate;
		}
	}

	private static class Event3 {
		public String name;

		@JsonSerialize(using = CustomDateSerializer.class)
		public Date eventDate;

		public Event3(String name, Date eventDate) {
			this.name = name;
			this.eventDate = eventDate;
		}
	}
	
	private static class Event4 {
		public String name;
		
		@JsonDeserialize(using = CustomDateDeserializer.class)
		public Date eventDate;
		
		public Event4(String name, Date eventDate) {
			this.name = name;
			this.eventDate = eventDate;
		}
	}
}
