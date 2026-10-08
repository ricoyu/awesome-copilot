package com.awesomecopilot.juc.cyclicbarrier;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * CyclicBarrier 生产场景用例。
 *
 * 机制一句话：构造时给一个整数 N（parties，约定要汇合的线程数），每个线程调 await()
 * 报告"我到了"并停下；最后一个到达的线程先执行 barrierAction（可选的汇总任务），
 * 然后全体一起放行，同时计数自动重置回 N，同一实例可以一轮一轮接着用——"Cyclic" 就是可循环。
 * 底层是 ReentrantLock + Condition；await 返回的 int 是"到达倒数序号"：
 * 第一个到的人拿到 N-1，最后一个到的人拿到 0。
 *
 * 生产上最常见的三个岗位（和 CountDownLatch 分工不同，别看混）：
 * 1. 分阶段并行计算——几个 worker 先各算各的（分段求和、分片导出），到齐后统一进入下一阶段；
 * 2. 多轮复用——批处理每轮都要"集齐再走"，CyclicBarrier 一个实例用到底，
 *    而 CountDownLatch 一次性用完就得每轮新建；
 * 3. barrierAction——把"到齐后由最后一个到的线程做一次汇总"的活儿直接交给屏障，
 *    省掉自己再判断"我是不是最后一个"。
 *
 * 三条必须知道的边界（后面的用例逐条验证）：
 * - 损坏会传染：等待期间有线程被中断、超时，或者 barrierAction 抛异常，整个屏障标记为 broken，
 *   其余等待线程立刻收到 BrokenBarrierException，之后新的 await 也直接抛——
 *   生产里 worker 必须 catch 这两个异常并退出本轮，不能不设防地干等；
 * - await(timeout) 到点没等齐会抛 TimeoutException，并且同时把屏障置为 broken（javadoc 明确行为），
 *   目的是让不带超时的同伴也别再干等；
 * - reset() 会把计数拉回 parties，并让所有等待者抛 BrokenBarrierException。
 */
class CyclicBarrierScenarioTest {

	@Test
	@DisplayName("分阶段并行计算: 4个worker分段累加, 全部到齐后barrierAction统一汇总, 每轮恰好执行一次")
	void stagedComputationRunsBarrierActionOncePerRound() throws Exception {
		// 真实场景：一张大表拆 4 段并行统计，每段算完先停在汇合点，
		// 等 4 段全部落地再由 barrierAction 一次性汇总——比每段各自抢着做汇总干净得多
		int workers = 4;
		Map<Integer, Integer> partialSums = new ConcurrentHashMap<>();
		AtomicInteger aggregatedTotal = new AtomicInteger(); // barrierAction 汇总出来的值
		AtomicInteger barrierActionRuns = new AtomicInteger(); // 验证汇总任务每轮只跑一次
		AtomicReference<String> executorThread = new AtomicReference<>();

		CyclicBarrier barrier = new CyclicBarrier(workers, () -> {
			// 约定：这段只在"最后一个到达"的 worker 线程里跑，跑完全体才放行。
			// 能安全读到 4 个分段结果，靠的就是"大家都 await 过同一道屏障"建立的先后顺序
			barrierActionRuns.incrementAndGet();
			executorThread.set(Thread.currentThread().getName());
			int sum = partialSums.values().stream().mapToInt(Integer::intValue).sum();
			aggregatedTotal.set(sum);
		});

		CountDownLatch allFinished = new CountDownLatch(workers);
		for (int i = 0; i < workers; i++) {
			final int index = i;
			Thread worker = new Thread(() -> {
				try {
					partialSums.put(index, (index + 1) * 10); // 各算各的分段(10/20/30/40)
					barrier.await(3, TimeUnit.SECONDS);       // 到齐前停在这, 到齐后一起走
				} catch (InterruptedException | BrokenBarrierException | TimeoutException e) {
					throw new IllegalStateException("屏障异常, worker 应带异常退出本轮", e);
				} finally {
					allFinished.countDown(); // 无论汇合成功还是异常, 主线程都要知道这批 worker 结束了
				}
			}, "segment-worker-" + index);
			worker.setDaemon(true);
			worker.start();
		}

		assertTrue(allFinished.await(5, TimeUnit.SECONDS), "4 个 worker 应全部走完汇合点");
		assertEquals(4, partialSums.size(), "屏障放行前, 4 个分段结果必须都已写入");
		assertEquals(100, aggregatedTotal.get(), "汇总值 = 10+20+30+40, barrierAction 必须在数据齐后才跑");
		assertEquals(1, barrierActionRuns.get(), "每轮汇合, barrierAction 恰好执行一次");
		assertTrue(executorThread.get().startsWith("segment-worker-"),
				"barrierAction 在最后一个到达的 worker 线程里执行, 而不是另外冒出一个线程");
		assertFalse(barrier.isBroken());
	}

