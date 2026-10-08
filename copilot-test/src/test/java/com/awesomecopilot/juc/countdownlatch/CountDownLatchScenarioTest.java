package com.awesomecopilot.juc.countdownlatch;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CountDownLatch 生产场景用例。
 *
 * 机制一句话：构造时给一个正整数 N，每次 countDown() 让计数减 1，
 * 减到 0 的瞬间所有阻塞在 await() 上的线程被唤醒，之后闸门永远敞开。
 * 底层是 AQS 共享模式 + CAS 递减，没有"重置"概念。
 *
 * 生产上最常见的三个岗位：
 * 1. 并行多下游聚合——facade 接口同时发起 N 个 RPC，等它们全部返回再组装响应；
 * 2. 批量任务收齐再统计——线程池提交 M 个任务，等全部落地后做汇总/校验；
 * 3. 优雅停机——收到停止信号后等在途请求处理完，再关闭端口和线程池。
 *
 * 两条必须知道的边界（后面的用例逐条验证）：
 * - 一次性：触发之后不能重置重用，下一轮还要"集齐再放行"请换 CyclicBarrier 或 Phaser；
 * - await(timeout) 返回 false 只表示"到点没等齐"，不表示出错，调用方必须准备降级方案，
 *   否则慢下游会把主流程的等待预算耗光。
 */
class CountDownLatchScenarioTest {

	@Test
	@DisplayName("并行聚合: 300ms 内回齐几个就返回几个, 慢下游超时后取消, 不拖住 facade 主线程")
	void parallelAggregateReturnsPartialResultOnTimeout() throws Exception {
		// 模拟 facade 接口并行调 3 个下游：等齐计数 3，结果按服务名写入共享 Map
		CountDownLatch allReturned = new CountDownLatch(3);
		Map<String, String> results = new ConcurrentHashMap<>();

		// 两个正常下游：20ms / 50ms 返回，远在 300ms 等待预算内
		Thread userSvc = downstreamWorker("user-service", 20, allReturned, results, "张三");
		Thread orderSvc = downstreamWorker("order-service", 50, allReturned, results, "3笔订单");
		// 故障下游：5 秒才回——真实生产里对应下游超时、GC 停顿或网络抖动
		Thread riskSvc = downstreamWorker("risk-service", 5_000, allReturned, results, "风控通过");

		userSvc.start();
		orderSvc.start();
		riskSvc.start();

		// 主线程只等 300ms：先返回 false 说明"没等齐"，这正是超时降级的信号
		boolean allArrived = allReturned.await(300, TimeUnit.MILLISECONDS);
		assertFalse(allArrived, "风控下游 5s 才回, 300ms 预算内 await 必须返回 false");

		// 降级的正确姿势：已到结果照常返回，未到字段本轮剔除，而不是整单失败
		assertEquals("张三", results.get("user-service"), "快下游结果应已就位");
		assertEquals("3笔订单", results.get("order-service"));
		assertNull(results.get("risk-service"), "慢下游还没返回, 本轮响应里就没有它的字段");

		// 超时不等于放任慢线程继续白占资源：生产里对应取消 RPC / 中断 worker
		riskSvc.interrupt();
		riskSvc.join(2_000);
		assertFalse(riskSvc.isAlive(), "中断后 worker 应已退出");
		// worker 的 finally 里 countDown 了, 计数照样归零, 不会有线程残留在 await 上
		assertTrue(allReturned.await(500, TimeUnit.MILLISECONDS), "取消后计数也应减到 0");
	}

	@Test
	@DisplayName("批量任务: 线程池提交200个任务, await为true才代表全部执行完, 再读汇总计数")
	void batchTasksCountDownPerTaskThenAggregate() throws Exception {
		// 真实场景：夜间对账、批量导出——任务把结果直接写共享容器，不需要逐个拿 Future
		int taskCount = 200;
		CountDownLatch allDone = new CountDownLatch(taskCount);
		AtomicInteger persisted = new AtomicInteger();

		ExecutorService pool = Executors.newFixedThreadPool(4);
		try {
			for (int i = 0; i < taskCount; i++) {
				pool.submit(() -> {
					try {
						persisted.incrementAndGet(); // 模拟落库/写文件等实际工作
					} finally {
						// 铁律: countDown 放 finally——任务抛异常也要把计数减掉,
						// 否则主线程 await 永远等不齐那一个
						allDone.countDown();
					}
				});
			}

			// await() 返回 true 才有资格读汇总值；用 sleep 估算"大概跑完了"再去读结果，是错的写法
			assertTrue(allDone.await(5, TimeUnit.SECONDS), "200 个任务应在预算内全部完成");
			assertEquals(taskCount, persisted.get(), "计数归零说明每个任务都执行过了");
		} finally {
			pool.shutdown();
			assertTrue(pool.awaitTermination(2, TimeUnit.SECONDS));
		}
	}

