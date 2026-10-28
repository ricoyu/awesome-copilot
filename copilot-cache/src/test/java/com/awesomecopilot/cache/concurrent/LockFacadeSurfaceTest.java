package com.awesomecopilot.cache.concurrent;

import com.awesomecopilot.cache.JedisUtils;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 锁续期的类归属守卫: renew 是锁的内部机制, 不应该出现在 JedisUtils 门面上。
 * <p>
 * 门面的准入标准是"业务代码会直接调用"; 看门狗与包内回归测试的调用不构成暴露理由。
 * 本测试先于重构编写(RED), 防止将来有人为了测试方便再把内部能力加回门面。
 * <p>
 * Copyright: (C), 2026-10-28
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class LockFacadeSurfaceTest {

	/**
	 * JedisUtils 的所有 public static 方法里不得有名为 renewLock 的方法。
	 * 若将来确有需要对业务开放"自定义 requestId 续期", 应作为 Lock 抽象的能力设计
	 * (如 Lock.extendLease()), 而不是让 key/value 参数对级别的底层续期出现在缓存门面上。
	 */
	@Test
	public void testFacadeDoesNotExposeRenewLock() {
		List<String> publics = Arrays.stream(JedisUtils.class.getMethods())
				.filter(m -> Modifier.isStatic(m.getModifiers()))
				.map(Method::getName)
				.filter(n -> n.equals("renewLock"))
				.toList();
		assertTrue(publics.isEmpty(),
				"renewLock 是锁内部机制, 不应作为 JedisUtils 的 public 方法出现在门面, IDE 会把它推给所有用户");
	}

	/**
	 * 续期执行体必须是 concurrent 包内不可导出的实现:
	 * LockRenewer 类本身 package-private, 业务侧即便 import 了 cache 包也拿不到它。
	 */
	@Test
	public void testRenewerStaysPackagePrivate() throws Exception {
		Class<?> renewer = Class.forName("com.awesomecopilot.cache.concurrent.LockRenewer");
		assertFalse(Modifier.isPublic(renewer.getModifiers()),
				"LockRenewer 应保持 package-private, 只供本包的看门狗与回归测试使用");
	}
}
