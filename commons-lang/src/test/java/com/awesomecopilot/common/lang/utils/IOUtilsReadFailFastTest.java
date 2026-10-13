package com.awesomecopilot.common.lang.utils;

import com.awesomecopilot.common.lang.exception.IORuntimeException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * IOUtils 读文本方法在"读取中途失败"时的行为测试。
 * <p/>
 * Scanner 会捕获底层 IOException 不上抛(hasNextLine 直接变 false), 读出来的结果是
 * 没有报错的半截内容(独立探针实测: BufferedReader 对同一装置抛 IOException, Scanner
 * 返回空)。本测试固定三个读入口(readFileAsString(String/File)、readLines(String/
 * InputStream)、readAsString(InputStream))的统一契约:
 * <ol>
 * <li>底层流中途抛 IOException 时必须上抛 IORuntimeException, 半截内容不外流;</li>
 * <li>文件不存在/是目录时报错, 不返回空集合伪装读取成功;</li>
 * <li>字符集固定 UTF-8, 不随 JVM 默认字符集漂移;</li>
 * <li>autoClose=false 时不关闭调用方的流(P1-13 既有契约, 防回归)。</li>
 * </ol>
 * <p>
 * Copyright: Copyright (c) 2026-10-12
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class IOUtilsReadFailFastTest {

	/** 读完前 limit 个字节后抛 IOException 的流, 模拟磁盘/网络挂载中途出错 */
	private static InputStream brokenAfter(byte[] data, final int limit) {
		return new FilterInputStream(new ByteArrayInputStream(data)) {
			int fed = 0;

			@Override
			public int read(byte[] b, int off, int len) throws IOException {
				if (fed >= limit) {
					throw new IOException("disk gone");
				}
				int n = super.read(b, off, Math.min(len, limit - fed));
				if (n > 0) {
					fed += n;
				}
				return n;
			}
		};
	}

	// ---------------- 中途失败必须上抛, 半截内容不外流 ----------------

	@Test
	public void testReadAsStringThrowsWhenStreamFailsMidRead() {
		byte[] data = "line1\nline2\nline3\n".getBytes(StandardCharsets.UTF_8);
		InputStream broken = brokenAfter(data, 6);
		assertThatThrownBy(() -> IOUtils.readAsString(broken))
				.as("Scanner 版实测: 中途 IOException 不上抛, 返回空串, 必须改为上抛")
				.isInstanceOf(IORuntimeException.class)
				.hasRootCauseInstanceOf(IOException.class);
	}

	@Test
	public void testReadLinesOfStreamThrowsWhenStreamFailsMidRead() {
		byte[] data = "line1\nline2\nline3\n".getBytes(StandardCharsets.UTF_8);
		assertThatThrownBy(() -> IOUtils.readLines(brokenAfter(data, 6)))
				.isInstanceOf(IORuntimeException.class)
				.hasRootCauseInstanceOf(IOException.class);
	}

	// ---------------- readLines(String) 失败契约 ----------------

	@Test
	public void testReadLinesOfMissingFileThrows(@TempDir Path dir) {
		Path missing = dir.resolve("definitely-missing.txt");
		//修复前实测: 文件不存在只 log.warn 后返回空列表, 与真空文件不可区分
		assertThatThrownBy(() -> IOUtils.readLines(missing.toString()))
				.isInstanceOf(IORuntimeException.class)
				.hasMessageContaining("definitely-missing.txt");
	}

	@Test
	public void testReadLinesOfDirectoryThrows(@TempDir Path dir) {
		assertThatThrownBy(() -> IOUtils.readLines(dir.toString()))
				.as("目录不是可读文件, 必须报错而不是返回空列表")
				.isInstanceOf(IORuntimeException.class);
	}

	// ---------------- 正常路径基准 ----------------

	@Test
	public void testReadLinesOfUtf8FileReturnsLines(@TempDir Path dir) throws Exception {
		Path file = dir.resolve("lines.txt");
		// UTF-8 中文内容: 修复前 readLines(String/InputStream) 用平台默认字符集, 这里固定 UTF-8
		String content = "第一行\nsecond-行\n第三行";
		Files.write(file, content.getBytes(StandardCharsets.UTF_8));
		assertThat(IOUtils.readLines(file.toString()))
				.containsExactly("第一行", "second-行", "第三行");
	}

	@Test
	public void testReadLinesOfEmptyFileReturnsEmptyList(@TempDir Path dir) throws Exception {
		Path empty = dir.resolve("empty.txt");
		Files.createFile(empty);
		assertThat(IOUtils.readLines(empty.toString())).isEmpty();
	}

	@Test
	public void testReadLinesOfStreamReturnsAllLines() {
		byte[] data = "a\nb\nc".getBytes(StandardCharsets.UTF_8);
		assertThat(IOUtils.readLines(new ByteArrayInputStream(data))).containsExactly("a", "b", "c");
	}

	@Test
	public void testReadFileAsStringOfCrlfFileJoinsLines(@TempDir Path dir) throws Exception {
		Path file = dir.resolve("crlf.txt");
		Files.write(file, "l1\r\nl2\r\nl3\r\n".getBytes(StandardCharsets.UTF_8));
		String expected = String.join(System.lineSeparator(), "l1", "l2", "l3");
		assertThat(IOUtils.readFileAsString(file.toString())).isEqualTo(expected);
		assertThat(IOUtils.readFileAsString(file.toFile())).isEqualTo(expected);
	}

	@Test
	public void testReadFileAsStringKeepsUtf8Chinese(@TempDir Path dir) throws Exception {
		Path file = dir.resolve("中文.txt");
		Files.write(file, "报文内容".getBytes(StandardCharsets.UTF_8));
		assertThat(IOUtils.readFileAsString(file.toString())).isEqualTo("报文内容");
	}

	@Test
	public void testReadFileAsStringOfDirectoryThrows(@TempDir Path dir) {
		assertThatThrownBy(() -> IOUtils.readFileAsString(dir.toFile()))
				.isInstanceOf(IORuntimeException.class);
	}

	// ---------------- P1-13 契约防回归 ----------------

	@Test
	public void testReadAsStringAutoCloseFalseKeepsStreamOpen() {
		final int[] closeCount = {0};
		InputStream counting = new java.io.FilterInputStream(
				new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8))) {
			@Override
			public void close() throws IOException {
				closeCount[0]++;
				super.close();
			}
		};
		String text = IOUtils.readAsString(counting, false);
		assertThat(text).isEqualTo("x");
		assertThat(closeCount[0]).as("autoClose=false 时不得关闭调用方的流").isZero();
	}

	@Test
	public void testReadAsStringAutoCloseTrueClosesStream() {
		final int[] closeCount = {0};
		InputStream counting = new java.io.FilterInputStream(
				new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8))) {
			@Override
			public void close() throws IOException {
				closeCount[0]++;
				super.close();
			}
		};
		String text = IOUtils.readAsString(counting, true);
		assertThat(text).isEqualTo("x");
		assertThat(closeCount[0]).as("autoClose=true 时应关闭调用方的流").isPositive();
	}

	@Test
	public void testMultiLineReadAsStringJoinsWithLineSeparator() {
		byte[] data = "line1\nline2".getBytes(StandardCharsets.UTF_8);
		assertThat(IOUtils.readAsString(new ByteArrayInputStream(data)))
				.isEqualTo("line1" + System.lineSeparator() + "line2");
	}

	@Test
	public void testReadFileAsStringOfEmptyFileReturnsEmptyString(@TempDir Path dir) throws Exception {
		Path empty = dir.resolve("empty2.txt");
		Files.createFile(empty);
		// 真空文件返回空串, 与"读不到"(报错)区分
		assertThat(IOUtils.readFileAsString(empty.toString())).isEmpty();
		assertThat(IOUtils.readFileAsString(File.createTempFile("probe", ".tmp"))).isEmpty();
	}
}
