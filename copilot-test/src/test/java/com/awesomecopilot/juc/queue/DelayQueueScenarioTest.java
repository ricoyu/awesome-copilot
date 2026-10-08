package com.awesomecopilot.juc.queue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.DelayQueue;
import java.util.concurrent.Delayed;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DelayQueue 生产场景: 元素必须实现 Delayed, 到期才能被取出——
 * 订单超时关闭、优惠券到期通知、重试退避这类"定时触发"任务的进程内调度器。
 * 语义要点: 未到期 take 阻塞等待、poll 超时返回 null、peek 只看到期最早的、元素不会提前溜出来。
 */
@Timeout(value = 15, unit = TimeUnit.SECONDS)
class DelayQueueScenarioTest {

	/** 到期任务: 构造后 delayMs 毫秒到期 */
	static class TimedTask implements Delayed {
		final String name;
		final long expireAt;

		TimedTask(String name, long delayMs) {
			this.name = name;
			this.expireAt = System.currentTimeMillis() + delayMs;
		}

		@Override
		public long getDelay(TimeUnit unit) {
			return unit.convert(expireAt - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
		}

		/** 到期时间越早优先级越高(小顶堆按它排) */
		@Override
		public int compareTo(Delayed other) {
			return Long.compare(this.expireAt, ((TimedTask) other).expireAt);
		}
	}

	@Test
	@DisplayName("未到期取不出: 300ms 到期的任务, 立刻 poll 是 null, take 等到点才返回")
	void taskCannotBeTakenBeforeDue() throws Exception {
		DelayQueue<TimedTask> queue = new DelayQueue<>();
		long createdAt = System.currentTimeMillis();
		queue.put(new TimedTask("订单超时关闭", 300));

		assertNull(queue.poll(), "未到期, 不带超时的 poll 拿不到");
		assertNull(queue.poll(100, TimeUnit.MILLISECONDS), "等 100ms 仍未到期");

		// 计时从任务创建起算: 前面两次 poll 已经消耗了约 100ms,
		// 若从 take 前一刻起算, 等待只剩约 200ms, 断言会假失败
		TimedTask task = queue.take(); // 阻塞到 300ms 到期
		assertEquals("订单超时关闭", task.name);
		assertTrue(System.currentTimeMillis() - createdAt >= 280, "take 确实等到了到期时间");
	}

	@Test
	@DisplayName("到期顺序: 先进队但后到期的任务排后面, peek/出队都按到期时刻升序")
	void orderFollowsExpirationTimeNotInsertion() throws Exception {
		DelayQueue<TimedTask> queue = new DelayQueue<>();
		queue.put(new TimedTask("慢任务(200ms后到期)", 200));
		queue.put(new TimedTask("快任务(50ms后到期)", 50));

		assertEquals("快任务(50ms后到期)", queue.take().name);
		assertEquals("慢任务(200ms后到期)", queue.take().name);
	}

	@Test
	@DisplayName("定时轮询消费: 一个线程 take 到期任务逐个处理, 模拟调度线程心跳")
	void schedulerThreadDrainsDueTasks() throws Exception {
		DelayQueue<TimedTask> queue = new DelayQueue<>();
		for (int i = 0; i < 3; i++) {
			queue.put(new TimedTask("重试第" + (i + 1) + "次", 60 * i));
		}
		java.util.List<String> processed = new java.util.ArrayList<>();
		CountDownLatch allDone = new CountDownLatch(3);
		Thread scheduler = new Thread(() -> {
			try {
				for (int i = 0; i < 3; i++) {
					processed.add(queue.take().name); // 没到期就睡到到期, 到期立即返回
					allDone.countDown();
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}, "delay-scheduler");
		scheduler.setDaemon(true);
		scheduler.start();

		assertTrue(allDone.await(5, TimeUnit.SECONDS));
		assertEquals(java.util.List.of("重试第1次", "重试第2次", "重试第3次"), processed);
	}
}
