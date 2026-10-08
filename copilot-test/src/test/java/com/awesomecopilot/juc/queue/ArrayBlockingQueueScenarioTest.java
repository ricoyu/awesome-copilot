package com.awesomecopilot.juc.queue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ArrayBlockingQueue 生产场景: 有界、单锁、可配公平模式。
 * 典型岗位: 令牌桶限流、带反压的有界任务队列(生产者被满队列拖慢, 节奏与消费者同步)。
 */
//@Timeout(value = 15, unit = TimeUnit.SECONDS)
class ArrayBlockingQueueScenarioTest {

	@Test
	@DisplayName("令牌桶限流: 桶满塞不进新令牌, 桶掏空后 poll 超时即拒绝请求")
	void tokenBucketRateLimiting() throws Exception {
		// 桶容量 3 = 瞬时最多放行 3 个请求
		ArrayBlockingQueue<Integer> tokens = new ArrayBlockingQueue<>(3);
		tokens.put(1);
		tokens.put(2);
		tokens.put(3);
		// 第 4 个令牌: 桶满, offer 带超时也进不去 => 多余配额直接丢弃
		boolean added = tokens.offer(1, 50, TimeUnit.MILLISECONDS);
		assertFalse(added);

		for (int i = 0; i < 3; i++) {
			Integer value = tokens.poll(50, TimeUnit.MILLISECONDS);
			assertNotNull(value, "桶里应有令牌放行");
		}
		// 桶已空且无人补充: poll 超时返回 null = 限流拒绝
		Integer value = tokens.poll(50, TimeUnit.MILLISECONDS);
		assertNull(value);

		// 约 100ms 后后台回一个令牌, 放行恢复
		CountDownLatch refilled = new CountDownLatch(1);
		Thread refill = new Thread(() -> {
			try {
				TimeUnit.MILLISECONDS.sleep(100);
				tokens.offer(1);
				refilled.countDown();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}, "token-refill");
		refill.setDaemon(true);
		refill.start();
		
		Integer value2 = tokens.poll(3, TimeUnit.SECONDS);
		assertNotNull(value2, "补充后应重新放行");
		assertTrue(refilled.await(3, TimeUnit.SECONDS));
	}

	@Test
	@DisplayName("反压: 队列满时 put 阻塞等待, 消费者腾出一个位置才继续——生产速度被队列容量钳制")
	void putBlocksUntilConsumerDrains() throws Exception {
		ArrayBlockingQueue<String> queue = new ArrayBlockingQueue<>(1);
		queue.put("第一件"); // 队列已满, 下一次 put 必须等待

		AtomicReference<String> consumed = new AtomicReference<>();
		Thread consumer = new Thread(() -> {
			try {
				TimeUnit.MILLISECONDS.sleep(100); // 模拟消费慢
				consumed.set(queue.take());
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}, "abq-consumer");
		consumer.setDaemon(true);
		consumer.start();

		long start = System.currentTimeMillis();
		queue.put("第二件"); // 在这里等, 直到消费者 take 走第一件
		long time = System.currentTimeMillis() - start;
		assertTrue(time >= 80, "put 应确实阻塞过");

		assertEquals("第一件", consumed.get());
		assertEquals(1, queue.size());
		consumer.join(3000);
	}

	@Test
	@DisplayName("公平模式: 容量5队列, 单生产者10件单消费者按 FIFO 全部收到, 不丢不重不乱序")
	void fairModePipelineKeepsFifo() throws Exception {
		ArrayBlockingQueue<Integer> queue = new ArrayBlockingQueue<>(5, true);
		List<Integer> received = new ArrayList<>();
		CountDownLatch done = new CountDownLatch(1);
		int total = 10;

		Thread consumer = new Thread(() -> {
			try {
				for (int i = 0; i < total; i++) {
					received.add(queue.take());
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} finally {
				done.countDown();
			}
		}, "abq-fair-consumer");
		consumer.setDaemon(true);
		consumer.start();

		for (int i = 0; i < total; i++) {
			queue.put(i); // 队列满(第6件起)会等待消费者腾位, 生产消费天然咬合
		}
		assertTrue(done.await(5, TimeUnit.SECONDS));
		assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), received);
	}

}
