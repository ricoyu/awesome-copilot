package com.awesomecopilot.common.lang.concurrent;

import com.alibaba.ttl.threadpool.TtlExecutors;
import com.awesomecopilot.common.lang.exception.AsyncExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 基于JDK1.8 的并发工具类
 * <p>
 * 合理的最佳线程数估算公式:
 * 最佳线程数目 = ((线程等待时间 + 线程CPU时间) / 线程CPU时间 ) * CPU数目
 * 即
 * 最佳线程数目 = (线程等待时间 / 线程CPU时间 + 1) * CPU数目
 * <p>
 * Copyright: Copyright (c) 2019-05-27 13:27
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 * @on
 */
public final class Concurrent {

	private static final Logger log = LoggerFactory.getLogger(Concurrent.class);

	/**
	 * The number of CPUs
	 */
	private static final int NCPUS = Runtime.getRuntime().availableProcessors();

	private static final ThreadFactory defaultThreadFactory = new CopilotThreadFactory();

	/**
	 * IO 密集型线程池, 比如执行多个数据库查询操作 <p/>
	 * 用TtlExecutors包装ExecutorService是为了在线程池中执行时也能获取到其他线程中设置的ThreadLocal变量
	 *
	 * @on
	 */
	private static final ExecutorService IO_POOL = TtlExecutors.getTtlExecutorService(ioConcentratedFixedThreadPool());

	/**
	 * 虚拟线程通道, 每个任务一条虚拟线程。<p/>
	 * 不接管默认路径, 只有调用方显式用 submitVirtual / executeVirtual 才会走到这里, 老的
	 * submit / execute 仍旧落在 IO_POOL 上。<p/>
	 * 适用: 一次要扇出很多任务且任务大部分时间在等下游(DB/RPC/MQ), 例如并行拉几十路数据。
	 * 不适用: CPU 密集任务(没有等待可让, 换过去只是多几千条虚拟线程排队等 CPU),
	 * 以及下游本身有余量却需要限流保护的场景 —— 这个通道没有队列上限, 提交多快就派发多快,
	 * 拿不到 IO_POOL 那种"队列 2600 满了抛 RejectedExecutionException"的背压信号,
	 * 需要限流请调用方自己套 Semaphore, 或者继续用 IO_POOL。<p/>
	 * 上下文传递不用另外包装: TransmittableThreadLocal 本身是 InheritableThreadLocal 的子类,
	 * 每条任务都新建虚拟线程, 新建那一刻就取到提交线程当时的值(等同提交时刻快照, 提交后父线程改值
	 * 不影响已提交任务), 所以这里不必像 IO_POOL 那样再套一层 TtlExecutors —— 池线程是复用的,
	 * 创建时刻可能早于赋值时刻, 才需要包装。该结论由 ConcurrentVirtualChannelTest 实测确认。
	 */
	private static final ExecutorService IO_VIRTUAL_POOL = Executors.newThreadPerTaskExecutor(
			Thread.ofVirtual().name("copilot-vt-", 0).factory());

	/**
	 * 负责执行延迟任务
	 */
	private static ScheduledThreadPoolExecutor DELAY_POOL = new ScheduledThreadPoolExecutor(NCPUS + 1);

	/**
	 * 这个ThreadLocal放的是CompletableFuture对象, 这是在主线程里调用的,
	 * 不需要用阿里的TransmittableThreadLocal
	 */
	private static final ThreadLocal<Set<CompletableFuture<?>>> COMPLETABLE_FUTURE_THREAD_LOCAL = new ThreadLocal<>();

	public static final String CURRENT_THREAD = "currentThread";

	public static final String PAGEHOLDER_MAP = "pageHolderMap";
	/**
	 * CPU 内核数 + 1个线程, 适合CPU密集型应用<p/>
	 * 任务队列大小为2600, 线程池已经预热
	 *
	 * @return ExecutorService
	 * @on
	 */
	public static ExecutorService ncoreFixedThreadPool() {
		ThreadPoolExecutor threadPoolExecutor = new ThreadPoolExecutor(NCPUS + 1, NCPUS + 1,
				0L, TimeUnit.MILLISECONDS,
				new LinkedBlockingQueue<Runnable>(2600),
				defaultThreadFactory);
		threadPoolExecutor.prestartAllCoreThreads();
		return threadPoolExecutor;
	}

