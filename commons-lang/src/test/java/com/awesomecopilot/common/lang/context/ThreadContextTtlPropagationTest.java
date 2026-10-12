package com.awesomecopilot.common.lang.context;

import com.alibaba.ttl.threadpool.TtlExecutors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ThreadContext 在线程池(TTL capture/replay)传播下的隔离性测试。
 * <p/>
 * 固定三类行为契约:
 * <ol>
 * <li>worker 线程对绑定的写(put/remove)不回写到提交线程;</li>
 * <li>先后/同时提交的多个任务之间互不可见对方的写入, 各自只看到提交线程在 capture 时刻的值;</li>
 * <li>多 worker 并发写各自独立副本, 不丢数据;</li>
 * <li>传播是浅拷贝: map 结构线程独占, 但 value 指向的对象仍是共享引用;</li>
 * <li>提交线程没有绑定时 worker 各自懒创建, 同样互不影响。</li>
 * </ol>
 * <p>
 * Copyright: Copyright (c) 2026-10-11
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class ThreadContextTtlPropagationTest {

	private ExecutorService pool;

	@BeforeEach
	public void setUp() {
		// 与 Concurrent.IO_POOL 同样的包装方式: TTL 官方推荐线程池都经 TtlExecutors 包装
		pool = TtlExecutors.getTtlExecutorService(Executors.newFixedThreadPool(4));
	}

	@AfterEach
	public void tearDown() {
		pool.shutdownNow();
		ThreadContext.remove();
	}

	@Test
	public void testWorkerPutDoesNotLeakBackToSubmitter() throws Exception {
		ThreadContext.put("req", "MAIN");

		pool.submit(() -> ThreadContext.put("req", "FROM_WORKER")).get(5, TimeUnit.SECONDS);

		// 任务结束后提交线程必须还是自己写入的值, worker 的写不能回写
		assertThat((Object) ThreadContext.get("req")).isEqualTo("MAIN");
		assertThat(ThreadContext.getResources()).containsEntry("req", "MAIN");
	}

	@Test
	public void testWorkerRemoveDoesNotUnbindSubmitter() throws Exception {
		ThreadContext.put("req", "MAIN");

		// 任务内部先确认读得到提交线程的值(传播仍然有效), 再移除自己的绑定
		pool.submit(() -> {
			assertThat((Object) ThreadContext.get("req")).isEqualTo("MAIN");
			ThreadContext.remove("req");
		}).get(5, TimeUnit.SECONDS);

		assertThat((Object) ThreadContext.get("req")).isEqualTo("MAIN");
	}

	@Test
	public void testSequentialTasksOnSameWorkerDoNotShareWrites() throws Exception {
		ExecutorService single = TtlExecutors.getTtlExecutorService(Executors.newFixedThreadPool(1));
		try {
			ThreadContext.put("tenantId", 100L);

			// 任务1: 把租户号改成 777(模拟 A 请求在共享 worker 线程上的写入)
			single.submit(() -> ThreadContext.put("tenantId", 777L)).get(5, TimeUnit.SECONDS);
			// 任务1 结束后提交线程的值不应被改动
			assertThat((Object) ThreadContext.get("tenantId")).isEqualTo(100L);

			// 任务2: 复用同一个 worker, 读到必须是提交线程在 capture 时刻的值, 不是任务1 写的 777
			AtomicReference<Object> seen = new AtomicReference<>();
			single.submit(() -> seen.set(ThreadContext.get("tenantId"))).get(5, TimeUnit.SECONDS);
			assertThat(seen.get()).isEqualTo(100L);
		} finally {
			single.shutdownNow();
		}
	}

	@Test
	public void testConcurrentTasksDoNotSeeEachOtherKeys() throws Exception {
		ThreadContext.put("tenantId", 100L);
		int n = 4;
		// parties=4: 只有 4 个任务会 await, 主线程不参与汇合
		CountDownLatch startBarrier = new CountDownLatch(n);
		List<Future<?>> futures = new ArrayList<>();
		for (int t = 0; t < n; t++) {
			final String ownKey = "key-task-" + t;
			final String otherKey = "key-task-" + ((t + 1) % n);
			futures.add(pool.submit(() -> {
				ThreadContext.put(ownKey, "own");
				startBarrier.countDown();
				// 与其他任务并发汇合后, 读邻居任务的 key: 隔离正确时必然读不到
				if (!startBarrier.await(5, TimeUnit.SECONDS)) {
					throw new IllegalStateException("任务未能在 5 秒内并发汇合, 测试装置失效");
				}
				Thread.sleep(50);
				assertThat((Object) ThreadContext.get(otherKey)).isNull();
				return null;
			}));
		}
		for (Future<?> f : futures) {
			f.get(10, TimeUnit.SECONDS);
		}
		// 提交线程也不应看到任何 worker 的 key
		assertThat(ThreadContext.getResources()).doesNotContainKey("key-task-0");
	}

	@Test
	public void testConcurrentWritesToOwnCopiesLoseNoEntries() throws Exception {
		ThreadContext.put("seed", 0);
		int tasks = 4;
		int perTask = 500;
		CountDownLatch startBarrier = new CountDownLatch(tasks);
		List<Future<?>> futures = new ArrayList<>();
		for (int t = 0; t < tasks; t++) {
			final String prefix = "k" + t + "_";
			futures.add(pool.submit(() -> {
				startBarrier.countDown();
				if (!startBarrier.await(5, TimeUnit.SECONDS)) {
					throw new IllegalStateException("任务未能在 5 秒内并发汇合, 测试装置失效");
				}
				for (int i = 0; i < perTask; i++) {
					ThreadContext.put(prefix + i, i);
				}
				// 回读自己刚写入的全部 key, 统计丢失数
				int missing = 0;
				for (int i = 0; i < perTask; i++) {
					if (ThreadContext.get(prefix + i) == null) {
						missing++;
					}
				}
				return missing;
			}));
		}
		int totalMissing = 0;
		for (Future<?> f : futures) {
			totalMissing += (Integer) f.get(10, TimeUnit.SECONDS);
		}
		assertThat(totalMissing).isZero();
	}

	@Test
	public void testValueObjectsInMapRemainSharedAcrossThreads() throws Exception {
		// 浅拷贝契约: 传播时只复制 map 结构, value 指向的对象本身仍是跨线程共享引用。
		// 也就是说线程独占覆盖"增删 key / 同名 key 换值"这一层, 不覆盖修改 value 对象内部状态。
		AtomicReference<String> sharedValue = new AtomicReference<>("A");
		ThreadContext.put("page", sharedValue);

		pool.submit(() -> sharedValue.set("B")).get(5, TimeUnit.SECONDS);

		AtomicReference<?> bound = ThreadContext.get("page");
		assertThat(bound).isSameAs(sharedValue);
		assertThat(sharedValue.get()).isEqualTo("B");
	}

	@Test
	public void testWorkerCreatesOwnMapWhenSubmitterHasNone() throws Exception {
		ThreadContext.remove();

		AtomicReference<Object> seenX = new AtomicReference<>();
		pool.submit(() -> {
			ThreadContext.put("x", 1);
			seenX.set(ThreadContext.get("x"));
		}).get(5, TimeUnit.SECONDS);

		assertThat(seenX.get()).isEqualTo(1);
		assertThat(ThreadContext.getResources()).isEmpty();
	}
}
