package com.awesomecopilot.search8x.support;

import lombok.Builder;
import lombok.Data;

/**
 * <p>
 * Copyright: (C), 2023-08-15 12:09
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
@Data
@Builder
public class StatsAggResult {
	
	private String name;
	
	private long count;
	
	/**
	 * 字段中的最小值；当 count == 0（无匹配文档）时为 null
	 */
	private Double min;
	
	/**
	 * 字段中的最大值；当 count == 0（无匹配文档）时为 null
	 */
	private Double max;
	
	/**
	 * 字段的算术平均值；当 count == 0（无匹配文档）时为 null
	 */
	private Double avg;
	
	/**
	 * 字段中所有值的总和；当 count == 0（无匹配文档）时为 null
	 */
	private Double sum;
}
