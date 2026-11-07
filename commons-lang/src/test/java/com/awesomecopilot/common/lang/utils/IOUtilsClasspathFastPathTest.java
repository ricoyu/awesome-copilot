package com.awesomecopilot.common.lang.utils;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * readClasspathFileAsInputStream 精确寻址前置的回归测试。
 * <p>
 * 线上故障：admin-service 首次登录卡在 LoginSuccessHandler.doLogin L102，jstack 显示线程
 * RUNNABLE 且持续烧 CPU，栈停在 AuthUtils.&lt;clinit&gt; → JedisUtils.scriptLoad →
 * IOUtils.readClassPathFileAsString("/lua-scripts/*.lua")。旧实现把 classLoader.getResource
 * 精确寻址排在 Resources 全量目录递归枚举之后，且对 "/lua-scripts/xxx.lua" 这类带路径名，
 * Resources 按 basename 比较永不命中（整路径 != 裸文件名），纯属空扫；JRebel + 大 classpath
 * 下被放大到分钟级，表现为"假死死锁"。修复后带路径资源应先命中 classLoader 快路径，
 * 裸文件名仍保留目录递归兜底。四种寻址形态各钉一条断言。
 */
class IOUtilsClasspathFastPathTest {

	@Test
	void leadingSlashNestedPath_read() {
		// 对应 /lua-scripts/*.lua 真实登录场景: 前导斜杠 + 嵌套目录
		String content = IOUtils.readClassPathFileAsString("/lua-scripts/fastpath-probe.lua");
		assertThat(content).contains(PROBE_RETURN);
	}

	@Test
	void nestedPathWithoutLeadingSlash_read() {
		String content = IOUtils.readClassPathFileAsString("lua-scripts/fastpath-probe.lua");
		assertThat(content).contains(PROBE_RETURN);
	}

	@Test
	void bareNestedFileName_fallsBackToDirectoryScan() {
		// 裸文件名不在 classpath 根上: classLoader 精确寻址未命中,
		// 走 Resources 目录递归扫描按 basename 兜底(旧语义必须保留)
		String content = IOUtils.readClassPathFileAsString("fastpath-probe.lua");
		assertThat(content).contains(PROBE_RETURN);
	}

	@Test
	void rootFile_read() {
		String content = IOUtils.readClassPathFileAsString("application.yml");
		assertThat(content).isNotBlank();
	}

	private static final String PROBE_RETURN = "fastpath-probe";
}
