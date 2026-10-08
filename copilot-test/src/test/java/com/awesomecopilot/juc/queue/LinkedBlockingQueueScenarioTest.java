package com.awesomecopilot.juc.queue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LinkedBlockingQueue 生产场景: 链式存储、入队出队分属两把锁(并发吞吐优于 ArrayBlockingQueue)、
 * 可指定容量, 不指定则容量为 Integer.MAX_VALUE 近乎无界。
 * 它就是 Executors.newFixedThreadPool 的默认工作队列——所以"忘传容量导致任务堆积撑爆内存"
 * 是它最常出的生产事故。
 */
@Timeout(value = 20, unit = TimeUnit.SECONDS)
class LinkedBlockingQueueScenarioTest {

	@Test
	@DisplayName("生产者-消费者管道: 有界队列衔接两端, 2000 条不丢不乱序")
	void producerConsumerPipeline() throws Exception {
		LinkedBlockingQueue<Integer> queue = new LinkedBlockingQueue<>(16);
		int total = 2000;
		AtomicLong sum = new AtomicLong();
		CountDownLatch consumedAll = new CountDownLatch(1);

		Thread producer = new Thread(() -> {
			try {
				for (int i = 0; i < total; i++) {
					queue.put(i); // 满则等消费者腾位
				}
				queue.put(-1); // 结束标记
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}, "lbq-producer");
		producer.setDaemon(true);
		producer.start();

		Thread consumer = new Thread(() -> {
			try {
				while (true) {
					int value = queue.take(); // 空则等生产者投放
					if (value < 0) {
						break;
					}
					sum.addAndGet(value);
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} finally {
				consumedAll.countDown();
			}
		}, "lbq-consumer");
		consumer.setDaemon(true);
		consumer.start();

		assertTrue(consumedAll.await(15, TimeUnit.SECONDS));
		producer.join(3000);
		assertEquals(total * (total - 1L) / 2, sum.get());
		assertTrue(queue.isEmpty());
	}

	@Test
	@DisplayName("有界 + offer 立即失败: 接入层用这个组合实现处理不过来就快速拒绝")
	void boundedQueueFailsFastWhenFull() {
		LinkedBlockingQueue<String> queue = new LinkedBlockingQueue<>(2);
		assertTrue(queue.offer("任务一"));
		assertTrue(queue.offer("任务二"));
		// 已满: offer 不带超时立即 false, 调用方据此降级(拒绝请求/写备用队列/上报水位)
		assertFalse(queue.offer("任务三"));
		assertEquals(2, queue.size());
	}

	@Test
	@DisplayName("默认构造近乎无界: put 从不阻塞, 堆积风险全部转给内存——所以必须显式传容量")
	void defaultConstructorIsNearlyUnbounded() throws Exception {
		LinkedBlockingQueue<String> queue = new LinkedBlockingQueue<>();
		// LinkedBlockingQueue 没有 capacity() 方法(ArrayBlockingQueue 才有),
		// 用 remainingCapacity 验证: 默认容量 = Integer.MAX_VALUE, 放 5000 个后几乎没消耗
		for (int i = 0; i < 5000; i++) {
			queue.put("堆积-" + i); // 无界 => 永远不会在这里等待
		}
		assertEquals(5000, queue.size());
		assertEquals(Integer.MAX_VALUE - 5000, queue.remainingCapacity());
	}

	@Test
	@DisplayName("多线程竞争消费: 4 个消费者 take 同一队列, 每个元素恰好被取走一次")
	void multipleConsumersEachElementTakenOnce() throws Exception {
		int total = 400;
		// 容量先给够: 主线程先把 400 个元素全部入队再起消费者。
		// 若容量给 100, put 到第 101 个就会阻塞(此时消费者还没启动), 测试将永久阻塞
		LinkedBlockingQueue<Integer> queue = new LinkedBlockingQueue<>(total);
		for (int i = 0; i < total; i++) {
			queue.put(i);
		}
		java.util.concurrent.atomic.AtomicInteger taken = new java.util.concurrent.atomic.AtomicInteger();
		CountDownLatch finished = new CountDownLatch(4);
		for (int t = 0; t < 4; t++) {
			Thread worker = new Thread(() -> {
				try {
					Integer value;
					while ((value = queue.poll(200, TimeUnit.MILLISECONDS)) != null) {
						taken.incrementAndGet();
					}
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				} finally {
					finished.countDown();
				}
			}, "lbq-worker");
			worker.setDaemon(true);
			worker.start();
		}
		assertTrue(finished.await(15, TimeUnit.SECONDS));
		assertEquals(total, taken.get(), "poll 带超时的循环消费, 元素不丢不重");
	}

	@Test
	@DisplayName("take 阻塞中被 interrupt 抛 InterruptedException: 线程池 shutdownNow 停工人的原理")
	void takeInterruptedThrowsAndRestoresFlag() throws Exception {
		LinkedBlockingQueue<String> queue = new LinkedBlockingQueue<>();
		CountDownLatch interrupted = new CountDownLatch(1);
		java.util.concurrent.atomic.AtomicBoolean sawInterrupt = new java.util.concurrent.atomic.AtomicBoolean();
		Thread worker = new Thread(() -> {
			try {
				queue.take(); // 空队列, 一直等
				sawInterrupt.set(false); // 不该走到这里
			} catch (InterruptedException e) {
				// JDK 约定: take() 抛出 InterruptedException 的同时已清除线程中断标记
				// (isInterrupted 为 false), 想把这个信号继续往上传要自己 re-interrupt——
				// 这就是"catch InterruptedException 后要么 rethrow 要么 Thread.currentThread().interrupt()"的依据
				sawInterrupt.set(!Thread.currentThread().isInterrupted());
				Thread.currentThread().interrupt();
			} finally {
				interrupted.countDown();
			}
		}, "lbq-interrupt-target");
		worker.setDaemon(true);
		worker.start();
		TimeUnit.MILLISECONDS.sleep(100);
		worker.interrupt();
		assertTrue(interrupted.await(3, TimeUnit.SECONDS));
		assertTrue(sawInterrupt.get(), "抛出 InterruptedException 时中断标记应已被清除");
		worker.join(3000);
	}
}
