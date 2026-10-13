package com.awesomecopilot.common.lang.utils;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * IOUtils.readCommandLine 在 stdin 读到末尾(EOF)与退出关键字时的行为测试。
 * <p/>
 * 固定三条契约:
 * <ol>
 * <li>readLine 返回 null(输入流读完)时循环结束、方法正常返回且不抛异常——修复前
 * null 既不满足 quit/exit 判定也未被拦截, consumer 每轮收到 null, 管道/重定向输入
 * (以及用户按 Ctrl+Z/Ctrl+D)场景 CPU 满转死循环;</li>
 * <li>结束路径(EOF 或 exit/quit)不关闭底层标准输入流——修复前 try-with-resources
 * 退出时 close 传染 System.in, 同 JVM 后续标准输入读取报废(本文件 readUserInputOnce
 * 的注释自己记录过这条教训);</li>
 * <li>exit/quit(忽略大小写)本身不交给 consumer。</li>
 * </ol>
 * <p>
 * 测试装置说明: 未修复代码在 EOF 上是忙循环且 interrupt 打不停, 直接喂纯 EOF 流会让
 * surefire fork 里的线程无限增长集合拖挂整个测试。runInThread 配套的保险流在读完数据后
 * 再返回 10000 次 EOF 即改抛 IOException——未修复代码在约万轮后被异常带出
 * (表现为 thrown 非 null / close 计数为 1, 用例失败留证据), 修复后代码第一次读到
 * null 就正常返回, 走不到保险阈值。exit/quit 两个用例不经过 EOF, 用普通流即可。
 * <p>
 * Copyright: Copyright (c) 2026-10-12
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class IOUtilsReadCommandLineTest {

	private InputStream originalIn;

	@BeforeEach
	public void saveStreams() {
		originalIn = System.in;
	}

	@AfterEach
	public void restoreStreams() {
		System.setIn(originalIn);
	}

	static class RunResult {
		final List<String> received;
		final Throwable thrown;
		final boolean finished;

		RunResult(List<String> received, Throwable thrown, boolean finished) {
			this.received = received;
			this.thrown = thrown;
			this.finished = finished;
		}
	}

	/**
	 * 在独立线程跑 readCommandLine(它会阻塞到 exit/EOF), 限时等待结束并回收结果。
	 */
	private RunResult runInThread(InputStream stdin, long joinMillis) throws InterruptedException {
		System.setIn(stdin);
		List<String> received = Collections.synchronizedList(new ArrayList<String>());
		AtomicReference<Throwable> thrown = new AtomicReference<>();
		Thread t = new Thread(() -> {
			try {
				IOUtils.readCommandLine(received::add);
			} catch (Throwable e) {
				thrown.set(e);
			}
		}, "read-command-line-test");
		t.start();
		t.join(joinMillis);
		boolean finished = !t.isAlive();
		if (!finished) {
			t.interrupt();
			t.join(2_000);
		}
		return new RunResult(received, thrown.get(), finished);
	}

	/** 数据读完后前 eofTolerance 次返回 EOF(-1), 再多一次就抛 IOException 的保险流 */
	private static InputStream eofGuardedStream(byte[] data, final int eofTolerance) {
		return new FilterInputStream(new ByteArrayInputStream(data)) {
			final AtomicInteger eofReads = new AtomicInteger();

			@Override
			public int read(byte[] b, int off, int len) throws IOException {
				int n = super.read(b, off, len);
				if (n == -1 && eofReads.incrementAndGet() > eofTolerance) {
					throw new IOException("eof-guard tripped to stop unfixed spin");
				}
				return n;
			}
		};
	}

	private static InputStream countingClose(InputStream delegate, AtomicInteger closeCount) {
		return new FilterInputStream(delegate) {
			@Override
			public void close() throws IOException {
				closeCount.incrementAndGet();
				super.close();
			}
		};
	}

	@Test
	public void testEofTerminatesLoopWithoutNullDelivered() throws Exception {
		byte[] data = "hello\n".getBytes(StandardCharsets.UTF_8);
		RunResult r = runInThread(eofGuardedStream(data, 10_000), 5_000);

		assertThat(r.finished).as("EOF 后 readCommandLine 必须正常返回").isTrue();
		// 修复前实测: 保险流异常带出, thrown=IORuntimeException, received 里混着约一万个 null
		assertThat(r.thrown).as("EOF 结束是正常路径, 不应抛异常").isNull();
		assertThat(r.received).containsExactly("hello");
	}

	@Test
	public void testExitKeywordStopsAndIsNotDelivered() throws Exception {
		byte[] data = "step1\nEXIT\nstep2\n".getBytes(StandardCharsets.UTF_8);
		RunResult r = runInThread(new ByteArrayInputStream(data), 5_000);

		assertThat(r.finished).isTrue();
		assertThat(r.thrown).isNull();
		assertThat(r.received).containsExactly("step1");
	}

	@Test
	public void testQuitKeywordStopsCaseInsensitive() throws Exception {
		byte[] data = "one\nQuit\ntwo\n".getBytes(StandardCharsets.UTF_8);
		RunResult r = runInThread(new ByteArrayInputStream(data), 5_000);

		assertThat(r.finished).isTrue();
		assertThat(r.thrown).isNull();
		assertThat(r.received).containsExactly("one");
	}

	@Test
	public void testStdinNotClosedAfterExit() throws Exception {
		byte[] data = "cmd\nexit\n".getBytes(StandardCharsets.UTF_8);
		AtomicInteger closeCount = new AtomicInteger();
		InputStream counting = countingClose(new ByteArrayInputStream(data), closeCount);

		RunResult r = runInThread(counting, 5_000);
		assertThat(r.received).containsExactly("cmd");
		// 修复前实测: closeCount==1 —— try-with-resources 退出时 close 了接手的流,
		// 换成真 System.in 时同 JVM 后续标准输入读取直接报废。
		// 契约观测点就是"没有 close 发生": 不能改用"exit 之后的字节还能从裸流读出"来断言,
		// BufferedReader 预读会把字节吸进自己的内部缓冲, 裸流层读不到属正常缓冲行为。
		assertThat(closeCount.get()).as("readCommandLine 不得关闭它接手的标准输入流").isZero();
	}

	@Test
	public void testStdinNotClosedAfterEof() throws Exception {
		byte[] data = "only\n".getBytes(StandardCharsets.UTF_8);
		AtomicInteger closeCount = new AtomicInteger();
		InputStream counting = countingClose(eofGuardedStream(data, 10_000), closeCount);

		RunResult r = runInThread(counting, 5_000);
		assertThat(r.finished).as("EOF 后必须正常返回").isTrue();
		assertThat(r.thrown).as("EOF 结束不应抛异常").isNull();
		assertThat(r.received).containsExactly("only");
		assertThat(closeCount.get()).as("EOF 结束路径同样不得关闭底层流").isZero();
	}
}