	@Test
	@DisplayName("自动重置复用: 同一屏障连跑3轮各放行3个线程, 计数回满不残留——换CountDownLatch每轮都得新建")
	void barrierResetsAndServesMultipleRoundsWithOneInstance() throws Exception {
		// 真实场景：夜间批处理按分区一轮一轮跑，每轮 3 个线程并行、轮末汇合再开下一轮。
		// CyclicBarrier 的卖点就在"可循环"：一个实例从第 1 轮用到第 N 轮
		int parties = 3;
		int rounds = 3;
		CyclicBarrier barrier = new CyclicBarrier(parties);
		AtomicInteger passedThreads = new AtomicInteger();
		CountDownLatch allDone = new CountDownLatch(parties);

		for (int i = 0; i < parties; i++) {
			Thread worker = new Thread(() -> {
				try {
					for (int r = 0; r < rounds; r++) {
						barrier.await(3, TimeUnit.SECONDS); // 每轮都停一下, 等另外两个到齐
						passedThreads.incrementAndGet();    // 三个全到齐才会集体越过这一行
					}
				} catch (InterruptedException | BrokenBarrierException | TimeoutException e) {
					throw new IllegalStateException("屏障异常", e);
				} finally {
					allDone.countDown();
				}
			}, "round-worker-" + i);
			worker.setDaemon(true);
			worker.start();
		}

		assertTrue(allDone.await(5, TimeUnit.SECONDS));
		assertEquals(parties * rounds, passedThreads.get(), "3 线程 x 3 轮, 每轮每个线程都汇合过一次");
		// getNumberWaiting() 返回当前停在 await 上的人数: 全部轮次走完、最后一批被放行后,
		// 屏障计数回到 parties 但等待队列是空的——"可复用"体现在状态归位, 不是留在原地等人
		assertEquals(0, barrier.getNumberWaiting(), "放行后没有线程停在 await 上");
		assertFalse(barrier.isBroken(), "正常走完的复用不会把屏障弄成 broken");
	}

	@Test
	@DisplayName("损坏传染: 等待中一个worker被中断, 其余等待者立刻收到BrokenBarrierException, 屏障保持broken直到reset")
	void brokenBarrierPropagatesToAllWaiters() throws Exception {
		// 真实场景：多方协同下载/并行准备物料，一方线程被取消，其余方不能继续干等——
		// CyclicBarrier 的失效保护就是把"有人没到且已无望凑齐"广播给所有等待者
		int parties = 3; // 故意只来 2 个: 第 3 方始终缺席(模拟故障节点)
		CyclicBarrier barrier = new CyclicBarrier(parties);
		AtomicReference<Throwable> victimCaught = new AtomicReference<>();
		AtomicReference<Throwable> bystanderCaught = new AtomicReference<>();

		Thread victim = new Thread(() -> awaitQuietly(barrier, victimCaught), "interrupted-at-barrier");
		Thread bystander = new Thread(() -> awaitQuietly(barrier, bystanderCaught), "waiting-bystander");
		victim.setDaemon(true);
		bystander.setDaemon(true);
		victim.start();
		bystander.start();

		TimeUnit.MILLISECONDS.sleep(200); // 确认两个都已进入等待
		assertEquals(2, barrier.getNumberWaiting(), "两个线程都应停在 await 上");

		victim.interrupt(); // 一方被取消
		victim.join(2_000);
		bystander.join(2_000);

		assertTrue(victimCaught.get() instanceof InterruptedException, "被中断方拿到 InterruptedException");
		assertTrue(bystanderCaught.get() instanceof BrokenBarrierException,
				"没被中断的等待者同样被放行, 但拿到的是 BrokenBarrierException——损坏会传染");
		assertTrue(barrier.isBroken(), "屏障保持 broken, 直到显式 reset");

		// broken 之后再来 await 不会排队等待, 而是立即抛——对生产意味着"本轮已废, 快速退出"
		assertThrows(BrokenBarrierException.class, barrier::await);
	}

