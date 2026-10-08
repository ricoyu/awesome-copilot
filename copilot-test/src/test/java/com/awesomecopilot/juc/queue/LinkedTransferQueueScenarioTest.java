package com.awesomecopilot.juc.queue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedTransferQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LinkedTransferQueue 生产场景: 无界链式队列 + 独有的"交接(handoff)"语义——
 * transfer() 阻塞到元素真的被某个消费者取走才返回(区别于普通入队即返回),
 * hasWaitingConsumer() 可探测是否有消费者在等。
 * 典型岗位: 线程间点对点接力(确认对方拿到才继续)、低延迟直交管道。
 * 不需要交接语义时 offer/poll/take/drainTo 等它全都支持, 可直接当高性能无界队列用。
 */
@Timeout(value = 20, unit = TimeUnit.SECONDS)
class LinkedTransferQueueScenarioTest {

	@Test
	@DisplayName("offer 带超时照样入队成功(无界队列不拒绝); 想感知没人接手要用 tryTransfer")
	void offerTimeoutStillEnqueuesBecauseUnbounded() throws Exception {
		LinkedTransferQueue<String> queue = new LinkedTransferQueue<>();
		// 纠正一个常见直觉: 无界队列的带时 offer 不存在队列满, 等不到消费者也会入队并返回 true
		// (javac 文档: 超时后像 offer(e) 一样插入)。"没人接就失败"这个能力只有 tryTransfer 提供。
		assertTrue(queue.offer("没人接手的活", 100, TimeUnit.MILLISECONDS));
		assertEquals(1, queue.size(), "元素已入队, 不是交接给别人");

		// 真正"立即感知没人接手"的 API: tryTransfer(e) —— 没有正在等待的消费者就返回 false
		assertFalse(queue.tryTransfer("急件"));
		assertEquals(1, queue.size());
	}

	@Test
	@DisplayName("transfer 阻塞直到消费者 take 到手: 点对点交接完成后方法才返回")
	void transferBlocksUntilConsumerMatches() throws Exception {
		LinkedTransferQueue<String> queue = new LinkedTransferQueue<>();
		CountDownLatch transferred = new CountDownLatch(1);
		Thread producer = new Thread(() -> {
			try {
				queue.transfer("交接件"); // 阻塞, 直到消费者把它拿走
				transferred.countDown();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}, "ltq-producer");
		producer.setDaemon(true);
		producer.start();

		// 尚无消费者接手, transfer 不应返回
		assertFalse(transferred.await(200, TimeUnit.MILLISECONDS));

		assertEquals("交接件", queue.take()); // take 完成匹配
		assertTrue(transferred.await(3, TimeUnit.SECONDS), "匹配后 transfer 才返回");
	}

	@Test
	@DisplayName("tryTransfer 立即成败 + hasWaitingConsumer 探测: 有活人等才投递, 否则走备用存储")
	void tryTransferOnlySucceedsWithWaitingConsumer() throws Exception {
		LinkedTransferQueue<String> queue = new LinkedTransferQueue<>();
		assertFalse(queue.tryTransfer("急件")); // 没消费者在等 => 立即 false, 调用方转投数据库/缓存

		AtomicReference<String> received = new AtomicReference<>();
		CountDownLatch taking = new CountDownLatch(1);
		Thread consumer = new Thread(() -> {
			taking.countDown();
			try {
				received.set(queue.take());
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}, "ltq-consumer");
		consumer.setDaemon(true);
		consumer.start();

		assertTrue(taking.await(3, TimeUnit.SECONDS));
		awaitUntilTrue(queue::hasWaitingConsumer); // 消费者已阻塞在 take 等待
		assertTrue(queue.tryTransfer("急件"));      // 有等待者 => 立即交接成功
		awaitUntilTrue(() -> "急件".equals(received.get()));
	}

	@Test
	@DisplayName("drainTo 批量收割 + 迭代: 攒够一批一次取空, 按 FIFO 顺序")
	void drainToHarvestsAllInFifoOrder() {
		LinkedTransferQueue<Integer> queue = new LinkedTransferQueue<>();
		for (int i = 1; i <= 5; i++) {
			queue.offer(i);
		}
		List<Integer> batch = new ArrayList<>();
		assertEquals(5, queue.drainTo(batch));
		assertEquals(List.of(1, 2, 3, 4, 5), batch);
		assertTrue(queue.isEmpty());
	}

	@Test
	@DisplayName("put/take 常规用法同样可用: 无界所以 put 永不阻塞")
	void actsLikeOrdinaryUnboundedQueue() throws Exception {
		LinkedTransferQueue<Integer> queue = new LinkedTransferQueue<>();
		for (int i = 0; i < 10_000; i++) {
			queue.put(i); // 无界, 不会在这里等
		}
		assertEquals(10_000, queue.size());
		assertEquals(Integer.MAX_VALUE, queue.remainingCapacity());
		assertEquals(0, (int) queue.take());
	}

	/** 轮询直到条件成立(上限 3 秒), 替代按固定时长 sleep 等线程调度这种不可靠写法 */
	private void awaitUntilTrue(BooleanSupplier condition) throws InterruptedException {
		long deadline = System.currentTimeMillis() + 3000;
		while (System.currentTimeMillis() < deadline) {
			if (condition.getAsBoolean()) {
				return;
			}
			TimeUnit.MILLISECONDS.sleep(20);
		}
		throw new AssertionError("3 秒内条件未成立");
	}
}
