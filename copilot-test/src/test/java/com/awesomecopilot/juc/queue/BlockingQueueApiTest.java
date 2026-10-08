package com.awesomecopilot.juc.queue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * BlockingQueue 常用方法全量对账: 四套入队(add/offer/offer超时/put)、
 * 四套出队(remove/poll/poll超时/take)、检索(element/peek)、容器族方法(drainTo/iterator/remainingCapacity)。
 * 每种方法在"队列满/空"边界的行为差异一次看全——这就是生产选型时"该用哪个"的判据。
 */
@Timeout(value = 15, unit = TimeUnit.SECONDS)
class BlockingQueueApiTest {

	@Test
	@DisplayName("入队四种写法在队列满时的行为分叉: add抛异常, offer返回false, offer超时等一会返回false, put一直等")
	void insertionMethodsDifferWhenFull() throws Exception {
		BlockingQueue<String> queue = new ArrayBlockingQueue<>(2);
		queue.add("一");
		queue.add("二");
		// add: 满 => IllegalStateException
		assertThrows(IllegalStateException.class, () -> queue.add("三"));
		// offer(): 满 => false, 立即返回
		assertFalse(queue.offer("三"));
		// offer(超时): 满且无人腾位 => 等满超时时间后 false
		long start = System.currentTimeMillis();
		assertFalse(queue.offer("三", 200, TimeUnit.MILLISECONDS));
		assertTrue(System.currentTimeMillis() - start >= 200);
		// 消费一个之后, offer 的超时等待就能成功返回 true
		Thread consumer = new Thread(() -> {
			try {
				TimeUnit.MILLISECONDS.sleep(50);
				queue.take();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		});
		consumer.setDaemon(true);
		consumer.start();
		assertTrue(queue.offer("三", 3, TimeUnit.SECONDS));
		consumer.join(3000);
	}

	@Test
	@DisplayName("出队四种写法在队列空时的行为分叉: remove抛异常, poll返回null, poll超时等一会返回null, take一直等")
	void retrievalMethodsDifferWhenEmpty() throws Exception {
		BlockingQueue<String> queue = new ArrayBlockingQueue<>(2);
		// remove(): 空 => NoSuchElementException
		assertThrows(NoSuchElementException.class, () -> queue.remove());
		// poll(): 空 => null, 立即返回
		assertNull(queue.poll());
		// poll(超时): 空且无人投放 => 等满超时时间后 null
		long start = System.currentTimeMillis();
		assertNull(queue.poll(200, TimeUnit.MILLISECONDS));
		assertTrue(System.currentTimeMillis() - start >= 200);

		// take(): 空 => 阻塞, 直到生产者 put
		Thread producer = new Thread(() -> {
			try {
				TimeUnit.MILLISECONDS.sleep(80);
				queue.put("迟到件");
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		});
		producer.setDaemon(true);
		producer.start();
		assertEquals("迟到件", queue.take(), "take 应等到生产者投放");
		producer.join(3000);
	}

	@Test
	@DisplayName("element/peek: 前者空队抛异常, 后者空队返回null; 都不移除元素")
	void headAccessWithoutRemoval() {
		ArrayBlockingQueue<String> queue = new ArrayBlockingQueue<>(4);
		assertThrows(NoSuchElementException.class, queue::element);
		assertNull(queue.peek());
		queue.add("甲");
		queue.add("乙");
		assertEquals("甲", queue.element());
		assertEquals("甲", queue.peek());
		assertEquals(2, queue.size(), "查看队头不移除元素");
	}

	@Test
	@DisplayName("drainTo 批量转移: 不限上限一次搬空, 指定上限按上限搬; 搬走的从源队列消失")
	void drainToMovesInBatches() {
		ArrayBlockingQueue<Integer> queue = new ArrayBlockingQueue<>(10);
		for (int i = 1; i <= 6; i++) {
			queue.add(i);
		}
		List<Integer> part = new ArrayList<>();
		assertEquals(4, queue.drainTo(part, 4));
		assertEquals(List.of(1, 2, 3, 4), part);
		List<Integer> rest = new ArrayList<>();
		assertEquals(2, queue.drainTo(rest));
		assertEquals(List.of(5, 6), rest);
		assertTrue(queue.isEmpty());
	}

	@Test
	@DisplayName("iterator 是弱一致性快照: 遍历期间的并发添加不报错也不保证可见")
	void iteratorIsWeaklyConsistent() {
		ArrayBlockingQueue<Integer> queue = new ArrayBlockingQueue<>(10);
		queue.add(1);
		queue.add(2);
		List<Integer> seen = new ArrayList<>();
		for (Integer item : queue) {
			queue.add(3); // 遍历中并发添加, BlockingQueue 迭代器不抛 ConcurrentModificationException
			seen.add(item);
		}
		assertTrue(seen.size() >= 2);
		assertNotNull(queue.peek());
	}

	@Test
	@DisplayName("remainingCapacity: 剩余容量随增删联动, 监控队列水位用这个")
	void remainingCapacityTracksUsage() {
		ArrayBlockingQueue<String> queue = new ArrayBlockingQueue<>(3);
		assertEquals(3, queue.remainingCapacity());
		queue.add("一");
		assertEquals(2, queue.remainingCapacity());
		queue.poll();
		assertEquals(3, queue.remainingCapacity());
	}
}