	/**
	 * 2 * CPU 内核数 + 1个线程, 适合IO密集型应用
	 * <p/>
	 * 任务队列大小为2600, 线程池已经预热
	 *
	 * @return ExecutorService
	 */
	public static ExecutorService ioConcentratedFixedThreadPool() {
		//P2-2: 修复前队列用无参 LinkedBlockingQueue(容量 Integer.MAX_VALUE), maximumPoolSize
		//永不生效、拒绝策略永不触发, 下游变慢时任务无限积压直到内存耗尽。
		//现在与框架内其它池一致: 队列上限 2600, 满了走 AbortWithReportPolicy 留现场并抛
		//RejectedExecutionException, 让调用方拿到背压信号而不是等死。
		ThreadPoolExecutor threadPoolExecutor = new ThreadPoolExecutor(2 * NCPUS + 1, 2 * NCPUS + 1,
				0L, TimeUnit.MILLISECONDS,
				new LinkedBlockingQueue<Runnable>(2600),
				defaultThreadFactory,
				new AbortWithReportPolicy());
		threadPoolExecutor.prestartAllCoreThreads();
		return threadPoolExecutor;
	}

	/**
	 * 提交一个异步任务并执行
	 *
	 * @param <T>
	 * @param supplier
	 * @return FutureResult<T>
	 */
	public static <T> FutureResult<T> submit(Supplier<T> supplier) {
		CompletableFuture completableFuture = CompletableFuture.supplyAsync(supplier, IO_POOL);
		completableFuture = completableFuture.handle((result, e) -> {
			if (e != null) {
				log.error("任务执行失败", e);
				CompletableFuture<T> failedFuture = new CompletableFuture<>();
				failedFuture.completeExceptionally((Throwable) e); // 使用异常完成新的 CompletableFuture
				return failedFuture;
			} else {
				log.debug("任务执行成功");
			}
			return CompletableFuture.completedFuture(result);// 返回一个正常完成的 CompletableFuture, 因为是 runAsync，所以返回 null
		});
		addCompleteFuture(completableFuture);
		return new FutureResult<>(completableFuture);
	}

	/**
	 * 提交一个异步任务到虚拟线程通道并执行, 语义与 {@link #submit(Supplier)} 一致, 只是执行载体换成
	 * 每个任务一条虚拟线程
	 *
	 * @param <T>
	 * @param supplier
	 * @return FutureResult<T>
	 */
	public static <T> FutureResult<T> submitVirtual(Supplier<T> supplier) {
		CompletableFuture<T> completableFuture = CompletableFuture.supplyAsync(supplier, IO_VIRTUAL_POOL);
		// 与 IO_POOL 路径一样把 future 记进调用方线程的收集器, 否则 await() 以为没事可做就返回了
		addCompleteFuture(completableFuture);
		return new FutureResult<>(completableFuture);
	}

	/**
	 * 提交一个异步任务到虚拟线程通道并执行, 语义与 {@link #execute(Runnable)} 一致
	 *
	 * @param task
	 */
	public static void executeVirtual(Runnable task) {
		CompletableFuture<Void> completableFuture = CompletableFuture.runAsync(task, IO_VIRTUAL_POOL);
		addCompleteFuture(completableFuture);
	}

	/**
	 * 提交一个异步任务并执行
	 *
	 * @param task
	 * @return FutureResult<T>
	 */
	public static void execute(Runnable task) {
		CompletableFuture completableFuture = CompletableFuture.runAsync(task, IO_POOL);
		completableFuture = completableFuture.handle((result, e) -> {
			if (e != null) {
				log.error("任务执行失败", e);
				CompletableFuture<Void> failedFuture = new CompletableFuture<>();
				failedFuture.completeExceptionally((Throwable) e); // 使用异常完成新的 CompletableFuture
				return failedFuture;
			} else {
				log.debug("任务执行成功");
				return CompletableFuture.completedFuture(null); // 返回一个正常完成的 CompletableFuture, 因为是 runAsync，所以返回 null
			}
		});
		addCompleteFuture(completableFuture);
	}

	/**
	 * 提交一个异步任务并执行
	 *
	 * @param task
	 * @param consumer task执行成功后的回调函数, 参数传的是null
	 * @return FutureResult<T>
	 */
	public static void execute(Runnable task, Consumer consumer) {
		CompletableFuture completableFuture = CompletableFuture.runAsync(task, IO_POOL);
		completableFuture = completableFuture.handle((result, e) -> {
			if (e != null) {
				log.error("任务执行失败", e);
				CompletableFuture<Void> failedFuture = new CompletableFuture<>();
				failedFuture.completeExceptionally((Throwable) e); // 使用异常完成新的 CompletableFuture
				return failedFuture;
			} else {
				log.debug("任务执行成功");
				try {
					consumer.accept(null);
				} catch (Exception e1) {
					log.error("", e1);
				}
				return CompletableFuture.completedFuture(null); // 返回一个正常完成的 CompletableFuture, 因为是 runAsync，所以返回 null
			}
		});
		addCompleteFuture(completableFuture);
	}

