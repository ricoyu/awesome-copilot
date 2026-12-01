package com.awesomecopilot.common.lang.utils;

import com.awesomecopilot.common.lang.enums.SizeUnit;
import com.awesomecopilot.common.lang.exception.FileCopyException;
import com.awesomecopilot.common.lang.exception.IORuntimeException;
import com.awesomecopilot.common.lang.io.Resource;
import com.awesomecopilot.common.lang.io.ResourcePatternResolver;
import com.awesomecopilot.common.lang.io.support.PathMatchingResourcePatternResolver;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.output.ByteArrayOutputStream;
import org.apache.commons.lang3.RandomStringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.channels.ByteChannel;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.Charset;
import java.nio.file.CopyOption;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Scanner;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.awesomecopilot.common.lang.utils.Assert.notNull;
import static com.google.common.base.MoreObjects.firstNonNull;
import static java.lang.Thread.currentThread;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.*;
import static java.text.MessageFormat.format;
import static java.time.format.DateTimeFormatter.ofPattern;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.*;
import static org.apache.commons.lang3.StringUtils.*;

/**
 * IO 读写工具类
 * <p>
 * Copyright: Copyright (c) 2019/10/15 10:59
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class IOUtils {
	
	private static final Logger log = LoggerFactory.getLogger(IOUtils.class);
	
	public static final Charset GBK = Charset.forName("GBK");
	
	/**
	 * The Unix directory separator character.
	 * 这个不要随便改, jar中的路径是以/分隔的
	 */
	public static final String DIR_SEPARATOR = "/";
	/**
	 * unix    /
	 * windows \
	 */
	//public static final String DIR_SEPARATOR = File.separator;
	// unix / , windows \ 这种方式可以用-Dfile.separator覆盖默认值
	//String separator = System.getProperty("file.separator");
	// unix / , windows \
	//String separator = FileSystems.getDefault().getSeparator();
	// unix / , windows \
	//String separator = File.separator;
	
	/**
	 * The Windows directory separator character.
	 */
	//public static final char DIR_SEPARATOR_WINDOWS = '\\';
	
	public static final String CLASSPATH_PREFIX = "classpath*:";
	
	/**
	 * The default buffer size ({@value}) to use in copy methods.
	 */
	public static final int DEFAULT_BUFFER_SIZE = 8192;
	
	public static final int MIN_BUFFER_SIZE = 1024;
	
	/**
	 * Represents the end-of-file (or stream).
	 */
	public static final int EOF = -1;
	
	/**
	 * 匹配文件名中不允许出现的字符
	 */
	public static final Pattern INVALID_FILENAME_PATTERN =
			Pattern.compile("[`~!@#$%^&*()+=|{}':;',\\\\\\[\\].<>\\/?~！@#￥%……&*（）——+|{}【】‘；：”“’。，、？]");
	
	/**
	 * resolver 无状态(仅 AntPathMatcher + 资源加载器), 全类共用一份;
	 * 旧版每次调用 new, 首次连带触发 AntPathMatcher 等一串类的加载。
	 */
	private static final ResourcePatternResolver CLASSPATH_RESOLVER = new PathMatchingResourcePatternResolver();
	
	
	/**
	 * 从InputStream读取字符串
	 * P2-6: 修复前用 Scanner 读——Scanner 会捕获底层 IOException 不上抛(hasNextLine 直接
	 * 返回 false, 探针实测确认), 半截内容照常返回; 外层 catch 里的 log.warn(e.getMessage())
	 * 又丢光堆栈。现改用 BufferedReader: 读失败抛 IOException, 包成 IORuntimeException 上抛,
	 * 半截内容不再外流。
	 *
	 * @param in
	 * @return String
	 */
	public static String readFileAsString(InputStream in) {
		StringBuilder result = new StringBuilder();
		boolean firstLine = true;
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, UTF_8))) {
			String line;
			while ((line = reader.readLine()) != null) {
				if (!firstLine) {
					result.append(System.lineSeparator());
				}
				result.append(line);
				firstLine = false;
			}
		} catch (IOException e) {
			throw new IORuntimeException("read file content from InputStream failed", e); //P2-6
		}
		return result.toString();
	}
	
	
	/**
	 * 读取文件系统中的文件
	 * P2-13: 修复前文件不存在(FileNotFoundException 只记了一条 log.warn)返回空串,
	 * 与"文件存在但内容为空"完全无法区分; 现文件不存在/读取失败都抛 IORuntimeException。
	 *
	 * @param filePath
	 * @return String
	 */
	public static String readFileAsString(String filePath) {
		File file = new File(filePath);
		if (!file.exists()) { //P2-13: 先判断存在性, 不存在直接抛, 不再伪装成空串
			throw new IORuntimeException("file not found: " + filePath);
		}
		//弃用 Scanner——它捕获底层 IOException 不上抛(hasNextLine 直接返回 false,
		//探针实测), 外层 catch (IOException) 永远不触发, 读取中途失败照样返回半截内容。
		//改 BufferedReader: IOException 真实上抛, 包成 IORuntimeException。
		StringBuilder result = new StringBuilder();
		boolean firstLine = true;
		try (BufferedReader reader = Files.newBufferedReader(file.toPath(), UTF_8)) {
			String line;
			while ((line = reader.readLine()) != null) {
				if (!firstLine) {
					result.append(System.lineSeparator());
				}
				result.append(line);
				firstLine = false;
			}
		} catch (IOException e) {
			throw new IORuntimeException("read file failed: " + filePath, e);
		}
		return result.toString();
	}
	
	/**
	 * 读取文件系统中的文件
	 * P2-13(同类): 修复前文件不存在返回空串, 与空文件无法区分; 现抛 IORuntimeException。
	 *
	 * @param file
	 * @return String
	 */
	public static String readFileAsString(File file) {
		if (file == null) {
			return null;
		}
		if (!file.exists()) { //P2-13(同类)
			throw new IORuntimeException("file not found: " + file);
		}
		
		//同 readFileAsString(String): Scanner 捕获 IOException 不上抛, 半截内容照常返回, 改 BufferedReader
		boolean firstLine = true;
		StringBuilder result = new StringBuilder();
		try (BufferedReader reader = Files.newBufferedReader(file.toPath(), UTF_8)) {
			String line;
			while ((line = reader.readLine()) != null) {
				if (!firstLine) {
					result.append(System.lineSeparator());
				}
				result.append(line);
				firstLine = false;
			}
		} catch (IOException e) {
			throw new IORuntimeException("read file failed: " + file, e);
		}
		return result.toString();
	}
	
	/**
	 * 读取classpath下文件内容,文件不存在则返回null PathMatchingResourcePatternResolver
	 *
	 * @param fileName
	 * @return String
	 */
	public static String readClassPathFileAsString(String fileName) {
		InputStream in = readClasspathFileAsInputStream(fileName);
		if (in == null) {
			log.debug("Cannot file {} under classpath", fileName);
			return null;
		}
		return readFileAsString(in);
	}
	
	/**
	 * 读取classpath下指定文件夹下的文件内容,文件不存在则返回null PathMatchingResourcePatternResolver
	 *
	 * @param dir
	 * @param fileName
	 * @return String
	 */
	public static String readClassPathFileAsString(String dir, String fileName) {
		InputStream in = readClasspathFileAsInputStream(dir, fileName);
		if (in == null) {
			log.debug("Cannot file {} under classpath", fileName);
			return null;
		}
		return readFileAsString(in);
	}
	
	public static String readFile(Path path, Charset charset) {
		Objects.requireNonNull(path, "path cannot be null!");
		byte[] bytes = new byte[0];
		try {
			bytes = Files.readAllBytes(path);
		} catch (IOException e) {
			log.error("", e);
			throw new RuntimeException(e);
		}
		
		return new String(bytes, charset);
	}
	
	/**
	 * 读取文件为File对象
	 *
	 * @param dir
	 * @param fileName
	 * @return File
	 */
	public static File readFile(String dir, String fileName) {
		notNull(dir, "dir 不能为null!");
		notNull(fileName, "fileName 不能为null!");
		return Paths.get(dir, fileName).toFile();
	}
	
	/**
	 * 读取文件为File对象
	 *
	 * @param dir
	 * @param fileName
	 * @param suffix
	 * @return File
	 */
	public static File readFile(String dir, String fileName, String suffix) {
		notNull(dir, "dir 不能为null!");
		notNull(fileName, "fileName 不能为null!");
		if (isNotBlank(suffix)) {
			if (suffix.indexOf(".") != 0) {
				suffix = "." + suffix;
			}
			return Paths.get(dir, fileName + suffix).toFile();
		}
		
		return Paths.get(dir, fileName).toFile();
	}
	
	/**
	 * 读取文件为File对象
	 *
	 * @param fullFilename
	 * @return File
	 */
	public static File readFile(String fullFilename) {
		notNull(fullFilename, "fullFilename 不能为null!");
		return Paths.get(fullFilename).toFile();
	}
	
	public static String readFile(Path path) {
		Objects.requireNonNull(path, "path cannot be null!");
		byte[] bytes = new byte[0];
		try {
			bytes = Files.readAllBytes(path);
		} catch (IOException e) {
			log.error("", e);
			throw new RuntimeException(e);
		}
		
		return new String(bytes, UTF_8);
	}
	
	/**
	 * 将文件读到byte[]中
	 *
	 * @param filePath 文件路径，不能为null
	 * @return 文件内容的字节数组
	 * @throws RuntimeException 文件不存在、无读取权限或发生IO错误时抛出，包装原始IOException
	 */
	public static byte[] readFileAsBytes(String filePath) {
		try {
			return Files.readAllBytes(Paths.get(filePath));
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}
	
	/**
	 * 将文件读到byte[]中
	 *
	 * @param path 文件路径，不能为null
	 * @return 文件内容的字节数组
	 * @throws RuntimeException 文件不存在、无读取权限或发生IO错误时抛出，包装原始IOException
	 */
	public static byte[] readFileAsBytes(Path path) {
		Objects.requireNonNull(path, "path cannot be null!");
		try {
			return Files.readAllBytes(path);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}
	
	/**
	 * 将文件读到byte[]中
	 *
	 * @param file 文件对象，不能为null
	 * @return 文件内容的字节数组
	 * @throws RuntimeException 文件不存在、无读取权限或发生IO错误时抛出，包装原始IOException
	 */
	public static byte[] readFileAsBytes(File file) {
		requireNonNull(file, "file 不能为null");
		try {
			return Files.readAllBytes(file.toPath());
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}
	
	/**
	 * 从指定的offset开始读取指定的字节数
	 *
	 * @param filePath
	 * @param offset      从第几个字节开始读取
	 * @param bytesToRead 读取多少个字节
	 * @return
	 */
	public static byte[] readFileAsBytes(String filePath, int offset, int bytesToRead) {
		requireNonNull(filePath, "file 不能为null");
		try (RandomAccessFile raf = new RandomAccessFile(filePath, "r")) {
			raf.seek(offset);
			byte[] buffer = new byte[bytesToRead];
			int totalRead = 0;
			while (totalRead < bytesToRead) {
				int read = raf.read(buffer, totalRead, bytesToRead - totalRead);
				if (read == -1) {
					break;
				}
				totalRead += read;
			}
			if (totalRead < bytesToRead) {
				return Arrays.copyOf(buffer, totalRead);
			}
			return buffer;
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}
	
	/**
	 * 将多个块合并成一个文件
	 * P2-11: 修复前用 new FileOutputStream(destFile, true) 打开, 是追加语义——
	 * 目标文件已存在时旧内容不删, 重复调用越拼越长(实测目标 OLD 合并 A/B 得到 OLDA),
	 * "merge"这个名字没有表达追加。现改为覆盖语义: 每次合并结果就是各块内容依次拼接。
	 *
	 * @param destFile
	 * @param blocks
	 */
	public static void merge(String destFile, String... blocks) {
		byte[] buffer = new byte[1024];
		try (OutputStream bos = new BufferedOutputStream(new FileOutputStream(new File(destFile), false))) { //P2-11: true→false, 覆盖
			for (String block : blocks) {
				try (InputStream is = new BufferedInputStream(new FileInputStream(new File(block)))) {
					int len;
					while (-1 != (len = is.read(buffer))) {
						bos.write(buffer, 0, len);
					}
				}
			}
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}
	
	/**
	 * 将classpath的文件读到byte[]中, classpath中的文件只能通过InputStream操作, 不能通过File对象来操作
	 * 因为打成jar包后, 是读不到jar包中classpath下的某个文件的, 记住一定要通过流来操作
	 *
	 * @param fileName
	 * @return byte[]
	 */
	public static byte[] readClassPathFileAsBytes(String fileName) {
		InputStream in = readClasspathFileAsInputStream(fileName);
		return toByteArray(in);
	}
	
	
	public static File readInputStreamAsFile(InputStream in) throws IOException {
		final File tempFile = File.createTempFile(RandomStringUtils.randomAlphanumeric(16), "tmp");
		tempFile.deleteOnExit();
		try (FileOutputStream out = new FileOutputStream(tempFile)) {
			IOUtils.copy(in, out);
		}
		return tempFile;
	}
	
	/**
	 * @param filePath
	 * @return
	 * @throws IOException
	 */
	public static InputStream readFileAsStream(String filePath) throws IOException {
		return Files.newInputStream(Paths.get(filePath), READ);
	}
	
	/**
	 * 读取classpath下某个文件夹下的某个文件，返回InputStream
	 *
	 * @param dir
	 * @param fileName
	 * @return
	 */
	public static InputStream readClasspathFileAsInputStream(String dir, String fileName) {
		if (isBlank(dir)) {
			return readClasspathFileAsInputStream(fileName);
		}
		
		ResourcePatternResolver resolver = CLASSPATH_RESOLVER;
		try {
			if (!fileName.startsWith(DIR_SEPARATOR)) {
				fileName = CLASSPATH_PREFIX + DIR_SEPARATOR + dir + DIR_SEPARATOR + "**" + DIR_SEPARATOR + fileName;
			}
			Resource[] resources = resolver.getResources(fileName);
			if (resources.length > 0) {
				return resources[0].getInputStream();
			}
		} catch (IOException e) {
			log.warn(e.getMessage());
			return null;
		}
		
		return null;
	}
	
	/**
	 * 读取classpath下某个文件，返回InputStream
	 * P2-16: 修复前未命中时会走到最后的 resolver 通配扫描(classpath 双星号模式),
	 * 把整条 classpath 的每个目录/jar 都枚举一遍(实测首次未命中 144ms,
	 * 平均 24ms/次), 且每次重复调用都重扫。现加"未命中负缓存"(60 秒 TTL):
	 * 同一路径在 TTL 内再次查询直接返回 null, 不再扫描; TTL 到期后允许命中新放入的文件。
	 *
	 * @param fileName
	 * @return
	 */
	public static InputStream readClasspathFileAsInputStream(String fileName) {
		if (isBlank(fileName)) {
			return null;
		}
		if (isKnownMiss(fileName)) { //P2-16: 负缓存命中, 直接返回
			return null;
		}
		InputStream in = doReadClasspathFileAsInputStream(fileName);
		if (in == null) {
			markMiss(fileName); //P2-16: 记录未命中, TTL 内不再重扫
		}
		return in;
	}
	
	/**
	 * P2-16: 负缓存条目上限, 超过整体清空, 防止无界增长
	 */
	private static final int MISS_CACHE_MAX_ENTRIES = 1024;
	/**
	 * P2-16: 未命中结果缓存有效期(毫秒)
	 */
	private static final long MISS_CACHE_TTL_MILLIS = 60_000L;
	private static final java.util.concurrent.ConcurrentHashMap<String, Long> classpathMissCache =
			new java.util.concurrent.ConcurrentHashMap<>();
	
	private static boolean isKnownMiss(String fileName) {
		Long missedAt = classpathMissCache.get(fileName);
		if (missedAt == null) {
			return false;
		}
		if (System.currentTimeMillis() - missedAt > MISS_CACHE_TTL_MILLIS) {
			classpathMissCache.remove(fileName); //过期, 放行重新查找
			return false;
		}
		return true;
	}
	
	private static void markMiss(String fileName) {
		if (classpathMissCache.size() >= MISS_CACHE_MAX_ENTRIES) {
			classpathMissCache.clear();
		}
		classpathMissCache.put(fileName, System.currentTimeMillis());
	}
	
	private static InputStream doReadClasspathFileAsInputStream(String fileName) {
		ResourcePatternResolver resolver = CLASSPATH_RESOLVER;
		if (fileName.startsWith("classpath")) {
			Resource resource = resolver.getResource(fileName);
			if (resource.exists()) {
				try {
					return resource.getInputStream();
				} catch (IOException e) {
					log.warn(e.getMessage());
					return null;
				}
			}
		}
		
		/*
		 * classLoader 精确寻址前置(实测修复): 旧实现把它排在 Resources 全量目录枚举之后, JRebel/
		 * 大 classpath 下首次读 jar 内资源(如 copilot-cache 的 /lua-scripts/*.lua, AuthUtils.<clinit>
		 * 同步触发)被放大到分钟级, 登录线程长时间"假死"。classLoader 约定 key 不含前导 "/", 先去掉再查。
		 */
		ClassLoader classLoader = firstNonNull(currentThread().getContextClassLoader(),
				IOUtils.class.getClassLoader());
		String lookupName = fileName.startsWith(DIR_SEPARATOR)
				? fileName.substring(DIR_SEPARATOR.length()) : fileName;
		URL url = classLoader.getResource(lookupName);
		if (url == null && !fileName.startsWith(DIR_SEPARATOR)) {
			log.debug("Cannot find file {} under classpath", fileName);
			url = classLoader.getResource("/" + fileName);
		}
		if (url != null) {
			try {
				return url.openStream();
			} catch (IOException e) {
				log.warn(e.getMessage());
				return null;
			}
		}
		
		/*
		 * 读classpath根目录: Resources.getResources 按"裸文件名"递归匹配(找嵌套目录下的副本,
		 * 覆盖开发期 target/classes 深层资源)。fileName 带 "/" 时 basename 永不等于整路径,
		 * 此前必然空扫一遍所有目录型 classpath 元素, 纯浪费, 现直接跳过。
		 */
		if (!lookupName.contains(DIR_SEPARATOR)) {
			List<File> files = Resources.getResources(lookupName);
			if (!files.isEmpty()) {
				try {
					return new FileInputStream(files.get(0));
				} catch (FileNotFoundException e) {
					log.warn(e.getMessage());
					return null;
				}
			}
		}
		
		try {
			if (!fileName.startsWith(DIR_SEPARATOR)) {
				fileName = CLASSPATH_PREFIX + DIR_SEPARATOR + "**" + DIR_SEPARATOR + fileName;
			}
			Resource[] resources = resolver.getResources(fileName);
			if (resources.length > 0) {
				return resources[0].getInputStream();
			}
		} catch (IOException e) {
			log.warn(e.getMessage());
			return null;
		}
		
		return null;
	}
	
	public static List<String> readLines(String filePath) {
		//弃用 Scanner——它捕获底层 IOException 不上抛, 读失败只 log.warn 后返回半截/空列表, 改 BufferedReader。
		//文件不存在或读取中途失败抛 IORuntimeException; 字符集固定 UTF_8(修复前用平台默认字符集,
		//与兄弟方法 readFileAsString 的 P2-13 修复相反, GBK 环境读 UTF-8 文件乱码)。
		List<String> lines = new ArrayList<String>();
		try (BufferedReader reader = Files.newBufferedReader(new File(filePath).toPath(), UTF_8)) {
			String line;
			while ((line = reader.readLine()) != null) {
				lines.add(line);
			}
		} catch (IOException e) {
			throw new IORuntimeException("read file failed: " + filePath, e);
		}
		return lines;
	}
	
	public static List<String> readLines(InputStream in) {
		//同 readLines(String): Scanner 捕获 IOException 不上抛, 读失败返回半截列表。
		//try-with-resources 关 reader 会连带关闭调用方的流, 与修复前(关 BufferedInputStream
		//传染底层流)行为一致。字符集固定 UTF_8。
		List<String> lines = new ArrayList<String>();
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, UTF_8))) {
			String line;
			while ((line = reader.readLine()) != null) {
				lines.add(line);
			}
		} catch (IOException e) {
			throw new IORuntimeException("read lines from InputStream failed", e);
		}
		return lines;
	}
	
	/**
	 * 持续从命令行读取数据并交给consumer, 收到exit或者quit退出, 输入读完(EOF)自然结束。
	 *
	 * @param consumer
	 */
	public static void readCommandLine(Consumer<String> consumer) {
		//不要放进 try-with-resources: 关闭 bufferedReader 会传染底层 System.in,
		//同 JVM 后续任何标准输入读取直接报废(本文件 readUserInputOnce 注释记录过的教训)。
		BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(System.in));
		try {
			while (true) {
				String command = bufferedReader.readLine();
				//readLine 返回 null 表示输入已读完(管道/重定向 EOF、Ctrl+Z/Ctrl+D)。
				//修复前这里不拦截: null 既不满足 quit/exit 判定, 每轮又把 null 交给
				//consumer, 循环永不结束——CPU 满转死循环且 consumer 持续收到 null。
				if (command == null) {
					break;
				}
				if ("quit".equalsIgnoreCase(command) || "exit".equalsIgnoreCase(command)) {
					break;
				}
				consumer.accept(command);
			}
		} catch (IOException e) {
			throw new IORuntimeException(e);
		}
		
	}
	
	/**
	 * 从InputStream读取字符串
	 *
	 * @param in
	 * @return String
	 */
	public static String readAsString(InputStream in) {
		return readAsString(in, true);
	}
	
	/**
	 * 从InputStream读取字符串
	 *
	 * @param in
	 * @param autoClose true 表示本方法接管关闭调用方的流; false 时调用方的流保持打开
	 * @return String
	 */
	public static String readAsString(InputStream in, boolean autoClose) {
		List<String> lines = new ArrayList<String>();
		//弃用 Scanner——它捕获底层 IOException 不上抛, 读取中途失败返回半截内容;
		//且不指定字符集时用平台默认字符集(探针实测本 JVM 默认 UTF-8 属侥幸, 换 GBK 环境
		//读 UTF-8 中文流必乱码), 与同文件 P2-13 后固定 UTF-8 的兄弟方法相反。
		//P1-13: 不能把包装器 BufferedReader/InputStreamReader 放进 try-with-resources——
		//关它们会传染到调用方的流, autoClose=false 形同虚设。读完即弃, 按参数决定是否关 in。
		BufferedReader reader = new BufferedReader(new InputStreamReader(in, UTF_8));
		try {
			String line;
			while ((line = reader.readLine()) != null) {
				lines.add(line);
			}
		} catch (IOException e) {
			throw new IORuntimeException("read content from InputStream failed", e);
		}
		if (autoClose) {
			try {
				in.close();
			} catch (IOException e) {
				log.warn(e.getMessage());
			}
		}
		return join(lines, System.lineSeparator());
	}
	
	
	/**
	 * 读取classpath下某个文件, 返回File <p/>
	 * 会先读classpath root, 找不到继续从classpath下的jar里面找, 可能会比较慢
	 *
	 * @param fileName
	 * @return File
	 */
	public static File readClasspathFileAsFile(String fileName) {
		/*
		 * 先读classpath根目录
		 */
		List<File> files = Resources.getResources(fileName);
		if (!files.isEmpty()) {
			return files.get(0);
		}
		
		ClassLoader classLoader = firstNonNull(currentThread().getContextClassLoader(),
				IOUtils.class.getClassLoader());
		URL url = classLoader.getResource(fileName);
		if (url == null && !fileName.startsWith(DIR_SEPARATOR)) {
			log.debug("Cannot find file {} under classpath", fileName);
			url = classLoader.getResource("/" + fileName);
		}
		if (url != null) {
			return new File(url.getFile());
		}
		
		
		ResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
		Resource resource = resolver.getResource(fileName);
		if (resource.exists()) {
			try {
				return resource.getFile();
			} catch (IOException e) {
				log.warn(e.getMessage());
				return null;
			}
		}
		
		try {
			if (!fileName.startsWith(DIR_SEPARATOR)) {
				fileName = CLASSPATH_PREFIX + DIR_SEPARATOR + "**" + DIR_SEPARATOR + fileName;
			}
			Resource[] resources = resolver.getResources(fileName);
			if (resources.length > 0) {
				return resources[0].getFile();
			}
			return null;
		} catch (IOException e) {
			log.warn(e.getMessage());
			return null;
		}
		
	}
	
	
	/**
	 * Write string data to file
	 *
	 * @param filePath
	 * @param data
	 * @return
	 */
	public static boolean write(String filePath, String data) {
		Objects.requireNonNull(filePath, "filePath cannot be null!");
		Path path = Paths.get(filePath);
		return write(path, data);
	}
	
	public static boolean write(String filePath, String data, Charset charset) {
		Objects.requireNonNull(filePath, "filePath cannot be null!");
		Path path = Paths.get(filePath);
		return write(path, data, charset);
	}
	
	/**
	 * Write string data to file (覆盖写入, 如需追加请用 append 方法)
	 *
	 * @param path
	 * @param data
	 * @return
	 */
	public static boolean write(Path path, String data) {
		Objects.requireNonNull(path, "path cannot be null!");
		return write(path, Optional.of(data).orElse("").getBytes(UTF_8), CREATE, TRUNCATE_EXISTING);
	}
	
	/**
	 * 用指定的编码格式写文件（覆盖写入, 如需追加请用 append 方法）
	 *
	 * @param path
	 * @param data
	 * @param charset
	 * @return
	 */
	public static boolean write(Path path, String data, Charset charset) {
		Objects.requireNonNull(path, "path cannot be null!");
		return write(path, Optional.of(data).orElse("").getBytes(charset), CREATE, TRUNCATE_EXISTING);
	}
	
	/**
	 * 这是追加写入
	 *
	 * @param filePath
	 * @param data
	 * @return
	 */
	public static boolean append(String filePath, byte[] data) {
		Objects.requireNonNull(filePath, "filePath cannot be null!");
		Path path = Paths.get(filePath);
		return append(path, data);
	}
	
	/**
	 * 这是覆盖原有文件, 如果要追加写, 使用append方法
	 *
	 * @param filePath
	 * @param data
	 * @return
	 */
	public static boolean write(String filePath, byte[] data) {
		Objects.requireNonNull(filePath, "filePath cannot be null!");
		Path path = Paths.get(filePath);
		return write(path, data, CREATE, TRUNCATE_EXISTING);
	}
	
	/**
	 * 这是追加写入
	 *
	 * @param path
	 * @param data
	 * @return
	 */
	public static boolean append(Path path, byte[] data) {
		Objects.requireNonNull(path, "path cannot be null!");
		return write(path, data, CREATE, APPEND);
	}
	
	/**
	 * 这是覆盖原有文件, 如果要追加写, 使用append方法
	 *
	 * @param path
	 * @param data
	 * @return
	 */
	public static boolean write(Path path, byte[] data) {
		Objects.requireNonNull(path, "path cannot be null!");
		return write(path, data, CREATE, TRUNCATE_EXISTING);
	}
	
	/**
	 * Write byte[] data to file
	 *
	 * @param path
	 * @param data
	 * @param options
	 * @return
	 */
	public static boolean write(Path path, byte[] data, OpenOption... options) {
		Objects.requireNonNull(path, "path cannot be null!");
		createParentDir(path);
		try {
			Files.write(path, data, options);
			return true;
		} catch (IOException e) {
			log.warn(format("Write data [{0}] to path [{1}] failed!", data, path), e);
		}
		return false;
	}
	
	/**
	 * 将content写入临时文件
	 *
	 * @param fileName
	 * @param suffix
	 * @param content
	 * @param charset
	 * @return
	 * @throws IOException
	 */
	public static Path writeTempFile(String fileName, String suffix, String content,
	                                 Charset charset) throws IOException {
		Path path = tempFile(fileName, suffix).toPath();
		write(path, content, charset);
		return path;
	}
	
	/**
	 * @param path
	 * @return boolean
	 * @of Create parent directory if this path has a parent path and if not exist yet
	 * 不管是否执行了父目录的创建，返回父目录存在与否的最终状态
	 * true 存在
	 * false 不存在
	 */
	public static boolean createParentDir(Path path) {
		//P1-12: 不带目录的相对路径(如 "out.txt")的 getParent() 返回 null,
		//原实现最后一行把 null 直接喂给 Files.exists 抛 NPE。
		//评审修复(2026-09-23): 先 toAbsolutePath 再取父——不带目录的文件名, 其实际父目录是进程当前目录(存在),
		//上一版直接 return false 与 javadoc"父目录存在与否"矛盾, 还让 copy() 把这种路径判成"父目录建不出来"
		//而不拷贝、也不给任何提示。toAbsolutePath().getParent() 两个问题一起解决。
		Path parent = path.toAbsolutePath().getParent();
		if (parent == null) { //仅根路径(如 "C:\\" 或 "/")会走到这里
			return Files.exists(path, NOFOLLOW_LINKS);
		}
		if (!Files.exists(parent, NOFOLLOW_LINKS)) {
			try {
				Files.createDirectories(parent);
			} catch (IOException e) {
				log.warn(format("create parent directory [{0}] failed", parent), e);
			}
		}
		return Files.exists(parent, NOFOLLOW_LINKS);
	}
	
	public static boolean createDir(Path path) {
		Optional.of(path)
				.ifPresent(dir -> {
					if (!Files.exists(dir, NOFOLLOW_LINKS)) {
						try {
							Files.createDirectories(dir);
						} catch (IOException e) {
							log.warn(format("create directory [{0}] failed", dir), e);
						}
					}
				});
		return Files.exists(path, NOFOLLOW_LINKS);
	}
	
	/**
	 * Delete a file if exists
	 * P2-21: 修复前 catch 后仍 return true——删除失败(如文件被占用/无权限)调用方也以为删成功了。
	 * 现返回 Files.deleteIfExists 的真实结果: 删除成功 true, 目标不存在或删失败 false。
	 *
	 * @param path
	 * @return
	 */
	public static boolean deleteFile(Path path) {
		Objects.requireNonNull(path, "path cannot be null!");
		try {
			return Files.deleteIfExists(path); //P2-21
		} catch (IOException e) {
			log.warn(format("Delete file {0} failed", path), e);
			return false; //P2-21
		}
	}
	
	/**
	 * Delete a file if exists
	 * P2-21: 同 Path 重载, 修复前删除失败也返回 true。
	 *
	 * @param path
	 * @return
	 */
	public static boolean deleteFile(String path) {
		Objects.requireNonNull(path, "path cannot be null!");
		try {
			return Files.deleteIfExists(Path.of(path)); //P2-21
		} catch (IOException e) {
			log.warn(format("Delete file {0} failed", path), e);
			return false; //P2-21
		}
	}
	
	/**
	 * Delete specified directory with its sub-dir and all of tis files
	 *
	 * @param path
	 * @return
	 */
	public static boolean deleteDirectory(String path) {
		Path directory = Paths.get(path);
		return deleteDirectory(directory);
	}
	
	public static boolean deleteDirectory(File path) {
		Path directory = path.toPath();
		return deleteDirectory(directory);
	}
	
	/**
	 * Delete specified directory with its sub-dir
	 *
	 * @param path
	 * @return boolean 删除成功与否
	 */
	public static boolean deleteDirectory(Path path) {
		if (!Files.isDirectory(path, NOFOLLOW_LINKS)) {
			log.error("{} is not a directory!", path);
			return false;
		}
		try {
			Files.walkFileTree(path, new SimpleFileVisitor<Path>() {
				@Override
				public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
					Files.delete(file);
					return FileVisitResult.CONTINUE;
				}
				
				@Override
				public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
					Files.delete(dir);
					return FileVisitResult.CONTINUE;
				}
			});
			return true;
		} catch (IOException e) {
			log.warn("Delete path " + path + " failed", e);
			return false;
		}
	}
	
	/**
	 * 将source文件移动到targetFolder
	 *
	 * @param source
	 * @param targetFolder
	 * @return
	 */
	public static void move(Path source, Path targetFolder) throws IOException {
		move(source, targetFolder, null);
	}
	
	/**
	 * 将source文件移动到targetFolder,并重命名为renameTo
	 *
	 * @param source
	 * @param targetFolder
	 * @param renameTo
	 * @return
	 */
	public static void move(Path source, Path targetFolder, String renameTo) throws IOException {
		if (Files.notExists(source, NOFOLLOW_LINKS)) {
			return;
		}
		
		if (Files.notExists(targetFolder, NOFOLLOW_LINKS)) {
			try {
				Files.createDirectories(targetFolder);
			} catch (Throwable e) {
				String msg = format("Create directory[{0}] failed", targetFolder.toString());
				log.error(msg, e);
				throw new IOException(msg, e);
			}
		}
		try {
			Path targetFile = null;
			if (isNotBlank(renameTo)) {
				targetFile = targetFolder.resolve(renameTo);
			} else {
				targetFile = targetFolder.resolve(source.getFileName());
			}
			Files.move(source, targetFile, REPLACE_EXISTING);
		} catch (Throwable e) {
			String msg = format("Move file[{0}] to [{1}] failed.", source, targetFolder);
			log.error(msg, e);
			throw new IOException(msg, e);
		}
	}
	
	
	/**
	 * 获取根目录
	 *
	 * @param path
	 * @return
	 */
	public static Path getRootDirectory(Path path) {
		return Optional.ofNullable(path.getRoot())
				.map(root -> {
					StringBuilder pathStr = new StringBuilder();
					pathStr.append(root.toString());
					Optional.of(path.subpath(0, 1)).ifPresent(sub -> pathStr.append(sub));
					return Paths.get(pathStr.toString());
				}).orElseGet(() -> path.subpath(0, 1));
	}
	
	/**
	 * 将path代表的文件写入OutputStream
	 * P2-10: 修复前 out.write 抛 IOException 时, 循环后面的 inputStream.close() 永远执行不到,
	 * 源文件句柄泄漏到 GC 回收才释放。现用 try-with-resources 保证任何出口都关流。
	 *
	 * @param path
	 * @param out
	 * @throws IOException
	 */
	public static void copy(Path path, final OutputStream out) throws IOException {
		try (InputStream inputStream = Files.newInputStream(path, READ)) { //P2-10
			final byte[] buf = new byte[2048];
			int len;
			while ((len = inputStream.read(buf)) != -1) {
				out.write(buf, 0, len);
			}
		}
	}
	
