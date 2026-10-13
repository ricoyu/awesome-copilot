package com.awesomecopilot.common.lang.resource;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * PropertyReader 必填配置 fail-fast 契约测试。
 *
 * @author Rico Yu ricoyu520@gmail.com
 */
public class PropertyReaderRequiredTest {

	private final PropertyReader reader = new PropertyReader("property-reader-required");

	@Test
	public void testRequireStringReturnsTrimmedValue() {
		assertThat(reader.requireString("required.string")).isEqualTo("configured-value");
	}

	@Test
	public void testLegacyGettersKeepTheirMissingValueContract() {
		assertThat(reader.getString("missing.key")).isNull();
		assertThat(reader.getInt("missing.key")).isEqualTo(-1);
		assertThat(reader.getInt("invalid.int")).isEqualTo(-1);
	}

	@Test
	public void testRequireStringFailsWithResourceKeyAndSearchLocations() {
		assertThatThrownBy(() -> reader.requireString("missing.key"))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("property-reader-required")
				.hasMessageContaining("missing.key")
				.hasMessageContaining("classpath:property-reader-required.properties")
				.hasMessageContaining("config")
				.hasMessageContaining("property-reader-required.properties");
	}

	@Test
	public void testRequireStringFailsForBlankValues() {
		assertThatThrownBy(() -> reader.requireString("empty.value"))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("empty.value");
	}

	@Test
	public void testRequireIntParsesValueAndReportsInvalidValue() {
		assertThat(reader.requireInt("required.int")).isEqualTo(42);

		assertThatThrownBy(() -> reader.requireInt("invalid.int"))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("invalid.int")
				.hasMessageContaining("not-a-number")
				.hasCauseInstanceOf(NumberFormatException.class);
	}

	@Test
	public void testRequireStringListRejectsMissingAndEmptyLists() {
		assertThat(reader.requireStringList("required.list"))
				.containsExactly("host-a:9300", "host-b:9300");

		assertThatThrownBy(() -> reader.requireStringList("empty.list"))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("empty.list")
				.hasMessageContaining("有效列表项");
	}

	@Test
	public void testGetMapPreservesColonsAndUsesEmptyStringForExplicitlyEmptyValue() {
		Map<String, String> values = reader.getMap("map.values");

		assertThat(values)
				.containsEntry("ACC", "http://10.0.0.1:9200")
				.containsEntry("CMTSCC", "")
				.containsEntry("NO_SEPARATOR", null);
	}

	@Test
	public void testGetBooleanAcceptsCommonTrueAndFalseRepresentations() {
		for (int i = 0; i < 6; i++) {
			assertThat(reader.getBoolean("boolean.true." + i)).isTrue();
			assertThat(reader.getBoolean("boolean.false." + i)).isFalse();
		}
	}

	@Test
	public void testGetBooleanInvalidValueFallsBackToDefault() {
		assertThat(reader.getBoolean("boolean.invalid")).isFalse();
		assertThat(reader.getBoolean("boolean.invalid", true)).isTrue();
		assertThat(reader.getBoolean("boolean.blank", true)).isTrue();
		assertThat(reader.getBoolean("missing.boolean", true)).isTrue();
	}

	@Test
	public void testMissingResourceErrorNamesAllSearchLocations() {
		String resource = "missing-property-reader-" + ProcessHandle.current().pid();
		PropertyReader missingReader = new PropertyReader(resource);

		assertThatThrownBy(() -> missingReader.requireString("required.key"))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining(resource + ".properties")
				.hasMessageContaining(Paths.get(System.getProperty("user.dir"), resource + ".properties")
						.toAbsolutePath().normalize().toString())
				.hasMessageContaining(Paths.get(System.getProperty("user.dir"), "config", resource + ".properties")
						.toAbsolutePath().normalize().toString())
				.hasMessageContaining("required.key");
	}

	@Test
	public void testClearResourceBundleCacheReloadsClasspathForNewInstances() throws Exception {
		String resource = "property-reader-reload-" + ProcessHandle.current().pid();
		Path resourceFile = Paths.get("target", "test-classes", resource + ".properties");
		Files.createDirectories(resourceFile.getParent());
		PropertyReader.clearResourceBundleCache();
		try {
			Files.writeString(resourceFile, "value=before\n", StandardCharsets.UTF_8);
			PropertyReader original = new PropertyReader(resource);
			assertThat(original.getString("value")).isEqualTo("before");

			Files.writeString(resourceFile, "value=after\n", StandardCharsets.UTF_8);
			assertThat(new PropertyReader(resource).getString("value"))
					.as("JDK ResourceBundle 缓存未清除时，新建 reader 仍读取缓存内容")
					.isEqualTo("before");
			assertThat(original.getString("value"))
					.as("清缓存也不会修改已创建 reader 持有的 bundle")
					.isEqualTo("before");

			PropertyReader.clearResourceBundleCache();
			assertThat(new PropertyReader(resource).getString("value"))
					.as("清除 ResourceBundle 缓存后，新建 reader 应重新读取 classpath 文件")
					.isEqualTo("after");
		} finally {
			Files.deleteIfExists(resourceFile);
			PropertyReader.clearResourceBundleCache();
		}
	}
}