	/**
	 * 等待所有submit的任务执行完毕
	 * <p/>
	 * 不管任务是否都成功执行, COMPLETABLE_FUTURE_THREAD_LOCAL都会被清理
	 *
	 * @throws CompletionException
	 */
	@SuppressWarnings("rawtypes")
	public static void await() {
		Set<CompletableFuture<?>> set = COMPLETABLE_FUTURE_THREAD_LOCAL.get();
		if (set == null || set.isEmpty()) {
			log.debug("没有任务需要等待执行, 无需等待");
			return;
		}
		try {
			int taskCount = set.size();
			log.debug("等待所有{}个任务执行完毕", taskCount);
			CompletableFuture[] completableFutures = set.toArray(new CompletableFuture[taskCount]);
			CompletableFuture.allOf(completableFutures).join();
		} finally {
			COMPLETABLE_FUTURE_THREAD_LOCAL.remove();
		}
	}

	/**
	 * 等待所有已提交的任务执行完毕, 超时则返回 false
	 * <p>
	 * 不管任务是否都成功执行或超时, COMPLETABLE_FUTURE_THREAD_LOCAL 都会被清理。
	 * 若等待过程中当前线程被中断, 返回 false 并恢复中断标记。
	 * </p>
	 *
	 * @param timeout 超时时长
	 * @param unit    时间单位
	 * @return true 全部完成; false 超时未完成或等待被中断
	 * @throws AsyncExecutionException 当某个 future 以异常方式完成时
	 */
	public static boolean await(long timeout, TimeUnit unit) {
		Set<CompletableFuture<?>> set = COMPLETABLE_FUTURE_THREAD_LOCAL.get();
		if (set == null || set.isEmpty()) {
			log.debug("没有任务需要等待执行, 无需等待");
			return true;
		}
		try {
			int taskCount = set.size();
			log.debug("等待所有{}个任务执行完毕, 超时时间: {} {}", taskCount, timeout, unit);
			CompletableFuture<?>[] futures = set.toArray(new CompletableFuture[taskCount]);
			CompletableFuture.allOf(futures).get(timeout, unit);
			return true;
		} catch (TimeoutException e) {
			long unfinished = set.stream().filter(f -> !f.isDone()).count();
			log.error("等待任务超时({} {}), 共{}个任务, {}个未完成, 可能存在死锁, 请 jstack 排查",
					timeout, unit, set.size(), unfinished);
			return false;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			log.error("等待任务被中断", e);
			return false;
		} catch (ExecutionException e) {
			log.error("等待任务异常", e);
			throw new AsyncExecutionException("等待任务异常", e);
		} finally {
			COMPLETABLE_FUTURE_THREAD_LOCAL.remove();
		}
	}

	/**
	 * 关闭线程池, 使得主程序可以退出
	 */
	public static void shutdown() {
		IO_POOL.shutdown();
		DELAY_POOL.shutdown();
	}

	private static void addCompleteFuture(CompletableFuture<?> completableFuture) {
		Set<CompletableFuture<?>> set = COMPLETABLE_FUTURE_THREAD_LOCAL.get();
		if (set == null) {
			set = new HashSet<>();
			COMPLETABLE_FUTURE_THREAD_LOCAL.set(set);
		}
		log.debug("提交第{}个任务", set.size() + 1);
		set.add(completableFuture);
	}

	public static void awaitTermination(ExecutorService executorService, long timeout, TimeUnit timeUnit) {
		Objects.requireNonNull(executorService);
		executorService.shutdown();
		try {
			executorService.awaitTermination(timeout, timeUnit);
		} catch (InterruptedException e) {
			log.error("", e);
			throw new RuntimeException(e);
		}
	}

	/**
	 * 延迟指定时间执行一次(注意: 是执行一次)
	 *
	 * @param task
	 * @param delay
	 * @param timeUnit
	 */
	public static void schedule(Runnable task, long delay, TimeUnit timeUnit) {
		DELAY_POOL.schedule(task, delay, timeUnit);
	}

}
