package com.awesomecopilot.common.lang.concurrent;

import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static com.awesomecopilot.common.lang.concurrent.Policy.ABORT_WITH_REPORT;
import static java.util.concurrent.TimeUnit.SECONDS;

/**
 * 线程池工具类
 * <p>
 * Copyright: (C), 2021-07-10 11:45
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */

public final class CopilotExecutors {
	
	public static final int NCPUS = Runtime.getRuntime().availableProcessors();
	
	/**
	 * 核心线程数
	 */
	private int corePoolSize;
	
	/**
	 * 是否允许idle的核心线程超时, 超时的线程会被中断
	 */
	private boolean allowCoreThreadTimeout = false;
	
	/**
	 * 是否提前启动所有核心线程
	 */
	private boolean prestartAllCoreThreads = false;
	
	/**
	 * 线程池最大线程数, 默认CPU核心数的2倍
	 * 太大了可能会把应用压垮, 如果不够, 可以自行调高
	 */
	private Integer maximumPoolSize = NCPUS * 2;
	
	/**
	 * 给线程池起个名字
	 */
	private String poolName = "CopilotPool";
	
	/**
	 * idle 线程等待新任务的超时时间, 如果等了keepAliveTime还没有新任务到来, 线程中断
	 */
	private long keepAliveTime;
	
	private TimeUnit timeUnit = SECONDS;
	
	/**
	 * 阻塞队列长度, 提交的任务会在这里排队等待被执行
	 */
	private Integer queueSize = 100;
	
	/**
	 * 线程池饱和策略
	 */
	private Object rejectPolicy = ABORT_WITH_REPORT;

	/**
	 * 是否使用虚拟线程（JDK 21+），{@code true} 时 {@link #build()} 返回
	 * {@link Executors#newVirtualThreadPerTaskExecutor()} 风格的 ExecutorService。
	 * <p>
	 * 虚拟线程模式下，corePoolSize / maximumPoolSize / queueSize / keepAliveTime /
	 * allowCoreThreadTimeout / prestartAllCoreThreads / rejectPolicy 等平台线程相关
	 * 参数均不生效，仅 poolName 用于线程命名。
	 */
	private boolean useVirtualThreads = false;
	
	private CopilotExecutors(String poolName, int corePoolSize, boolean allowCoreThreadTimeOut) {
		this.poolName = poolName;
		this.corePoolSize = corePoolSize;
		this.allowCoreThreadTimeout = allowCoreThreadTimeOut;
	}
	
	/**
	 * 自动设置核心线程数为CPU核数+1 <br/>
	 * 不允许核心线程超时
	 *
	 * @return Executors
	 */
	public static CopilotExecutors of(String poolName) {
		return new CopilotExecutors(poolName, NCPUS + 1, false);
	}
	
	/**
	 * 设置核心线程池大小
	 * @param corePoolSize
	 * @return Executors
	 */
	public CopilotExecutors corePoolSize(int corePoolSize) {
		this.corePoolSize = corePoolSize;
		return this;
	}
	
	/**
	 * 核心线程是够可以超时
	 * @param allowCoreThreadTimeout
	 * @return
	 */
	public CopilotExecutors allowCoreThreadTimeout(boolean allowCoreThreadTimeout) {
		this.allowCoreThreadTimeout = allowCoreThreadTimeout;
		return this;
	}
	
	/**
	 * idle 线程等待新任务的超时时间, 如果等了keepAliveTime还没有新任务到来, 线程中断; 就是线程空闲的时间
	 *
	 * @param keepAliveTime
	 * @param timeUnit
	 * @return Executors
	 */
	public CopilotExecutors keepAliveTime(Integer keepAliveTime, TimeUnit timeUnit) {
		Objects.requireNonNull(keepAliveTime, "keepAliveTime cannot be null!");
		Objects.requireNonNull(timeUnit, "timeUnit cannot be null!");
		this.keepAliveTime = keepAliveTime.longValue();
		this.timeUnit = timeUnit;
		return this;
	}
	
	/**
	 * 线程池最大线程数, 默认CPU核心数的2倍
	 * 太大了可能会把应用压垮, 如果不够, 可以自行调高
	 *
	 * @param maximumPoolSize
	 * @return Executors
	 */
	public CopilotExecutors maxPoolSize(Integer maximumPoolSize) {
		//P2-34: 修复前不校验 null, 要到 build() 拆箱时才抛一句没有主语的 NPE——
		//犯错点(这里)与报错点(build)隔着整条链。在设置处立刻报。
		Objects.requireNonNull(maximumPoolSize, "maximumPoolSize cannot be null!");
		this.maximumPoolSize = maximumPoolSize;
		return this;
	}
	