	@Test
	@DisplayName("await超时同样破屏障: 到点没等齐抛TimeoutException, 不带超时的同伴被BrokenBarrierException放行")
	void awaitTimeoutBreaksBarrierAndReleasesCompanions() throws Exception {
		// 真实场景：四方约定汇合, 两方同伴到场干等, 本测试的主线程作为第三到场者也卡在汇合点上,
		// 第四方始终缺席; 主线程给自己 200ms 预算。
		// javadoc 明确：超时方抛 TimeoutException 的同时把屏障置为 broken,
		// 否则无限期等待的同伴就要永远阻塞下去——超时顺带破屏障是防止无限等待的失效保护
		int parties = 4; // 三个到场(含主线程)凑不满 4, 主线程才会真的走到超时分支
		CyclicBarrier barrier = new CyclicBarrier(parties);
		AtomicReference<Throwable> infiniteSideCaught = new AtomicReference<>();
		AtomicReference<Throwable> secondWaiterCaught = new AtomicReference<>();

		Thread infinite = new Thread(() -> awaitQuietly(barrier, infiniteSideCaught), "infinite-waiter");
		Thread secondWaiter = new Thread(() -> awaitQuietly(barrier, secondWaiterCaught), "plain-waiter");
		infinite.setDaemon(true);
		secondWaiter.setDaemon(true);
		infinite.start();
		secondWaiter.start();

		TimeUnit.MILLISECONDS.sleep(200); // 确认两个同伴都已进入等待(凑不满 3)
		assertEquals(2, barrier.getNumberWaiting(), "超时前应已有两个线程停在 await 上");

		long start = System.nanoTime();
		AtomicReference<Throwable> timeoutSideCaught = new AtomicReference<>();
		try {
			int arrivalIndex = barrier.await(200, TimeUnit.MILLISECONDS); // 第三个同伴不来
			fail("同伴始终没来, await 不该正常放行, 实际返回名次 " + arrivalIndex);
		} catch (TimeoutException expected) {
			timeoutSideCaught.set(expected); // 超时信号在这: 到点没集齐
		}
		long waitedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
		assertTrue(waitedMs >= 190, "await 应真实等满预算, 实测 " + waitedMs + "ms");

		infinite.join(2_000);
		secondWaiter.join(2_000);
		assertTrue(timeoutSideCaught.get() instanceof TimeoutException);
		assertTrue(infiniteSideCaught.get() instanceof BrokenBarrierException,
				"超时把屏障弄 broken 后, 无限期等待的同伴被异常放行——这正是防止无限等待的失效保护");
		assertTrue(secondWaiterCaught.get() instanceof BrokenBarrierException, "不带超时的同伴同样被叫醒");
		assertTrue(barrier.isBroken());
	}

