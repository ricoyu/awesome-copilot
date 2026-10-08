package com.awesomecopilot.common.lang.ratelimit;

import java.util.concurrent.TimeUnit;

/**
 * 限流组件
 * <p>
 * Copyright: (C), 2022-11-18 15:29
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public final class RateLimits {
	
	/**
	 * 滑动时间窗口限流(精确计数: SlidingWindow 为每个放行请求记一条时间戳, 不是把窗口切成小格取近似)
	 * @param timeWindow 窗口长度, 配合 timeUnit 表示"多长时间内最多放行 limit 个"
	 * @param timeUnit timeWindow的单位
	 * @return SlidingWindowRateLimiterBuilder
	 */
	public static SlidingWindowRateLimiterBuilder slidingTimeWindow(Long timeWindow, TimeUnit timeUnit) {
		return new SlidingWindowRateLimiterBuilder(timeWindow, timeUnit);
	}
}