	/**
	 * 将线程池最大线程数设为和核心线程数一样
	 * 使用CPU密集型任务, 有几个核心就开几个线程
	 * @return CopilotExecutors
	 */
	public CopilotExecutors maxPoolSizeToCorePoolSize() {
		this.maximumPoolSize = this.corePoolSize;
		return this;
	}
	
	/**
	 * 阻塞队列长度, 提交的任务会在这里排队等待被执行
	 *
	 * @param queueSize
	 * @return Executors
	 */
	public CopilotExecutors queueSize(Integer queueSize) {
		Objects.requireNonNull(queueSize, "queueSize cannot be null!");
		this.queueSize = queueSize;
		return this;
	}
	
	/**
	 * 是否提前启动所有核心线程
	 *
	 * @return Executors
	 */
	public CopilotExecutors prestartAllCoreThreads() {
		this.prestartAllCoreThreads = true;
		return this;
	}
	
	/**
	 * 设置默认的四种拒绝策略之一
	 *
	 * @param rejectPolicy
	 * @return Executors
	 */
	public CopilotExecutors rejectPolicy(Policy rejectPolicy) {
		Objects.requireNonNull(rejectPolicy, "rejectPolicy cannot be null!");
		this.rejectPolicy = rejectPolicy;
		return this;
	}
	
	/**
	 * 使用自定义的拒绝策略
	 *
	 * @param rejectPolicy
	 * @return Executors
	 */
	public CopilotExecutors rejectPolicy(RejectedExecutionHandler rejectPolicy) {
		Objects.requireNonNull(rejectPolicy, "rejectPolicy cannot be null!");
		this.rejectPolicy = rejectPolicy;
		return this;
	}
	
	/**
	 * 启用虚拟线程模式（JDK 21+），{@link #build()} 将返回一个虚拟线程 ExecutorService，
	 * 每个任务创建一个新的虚拟线程执行，适合大量短生命周期的 I/O 密集型任务。
	 * <p>
	 * 启用后，平台线程池相关参数（核心/最大线程数、队列长度、keepAlive 等）均不生效。
	 *
	 * @return CopilotExecutors
	 */
	public CopilotExecutors virtualThreads() {
		this.useVirtualThreads = true;
		return this;
	}

	public ExecutorService build() {
		if (useVirtualThreads) {
			ThreadFactory factory = Thread.ofVirtual().name(poolName + "-", 0).factory();
			return Executors.newThreadPerTaskExecutor(factory);
		}
		//P2-34: maxPoolSizeToCorePoolSize() 读调用当时的 corePoolSize, 链式顺序颠倒
		//(先调它再设 core)会让 core > max, 修复前到 ThreadPoolExecutor 构造器才抛一句
		//没有消息的 IllegalArgumentException。在入口处校验并说明两个值。
		if (maximumPoolSize != null && corePoolSize > maximumPoolSize) {
			throw new IllegalArgumentException(
					"corePoolSize(" + corePoolSize + ") cannot be greater than maximumPoolSize("
							+ maximumPoolSize + "), pool: " + poolName);
		}
		RejectedExecutionHandler handler = null;
		
		if (rejectPolicy instanceof RejectedExecutionHandler) {
			handler = (RejectedExecutionHandler) rejectPolicy;
		} else {
			Policy policy = (Policy) rejectPolicy;
			switch (policy) {
				case CALLER_RUNS:
					handler = new ThreadPoolExecutor.CallerRunsPolicy();
					break;
				case ABORT:
					handler = new ThreadPoolExecutor.AbortPolicy();
					break;
				case ABORT_WITH_REPORT:
					handler = new AbortWithReportPolicy();
					break;
				case DISCARD:
					handler = new ThreadPoolExecutor.DiscardPolicy();
					break;
				case DISCARD_OLDEST:
					handler = new ThreadPoolExecutor.DiscardOldestPolicy();
					break;
			}
		}
		ThreadPoolExecutor executor = new ThreadPoolExecutor(corePoolSize,
				maximumPoolSize,
				keepAliveTime, timeUnit,
				new ArrayBlockingQueue<>(queueSize),
				new CopilotThreadFactory(poolName),
				handler);
		executor.allowCoreThreadTimeOut(allowCoreThreadTimeout);
		
		if (prestartAllCoreThreads) {
			executor.prestartAllCoreThreads();
		}
		
		return executor;
	}
	
}
