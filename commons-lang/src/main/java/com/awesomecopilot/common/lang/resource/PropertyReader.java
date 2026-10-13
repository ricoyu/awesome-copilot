package com.awesomecopilot.common.lang.resource;

import com.awesomecopilot.common.lang.utils.DateUtils;
import com.google.common.collect.Sets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.PropertyResourceBundle;
import java.util.ResourceBundle;
import java.util.Set;

import static java.util.Collections.emptyList;
import static java.util.Collections.emptyMap;
import static org.apache.commons.lang3.StringUtils.isBlank;
import static org.apache.commons.lang3.StringUtils.isNotBlank;

/**
 * 读取属性文件帮助类
 * <p>
 * Copyright: Copyright (c) 2019-10-15 9:08
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class PropertyReader {
	
	private static final Logger logger = LoggerFactory.getLogger(PropertyReader.class);
	
	private static final String WORKING_DIR = System.getProperty("user.dir");
	
	private static final String FILE_SEPRATOR = System.getProperty("file.separator");
	
	/**
	 * 属性文件后缀, 不是CLASSPATH下的属性文件需要用全路径名称
	 */
	private static final String RESOURCE_SUFFIX = ".properties";
	
	/**
	 * 这三个ResourceBundle优先级: 低 -- 高
	 * resourceBundle classpath root下
	 * resourceBundle2 工作目录下
	 * resourceBundle3 工作目录的config目录
	 */
	private ResourceBundle resourceBundle = null;
	private ResourceBundle resourceBundle2 = null;
	private ResourceBundle resourceBundle3 = null;
	private String resourceName;
	
	public PropertyReader(String resource) {
		if (isBlank(resource)) {
			throw new IllegalArgumentException("配置资源名不能为空");
		}
		this.resourceName = resource;
		try {
			//默认读resource.properties
			this.resourceBundle = ResourceBundle.getBundle(resource);
		} catch (MissingResourceException e) {
			if (logger.isDebugEnabled()) {
				logger.debug("classpath 中找不到配置资源 {}", resource + RESOURCE_SUFFIX);
			}
		}
		try {
			//P2-8: 修复前 FileInputStream 交给 PropertyResourceBundle 后就没人关——
			//PropertyResourceBundle 没有 close()(JDK 21 javap 确认), 句柄要等 Cleaner/GC 才释放,
			//Windows 实测构造完成立刻删该文件会报"另一个程序正在使用此文件"。
			//bundle 在构造器里已把内容读完, try-with-resources 出块即关安全。
			try (FileInputStream in = new FileInputStream(WORKING_DIR + FILE_SEPRATOR + resource + RESOURCE_SUFFIX)) {
				this.resourceBundle2 = new PropertyResourceBundle(in);
			}
		} catch (IOException e) {
			if (logger.isDebugEnabled()) {
				logger.debug("工作目录中找不到或无法读取配置资源 {}", getWorkingDirectoryPath(resource));
			}
		}
		try {
			try (FileInputStream in = new FileInputStream(WORKING_DIR + FILE_SEPRATOR + "config" + FILE_SEPRATOR + resource + RESOURCE_SUFFIX)) {
				this.resourceBundle3 = new PropertyResourceBundle(in); //P2-8: 同上
			}
		} catch (IOException e) {
			if (logger.isDebugEnabled()) {
				logger.debug("config 目录中找不到或无法读取配置资源 {}", getConfigDirectoryPath(resource));
			}
		}
		if (!isResourcePresent()) {
			logger.warn("未找到配置资源 [{}]，已搜索位置: {}", resource, getSearchedLocations());
		}
	}
	
	public PropertyReader() {
	}

	/**
	 * 清除本类加载器的 JDK ResourceBundle 缓存，使后续新建的 PropertyReader 能重新读取 classpath 配置。
	 * 工作目录配置每次构造实例都会重新读取，不受该缓存影响。
	 * 已创建的 PropertyReader 实例不会更新；持有旧实例或据此初始化的静态状态仍需由调用方重建或重启。
	 */
	public static void clearResourceBundleCache() {
		ResourceBundle.clearCache(PropertyReader.class.getClassLoader());
	}
	
	/**
	 * 判断是否找打了resource文件
	 * @return
	 */
	public boolean resourceExists() {
		return resourceBundle != null || resourceBundle2 != null || resourceBundle3 != null;
	}
	
	/**
	 * 返回属性对应的int值，值不存在或者不是数字则返回-1
	 *
	 * @param property
	 * @return int
	 */
	public int getInt(String property) {
		if (!isResourcePresent()) {
			return -1;
		}
		String value = getString(property);
		if (value == null || "".equals(value.trim())) {
			return -1;
		}
		try {
			return Integer.parseInt(value);
		} catch (NumberFormatException e) {
			logger.error("配置 [{}] 的属性 [{}] 值 [{}] 不是合法整数；已搜索位置: {}",
					resourceName, property, value, getSearchedLocations(), e);
		}
		return -1;
	}

	/**
	 * 获取必填字符串配置。属性缺失或为空白时抛出包含资源名、属性名和搜索位置的异常。
	 *
	 * @param property 属性名
	 * @return 去除首尾空格后的属性值
	 * @throws IllegalStateException 配置资源或必填属性缺失、属性值为空白时
	 */
	public String requireString(String property) {
		String value = getString(property);
		if (isBlank(value)) {
			throw missingRequiredProperty(property);
		}
		return value;
	}

	/**
	 * 获取必填整数配置。缺失、空白或非整数值均 fail-fast。
	 *
	 * @param property 属性名
	 * @return 配置整数值
	 * @throws IllegalStateException 配置缺失或不是合法整数时
	 */
	public int requireInt(String property) {
		String value = requireString(property);
		try {
			return Integer.parseInt(value);
		} catch (NumberFormatException e) {
			throw new IllegalStateException(String.format(
					"配置资源 [%s] 的必填属性 [%s] 值 [%s] 不是合法整数；已搜索位置: %s",
					resourceName, property, value, getSearchedLocations()), e);
		}
	}

	/**
	 * 获取必填的逗号分隔字符串列表。属性缺失、空白或不含有效列表项时 fail-fast。
	 *
	 * @param property 属性名
	 * @return 非空列表
	 * @throws IllegalStateException 配置缺失或不含有效列表项时
	 */
	public List<String> requireStringList(String property) {
		String value = requireString(property);
		List<String> values = getStrList(property);
		if (values.isEmpty()) {
			throw new IllegalStateException(String.format(
					"配置资源 [%s] 的必填属性 [%s] 不包含有效列表项，当前值为 [%s]；已搜索位置: %s",
					resourceName, property, value, getSearchedLocations()));
		}
		return values;
	}
	
	/**
	 * 返回属性对应的int值，值不存在或者不是数字则返回 defaultValue<p/>
	 * P2-7: 修复前本方法复用 getInt(property) 再判 value == -1 就返回默认值——
	 * 配置里真实写了 -1 时会被默认值顶掉（实测 getInt("probe.neg",5) 返回 5）。
	 * 现在直接读原始字符串自行解析：属性不存在/空白/解析失败才回默认值，其余原样返回。
	 * （单参 getInt(property) 以 -1 作"缺失"哨兵是 readme 已文档化的行为，保持不变。）
	 *
	 * @param property
	 * @param defaultValue
	 * @return
	 */
	public int getInt(String property, int defaultValue) {
		String value = getString(property);
		if (value == null || "".equals(value.trim())) {
			return defaultValue;
		}
		try {
			return Integer.parseInt(value.trim());
		} catch (NumberFormatException e) {
			logger.error("属性 {} 的值 [{}] 不是合法整数, 返回默认值 {}", property, value, defaultValue);
			return defaultValue;
		}
	}
	
	/**
	 * 属性不存在则返回null， 否则返回属性值（首位空格去掉）
	 *
	 * @param property
	 * @return String
	 */
	public String getString(String property) {
		String value = null;
		
		/*
		 * 先从 当前工作目录/config 下找
		 */
		if (resourceBundle3 != null) {
			try {
				value = resourceBundle3.getString(property);
			} catch (MissingResourceException e) {
			}
			if (value != null) {
				return value.trim();
			}
		}
		
		/*
		 * 再从 当前工作目录 下找
		 */
		if (resourceBundle2 != null) {
			try {
				value = resourceBundle2.getString(property);
			} catch (MissingResourceException e) {
			}
			if (value != null) {
				return value.trim();
			}
		}
		
		if (resourceBundle == null) {
			return null;
		}
		try {
			value = resourceBundle.getString(property);
		} catch (MissingResourceException e) {
			if (logger.isDebugEnabled()) {
				logger.debug("resourceBundle中没有对应的key: {}", property);
			}
		}
		return value == null ? null : value.trim();
	}
	
	/**
	 * 属性不存在或者属性值为空字符串，则返回默认值，否则返回属性值
	 *
	 * @param property
	 * @return String
	 */
	public String getString(String property, String defaultValue) {
		String value = getString(property);
		return empty(value) ? defaultValue : value;
	}
	
	/**
	 * 根据属性名获取属性值, 然后用逗号分隔, 去掉两边空格和空元素, 返回List
	 *
	 * @param property
	 * @return List<String>
	 */
	public List<String> getStrList(String property) {
		String value = getString(property);
		if (isBlank(value)) {
			return emptyList();
		}
		
		String[] values = value.split(",");
		List<String> items = new ArrayList<>();
		for (int i = 0; i < values.length; i++) {
			String item = values[i];
			if (isNotBlank(item)) {
				items.add(item.trim());
			}
		}
		return items;
	}
	
	/**
	 * 属性值是逗号隔开的字符串
	 *
	 * @param property
	 * @return Set
	 */
	public Set<String> getStringAsSet(String property) {
		if (!isResourcePresent()) {
			return Collections.emptySet();
		}
		String value = getString(property);
		if (empty(value)) {
			return Collections.emptySet();
		}
		
		String[] arr = split(value);
		return Sets.newHashSet(arr);
	}
	
	/**
	 * 属性不存在返回false。接受 true/yes/1/on 与 false/no/0/off（忽略大小写）。
	 *
	 * @param property
	 * @return boolean
	 */
	public boolean getBoolean(String property) {
		if (!isResourcePresent()) {
			return false;
		}
		String value = getString(property);
		
		if (empty(value)) {
			return false;
		}
		return parseBoolean(property, value, false);
	}
	
	/**
	 * 属性不存在返回默认值。接受 true/yes/1/on 与 false/no/0/off（忽略大小写）。
	 *
	 * @param property
	 * @return boolean
	 */
	public boolean getBoolean(String property, boolean defaultValue) {
		if (!isResourcePresent()) {
			return defaultValue;
		}
		String value = getString(property);
		return empty(value) ? defaultValue : parseBoolean(property, value, defaultValue);
	}
	
	public LocalDate getLocalDate(String property) {
		String dateVal = getString(property);
		return DateUtils.toLocalDate(dateVal);
	}
	
	/**
	 * 将逗号分隔的 key:value 属性转成Map<String, String>。
	 * 每项只在第一个冒号处分隔；有冒号但值为空时保留为空字符串，无冒号时值为null。
	 *
	 * @param property
	 * @return Map<String, String>
	 * @on
	 */
	public Map<String, String> getMap(String property) {
		String value = getString(property);
		if (isBlank(value)) {
			return emptyMap();
		}
		
		Map<String, String> resultMap = new HashMap<>();
		String[] keyValues = value.split(",");
		for (int i = 0; i < keyValues.length; i++) {
			String keyValue = keyValues[i];
			if (isBlank(keyValue)) {
				continue;
			}
			String[] keyValuePair = keyValue.split(":", 2);
			String key = keyValuePair[0].trim();
			if (isNotBlank(key)) {
				if (keyValuePair.length == 1) {
					resultMap.put(key, null);
				} else {
					resultMap.put(key, keyValuePair[1].trim());
				}
			}
		}
		
		return resultMap;
	}
	
	public String[] split(String value) {
		if (empty(value)) {
			return new String[0];
		}
		String[] tempArr = value.split(",");
		int actualElements = 0;
		for (int i = 0; i < tempArr.length; i++) {
			String str = tempArr[i];
			if (!empty(str)) {
				actualElements++;
				tempArr[i] = str.trim();
			}
		}
		
		String[] resultArr = new String[actualElements];
		for (int i = 0; i < resultArr.length; i++) {
			for (int j = 0; j < tempArr.length; j++) {
				String v = tempArr[j];
				if (!empty(v)) {
					resultArr[i] = v;
					tempArr[j] = null;
					break;
				}
			}
		}
		
		return resultArr;
	}
	
	
	private boolean empty(String value) {
		return value == null || "".equals(value.trim());
	}
	
	/**
	 * 表示默认三个位置下属性文件是否存在
	 *
	 * @return
	 */
	private boolean isResourcePresent() {
		return resourceBundle != null || resourceBundle2 != null || resourceBundle3 != null;
	}

	private IllegalStateException missingRequiredProperty(String property) {
		return new IllegalStateException(String.format(
				"配置资源 [%s] 缺少必填属性 [%s] 或其值为空；已搜索位置: %s",
				resourceName, property, getSearchedLocations()));
	}

	private boolean parseBoolean(String property, String value, boolean defaultValue) {
		String normalizedValue = value.trim().toLowerCase(Locale.ROOT);
		switch (normalizedValue) {
			case "true":
			case "yes":
			case "1":
			case "on":
				return true;
			case "false":
			case "no":
			case "0":
			case "off":
				return false;
			default:
				logger.warn("配置资源 [{}] 的布尔属性 [{}] 值 [{}] 无效，接受 true/yes/1/on 或 false/no/0/off；"
								+ "回退到默认值 {}。已搜索位置: {}",
						resourceName, property, value, defaultValue, getSearchedLocations());
				return defaultValue;
		}
	}

	private String getSearchedLocations() {
		if (resourceName == null) {
			return "无（使用了不加载资源的无参构造器）";
		}
		return String.format("classpath:%s%s, %s, %s",
				resourceName, RESOURCE_SUFFIX,
				getWorkingDirectoryPath(resourceName),
				getConfigDirectoryPath(resourceName));
	}

	private static Path getWorkingDirectoryPath(String resource) {
		return Paths.get(WORKING_DIR, resource + RESOURCE_SUFFIX).toAbsolutePath().normalize();
	}

	private static Path getConfigDirectoryPath(String resource) {
		return Paths.get(WORKING_DIR, "config", resource + RESOURCE_SUFFIX).toAbsolutePath().normalize();
	}
}