/*	public static void copy(final InputStream in, final OutputStream out) throws IOException {
		final byte[] buf = new byte[2048];
		int len;
		while ((len = in.read(buf)) != -1) {
			out.write(buf, 0, len);
		}
	}*/
	
	
	/**
	 * Copy one file to another place
	 */
	public static boolean copy(Path copyFrom, Path copyTo, CopyOption... options) {
		boolean parentCreateResult = createParentDir(copyTo);
		if (parentCreateResult) {
			try (InputStream is = new FileInputStream(copyFrom.toFile())) {
				Files.copy(is, copyTo, options);
				return true;
			} catch (IOException e) {
				log.warn(format("copy from [{0}] to [{1}] failed!", copyFrom, copyTo), e);
			}
		}
		return false;
	}
	
	/**
	 * 通过NIO方式拷贝数据，每读取一部分数据就立刻写入输出流
	 *
	 * @param in
	 * @param out
	 * @throws IOException
	 */
	public static void copyPositive(InputStream in, OutputStream out) throws IOException {
		ReadableByteChannel inChannel = Channels.newChannel(in);
		WritableByteChannel outChannel = Channels.newChannel(out);
		
		ByteBuffer buffer = ByteBuffer.allocate(8192);
		int read;
		
		while ((read = inChannel.read(buffer)) > 0) {
			buffer.rewind();
			buffer.limit(read);
			
			while (read > 0) {
				read -= outChannel.write(buffer);
			}
			
			buffer.clear();
		}
	}
	
	public static void copyNegative(InputStream in, OutputStream out) throws IOException {
		ReadableByteChannel inChannel = Channels.newChannel(in);
		WritableByteChannel outChannel = Channels.newChannel(out);
		
		ByteBuffer buffer = ByteBuffer.allocate(8192);
		while (inChannel.read(buffer) != -1) {
			buffer.flip();
			outChannel.write(buffer);
			buffer.compact();
		}
		
		buffer.flip();
		while (buffer.hasRemaining()) {
			outChannel.write(buffer);
		}
		inChannel.close();
		outChannel.close();
	}
	
	/**
	 * 将数据从 InputStream 拷贝到 OutputStream，最后两个都关闭
	 *
	 * @param in
	 * @param out
	 * @throws IOException
	 */
	public static void copyAndClose(final InputStream in, final OutputStream out) throws IOException {
		try {
			copy(in, out);
			in.close();
			out.close();
		} catch (IOException ex) {
			closeSilently(in);
			closeSilently(out);
			throw ex;
		}
	}
	
	/**
	 * 保留文件的后缀，将文件名前缀替换为随机字符串+日期
	 *
	 * @param fileName
	 * @return String 随机生成的文件名
	 */
	public static String randomFileName(String fileName) {
		if (isBlank(fileName)) {
			return "";
		}
		int dotIndex = fileName.lastIndexOf(".");
		String suffix = dotIndex == -1 ? "" : fileName.substring(dotIndex);
		String baseName = RandomStringUtils.randomAlphanumeric(16);
		String timeSuffix = LocalDateTime.now().format(ofPattern("yyyyMMddHHmmss"));
		return String.join("", baseName, timeSuffix, suffix);
	}
	
	public static void closeSilently(final Closeable closeable) {
		try {
			if (closeable != null) {
				closeable.close();
			}
		} catch (IOException e) {
			log.warn(e.getMessage());
		}
	}
	
	public static BufferedReader toBufferedReader(InputStream in) {
		return new BufferedReader(new InputStreamReader(in, UTF_8));
	}
	
	public static BufferedReader toBufferedReader(InputStream in, Charset charset) {
		return new BufferedReader(new InputStreamReader(in, charset));
	}
	
	public static ByteArrayInputStream toByteArrayInputStream(File file) throws IOException {
		return new ByteArrayInputStream(Files.readAllBytes(file.toPath()));
	}
	
	/**
	 * 在临时目录创建指定后缀的文件
	 *
	 * @param suffix
	 * @return
	 * @throws IOException
	 */
	public static File tempFile(String suffix) throws IOException {
		if (suffix != null && suffix.indexOf(".") != 0) {
			suffix = "." + suffix;
		}
		return File.createTempFile(RandomStringUtils.randomAlphanumeric(16), suffix);
	}
	
	/**
	 * 在临时目录创建指定文件名和后缀的文件 java.io.tmpdir
	 *
	 * @param fileName
	 * @param suffix
	 * @return
	 * @throws IOException
	 */
	public static File tempFile(String fileName, String suffix) throws IOException {
		Objects.requireNonNull(fileName, "fileName 不可以为null哦");
		if (suffix != null && suffix.indexOf(".") != 0) {
			suffix = "." + suffix;
		}
		//P2-12: 修复前 suffix 传 null 时 fileName + suffix 拼出字面量 "null"
		//(实测 ...wprobenull), 临时文件名带脏后缀; null 视作无后缀
		String tail = suffix == null ? "" : suffix;
		String tempDir = System.getProperty("java.io.tmpdir");
		return Paths.get(tempDir, fileName + tail).toFile();
	}
	
	/**
	 * 获取文件大小 如果path代表一个目录，获取目录中所有文件大小之和
	 *
	 * @param path
	 * @return
	 */
	public static long length(Path path) {
		return FileUtils.sizeOf(path.toFile());
	}
	
	
	/**
	 * Gets the contents of an <code>InputStream</code> as a <code>byte[]</code>.
	 * <p>
	 * This method buffers the input internally, so there is no need to use a
	 * <code>BufferedInputStream</code>.
	 * <p>
	 * 注意实现与下方 javadoc 标签的既成契约：input 为 null 时返回空数组（不抛
	 * NullPointerException）；读失败抛 {@link IORuntimeException}（不抛受检 IOException）。
	 * 此语义为历史行为，被仓库内多处调用依赖，改动需另行评审。
	 *
	 * @param input the <code>InputStream</code> to read from（为 null 时返回空数组）
	 * @return the requested byte array
	 * @throws IORuntimeException if an I/O error occurs
	 */
	public static byte[] toByteArray(final InputStream input) {
		if (input == null) {
			return new byte[0];
		}
		byte[] initialBuffer = new byte[MIN_BUFFER_SIZE];
		int read = 0;
		try {
			read = input.read(initialBuffer);
		} catch (IOException e) {
			log.warn(e.getMessage());
			throw new IORuntimeException(e);
		}
		
		//input已结束才允许直接返回空数组
		//注意: read 返回值小于缓冲区长度是 InputStream 契约允许的行为(分段/慢速流),
		//不代表流结束——只有 -1 才是 EOF, 所以其余情况一律继续累积读取直到读完
		if (read == -1) {
			return new byte[0];
		}
		
		//把第一次读到的部分写入 output, 再从当前位置继续读剩下的
		try (final ByteArrayOutputStream output = new ByteArrayOutputStream()) {
			output.write(initialBuffer, 0, read);
			copy(input, output);
			return output.toByteArray();
		} catch (IOException e) {
			log.warn(e.getMessage());
			throw new IORuntimeException(e);
		}
	}
	
	/**
	 * 从channel中读取数据
	 *
	 * @param channel
	 * @return byte[]
	 * @throws IOException
	 */
	public static byte[] toByteArray(final ByteChannel channel) throws IOException {
		//P1-11: 原实现两处错误——(1)短读时 return buffer.array() 把整个 1024 缓冲区原样交出,
		//尾部 0 填充被当成数据; (2)只 read 一次, 大文件必截断。
		//ByteChannel.read 与 InputStream.read 同契约: 返回小于请求长度是合法行为, 只有 -1 才是结束。
		try (final ByteArrayOutputStream output = new ByteArrayOutputStream(DEFAULT_BUFFER_SIZE)) {
			ByteBuffer buffer = ByteBuffer.allocate(DEFAULT_BUFFER_SIZE);
			int read;
			int zeroReads = 0;
			while ((read = channel.read(buffer)) != -1) {
				if (read > 0) {
					//只取真正读到的前 read 个字节
					output.write(buffer.array(), 0, read);
					zeroReads = 0;
				} else {
					//评审修复(2026-09-23): read()==0 对非阻塞通道是合法返回, 原循环只认 -1 会永久自旋占核。
					//连续大量 0 读说明没有进展(通道未就绪/误用), 报错退出而不是死转
					if (++zeroReads > 10_000) {
						throw new IOException("ByteChannel 连续返回 0 字节读取(疑似非阻塞通道未就绪), 已读取 "
								+ output.size() + " 字节后中止");
					}
				}
				buffer.clear();
			}
			return output.toByteArray();
		}
	}
	
	/**
	 * Copies bytes from an <code>InputStream</code> to an
	 * <code>OutputStream</code>.
	 * <p>
	 * This method buffers the input internally, so there is no need to use a
	 * <code>BufferedInputStream</code>.
	 * <p>
	 * Large streams (over 2GB) will return a bytes copied value of
	 * <code>-1</code> after the copy has completed since the correct
	 * number of bytes cannot be returned as an int. For large streams
	 * use the <code>copyLarge(InputStream, OutputStream)</code> method.
	 *
	 * @param input  the <code>InputStream</code> to read from
	 * @param output the <code>OutputStream</code> to write to
	 * @return the number of bytes copied, or -1 if &gt; Integer.MAX_VALUE
	 * @throws NullPointerException if the input or output is null
	 * @throws IOException          if an I/O error occurs
	 * @since 1.1
	 */
	public static int copy(final InputStream input, final OutputStream output) throws IOException {
		final long count = copyLarge(input, output);
		if (count > Integer.MAX_VALUE) {
			return -1;
		}
		return (int) count;
	}
	
	/**
	 * Copies bytes from an <code>InputStream</code> to an <code>OutputStream</code> using an internal buffer of the
	 * given size.
	 * <p>
	 * This method buffers the input internally, so there is no need to use a <code>BufferedInputStream</code>.
	 * <p>
	 *
	 * @param input      the <code>InputStream</code> to read from
	 * @param output     the <code>OutputStream</code> to write to
	 * @param bufferSize the bufferSize used to copy from the input to the output
	 * @return the number of bytes copied
	 * @throws NullPointerException if the input or output is null
	 * @throws IOException          if an I/O error occurs
	 * @since 2.5
	 */
	public static long copy(final InputStream input, final OutputStream output, final int bufferSize)
			throws IOException {
		return copyLarge(input, output, new byte[bufferSize]);
	}
	
	/**
	 * Copies bytes from a large (over 2GB) <code>InputStream</code> to an
	 * <code>OutputStream</code>.
	 * <p>
	 * This method buffers the input internally, so there is no need to use a
	 * <code>BufferedInputStream</code>.
	 * <p>
	 * The buffer size is given by {@link #DEFAULT_BUFFER_SIZE}.
	 *
	 * @param input  the <code>InputStream</code> to read from
	 * @param output the <code>OutputStream</code> to write to
	 * @return the number of bytes copied
	 * @throws NullPointerException if the input or output is null
	 * @throws IOException          if an I/O error occurs
	 * @since 1.3
	 */
	public static long copyLarge(final InputStream input, final OutputStream output)
			throws IOException {
		return copy(input, output, DEFAULT_BUFFER_SIZE);
	}
	
	
	/**
	 * Copies bytes from a large (over 2GB) <code>InputStream</code> to an
	 * <code>OutputStream</code>.
	 * <p>
	 * This method uses the provided buffer, so there is no need to use a
	 * <code>BufferedInputStream</code>.
	 * <p>
	 *
	 * @param input  the <code>InputStream</code> to read from
	 * @param output the <code>OutputStream</code> to write to
	 * @param buffer the buffer to use for the copy
	 * @return the number of bytes copied
	 * @throws NullPointerException if the input or output is null
	 * @throws IOException          if an I/O error occurs
	 * @since 2.2
	 */
	public static long copyLarge(final InputStream input, final OutputStream output, final byte[] buffer)
			throws IOException {
		long count = 0;
		int n;
		while (EOF != (n = input.read(buffer))) {
			output.write(buffer, 0, n);
			count += n;
		}
		return count;
	}
	
	/**
	 * 列出指定目录下所有普通文件
	 *
	 * @param dir
	 * @return List<String>
	 */
	public static List<String> listFileNames(String dir) {
		List<String> fileList = new ArrayList<>();
		try (DirectoryStream<Path> stream = Files.newDirectoryStream(Paths.get(dir))) {
			for (Path path : stream) {
				if (!Files.isDirectory(path)) {
					fileList.add(path.getFileName().toString());
				}
			}
		} catch (IOException e) {
			log.warn(e.getMessage());
			throw new RuntimeException(e);
		}
		return fileList;
	}
	
	/**
	 * 返回指定目录下所有普通文件对象
	 *
	 * @param dir
	 * @return List<File>
	 */
	public static List<File> listFiles(String dir) {
		List<File> fileList = new ArrayList<>();
		try (DirectoryStream<Path> stream = Files.newDirectoryStream(Paths.get(dir))) {
			for (Path path : stream) {
				if (!Files.isDirectory(path)) {
					fileList.add(path.toFile());
				}
			}
		} catch (IOException e) {
			log.warn(e.getMessage());
			throw new RuntimeException(e);
		}
		return fileList;
	}
	
	/**
	 * 从指定目录开始, 递归列出所有文件以及子目录下的文件
	 *
	 * @param dir
	 * @param depth
	 * @return List<String>
	 */
	public static List<String> listFileNames(String dir, int depth) {
		try {
			try (Stream<Path> stream = Files.walk(Paths.get(dir), depth)) {
				return stream.filter(path -> !Files.isDirectory(path))
						.map(Path::getFileName)
						.map(Path::toString)
						.collect(Collectors.toList());
			}
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}
	
	/**
	 * 从指定目录开始, 递归列出所有文件以及子目录下的文件
	 *
	 * @param dir
	 * @param depth
	 * @return List<File>
	 */
	public static List<File> listFiles(String dir, int depth) {
		try {
			try (Stream<Path> stream = Files.walk(Paths.get(dir), depth)) {
				return stream.filter(path -> !Files.isDirectory(path))
						.map(Path::getFileName)
						.map(Path::toFile)
						.collect(Collectors.toList());
			}
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}
	
	/**
	 * 列出classpath下指定目录及其子目录中的所有文件
	 *
	 * @param classpathDir
	 * @return List<String>
	 */
	public static List<String> listClasspathFileNames(String classpathDir) {
		ResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
		if (!classpathDir.startsWith(DIR_SEPARATOR)) {
			classpathDir =
					CLASSPATH_PREFIX + DIR_SEPARATOR + classpathDir + DIR_SEPARATOR + "**" + DIR_SEPARATOR + "*.*";
		} else {
			classpathDir = CLASSPATH_PREFIX + classpathDir + DIR_SEPARATOR + "**" + DIR_SEPARATOR + "*.*";
		}
		try {
			Resource[] resources = resolver.getResources(classpathDir);
			List<String> fileNames = Arrays.asList(resources)
					.stream()
					.map(Resource::getFilename)
					.collect(toList());
			return fileNames;
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}
	
	/**
	 * 列出classpath下指定目录及其子目录中的所有文件
	 *
	 * @param classpathDir
	 * @param filePattern
	 * @return List<String>
	 */
	public static List<String> listClasspathFileNames(String classpathDir, String filePattern) {
		filePattern = (isBlank(filePattern) ? "*.*" : filePattern);
		ResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
		if (!classpathDir.startsWith(DIR_SEPARATOR)) {
			classpathDir =
					CLASSPATH_PREFIX + DIR_SEPARATOR + classpathDir + DIR_SEPARATOR + "**" + DIR_SEPARATOR + filePattern;
		} else {
			classpathDir = CLASSPATH_PREFIX + classpathDir + DIR_SEPARATOR + "**" + DIR_SEPARATOR + filePattern;
		}
		try {
			Resource[] resources = resolver.getResources(classpathDir);
			List<String> fileNames = Arrays.asList(resources)
					.stream()
					.map(Resource::getFilename)
					.collect(toList());
			return fileNames;
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}
	
	/**
	 * 返回文件的后缀, 包含前面的.号
	 *
	 * @param file
	 * @return String
	 */
	public static String suffix(File file) {
		if (file == null) {
			return null;
		}
		
		String fileName = file.getName();
		return suffix(fileName);
	}
	
	/**
	 * 返回文件的后缀, 包含前面的.号
	 *
	 * @param fileName
	 * @return String
	 */
	public static String suffix(String fileName) {
		if (isBlank(fileName)) {
			return null;
		}
		
		int index = fileName.lastIndexOf(".");
		if (index != -1) {
			return fileName.substring(index);
		}
		
		return null;
	}
	
	/**
	 * 检查文件名是否出现了不允许出现的特殊字符
	 *
	 * @param filename
	 * @return
	 */
	public static boolean isInvalidFilename(String filename) {
		if (isBlank(filename)) {
			return false;
		}
		
		/*
		 * matches() 是全字符串匹配，只有整个文件名都是特殊字符才返回 true。
		 * 如果文件名中混有普通字符和特殊字符（如 file<name.txt），会返回 false，即认为合法。
		 * 应改用 find()：
		 */
		return INVALID_FILENAME_PATTERN.matcher(filename).find();
	}
	
	/**
	 * 检查文件大小始否超过阈值
	 *
	 * @param data 文件的byte数组
	 * @param size 限制文件大小不能拆过size
	 * @param unit 单位, gb, g, mb, m, kb, k,
	 * @return boolean
	 */
	public static boolean isExceedLimitSize(byte[] data, long size, String unit) {
		requireNonNull(data, "data cannot be null!");
		SizeUnit sizeUnit = SizeUnit.parse(unit);
		if (sizeUnit == null) {
			return false;
		}
		
		long limitBytes = sizeUnit.toBytes(size);
		return data.length > limitBytes;
	}
	
	/**
	 * 检查文件大小始否超过阈值
	 *
	 * @param file 文件
	 * @param size 限制文件大小不能拆过size
	 * @param unit 单位, gb, g, mb, m, kb, k,
	 * @return boolean
	 */
	public static boolean isExceedLimitSize(File file, long size, String unit) {
		requireNonNull(file, "data cannot be null!");
		if (!file.exists()) {
			return false;
		}
		
		//P2-30: 修复前用 Files.readAllBytes 把整个文件读进堆, 只为拿一个长度
		//(实测判断 80MB 文件是否超 1MB 要把 80MB 全读进来); 只需元数据, 用 file.length()。
		return isExceedLimitSize(file.length(), size, unit);
	}
	
	/**
	 * 检查文件大小始否超过阈值
	 *
	 * @param fileSize 文件大小(bytes数)
	 * @param size     限制文件大小不能拆过size
	 * @param unit     单位, gb, g, mb, m, kb, k,
	 * @return boolean
	 */
	public static boolean isExceedLimitSize(long fileSize, long size, String unit) {
		SizeUnit sizeUnit = SizeUnit.parse(unit);
		if (sizeUnit == null) {
			return false;
		}
		
		long limitBytes = sizeUnit.toBytes(size);
		return fileSize > limitBytes;
	}
	
	/**
	 * 检查文件大小在给定的范围内
	 *
	 * @param data           文件的byte数组
	 * @param lowerBound     文件大小下限, 必须>=lowerBound
	 * @param lowerBoundUnit 单位, k kb m mb g gb
	 * @param upperBound     文件大小上限, 必须<=lowerBound
	 * @param upperBoundUnit 单位, k kb m mb g gb
	 * @return boolean
	 */
	public static boolean isBetweenLimitSize(byte[] data, long lowerBound, String lowerBoundUnit, long upperBound,
	                                         String upperBoundUnit) {
		requireNonNull(data, "data cannot be null!");
		return isBetweenLimitSize(data.length, lowerBound, lowerBoundUnit, upperBound, upperBoundUnit);
	}
	
	/**
	 * 检查文件大小始否超过阈值
	 *
	 * @param file           文件
	 * @param lowerBound     文件大小下限, 必须>=lowerBound
	 * @param lowerBoundUnit 单位, k kb m mb g gb
	 * @param upperBound     文件大小上限, 必须<=lowerBound
	 * @param upperBoundUnit 单位, k kb m mb g gb
	 * @return boolean
	 */
	public static boolean isBetweenLimitSize(File file, long lowerBound, String lowerBoundUnit, long upperBound,
	                                         String upperBoundUnit) {
		requireNonNull(file, "data cannot be null!");
		if (!file.exists()) {
			return false;
		}
		
		//P2-30: 同 isExceedLimitSize(File)——修复前 readAllBytes 整个文件进堆只为拿长度
		return isBetweenLimitSize(file.length(), lowerBound, lowerBoundUnit, upperBound, upperBoundUnit);
	}
	
	/**
	 * 检查文件大小始否超过阈值
	 *
	 * @param fileSize       文件大小(bytes数)
	 * @param lowerBound     文件大小下限, 必须>=lowerBound
	 * @param lowerBoundUnit 单位, k kb m mb g gb
	 * @param upperBound     文件大小上限, 必须<=lowerBound
	 * @param upperBoundUnit 单位, k kb m mb g gb
	 * @return boolean
	 */
	public static boolean isBetweenLimitSize(long fileSize, long lowerBound, String lowerBoundUnit, long upperBound,
	                                         String upperBoundUnit) {
		SizeUnit lowerBoundSizeUnit = SizeUnit.parse(lowerBoundUnit);
		
		long lowerBoundBytes = lowerBoundSizeUnit.toBytes(lowerBound);
		if (fileSize < lowerBoundBytes) {
			return false;
		}
		
		SizeUnit upperBoundSizeUnit = SizeUnit.parse(upperBoundUnit);
		long upperBoundBytes = upperBoundSizeUnit.toBytes(upperBound);
		if (fileSize > upperBoundBytes) {
			return false;
		}
		
		return true;
	}
	
	/**
	 * 拷贝文件到临时目录下, 如果sourceFileName在磁盘上存在, 先读磁盘上; 如果在磁盘上不存在, 尝试读Jar文件中的
	 *
	 * @param sourceFileName
	 * @return Path 拷贝后得到的文件
	 */
	public static Path fileCopy(String sourceFileName) {
		Objects.requireNonNull(sourceFileName);
		Path sourcePath = Paths.get(sourceFileName);
		if (sourcePath.toFile().exists()) {
			return fileCopy(sourcePath);
		}
		
		InputStream inputStream = readClasspathFileAsInputStream(sourceFileName);
		return fileCopy(inputStream, FilenameUtils.getExtension(sourceFileName));
	}
	
	/**
	 * 拷贝一个磁盘上的文件到临时目录下, classpath下的文件本方法不适用
	 *
	 * @param sourcePath
	 * @return Path
	 */
	public static Path fileCopy(Path sourcePath) {
		Objects.requireNonNull(sourcePath);
		String fileName = sourcePath.getFileName().toString();
		String suffix = FilenameUtils.getExtension(fileName);
		try {
			Path destPath = tempFile(suffix).toPath();
			Files.copy(sourcePath, destPath, REPLACE_EXISTING);
			return destPath;
		} catch (IOException e) {
			log.error("Failed to copy file {} ", fileName);
			throw new FileCopyException(e);
		}
	}
	
	/**
	 * 拷贝一个InputStream代表的文件到临时目录下
	 *
	 * @param in
	 * @param suffix
	 * @return Path
	 */
	public static Path fileCopy(InputStream in, String suffix) {
		Objects.requireNonNull(in);
		try {
			Path destPath = tempFile(suffix).toPath();
			Files.copy(in, destPath, REPLACE_EXISTING);
			return destPath;
		} catch (IOException e) {
			log.error("Failed to copy file ");
			throw new FileCopyException(e);
		}
	}
	
	/**
	 * 返回文件名后缀 <pre> foo.txt --&gt; "txt" a/b/c.jpg --&gt; "jpg" a/b.txt/c
	 * --&gt; "" a/b/c --&gt; "" </pre>
	 *
	 * @param filename
	 * @return
	 */
	public static String fileExtension(String filename) {
		return FilenameUtils.getExtension(filename);
	}
	
	/**
	 * 从命令行不断读取用户输入
	 *
	 * @param consumer
	 */
	public static void readUserInput(Consumer<String> consumer) {
		Scanner sc = new Scanner(System.in);
		while (true) {
			System.out.print("请输入命令（输入'exit'以退出）: ");
			String input = sc.nextLine();
			if ("exit".equals(input)) {
				break;
			}
			consumer.accept(input);
		}
	}
	
	/**
	 * 从命令行读取一次用户输入
	 *
	 * @param inputPrompt 输入提示
	 * @return String 用户输入的内容
	 */
	public static String readUserInputOnce(String inputPrompt) {
		//Scanner用完不要关闭, sc.close()实际关闭的是System.in, 所以即使每次方法里面重新new Scanner也没用, 不能再重新读取了
		Scanner sc = new Scanner(System.in);
		System.out.print(inputPrompt);
		return sc.nextLine();
	}
	
	/**
	 * 另起一个线程读取用户输入, 输入exit退出
	 *
	 * @param prompt   控制台打印的提示语
	 * @param consumer 用户的输入会传给这个consumer去消费
	 */
	public static void slientUserInput(String prompt, Consumer<String> consumer) {
		new Thread(() -> {
			Scanner sc = new Scanner(System.in);
			while (true) {
				System.out.print(prompt);
				String input = sc.nextLine();
				if ("exit".equals(input)) {
					break;
				}
				consumer.accept(input);
			}
		}, "等待用户输入线程").start();
	}
}