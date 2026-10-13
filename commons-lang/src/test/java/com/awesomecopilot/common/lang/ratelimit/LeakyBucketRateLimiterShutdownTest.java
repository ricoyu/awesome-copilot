package com.awesomecopilot.common.lang.ratelimit;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LeakyBucketRateLimiter 关闭路径的两条契约测试:
 * <ol>
 * <li>shutdown()/close() 幂等——重复调用(含 try-with-resources 与显式 shutdown 叠加、
 * 两个线程同时关)不得向已关停的调度器排任务而抛 RejectedExecutionException;</li>
 * <li>submitRequest 返回 true 即"已接管、后续必被执行"——提交判定与入队必须和关闭排空
 * 互斥, 否则请求可能在通过 accepting 检查后、入队完成前恰逢别线程 shutdown+排空结束,
 * 结果入队成功返回 true 却永无处理者(已接管被丢)。</li>
 * </ol>
 * <p>
 * Copyright: Copyright (c) 2026-10-12
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class LeakyBucketRateLimiterShutdownTest {

	/** offer 前先滞留一段时间的队列: 把"检查 accepting 之后、入队完成之前"的窗口拉到毫秒级 */
	static class SleepyOfferQueue extends LinkedBlockingQueue<Runnable> {
		private final long offerDelayMillis;

		SleepyOfferQueue(int capacity, long offerDelayMillis) {
			super(capacity);
			this.offerDelayMillis = offerDelayMillis;
		}

		@Override
		public boolean offer(Runnable e) {
			try {
				Thread.sleep(offerDelayMillis);
			} catch (InterruptedException ie) {
				Thread.currentThread().interrupt();
			}
			return super.offer(e);
		}
	}

	private static void swapQueue(LeakyBucketRateLimiter limiter, LinkedBlockingQueue<Runnable> replacement) throws Exception {
		Field queueField = LeakyBucketRateLimiter.class.getDeclaredField("queue");
		queueField.setAccessible(true);
		queueField.set(limiter, replacement);
	}

	@Test
	public void testDoubleShutdownDoesNotThrow() {
		LeakyBucketRateLimiter limiter = new LeakyBucketRateLimiter(10, 5);
		limiter.shutdown();
		// 修复前实测: 第二次调用向已关停调度器 execute(drainAll) 抛 RejectedExecutionException
		try {
			limiter.shutdown();
			limiter.close();
		} catch (RejectedExecutionException e) {
			throw new AssertionError("重复 shutdown/close 必须幂等无害, 实际抛出: " + e, e);
		}
	}

	@Test
	public void testConcurrentShutdownAndCloseDoNotThrow() throws Exception {
		LeakyBucketRateLimiter limiter = new LeakyBucketRateLimiter(10, 5);
		AtomicReference<Throwable> thrown = new AtomicReference<>();
		CountDownLatch start = new CountDownLatch(1);
		Thread t1 = new Thread(() -> {
			try {
				start.await();
				limiter.shutdown();
			} catch (Throwable e) {
				thrown.compareAndSet(null, e);
			}
		});
		Thread t2 = new Thread(() -> {
			try {
				start.await();
				limiter.close();
			} catch (Throwable e) {
				thrown.compareAndSet(null, e);
			}
		});
		t1.start();
		t2.start();
		start.countDown();
		t1.join(10_000);
		t2.join(10_000);
		assertThat(thrown.get()).as("两个线程同时 shutdown/close 不得有任一方抛异常").isNull();
	}

	@Test
	public void testAcceptedRequestNeverStrandedWhenShutdownRacesOffer() throws Exception {
		// leakRate=1: 60ms 的窗口内不会有漏出 tick 干活, 请求只可能由排空任务处理
		LeakyBucketRateLimiter limiter = new LeakyBucketRateLimiter(10, 1);
		swapQueue(limiter, new SleepyOfferQueue(10, 300));

		AtomicInteger executed = new AtomicInteger();
		AtomicReference<Boolean> submitResult = new AtomicReference<>();
		Thread submitter = new Thread(() ->
				submitResult.set(limiter.submitRequest(executed::incrementAndGet)));
		submitter.start();

		// 等提交线程越过 accepting 检查、滞留在 offer 的 300ms 里
		TimeUnit.MILLISECONDS.sleep(60);
		limiter.shutdown();   // 此刻队列还是空的, 排空任务直接跑完, 调度器终止

		submitter.join(10_000);
		// 给"竞态漏入的请求"足够时间: 若 shutdown 结束后它才被塞进队列, 没有任何线程会再处理它
		TimeUnit.MILLISECONDS.sleep(300);

		// 修复前实测: submitResult=true(入队成功)但 executed=0——返回 true 的请求永无处理者
		if (Boolean.TRUE.equals(submitResult.get())) {
			assertThat(executed.get())
					.as("submitRequest 返回 true 的请求必须被执行(shutdown 竞态不得让已接管请求落空)")
					.isEqualTo(1);
		} else {
			// 返回 false 则必须确实没接管
			assertThat(executed.get()).as("返回 false 的请求不应被处理").isZero();
		}
	}

	@Test
	public void testStressSubmitWithConcurrentShutdownKeepsInvariant() throws Exception {
		// 压测级验证: 只证明"修复后高频竞态不丢"; 微秒级窗口靠压测不保证必现,
		// 确定性证据由上条滞留 offer 窗口用例给出
		LeakyBucketRateLimiter limiter = new LeakyBucketRateLimiter(4000, 200);
		AtomicInteger accepted = new AtomicInteger();
		AtomicInteger executed = new AtomicInteger();
		CountDownLatch start = new CountDownLatch(1);
		Thread[] submitters = new Thread[4];
		for (int t = 0; t < submitters.length; t++) {
			submitters[t] = new Thread(() -> {
				try {
					start.await();
				} catch (InterruptedException e) {
					return;
				}
				for (int i = 0; i < 500; i++) {
					if (limiter.submitRequest(executed::incrementAndGet)) {
						accepted.incrementAndGet();
					}
				}
			});
			submitters[t].start();
		}
		start.countDown();
		TimeUnit.MILLISECONDS.sleep(20);
		limiter.shutdown();
		for (Thread s : submitters) {
			s.join(10_000);
		}
		assertThat(executed.get())
				.as("返回 true 的数量必须等于被执行的数量")
				.isEqualTo(accepted.get());
	}
}
