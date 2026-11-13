package com.awesomecopilot.concurrent.thread;

import org.junit.jupiter.api.Assertions;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;

/**
 * <p>
 * Copyright: (C), 2020-11-27 15:21
 * <p>
 * <p>
 * Company: Information & Data Security Solutions Co., Ltd.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class DaemonThreadTest {
	
	@Test
	public void whenSetDaemonWhileRunning_thenIllegalThreadStateException() {
		assertThrows(IllegalThreadStateException.class, () -> {
			Thread daemonThread = new Thread();
			daemonThread.start();
			daemonThread.setDaemon(true);
		});
	}
	
	@Test
	public void whenCallIsDaemon_thenCorrect() {
		Thread daemonThread = new Thread();
		Thread userThread = new Thread();
		daemonThread.setDaemon(true);
		daemonThread.start();
		userThread.start();
		
		Assertions.assertTrue(daemonThread.isDaemon());
		Assertions.assertFalse(userThread.isDaemon());
	}
}