	@Test
	@DisplayName("起跑闸门: N个压测线程先就位, countDown一下全部同时起步——预热与发令枪模式")
	void readyGateLaunchesAllWorkersSimultaneously() throws Exception {
		// 真实场景：压测/JMH 式基准——先把线程都拉到起跑线，再同一瞬间放行，
		// 否则线程是陆续创建的，测出来的吞吐混入了启动间隔
		int workerCount = 8;
		CountDownLatch gate = new CountDownLatch(1);              // 发令枪：只有一发
		CountDownLatch ready = new CountDownLatch(workerCount);   // 反向计数：汇报"各就位"
		CountDownLatch finished = new CountDownLatch(workerCount);
		AtomicInteger startedWork = new AtomicInteger();

		for (int i = 0; i < workerCount; i++) {
			Thread worker = new Thread(() -> {
				ready.countDown();          // 我到位了, 阻塞等发令
				try {
					gate.await();           // 8 个线程全部停在这一行
					startedWork.incrementAndGet(); // 枪响才开工
					TimeUnit.MILLISECONDS.sleep(20); // 模拟一小段被测工作
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				} finally {
					finished.countDown();
				}
			}, "gated-worker-" + i);
			worker.setDaemon(true);
			worker.start();
		}

		// 先等所有人就位——这一步保证下面的断言不是碰运气
		assertTrue(ready.await(2, TimeUnit.SECONDS), "8 个线程应很快到达起跑线");
		assertEquals(0, startedWork.get(), "闸门未开, 没有任何线程应该已经开工");
		assertEquals(1, gate.getCount(), "发令枪还没响");

		gate.countDown(); // 枪响: await 上的 8 个线程同时被唤醒
		assertTrue(finished.await(5, TimeUnit.SECONDS), "放行后全部任务应完成");
		assertEquals(workerCount, startedWork.get());
	}

	@Test
	@DisplayName("异常路径也必须countDown: 忘放finally会导致await只返回false, 不加超时就是永久阻塞")
	void countDownMustHappenEvenWhenTaskThrows() throws Exception {
		// —— 正确写法: try/finally, 任务成功还是抛异常, 计数都能减到 0
		CountDownLatch good = new CountDownLatch(1);
		Thread goodWorker = new Thread(() -> {
			try {
				throw new IllegalStateException("下游返回异常, 任务失败");
			} finally {
				good.countDown(); // 失败也要销账: 这条请求已有终态, 不该让主流程继续等
			}
		}, "good-worker");
		goodWorker.start();
		goodWorker.join(2_000);
		assertTrue(good.await(1, TimeUnit.SECONDS), "countDown 在 finally 里, 异常不影响归零");

		// —— 错误写法(生产事故原型): countDown 跟在会抛异常的调用后面, 永远执行不到。
		// await 带超时还能拿到 false 走降级; 裸 await() 会让业务线程永久阻塞在这里。
		CountDownLatch buggy = new CountDownLatch(1);
		Thread buggyWorker = new Thread(() -> {
			throw new IllegalStateException("先抛异常"); // countDown 在这行之后, 到不了
		}, "buggy-worker");
		buggyWorker.setDaemon(true);
		buggyWorker.start();
		buggyWorker.join(2_000);
		assertFalse(buggy.await(200, TimeUnit.MILLISECONDS), "少了一次 countDown, await 只能超时返回 false");
		assertEquals(1, buggy.getCount(), "计数停在 1, 闸门永远开不了");
	}