	@Test
	@DisplayName("reset语义: 把等待者全部踢醒抛BrokenBarrierException, 屏障回到出厂状态且之后可正常再用")
	void resetWakesWaitersAndRestoresBarrier() throws Exception {
		// 真实场景：调度器发现这一批 worker 里有节点已经死了、凑不齐了,
		// 主动 reset 解散本轮等待, 下一批任务用同一个屏障重新开局
		int parties = 3; // 约定 3 方, 实际只来 2 个——凑不齐才轮到调度器出手 reset
		CyclicBarrier barrier = new CyclicBarrier(parties);
		AtomicReference<Throwable> waiterA = new AtomicReference<>();
		AtomicReference<Throwable> waiterB = new AtomicReference<>();

		Thread a = new Thread(() -> awaitQuietly(barrier, waiterA), "reset-victim-a");
		Thread b = new Thread(() -> awaitQuietly(barrier, waiterB), "reset-victim-b");
		a.setDaemon(true);
		b.setDaemon(true);
		a.start();
		b.start();

		TimeUnit.MILLISECONDS.sleep(200);
		assertEquals(2, barrier.getNumberWaiting(), "reset 前两个线程都应在等");
		barrier.reset(); // 解散本轮: 等待者全部抛 BrokenBarrierException
		a.join(2_000);
		b.join(2_000);
		assertTrue(waiterA.get() instanceof BrokenBarrierException, "reset 会让等待者收到 BrokenBarrierException");
		assertTrue(waiterB.get() instanceof BrokenBarrierException);
		assertEquals(0, barrier.getNumberWaiting(), "等待队列已清空");
		assertFalse(barrier.isBroken(), "reset 同时清除了 broken 标记, 屏障回到出厂状态");

		// 复位后的屏障可以照常开新一轮: 凑满 parties 个新线程到齐, 正常放行不抛异常
		CountDownLatch roundTwo = new CountDownLatch(parties);
		AtomicReference<Throwable> roundTwoFailure = new AtomicReference<>();
		for (int i = 0; i < parties; i++) {
			Thread worker = new Thread(() -> {
				try {
					int arrivalIndex = barrier.await(3, TimeUnit.SECONDS);
					// 新一轮重新数到达倒数序号: 第一个到拿 parties-1, 最后一个到拿 0
					assertTrue(arrivalIndex >= 0 && arrivalIndex < parties,
							"名次应在 0~parties-1, 实际 " + arrivalIndex);
				} catch (InterruptedException | BrokenBarrierException | TimeoutException e) {
					roundTwoFailure.set(e); // 新一轮正常汇合不该有任何异常
				} finally {
					roundTwo.countDown();
				}
			}, "round2-worker-" + i);
			worker.setDaemon(true);
			worker.start();
		}
		assertTrue(roundTwo.await(5, TimeUnit.SECONDS), "reset 后新一轮线程应能正常汇合放行");
		assertNull(roundTwoFailure.get(), "reset 后复用不应残留任何异常");
	}

	@Test
	@DisplayName("选型对比: CountDownLatch一次性 vs CyclicBarrier放行后自动重置——多轮集齐放行谁不用新建")
	void cyclicBarrierVersusCountDownLatchReusability() throws Exception {
		// 这轮只对比"用完能否复用", 语义以 javadoc 为准:
		// CountDownLatch 归零后闸门永久敞开(没有 reset); CyclicBarrier 放行后计数自动回满
		CountDownLatch latch = new CountDownLatch(1);
		latch.countDown();
		assertTrue(latch.await(10, TimeUnit.MILLISECONDS), "第 1 轮放行");
		assertTrue(latch.await(10, TimeUnit.MILLISECONDS), "第 2 轮也能过——但过的原因是闸门根本没关过, 不是复用");
		assertEquals(0, latch.getCount());

		// 多轮"等 N 个线程都就绪"用同一个 latch 表达不了: 归零之后 countDown 全部作废,
		// 第 2 轮的等待者会立即放行、根本没有等待效果, 所以每轮必须 new 一个。
		// CyclicBarrier 相反: parties=1 时一个线程到齐即放行, 专看"自动重置"——
		// 同一实例连着 await 两次都各自真实汇合(名次都从 0 数起), 无需新建
		CyclicBarrier barrier = new CyclicBarrier(1);
		assertEquals(0, barrier.await(1, TimeUnit.SECONDS), "第 1 轮到齐放行, 返回到达倒数序号 0");
		assertEquals(0, barrier.getNumberWaiting(), "放行后计数自动重置, 没有等待者残留");
		assertEquals(0, barrier.await(1, TimeUnit.SECONDS), "同一实例直接开第 2 轮, 无需新建");
	}

	/** 把 await 的两种受检异常统一收进 AtomicReference, 供断言分辨谁拿到了哪种信号。 */
	private static void awaitQuietly(CyclicBarrier barrier, AtomicReference<Throwable> sink) {
		try {
			barrier.await();
		} catch (InterruptedException | BrokenBarrierException e) {
			sink.set(e);
		}
	}

}
