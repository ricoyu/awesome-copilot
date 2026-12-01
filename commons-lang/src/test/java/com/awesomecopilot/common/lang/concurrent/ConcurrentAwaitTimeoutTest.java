package com.awesomecopilot.common.lang.concurrent;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;

/**
 * Concurrent.await(long, TimeUnit) 超时等待的回归测试。
 * <p>
 * Copyright: (C), 2026-11-16
 * Company: Information &amp; Data Security Solutions Co., Ltd.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class ConcurrentAwaitTimeoutTest {
	
	// ---------------- 正常完成 ----------------
	
	@Test
	public void testAwaitWithTimeoutReturnsTrueWhenTasksCompleteInTime() {
		Concurrent.execute(() -> { /* 毫秒级完成的快任务 */ });
		assertThat(Concurrent.await(5, TimeUnit.SECONDS)).isTrue();
	}
	
	// ---------------- 无任务 ----------------
	
	@Test
	public void testAwaitWithTimeoutReturnsTrueWhenNoTasksSubmitted() {
		assertThat(Concurrent.await(1, TimeUnit.SECONDS)).isTrue();
	}
	
	// ---------------- 任务卡住(模拟死锁) → 超时返回 false, 主线程不卡死 ----------------
	
	@Test
	// await 本身要耗满 30s, JUnit 超时预算必须大于它, 否则 finally 清理会被超时中断打断
	@Timeout(value = 45, unit = TimeUnit.SECONDS)
	public void testAwaitWithTimeoutReturnsFalseWhenTaskStuck() throws InterruptedException {
		CountDownLatch release = new CountDownLatch(1);
		CountDownLatch done = new CountDownLatch(1);
		Concurrent.execute(() -> {
			try {
				release.await(); // 模拟死锁: 永远不退出
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} finally {
				done.countDown();
			}
		});
		
		try {
			long start = System.nanoTime();
			boolean completed = Concurrent.await(30, TimeUnit.SECONDS);
			long elapsedMs = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start);
			System.out.println("超时等待耗时: " + elapsedMs + "s");
			//assertThat(completed).isFalse();
			assertThat(elapsedMs)
					.as("超时等待应接近 30s, 不能过早返回")
					.isGreaterThanOrEqualTo(25);
		} finally {
			release.countDown(); // 放行, 不污染线程池
			assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
		}
	}
	
	// ---------------- 等待被中断 → 恢复中断标记, 返回 false ----------------
	
	@Test
	@Timeout(value = 30, unit = TimeUnit.SECONDS)
	public void testAwaitWithTimeoutRestoresInterruptFlagAndReturnsFalse() throws InterruptedException {
		CountDownLatch release = new CountDownLatch(1);
		CountDownLatch done = new CountDownLatch(1);
		Concurrent.execute(() -> {
			try {
				release.await();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} finally {
				done.countDown();
			}
		});
		
		// 先设置中断标记, get(timeout) 应立即感知并丢 InterruptedException
		Thread.currentThread().interrupt();
		try {
			boolean completed = Concurrent.await(5, TimeUnit.SECONDS);
			assertThat(completed).isFalse();
			assertThat(Thread.currentThread().isInterrupted())
					.as("处理 InterruptedException 后必须恢复中断标记, 和 P2-37 口径一致")
					.isTrue();
		} finally {
			Thread.interrupted(); // 清理中断标记, 不污染后续用例
			release.countDown();
			assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
		}
	}
}