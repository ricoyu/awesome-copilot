package com.awesomecopilot.cache.concurrent;

import com.awesomecopilot.cache.JedisUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 锁续期执行体: 仅当锁 key 的 value 等于 requestId 时刷新过期时间(不给已易主的锁续期).
 * <p>
 * 返回可区分的三态, 是看门狗停止续期判断的依据:
 * 1=续期成功; -1=key 已不存在(锁已过期); 0=key 被别的客户端持有(已易主).
 * <p>
 * 设计归属: 续期是锁的内部机制, 由本包的 WatchDog 使用, 不放到 JedisUtils 门面上——
 * 门面对业务只开放 lock()/unlock() 手工对与 blockingLock()/nonBlockingLock() 锁对象,
 * 业务不应自行对锁续期(租期管理是看门狗的职责). 守卫测试见 LockFacadeSurfaceTest.
 * <p>
 * Copyright: (C), 2026/10/28
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
final class LockRenewer {

	private static final Logger log = LoggerFactory.getLogger(LockRenewer.class);

	private static final String SCRIPT_NAME = "renew.lua";
	private static final String SCRIPT_PATH = "/lua-scripts/" + SCRIPT_NAME;

	/** 脚本 SHA 缓存; Redis 端脚本缓存失效(SCRIPT FLUSH/重启/主从切换)时清掉重新加载 */
	private static final ConcurrentHashMap<String, String> shaCache = new ConcurrentHashMap<>();

	private LockRenewer() {
	}

	/**
	 * @param key          锁
	 * @param requestId    加锁时写入的值
	 * @param leaseSeconds 新的过期时间(秒), 换算后必须 &gt;= 1
	 * @return 1=续期成功; -1=key 已不存在; 0=已易主
	 */
	static int renew(String key, String requestId, long leaseSeconds) {
		Objects.requireNonNull(key);
		Objects.requireNonNull(requestId);
		if (leaseSeconds < 1) {
			throw new IllegalArgumentException("续期时间换算成秒后必须 >= 1, 实际: " + leaseSeconds);
		}
		String sha = loadSha(key);
		try {
			return asInt(JedisUtils.evalsha(sha, 1, key, requestId, leaseSeconds));
		} catch (RuntimeException e) {
			if (!JedisUtils.isNoScript(e)) {
				throw e;
			}
			// Redis 端脚本缓存已失效: 删本地缓存, 按锁 key 所在 slot 重新加载, 只重试一次
			log.warn("Redis 端脚本缓存已失效(NOSCRIPT), 重新加载 {} 并重试一次", SCRIPT_NAME);
			shaCache.remove(SCRIPT_NAME);
			sha = loadSha(key);
			return asInt(JedisUtils.evalsha(sha, 1, key, requestId, leaseSeconds));
		}
	}

	/**
	 * 按路由键加载: 集群模式加载到锁 key 所在 slot 的主节点, 单机模式直接加载.
	 * SHA 按脚本内容计算, 各节点一致, 缓存可安全共用.
	 */
	private static String loadSha(String routingKey) {
		return shaCache.computeIfAbsent(SCRIPT_NAME, x -> JedisUtils.scriptLoad(SCRIPT_PATH, routingKey));
	}

	private static int asInt(Object result) {
		return result == null ? -1 : ((Number) result).intValue();
	}
}
