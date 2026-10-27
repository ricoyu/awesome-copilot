package com.awesomecopilot.search8x;

import lombok.extern.slf4j.Slf4j;

/**
 * 聚合用例的自包含数据夹具
 * <p>
 * 为历史上依赖 event、flow、ratings 预置索引的聚合测试提供确定性数据集:
 * 索引名、字段、数据分布固定可重复, 用例断言才能钉死数值(而不是"跑通不抛错")
 * <p>
 * Copyright: (C), 2021-2026
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
@Slf4j
public final class AggFixtures {

	private AggFixtures() {
	}

	/**
	 * event_2021-07-05: 20 条攻击事件
	 * src_ip 5 个值 × src_port 2 个值 = 10 个组合, 每组合 2 条
	 * 于是: terms(src_ip) 固定 5 桶每桶 4; multi_terms(src_ip,src_port) 固定 10 桶每桶 2
	 * create_time 全部落在 [1625414400000, 1625500740000] 范围内
	 */
	public static void ensureEvent20210705() {
		String mapping = "{\"mappings\":{\"properties\":{"
				+ "\"severity\":{\"type\":\"keyword\"},"
				+ "\"attack_result\":{\"type\":\"keyword\"},"
				+ "\"attacker_ip\":{\"type\":\"keyword\"},"
				+ "\"victim_ip\":{\"type\":\"keyword\"},"
				+ "\"src_ip\":{\"type\":\"keyword\"},"
				+ "\"src_port\":{\"type\":\"integer\"},"
				+ "\"create_time\":{\"type\":\"date\"}"
				+ "}}}";
		String[] severities = {"high", "medium", "low"};
		String[] docs = new String[20];
		for (int i = 0; i < 20; i++) {
			int ipIdx = i % 5;          // 5 个 ip 循环
			int portIdx = i / 5 % 2;    // 每 5 条换端口 => 10 个组合各 2 条
			docs[i] = String.format(
					"{\"src_ip\":\"10.0.0.%d\",\"src_port\":%d,\"severity\":\"%s\",\"attack_result\":\"%s\","
							+ "\"attacker_ip\":\"192.168.1.%d\",\"victim_ip\":\"172.16.2.%d\",\"create_time\":%d}",
					ipIdx + 1, 8001 + portIdx, severities[i % 3], (i % 2 == 0) ? "blocked" : "passed",
					i % 4 + 1, i % 3 + 1, 1625440000000L + i * 100000L);
		}
		ensure("event_2021-07-05", mapping, docs);
	}

	/**
	 * event_2021-07-07: 10 条, create_time 从 1625642342501 起每 850ms 一条
	 * 全部落同一分钟(07:19) 与用例 range [1625642342501, 1625642350168] 内
	 * histogram(2000ms) 固定 5 桶 [2,3,2,2,1]; dateHistogram(MINUTE) 固定 1 桶 10 条
	 */
	public static void ensureEvent20210707() {
		String mapping = "{\"mappings\":{\"properties\":{\"create_time\":{\"type\":\"date\"},\"level\":{\"type\":\"keyword\"}}}}";
		String[] docs = new String[10];
		for (int i = 0; i < 10; i++) {
			docs[i] = String.format("{\"create_time\":%d,\"level\":\"l%d\"}", 1625642342501L + i * 850L, i % 3);
		}
		ensure("event_2021-07-07", mapping, docs);
	}

	/**
	 * event_2021-08-02: 8 条, syslog/firewall 各 4
	 * create_time 从 1627874204597 起每 300ms 一条(同一分钟内)
	 * event_count 1..8 => 全量 avg = 4.5
	 */
	public static void ensureEvent20210802() {
		String mapping = "{\"mappings\":{\"properties\":{"
				+ "\"event_engine\":{\"type\":\"keyword\"},"
				+ "\"create_time\":{\"type\":\"date\"},"
				+ "\"event_count\":{\"type\":\"integer\"}"
				+ "}}}";
		String[] docs = new String[8];
		for (int i = 0; i < 8; i++) {
			docs[i] = String.format("{\"event_engine\":\"%s\",\"create_time\":%d,\"event_count\":%d}",
					(i % 2 == 0) ? "syslog" : "firewall", 1627874204597L + i * 300L, i + 1);
		}
		ensure("event_2021-08-02", mapping, docs);
	}

	/**
	 * flow_2021-08-18: 10 条, tags=web/mail 各 5
	 * 三天内时间戳固定 5DAYS 分桶归 1 桶; in_bytes 0..9000 步进 1000
	 * => web(偶数 i) avg in_bytes = 4000, mail(奇数 i) avg = 5000, 全量 4500
	 */
	public static void ensureFlow20210818() {
		String mapping = "{\"mappings\":{\"properties\":{"
				+ "\"tags\":{\"type\":\"keyword\"},"
				+ "\"timestamp\":{\"type\":\"date\",\"format\":\"yyyy-MM-dd HH:mm:ss\"},"
				+ "\"in_bytes\":{\"type\":\"long\"},"
				+ "\"status\":{\"type\":\"keyword\"},"
				+ "\"speed\":{\"type\":\"integer\"},"
				+ "\"type\":{\"type\":\"keyword\"}"
				+ "}}}";
		String[] stamps = {"2021-08-16 10:00:00", "2021-08-17 10:00:00", "2021-08-18 10:00:00"};
		String[] docs = new String[10];
		for (int i = 0; i < 10; i++) {
			docs[i] = String.format(
					"{\"tags\":\"%s\",\"timestamp\":\"%s\",\"in_bytes\":%d,\"status\":\"%s\",\"speed\":%d,\"type\":\"%s\"}",
					(i % 2 == 0) ? "web" : "mail", stamps[i % 3], i * 1000,
					(i % 3 == 0) ? "ok" : "err", i * 10, (i % 2 == 0) ? "tcp" : "udp");
		}
		ensure("flow_2021-08-18", mapping, docs);
	}

	/**
	 * ratings: 10 条, rating=1..10 => avg 恒等于 5.5
	 */
	public static void ensureRatings() {
		String mapping = "{\"mappings\":{\"properties\":{\"rating\":{\"type\":\"integer\"},\"product\":{\"type\":\"keyword\"}}}}";
		String[] docs = new String[10];
		for (int i = 0; i < 10; i++) {
			docs[i] = String.format("{\"rating\":%d,\"product\":\"p%d\"}", i + 1, i % 3 + 1);
		}
		ensure("ratings", mapping, docs);
	}

	/**
	 * 幂等: 索引已存在且条数符合预期就不动; 否则删掉重建再逐条写入(index 门面默认带 refresh)
	 */
	private static void ensure(String index, String mappingJson, String[] docs) {
		try {
			if (ElasticUtils.Admin.existsIndex(index) && ElasticUtils.docCount(index) == docs.length) {
				// 数据已在, 但仍 refresh 一次, 覆盖上一轮未刷新导致的搜索不可见
				ElasticUtils.QUERY_CLIENT.indices().refresh(r -> r.index(index));
				return;
			}
			if (ElasticUtils.Admin.existsIndex(index)) {
				ElasticUtils.Admin.deleteIndex(index);
			}
			ElasticUtils.QUERY_CLIENT.indices()
					.create(c -> c.index(index)
							.withJson(new java.io.ByteArrayInputStream(mappingJson.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
			for (int i = 0; i < docs.length; i++) {
				ElasticUtils.index(index, docs[i], String.valueOf(i + 1));
			}
			// index 门面默认不 refresh, 夹具写完强制刷新保证同轮查询可见
			ElasticUtils.QUERY_CLIENT.indices().refresh(r -> r.index(index));
			log.info("夹具索引 {} 已重建, {} 条", index, docs.length);
		} catch (Exception e) {
			throw new RuntimeException("初始化夹具索引失败: " + index, e);
		}
	}
}