	@Test
	@DisplayName("等待方被中断: await抛InterruptedException且中断标记已被清除, 要继续传递须自行re-interrupt")
	void awaitInterruptClearsInterruptFlag() throws Exception {
		// 场景：主流程要紧急下线，把还阻塞在 await 上等下游的线程提前中断掉
		CountDownLatch neverOpens = new CountDownLatch(1); // 永远没人 countDown
		AtomicReference<Throwable> caught = new AtomicReference<>();
		AtomicBoolean interruptedInsideCatch = new AtomicBoolean(true);
		Thread waiter = new Thread(() -> {
			try {
				neverOpens.await(10, TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				caught.set(e);
				// JDK 约定: take()/poll()/await() 这类阻塞方法抛出 InterruptedException
				// 的同时已经清掉线程的中断标记, 此刻 isInterrupted() 是 false
				interruptedInsideCatch.set(Thread.currentThread().isInterrupted());
				// 要把"该停就停"的信号继续往上传, 必须自己重新置位
				Thread.currentThread().interrupt();
			}
		}, "interrupted-waiter");
		waiter.setDaemon(true);
		waiter.start();

		TimeUnit.MILLISECONDS.sleep(100); // 确认它确实阻塞在 await 上
		// 用带超时的 await(timeout) 阻塞时线程状态是 TIMED_WAITING(计时等待);
		// 裸 await() 才是 WAITING——这里被测线程用的是超时版
		assertEquals(Thread.State.TIMED_WAITING, waiter.getState(), "中断前应阻塞在带超时的 await 上");
		waiter.interrupt();
		waiter.join(2_000);

		assertTrue(caught.get() instanceof InterruptedException, "中断应让 await 立刻抛出 InterruptedException");
		assertFalse(interruptedInsideCatch.get(), "抛出时中断标记已被 JDK 清除——直接断言 true 必红");
	}

	@Test
	@DisplayName("一次性语义: 归零后await永远为true, 多余countDown被忽略, 想复用请换CyclicBarrier")
	void latchIsOneShotAndCannotBeReset() throws Exception {
		CountDownLatch latch = new CountDownLatch(2);
		latch.countDown();
		latch.countDown();

		// 归零是一次性的: 之后所有 await 立即放行, 哪怕再等 100 轮也一样
		assertTrue(latch.await(1, TimeUnit.SECONDS));
		for (int i = 0; i < 100; i++) {
			assertTrue(latch.await(10, TimeUnit.MILLISECONDS), "闸门已永久敞开");
		}
		assertEquals(0, latch.getCount());

		// 计数已经是 0 再 countDown() 不报错也不变负——API 直接忽略, 属于合法空操作
		latch.countDown();
		latch.countDown();
		assertEquals(0, latch.getCount());
		// 生产含义: 想在下一轮请求里再"集齐一次"不能拿同一个 latch 复用(没有 reset),
		// 要么每轮 new 一个新 CountDownLatch, 要么改用可循环的 CyclicBarrier/Phaser
	}

	@Test
	@DisplayName("优雅停机: 停机钩子等在途请求处理完再关端口, 带超时防止下线被慢请求无限阻塞")
	void gracefulShutdownWaitsForInflightRequests() throws Exception {
		// 场景：K8s/Spring 下线流程——先摘流量, 等最后一批在途请求走完, 再释放资源
		int inflight = 2;
		CountDownLatch drained = new CountDownLatch(inflight);
		AtomicBoolean responseWritten = new AtomicBoolean(false);
		AtomicBoolean portClosed = new AtomicBoolean(false);

		// 两个在途请求：一个快(100ms)一个慢(250ms), 模拟正在处理中的订单/报表
		for (int i = 0; i < inflight; i++) {
			long work = i == 0 ? 100 : 250;
			Thread request = new Thread(() -> {
				try {
					TimeUnit.MILLISECONDS.sleep(work);
					responseWritten.compareAndSet(false, true); // 模拟响应写回客户端
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				} finally {
					drained.countDown(); // 无论正常返回还是被打断, 这条请求都算走完
				}
			}, "inflight-" + i);
			request.setDaemon(true);
			request.start();
		}

		// 停机线程：最多给 2 秒排空, 超时就强关——不能让一个卡死的请求阻止整个 pod 下线
		long start = System.nanoTime();
		boolean emptyInTime = drained.await(2, TimeUnit.SECONDS);
		long waitedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

		assertTrue(emptyInTime, "2 个在途请求应在 2s 预算内排空");
		assertTrue(responseWritten.get(), "排空后才允许关端口, 此时最后一条响应已写出");
		assertTrue(waitedMs >= 200, "await 应真实等待到慢请求结束, 实测等待 " + waitedMs + "ms");

		portClosed.set(true); // 到这里才执行真正的关闭动作(关线程池/释放端口)
		assertTrue(portClosed.get());
	}

	/**
	 * 造一个"调用下游"的工作线程: 延迟 delayMs 后把结果写进 results,
	 * 无论成功、异常还是被取消, finally 里都 countDown——聚合计数只认"有终态", 不认成功。
	 */
	private static Thread downstreamWorker(String name, long delayMs, CountDownLatch allReturned,
			Map<String, String> results, String payload) {
		Thread worker = new Thread(() -> {
			try {
				TimeUnit.MILLISECONDS.sleep(delayMs); // 模拟网络/下游耗时
				results.put(name, payload);           // 只有成功返回才写入结果
			} catch (InterruptedException e) {
				// 聚合侧超时降级后取消了这次调用: 本轮响应没有该字段, 属预期分支
				Thread.currentThread().interrupt();
			} finally {
				allReturned.countDown(); // 销账: 这条请求有终态了
			}
		}, "rpc-" + name);
		worker.setDaemon(true); // 守护线程: 测试收尾时残留在途调用不阻止 JVM 退出
		return worker;
	}

}
