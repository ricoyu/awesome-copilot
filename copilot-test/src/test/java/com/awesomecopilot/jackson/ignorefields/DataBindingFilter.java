package com.awesomecopilot.jackson.ignorefields;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import lombok.SneakyThrows;

import java.net.URL;

/**
 * <p>
 * Copyright: (C), 2020-08-19 17:02
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class DataBindingFilter {
	
	@SneakyThrows
	public static void main(String[] args) {
		String url = "http://freemusicarchive.org/api/get/albums.json?api_key=60BLHNQCAOUFPIBZ&limit=2";
		ObjectMapper mapper = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
		AlbumsFilter albums = mapper.readValue(new URL(url).openStream(), AlbumsFilter.class);
		System.out.println(albums.getTotal_pages());
		System.out.println(albums.getTitle());
		for (DatasetFilter dataset : albums.getDatasetFilter()) {
			System.out.println(dataset.getAlbum_comments());
			System.out.println(dataset.get("album_images"));
			System.out.println(dataset.get("tags"));
			System.out.println(dataset.get("album_listens"));
			break;
		}
	}
}
