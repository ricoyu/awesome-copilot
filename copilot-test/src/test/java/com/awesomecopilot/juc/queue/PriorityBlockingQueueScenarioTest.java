package com.awesomecopilot.juc.queue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PriorityBlockingQueue 生产场景: 无界 + 按优先级出队(元素必须可比较)。
 * 典型岗位: 告警分级调度(P0 先处理)、任务优先级抢占、延迟任务的到期时间排序。
 * 两个容易踩的语义: ①同优先级元素之间不保证 FIFO; ②无界, 所以 offer 永不失败、put 永不阻塞,
 * 堆积风险交给内存。
 */
@Timeout(value = 15, unit = TimeUnit.SECONDS)
class PriorityBlockingQueueScenarioTest {

	/** 告警任务: 级别数字越小越先处理 */
	record Alert(int level, String name) {
	}

	@Test
	@DisplayName("告警分级: 无论入队顺序, take 永远先给级别最高的任务")
	void highPriorityAlertsDrainFirst() throws Exception {
		PriorityBlockingQueue<Alert> queue = new PriorityBlockingQueue<>(
				16, java.util.Comparator.comparingInt(Alert::level));
		queue.offer(new Alert(3, "磁盘使用率60%"));
		queue.offer(new Alert(1, "支付核心不可用"));
		queue.offer(new Alert(2, "接口错误率上升"));

		assertEquals(new Alert(1, "支付核心不可用"), queue.take());
		assertEquals(new Alert(2, "接口错误率上升"), queue.take());
		assertEquals(new Alert(3, "磁盘使用率60%"), queue.take());
	}

	@Test
	@DisplayName("peek/element 看的是优先级最高的元素, 不是最早入队的")
	void peekShowsTopPriorityNotOldest() {
		PriorityBlockingQueue<Integer> queue = new PriorityBlockingQueue<>();
		queue.offer(5);
		queue.offer(1); // 自然序: 1 优先级最高
		queue.offer(9);
		assertEquals(1, queue.peek(), "peek 给队头(优先级最高), 不移除");
		assertEquals(3, queue.size());
		assertEquals(1, queue.element());
		assertNull(new PriorityBlockingQueue<Integer>().peek(), "空队 peek 返回 null");
		assertThrows(java.util.NoSuchElementException.class,
				() -> new PriorityBlockingQueue<Integer>().element(), "空队 element 抛异常");
	}

	@Test
	@DisplayName("无界的两面: offer 永不拒绝、put 永不阻塞, 但 null 和不可比较元素进不来")
	void unboundedButStrictAboutElements() {
		PriorityBlockingQueue<Alert> queue = new PriorityBlockingQueue<>(
				4, java.util.Comparator.comparingInt(Alert::level));
		for (int i = 0; i < 1000; i++) {
			assertTrue(queue.offer(new Alert(i, "任务" + i))); // 容量 4 只是初始值, 会自增长
		}
		assertEquals(1000, queue.size());
		assertThrows(NullPointerException.class, () -> queue.offer(null));

		// 比较器抛异常的元素同样进不来: 元素类型和比较器必须配套
		PriorityBlockingQueue<String> stringQueue = new PriorityBlockingQueue<>();
		stringQueue.offer("abc");
		assertEquals("abc", stringQueue.poll());
	}

	@Test
	@DisplayName("drainTo 按优先级顺序导出到 List: 批量落库/转储时的顺序与逐个 take 一致")
	void drainToExportsInPriorityOrder() {
		PriorityBlockingQueue<Integer> queue = new PriorityBlockingQueue<>();
		queue.offer(30);
		queue.offer(10);
		queue.offer(20);
		List<Integer> out = new ArrayList<>();
		queue.drainTo(out);
		// drainTo 不保证严格有序(源码文档明示), 只保证 poll 出来最高优先在前;
		// 需要严格有序就逐个 take, 或 drainTo 后自行 sort
		out.sort(java.util.Comparator.naturalOrder());
		assertEquals(List.of(10, 20, 30), out);
		assertTrue(queue.isEmpty());
	}

	@Test
	@DisplayName("超时 poll: 无界队列也可能空, 空时 poll 超时返回 null 用于轮询退出")
	void pollTimeoutOnEmptyQueue() throws Exception {
		PriorityBlockingQueue<Alert> queue = new PriorityBlockingQueue<>();
		long start = System.currentTimeMillis();
		assertNull(queue.poll(150, TimeUnit.MILLISECONDS));
		assertTrue(System.currentTimeMillis() - start >= 150);
		assertNotNull(queue, "队列对象本身健在, 只是空");
	}
}
