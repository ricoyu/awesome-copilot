package com.awesomecopilot.common.lang.concurrent;

import com.alibaba.ttl.TransmittableThreadLocal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;

/**
 * Concurrent 虚拟线程通道的行为测试。
 * <p>
 * 这条通道是给"高扇出、每次提交都主要在等下游"的场景显式选用的, 默认 submit/execute 仍走
 * IO_POOL。本类守住三个风险: 任务确实落在虚拟线程上(不是悄悄退回平台线程池)、
 * 返回值能取到、以及这条通道不能污染现有 IO_POOL 的行为。
 * <p>
 * Copyright: Copyright (c), 2026-11-16
 * Company: Information &amp; Data Security Solutions Co., Ltd.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class ConcurrentVirtualChannelTest {

	// ---------------- 任务落在虚拟线程上 ----------------

	@Test
	@Timeout(value = 30, unit = TimeUnit.SECONDS)
	public void testSubmitVirtualRunsTaskOnVirtualThread() {
		AtomicReference<String> observed = new AtomicReference<>();

		FutureResult<String> result = Concurrent.submitVirtual(() -> {
			// isVirtual() 是 JDK 19 起 Thread 上的方法, 这里直接读当前执行线程
			observed.set(Thread.currentThread().isVirtual() ? "virtual" : "platform");
			return "done";
		});

		assertThat(result.get()).isEqualTo("done");
		assertThat(observed.get()).isEqualTo("virtual");
	}

	@Test
	@Timeout(value = 30, unit = TimeUnit.SECONDS)
	public void testExecuteVirtualRunsTaskOnVirtualThread() throws InterruptedException {
		// executeVirtual 与既有 execute 一样是"提交即返回", 靠闩锁等任务真正跑完再断言
		CountDownLatch finished = new CountDownLatch(1);
		AtomicReference<Boolean> isVirtual = new AtomicReference<>();

		Concurrent.executeVirtual(() -> {
			isVirtual.set(Thread.currentThread().isVirtual());
			finished.countDown();
		});

		assertThat(finished.await(5, TimeUnit.SECONDS)).as("任务应在 5 秒内跑完").isTrue();
		assertThat(isVirtual.get()).isTrue();
	}

	// ---------------- await() 要能等到虚拟通道上的任务 ----------------

	@Test
	@Timeout(value = 30, unit = TimeUnit.SECONDS)
	public void testAwaitWaitsForVirtualSubmittedTasks() {
		AtomicInteger finishedCount = new AtomicInteger();
		for (int i = 0; i < 50; i++) {
			Concurrent.submitVirtual(() -> {
				sleepMillis(50);
				finishedCount.incrementAndGet();
				return null;
			});
		}

		// await() 靠线程本地收集器记账, 虚拟通道提交的任务也得记进去, 否则调用方以为做完了
		Concurrent.await();

		assertThat(finishedCount.get()).as("await() 返回时应 50 个任务全部跑完").isEqualTo(50);
	}

	@Test
	@Timeout(value = 30, unit = TimeUnit.SECONDS)
	public void testAwaitWaitsForVirtualExecutedTasks() {
		AtomicInteger finishedCount = new AtomicInteger();
		for (int i = 0; i < 20; i++) {
			Concurrent.executeVirtual(() -> {
				sleepMillis(50);
				finishedCount.incrementAndGet();
			});
		}

		Concurrent.await();

		assertThat(finishedCount.get()).as("executeVirtual 提交的任务同样要被 await() 等到").isEqualTo(20);
	}

	// ---------------- 上下文透传 ----------------

	@Test
	@Timeout(value = 30, unit = TimeUnit.SECONDS)
	public void testTransmittableThreadLocalVisibleInVirtualTask() {
		// 业务上用 TransmittableThreadLocal 传链路痕迹(traceId/租户号)是常态。
		// 实测结果: 这条通道不必像 IO_POOL 那样再套 TtlExecutors ——
		// TransmittableThreadLocal 继承自 InheritableThreadLocal, 而每条任务都新建虚拟线程,
		// 线程创建时就拿到了提交线程当时的值。IO_POOL 需要包装是因为池线程复用, 创建时刻可能早于赋值时刻
		TransmittableThreadLocal<String> traceId = new TransmittableThreadLocal<>();
		try {
			traceId.set("trace-10086");
			AtomicReference<String> observed = new AtomicReference<>();

			Concurrent.submitVirtual(() -> {
				observed.set(traceId.get());
				return "ok";
			}).get();

			assertThat(observed.get()).isEqualTo("trace-10086");
		} finally {
			traceId.remove();
		}
	}

	// ---------------- 线程命名(排查用) ----------------

	@Test
	@Timeout(value = 30, unit = TimeUnit.SECONDS)
	public void testVirtualTaskThreadIsNamedForTroubleshooting() {
		// 虚拟线程没进线程池, 出问题时只能靠 jstack/线程转储认人, 所以必须带框架前缀
		AtomicReference<String> threadName = new AtomicReference<>();

		Concurrent.submitVirtual(() -> {
			threadName.set(Thread.currentThread().getName());
			return null;
		}).get();

		assertThat(threadName.get()).startsWith("copilot-vt-");
	}

	// ---------------- 上下文传递的到底是哪一份值 ----------------

	@Test
	@Timeout(value = 30, unit = TimeUnit.SECONDS)
	public void testInheritableValueIsSnapshotAtSubmitTime() throws InterruptedException {
		// 这条用例说明通道为什么不必再套 TtlExecutors:
		// TransmittableThreadLocal 是 InheritableThreadLocal 的子类, 每条任务都新建虚拟线程,
		// 新建那一刻就把提交线程的值带过去 —— 效果等同于 TTL 在提交时刻抓的快照
		TransmittableThreadLocal<String> traceId = new TransmittableThreadLocal<>();
		CountDownLatch taskStarted = new CountDownLatch(1);
		CountDownLatch parentChanged = new CountDownLatch(1);
		AtomicReference<String> observed = new AtomicReference<>();
		try {
			traceId.set("before-submit");
			Concurrent.submitVirtual(() -> {
				taskStarted.countDown();
				awaitLatch(parentChanged);
				observed.set(traceId.get());
				return null;
			});

			awaitLatch(taskStarted);
			traceId.set("after-submit");
			parentChanged.countDown();

			Concurrent.await();
			assertThat(observed.get()).as("任务里读到的应当是提交那一刻的值, 不受提交后父线程改写影响")
					.isEqualTo("before-submit");
		} finally {
			traceId.remove();
		}
	}

	// ---------------- 现有通道行为不变 ----------------

	@Test
	@Timeout(value = 30, unit = TimeUnit.SECONDS)
	public void testDefaultSubmitStillUsesPlatformThread() {
		AtomicReference<String> observed = new AtomicReference<>();

		FutureResult<String> result = Concurrent.submit(() -> {
			observed.set(Thread.currentThread().isVirtual() ? "virtual" : "platform");
			return "done";
		});

		assertThat(result.get()).isEqualTo("done");
		// 新通道是显式选用的, 老 API 的执行载体不能被改动
		assertThat(observed.get()).isEqualTo("platform");
	}

	private static void awaitLatch(CountDownLatch latch) {
		try {
			assertThat(latch.await(5, TimeUnit.SECONDS)).as("闩锁应在 5 秒内放开").isTrue();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			fail("等待闩锁被中断");
		}
	}

	private static void sleepMillis(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
