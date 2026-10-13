package com.awesomecopilot.common.lang.concurrent;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * TraceThreadPoolExecutor 的 MDC 传播与还原测试。
 * <p/>
 * 固定两条契约:
 * <ol>
 * <li>任务在执行线程上运行前拿到提交线程 capture 的 MDC 快照(traceId 跨线程传播);</li>
 * <li>任务结束后执行线程的 MDC 还原为运行前的状态, 而不是无条件清空——
 * CallerRuns 拒绝策略会让任务在提交线程上内联执行, 无条件清空会连同提交者
 * 自己的 traceId 一起清除, 该请求后续日志全部丢链路 ID。worker 线程运行任务前
 * 本没有自己的 MDC, 还原为 null 等价于清理, 不产生跨任务残留。</li>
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
public class TraceThreadPoolExecutorMdcTest {

	private ThreadPoolExecutor pool;

	@BeforeEach
	public void setUp() {
		MDC.clear();
	}

	@AfterEach
	public void tearDown() {
		MDC.clear();
		if (pool != null) {
			pool.shutdownNow();
		}
	}

	// ---------------- CallerRuns 路径: 提交线程上内联执行 ----------------

	@Test
	public void testCallerRunsRestoresSubmitterMdcAfterTask() throws Exception {
		// 单线程 + SynchronousQueue: worker 被占满后第二个任务必然走拒绝, CallerRuns 内联执行
		pool = new TraceThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
				new SynchronousQueue<>(), new ThreadPoolExecutor.CallerRunsPolicy());

		CountDownLatch workerBusy = new CountDownLatch(1);
		CountDownLatch releaseWorker = new CountDownLatch(1);
		MDC.put("traceId", "T-MAIN");
		pool.execute(() -> {
			workerBusy.countDown();
			try {
				releaseWorker.await(5, TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		});
		workerBusy.await(5, TimeUnit.SECONDS);

		AtomicReference<Object> mdcSeenByInlineTask = new AtomicReference<>("task-did-not-run");
		// 此刻提交: 任务在 main 线程上内联执行, 执行完后 main 的 MDC 必须还在
		pool.execute(() -> mdcSeenByInlineTask.set(MDC.get("traceId")));

		// 契约1: 内联任务体内能读到提交时刻的 traceId(传播能力不回退)
		assertThat(mdcSeenByInlineTask.get()).isEqualTo("T-MAIN");
		// 契约2: 任务结束后提交线程自己的 MDC 未被清除(修复前这里被 clear 成 null)
		assertThat(MDC.get("traceId")).isEqualTo("T-MAIN");

		releaseWorker.countDown();
	}

	@Test
	public void testCallerRunsRestoresSubmitterMdcAfterTaskFailure() throws Exception {
		pool = new TraceThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
				new SynchronousQueue<>(), new ThreadPoolExecutor.CallerRunsPolicy());

		CountDownLatch workerBusy = new CountDownLatch(1);
		CountDownLatch releaseWorker = new CountDownLatch(1);
		MDC.put("traceId", "T-MAIN");
		pool.execute(() -> {
			workerBusy.countDown();
			try {
				releaseWorker.await(5, TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		});
		workerBusy.await(5, TimeUnit.SECONDS);

		// CallerRuns 内联执行时任务异常沿 execute() 上抛到提交线程; 无论异常如何, finally 还原必须生效
		assertThatThrownBy(() -> pool.execute(() -> {
			throw new IllegalStateException("boom");
		})).isInstanceOf(IllegalStateException.class).hasMessage("boom");

		assertThat(MDC.get("traceId")).isEqualTo("T-MAIN");
		releaseWorker.countDown();
	}

	// ---------------- worker 路径: 传播 + 任务间不残留 ----------------

	@Test
	public void testWorkerTaskSeesSubmitterMdcAndNextTaskWithoutContextStaysClean() throws Exception {
		pool = new TraceThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
				new LinkedBlockingQueue<>());

		MDC.put("traceId", "T1");
		AtomicReference<Map<String, String>> firstTaskMdc = new AtomicReference<>();
		CountDownLatch done1 = new CountDownLatch(1);
		pool.execute(() -> {
			firstTaskMdc.set(MDC.getCopyOfContextMap());
			done1.countDown();
		});
		done1.await(5, TimeUnit.SECONDS);
		assertThat(firstTaskMdc.get()).containsEntry("traceId", "T1");

		// 提交线程清掉自己的 MDC 后提交第二个任务: 无快照可传播,
		// worker 复用后第二个任务里不应残留第一个任务的 traceId
		MDC.clear();
		AtomicReference<Object> secondTaskTraceId = new AtomicReference<>("sentinel");
		CountDownLatch done2 = new CountDownLatch(1);
		pool.execute(() -> {
			secondTaskTraceId.set(MDC.get("traceId"));
			done2.countDown();
		});
		// 等第二个任务真正落到同一个 worker(核数=1, 只有一个 worker)执行完
		done2.await(5, TimeUnit.SECONDS);
		assertThat(secondTaskTraceId.get()).isNull();
	}
}
