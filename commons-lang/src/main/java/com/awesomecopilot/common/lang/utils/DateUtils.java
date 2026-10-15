package com.awesomecopilot.common.lang.utils;

import com.awesomecopilot.common.lang.constants.DateConstants;
import com.awesomecopilot.common.lang.exception.DateParseException;
import com.awesomecopilot.common.lang.exception.NoDateFormatFoundException;
import com.awesomecopilot.common.lang.exception.UnsupportedLocalDateFormatException;
import com.awesomecopilot.common.lang.exception.UnsupportedLocalTimeFormatException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.text.MessageFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.Objects;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.awesomecopilot.common.lang.constants.DateConstants.*;
import static com.awesomecopilot.common.lang.utils.SimpleDateFormatHolder.getSimpleDateFormat;
import static java.time.format.DateTimeFormatter.ofPattern;

/**
 * 最全, 功能最完整的DateUtils
 * <p>
 * Copyright: (C), 2019/11/7 9:25
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public final class DateUtils {

	private static final Logger log = LoggerFactory.getLogger(DateUtils.class);
	
	private static final Pattern MILLIS_PATTERN = Pattern.compile("\\d+");
	
	private DateUtils() {
	}
	
	/**
	 * 采用"yyyy-MM-dd HH:mm:ss"格式化当前时间, 时区为"Asia/Shanghai", Locale为CHINA
	 *
	 * @return String
	 */
	public static String formatNow() {
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(FMT_ISO_DATETIME);
		return simpleDateFormat.format(new Date());
	}
	
	/**
	 * 采用"yyyy-MM-dd HH:mm:ss"格式化Date对象, 时区为"Asia/Shanghai", Locale为CHINA
	 *
	 * @param date
	 * @return String
	 */
	public static String format(Date date) {
		if (date == null) {
			return null;
		}
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(FMT_ISO_DATETIME);
		return simpleDateFormat.format(date);
	}
	
	/**
	 * 根据指定的format格式化Date对象, 时区为"Asia/Shanghai", Locale为CHINA
	 *
	 * @param date
	 * @return String
	 */
	public static String format(Date date, String format) {
		if (date == null) {
			return null;
		}
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(format);
		return simpleDateFormat.format(date);
	}
	
	/**
	 * 根据指定的format格式化Date对象, 指定Locale
	 *
	 * @param date
	 * @param format
	 * @param locale
	 * @return
	 */
	public static String format(Date date, String format, Locale locale) {
		if (date == null) {
			return null;
		}
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(format, locale);
		return simpleDateFormat.format(date);
	}
	
	/**
	 * 采用"yyyy-MM-dd HH:mm:ss", 根据指定的时区格式化Date对象
	 *
	 * @param date
	 * @param timeZone
	 * @return String
	 */
	public static String format(Date date, TimeZone timeZone) {
		if (date == null) {
			return null;
		}
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(FMT_ISO_DATETIME, timeZone);
		return simpleDateFormat.format(date);
	}
	
	/**
	 * 根据指定格式及时区格式化Date对象
	 *
	 * @param date
	 * @param format
	 * @param timeZone
	 * @return String
	 */
	public static String format(Date date, String format, TimeZone timeZone) {
		if (date == null) {
			return null;
		}
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(format, timeZone);
		return simpleDateFormat.format(date);
	}
	
	/**
	 * 采用"yyyy-MM-dd HH:mm:ss", 指定的时区和locale格式化Date对象
	 *
	 * @param date
	 * @param timeZone
	 * @param locale
	 * @return String
	 */
	public static String format(Date date, TimeZone timeZone, Locale locale) {
		if (date == null) {
			return null;
		}
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(FMT_ISO_DATETIME, timeZone, locale);
		return simpleDateFormat.format(date);
	}
	
	/**
	 * 根据指定的format, 指定的时区和locale格式化Date对象
	 *
	 * @param date
	 * @param format
	 * @param timeZone
	 * @param locale
	 * @return String
	 */
	public static String format(Date date, String format, TimeZone timeZone, Locale locale) {
		if (date == null) {
			return null;
		}
		Objects.requireNonNull(format);
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(format, timeZone, locale);
		return simpleDateFormat.format(date);
	}
	
	/**
	 * 用yyyy-MM-dd格式化LocalDate对象
	 *
	 * @param localDate
	 * @return String
	 */
	public static String format(LocalDate localDate) {
		if (localDate == null) {
			return null;
		}
		
		return localDate.format(DTF_ISO_DATE);
	}
	
	/**
	 * 根据指定的format格式化LocalDate对象
	 *
	 * @param localDate
	 * @param format
	 * @return String
	 */
	public static String format(LocalDate localDate, String format) {
		if (localDate == null) {
			return null;
		}
		return localDate.format(ofPattern(format));
	}
	
	/**
	 * 根据指定的format格式化LocalDateTime对象
	 *
	 * @param localDateTime
	 * @param format
	 * @return String
	 */
	public static String format(LocalDateTime localDateTime, String format) {
		if (localDateTime == null) {
			return null;
		}
		return localDateTime.format(ofPattern(format));
	}
	
	/**
	 * 用ISO 日期格式化 yyyy-MM-dd HH:mm:ss
	 *
	 * @param localDateTime
	 * @return String
	 */
	public static String format(LocalDateTime localDateTime) {
		if (localDateTime == null) {
			return null;
		}
		return localDateTime.format(ofPattern(FMT_ISO_DATETIME));
	}
	
	/**
	 * 用HH:mm:ss格式化LocalTime
	 *
	 * @param localTime
	 * @return
	 */
	public static String format(LocalTime localTime) {
		if (localTime == null) {
			return null;
		}
		
		return localTime.format(DTF_TIME_FORMAT);
	}
	
	/**
	 * 用指定格式格式化LocalTime对象
	 *
	 * @param localTime
	 * @param format
	 * @return
	 */
	public static String format(LocalTime localTime, String format) {
		if (localTime == null) {
			return null;
		}
		
		Objects.requireNonNull(format, "format cannot be null!");
		return localTime.format(ofPattern(format));
	}
	
	/**
	 * 根据指定的format格式化Date对象, 时区为"Asia/Shanghai", Locale为CHINA
	 *
	 * @param millis
	 * @return String
	 */
	public static String format(Long millis, String format) {
		if (millis == null) {
			return null;
		}
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(format);
		return simpleDateFormat.format(new Date(millis));
	}
	
	/**
	 * 将本地时间localDateTime转成HTTP请求头使用的日期格式<p>
	 * 时区会转成GMT时区, 英语, 如: Sun, 06 Nov 1994 08:49:37 GMT
	 * <p>
	 * H6 附带修复: 原用 ZoneId.systemDefault() 把 localDateTime 视为系统默认时区, 容器常为 UTC 时
	 * 与 +8 约定不一致, 同瞬间换算出的 GMT 值差 8 小时。现统一视为 +8, 与 toLocalDateTime(Date)/
	 * toLocalDate(Date)/toEpochMilis(LocalDateTime) 同一时区实现。
	 *
	 * @param localDateTime
	 * @return String
	 */
	public static String formatToRfc(LocalDateTime localDateTime) {
		if (localDateTime == null) {
			return null;
		}
		
		ZonedDateTime zonedDateTime = localDateTime.atZone(ZONE_ID_SHANG_HAI);
		ZonedDateTime utc = zonedDateTime.withZoneSameInstant(ZONE_ID_GMT);
		return utc.format(DFT_DATETIME_FORMAT_RFC);
	}
	
	/**
	 * 将本地时间localDateTime转成HTTP请求头使用的日期格式<p>
	 * 时区会转成GMT时区, 英语, 如: Sun, 06 Nov 1994 08:49:37 GMT
	 *
	 * @param date
	 * @return String
	 */
	public static String formatToRfc(Date date) {
		if (date == null) {
			return null;
		}
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(FMT_RFC1123_FORMAT, GMT, Locale.ENGLISH);
		return simpleDateFormat.format(date);
	}
	
	// -----------------------------------------------------------------------------------------------------------------
	
	/**
	 * 根据正则表达式匹配日期格式并解析日期字符串, 时区为"Asia/Shanghai", Locale为CHINA
	 *
	 * @param source
	 * @return Date
	 */
	public static Date parse(String source) {
		if (isBlank(source)) {
			return null;
		}
		
		source = StringUtils.trimQuote(source);
		
		SimpleDateFormat simpleDateFormat = getSimpleDateFormat(source);
		
		if (simpleDateFormat == null) {
			/*
			 * 2021-05-22T02:01:43.003Z  UTC日期时间格式  包含T和Z, 长度有24
			 * Sun, 06 Nov 1994 08:49:37 GMT  HTTP请求头的日期格式 长度 25
			 */
			ZonedDateTime zonedDateTime = toZonedDateTime(source);
			if (zonedDateTime != null) {
				return new Date(zonedDateTime.toInstant().toEpochMilli());
			}
			try {
				// SDT_GMT是ThreadLocal包装, 每线程一个实例, 避免并发解析出错日期(详见DateConstants注释)
				return SDT_GMT.get().parse(source);
			} catch (ParseException e) {
			}
			log.warn("No suitable Dateformat found!");
			return null;
		}
		
		try {
			//P0-4: 小数秒位数不等于3时规整到3位再解析(见 SimpleDateFormatHolder#normalizeFractionalSeconds)
			return simpleDateFormat.parse(SimpleDateFormatHolder.normalizeFractionalSeconds(source));
		} catch (ParseException e) {
			String message = MessageFormat.format("Parse date string:[{0}]", source);
			log.error(message);
			throw new DateParseException(message, e);
		}
	}
	
	/**
	 * 根据指定的format解析日期字符串, 时区为"Asia/Shanghai", Locale为CHINA
	 *
	 * @param source
	 * @param format
	 * @return Date
	 */
	public static Date parse(String source, String format) {
		if (isBlank(source)) {
			return null;
		}
		source = StringUtils.trimQuote(source);
		
		Objects.requireNonNull(format);
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(format);
		try {
			//评审修复(2026-09-23): 显式 format 入口同样存在 S 读整段连续数字的问题(SSS 挡不住 .456789),
			//与自动识别入口共用 normalizeFractionalSeconds 规整到3位小数再解析
			return simpleDateFormat.parse(SimpleDateFormatHolder.normalizeFractionalSeconds(source));
		} catch (ParseException e) {
			String message = MessageFormat.format("Parse date string:[{0}]", source);
			log.error(message);
			throw new DateParseException(message, e);
		}
	}
	
	/**
	 * 采用"yyyy-MM-dd HH:mm:ss", 根据指定的时区解析日期字符串
	 *
	 * @param source
	 * @param timezone
	 * @return Date
	 */
	public static Date parse(String source, TimeZone timezone) {
		if (isBlank(source)) {
			return null;
		}
		source = StringUtils.trimQuote(source);
		
		SimpleDateFormat simpleDateFormat = getSimpleDateFormat(source, timezone);
		
		if (simpleDateFormat == null) {
			String msg = "No suitable Dateformat found!";
			log.info(msg);
			throw new NoDateFormatFoundException(msg);
		}
		
		try {
			//P0-4: 小数秒位数不等于3时规整到3位再解析(见 SimpleDateFormatHolder#normalizeFractionalSeconds)
			return simpleDateFormat.parse(SimpleDateFormatHolder.normalizeFractionalSeconds(source));
		} catch (ParseException e) {
			String message = MessageFormat.format("Parse date string:[{0}]", source);
			log.error(message);
			throw new DateParseException(message, e);
		}
	}
	
	/**
	 * 根据指定的format, 指定的时区解析日期字符串
	 *
	 * @param source
	 * @param format
	 * @return Date
	 */
	public static Date parse(String source, String format, TimeZone timezone) {
		if (isBlank(source)) {
			return null;
		}
		source = StringUtils.trimQuote(source);
		
		Objects.requireNonNull(format);
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(format, timezone);
		try {
			return simpleDateFormat.parse(SimpleDateFormatHolder.normalizeFractionalSeconds(source));
		} catch (ParseException e) {
			String message = MessageFormat.format("Parse date string:[{0}] with timezone:[{1}] and format:[{2}] failed!",
					source, timezone,
					format);
			log.error(message);
			throw new DateParseException(message, e);
		}
	}
	
	/**
	 * 根据指定的format, 指定的时区解析日期字符串
	 *
	 * @param source
	 * @param format
	 * @return Date
	 */
	public static Date parse(String source, String format, Locale locale) {
		if (isBlank(source)) {
			return null;
		}
		source = StringUtils.trimQuote(source);
		
		Objects.requireNonNull(format);
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(format, locale);
		try {
			return simpleDateFormat.parse(SimpleDateFormatHolder.normalizeFractionalSeconds(source));
		} catch (ParseException e) {
			String message = MessageFormat.format("Parse date string:[{0}] with locale:[{1}] and format:[{2}] failed!",
					source, locale,
					format);
			log.error(message);
			throw new DateParseException(message, e);
		}
	}
	
	/**
	 * 采用"yyyy-MM-dd HH:mm:ss", 指定的时区和locale解析日期字符串
	 *
	 * @param source
	 * @param timezone
	 * @param locale
	 * @return Date
	 */
	public static Date parse(String source, TimeZone timezone, Locale locale) {
		if (isBlank(source)) {
			return null;
		}
		source = StringUtils.trimQuote(source);
		
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(FMT_ISO_DATETIME_1, timezone, locale);
		try {
			return simpleDateFormat.parse(SimpleDateFormatHolder.normalizeFractionalSeconds(source));
		} catch (ParseException e) {
			String message = MessageFormat.format(
					"Parse date string:[{0}] with timezone:[{1}], locale:[{2}] and format:[{3}] failed!",
					source, timezone, locale, FMT_ISO_DATETIME);
			log.error(message);
			throw new DateParseException(message, e);
		}
	}
	
	/**
	 * 根据指定的format, 指定的时区和locale解析日期字符串
	 *
	 * @param source
	 * @param format
	 * @return Date
	 */
	public static Date parse(String source, String format, TimeZone timezone, Locale locale) {
		if (isBlank(source)) {
			return null;
		}
		source = StringUtils.trimQuote(source);
		
		SimpleDateFormat simpleDateFormat = SimpleDateFormatHolder.formatFor(format, timezone, locale);
		try {
			return simpleDateFormat.parse(SimpleDateFormatHolder.normalizeFractionalSeconds(source));
		} catch (ParseException e) {
			String message = MessageFormat.format(
					"Parse date string:[{0}] with timezone:[{1}], locale:[{2}] and format:[{3}] failed!",
					source, timezone, locale, format);
			log.error(message);
			throw new DateParseException(message, e);
		}
	}
	
	// -----------------------------------------------------------------------------------------------------------------
	
	/**
	 * 采用"yyyy-MM-dd HH:mm:ss"格式将日期字符串从srcTimezone转换成destTimezone日期字符串
	 *
	 * @param source
	 * @param srcTimezone
	 * @param destTimezone
	 * @return String
	 */
	public static String convert2TargetTimezone(String source, TimeZone srcTimezone, TimeZone destTimezone) {
		if (isBlank(source)) {
			return null;
		}
		Date srcDate = parse(source, srcTimezone);
		return format(srcDate, destTimezone);
	}
	
	
	/**
	 * 根据指定格式将日期字符串从srcTimezone转换成destTimezone日期字符串
	 *
	 * @param source
	 * @param srcTimezone
	 * @param destTimezone
	 * @return String
	 */
	public static String convert2TargetTimezone(String source, String format, TimeZone srcTimezone,
	                                            TimeZone destTimezone) {
		if (isBlank(source)) {
			return null;
		}
		Objects.requireNonNull(format);
		Date srcDate = parse(source, format, srcTimezone);
		return format(srcDate, format, destTimezone);
	}
	
	/**
	 * 根据指定格式将日期字符串从srcTimezone转换成destTimezone, destFormat日期字符串
	 *
	 * @param source
	 * @param srcFormat
	 * @param destFormat
	 * @param srcTimezone
	 * @param destTimezone
	 * @return String
	 */
	public static String convert2TargetTimezone(String source, String srcFormat, String destFormat,
	                                            TimeZone srcTimezone,
	                                            TimeZone destTimezone) {
		if (isBlank(source)) {
			return null;
		}
		Objects.requireNonNull(srcFormat);
		Objects.requireNonNull(destFormat);
		Date srcDate = parse(source, srcFormat, srcTimezone);
		return format(srcDate, destFormat, destTimezone);
	}
	
	// -----------------------------------------------------------------------------------------------------------------
	
	/**
	 * P1-16 修活的 MM-dd-yyyy(连字符)家族专用: 值越界(如 13-45-2020)时直接调 LocalDate.parse 会抛原生
	 * DateTimeParseException; 修复前正则不匹配、方法走到末尾抛 UnsupportedLocalDateFormatException。
	 * 评审修复(2026-09-23): 保持对外异常类型与修复前一致(copilot-json 的 LocalDateDeserializer 会捕获
	 * DateTimeException 并转成无信息量的 UnsupportedOperationException)。
	 */
	private static LocalDate parseEnDash(String source, DateTimeFormatter formatter) {
		try {
			return LocalDate.parse(source, formatter);
		} catch (DateTimeParseException e) {
			throw new UnsupportedLocalDateFormatException(source + " is not a valid date in format " + formatter);
		}
	}
	public static LocalDate toLocalDate(String source) {
		if (isBlank(source)) {
			return null;
		}
		if (PT_ISO_DATE.matcher(source).matches()) {
			return LocalDate.parse(source, DTF_ISO_DATE);
		}
		
		if (PT_ISO_DATE_1.matcher(source).matches()) {
			return LocalDate.parse(source, DTF_ISO_DATE_1);
		}
		
		if (PT_ISO_DATE_2.matcher(source).matches()) {
			return LocalDate.parse(source, DTF_ISO_DATE_2);
		}
		
		if (PT_ISO_DATE_3.matcher(source).matches()) {
			return LocalDate.parse(source, DTF_ISO_DATE_3);
		}
		
		if (PT_DATE_EN.matcher(source).matches()) {
			return parseEnDash(source, DTF_DATE_FORMAT_EN);
		}
		
		if (PT_DATE_EN_1.matcher(source).matches()) {
			return parseEnDash(source, DTF_DATE_FORMAT_EN_1);
		}
		
		if (PT_DATE_EN_2.matcher(source).matches()) {
			return parseEnDash(source, DTF_DATE_FORMAT_EN_2);
		}
		
		if (PT_DATE_EN_3.matcher(source).matches()) {
			return parseEnDash(source, DTF_DATE_FORMAT_EN_3);
		}
		
		if (PT_DATE_EN_5.matcher(source).matches()) {
			return LocalDate.parse(source, DTF_DATE_FORMAT_EN_5);
		}
		
		if (PT_DATE_EN_6.matcher(source).matches()) {
			return LocalDate.parse(source, DTF_DATE_FORMAT_EN_6);
		}
		
		if (PT_DATE_EN_7.matcher(source).matches()) {
			return LocalDate.parse(source, DTF_DATE_FORMAT_EN_7);
		}
		
		if (PT_DATE_CONCISE.matcher(source).matches()) {
			return LocalDate.parse(source, DTF_DATE_CONCISE);
		}
		
		try {
			return LocalDate.parse(source, DTF_DATE_FORMAT_EN_LOCALE_4);
		} catch (DateTimeParseException e) {
		}
		try {
			return LocalDate.parse(source, DTF_DATE_FORMAT_EN_4);
		} catch (DateTimeParseException e) {
		}
		log.warn("{} does not match any LocalDate format! ", source);
		throw new UnsupportedLocalDateFormatException(source + " does not match any LocalDate format!");
	}
	
	/**
	 * 将Date用+8(东8区 Asia/Shanghai)时区转成LocalDate
	 * <p>
	 * H6修复: 修复前用 ZoneId.systemDefault(), 与 toLocalDateCTT(Date) 的 +8 约定不一致——
	 * 容器常为 UTC 时同瞬间可能比 +8 路径差一天。现统一 +8, 与 toLocalDateCTT(Date) 同一实现。
	 *
	 * @param date
	 * @return LocalDate
	 */
	public static LocalDate toLocalDate(Date date) {
		if (date == null) {
			return null;
		}
		Instant instant = date.toInstant();
		LocalDateTime localDateTime = LocalDateTime.ofInstant(instant, ZONE_ID_SHANG_HAI);
		return localDateTime.toLocalDate();
	}
	
	/**
	 * 将Date用+8(东8区 Asia/Shanghai)时区转成LocalDate
	 * <p>
	 * H6修复: 同 toLocalDate(Date), 修复前用 ZoneId.systemDefault()。现统一 +8。
	 *
	 * @param date
	 * @return LocalDate
	 */
	public static LocalDate toLocalDate(java.sql.Date date) {
		if (date == null) {
			return null;
		}
		Instant instant = new Date(date.getTime()).toInstant();
		LocalDateTime localDateTime = LocalDateTime.ofInstant(instant, ZONE_ID_SHANG_HAI);
		return localDateTime.toLocalDate();
	}
	
	/**
	 * 将Date用指定时区转成LocalDate
	 *
	 * @param date
	 * @return LocalDate
	 */
	public static LocalDate toLocalDate(Date date, ZoneId zoneId) {
		if (date == null) {
			return null;
		}
		//P2-24: 修复前是 Objects.nonNull(zoneId)——只返回布尔不抛异常, 写了等于没写,
		//null 一路穿透到 LocalDateTime.ofInstant 才在 JDK 内部抛一条主语含糊的 NPE(实测 message="zone")
		Objects.requireNonNull(zoneId, "zoneId cannot be null!");
		Instant instant = date.toInstant();
		LocalDateTime localDateTime = LocalDateTime.ofInstant(instant, zoneId);
		return localDateTime.toLocalDate();
	}
	
	/**
	 * 将LocalDateTime用系统默认时区转成LocalDate
	 *
	 * @param localDateTime
	 * @return LocalDate
	 */
	public static LocalDate toLocalDate(LocalDateTime localDateTime) {
		if (localDateTime == null) {
			return null;
		}
		return localDateTime.toLocalDate();
	}
	
	/**
	 * 将LocalDateTime用+8(东8区 Asia/Shanghai)时区转成LocalDate
	 *
	 * @param localDateTime
	 * @return LocalDate
	 */
	public static LocalDate toLocalDateCTT(LocalDateTime localDateTime) {
		if (localDateTime == null) {
			return null;
		}
		return localDateTime.atZone(ZONE_ID_SHANG_HAI).toLocalDate();
	}
	
	/**
	 * 将LocalDateTime用指定时区转成LocalDate
	 *
	 * @param localDateTime
	 * @param zoneId
	 * @return LocalDate
	 */
	public static LocalDate toLocalDate(LocalDateTime localDateTime, ZoneId zoneId) {
		if (localDateTime == null) {
			return null;
		}
		return localDateTime.atZone(zoneId).toLocalDate();
	}
	
	/**
	 * 将Date用+8(东8区 Asia/Shanghai)时区转成LocalDate
	 *
	 * @param date
	 * @return LocalDate
	 */
	public static LocalDate toLocalDateCTT(Date date) {
		if (date == null) {
			return null;
		}
		Instant instant = date.toInstant();
		LocalDateTime localDateTime = LocalDateTime.ofInstant(instant, ZONE_ID_SHANG_HAI);
		return localDateTime.toLocalDate();
	}
	
	/**
	 * 日期字符串转LocalDateTime，根据日期模式自动匹配格式
	 *
	 * @param source
	 * @return LocalDateTime
	 */
	public static LocalDateTime toLocalDateTime(String source) {
		if (isBlank(source)) {
			return null;
		}
		
		DateTimeFormatter dateTimeFormatter = DateFormatterHolder.getDateTimeFormatter(source);
		if (dateTimeFormatter == null) {
			/*
			 * 2021-05-22T02:01:43.003Z  UTC日期时间格式  包含T和Z, 长度有24
			 * Sun, 06 Nov 1994 08:49:37 GMT  HTTP请求头的日期格式 长度 25
			 */
			ZonedDateTime zonedDateTime = toZonedDateTime(source);
			if (zonedDateTime != null) {
				// H6修复: 带时区指示的串(如 "2021-05-22T02:01:43.003Z")原直接 toLocalDateTime()
				// 丢时区取 UTC 墙钟 02:01:43, 与 toLocalDateTime(long) 的 +8 墙钟 10:01:43 不一致,
				// 再经 LocalDateTimeSerializer(+8) 写回 epoch 整体静默偏移 8 小时。
				// 现统一换算到 +8 墙钟, 与 toLocalDateTime(long) / toLocalDateTimeCTT(Date) /
				// ZONE_ID_SHANG_HAI 同一时区实现。纯本地串(无时区指示)不换算, 按原值返回
				return zonedDateTime.withZoneSameInstant(ZONE_ID_SHANG_HAI).toLocalDateTime();
			}
			try {
				Date date = SDT_GMT.get().parse(source);
				return toLocalDateTime(date);
			} catch (ParseException e) {
			}
			log.warn("No suitable Dateformat found!");
			return null;
		}
		
		return LocalDateTime.parse(source, dateTimeFormatter);
	}
	
	/**
	 * 将Date用+8(东8区 Asia/Shanghai)时区转成LocalDateTime
	 * <p>
	 * H6修复: 修复前用 ZoneId.systemDefault(), 与 toLocalDateTime(long)/toLocalDateTimeCTT(Date)
	 * 的 +8 约定不一致——容器常为 UTC 时同一绝对时刻比数字路径差 8 小时。现统一 +8,
	 * 与 toLocalDateTimeCTT(Date) 同一实现。
	 *
	 * @param date
	 * @return LocalDateTime
	 */
	public static LocalDateTime toLocalDateTime(Date date) {
		if (date == null) {
			return null;
		}
		Instant instant = date.toInstant();
		return LocalDateTime.ofInstant(instant, ZONE_ID_SHANG_HAI);
	}
	
	/**
	 * 将Date用指定时区转成LocalDateTime
	 *
	 * @param date
	 * @return LocalDateTime
	 */
	public static LocalDateTime toLocalDateTime(Date date, ZoneId zoneId) {
		if (date == null) {
			return null;
		}
		Objects.requireNonNull(zoneId, "zoneId cannot be null!"); //P2-24: 同 toLocalDate, 原 nonNull 是空操作
		Instant instant = date.toInstant();
		return LocalDateTime.ofInstant(instant, zoneId);
	}
	
	/**
	 * 将Date用+8(东8区 Asia/Shanghai)时区转成LocalDateTime
	 *
	 * @param date
	 * @return LocalDateTime
	 */
	public static LocalDateTime toLocalDateTimeCTT(Date date) {
		if (date == null) {
			return null;
		}
		Instant instant = date.toInstant();
		return LocalDateTime.ofInstant(instant, ZONE_ID_SHANG_HAI);
	}
	
	/**
	 * 毫秒数转成LocalDateTime, 默认时区Asia/Shanghai
	 *
	 * @param millis
	 * @return
	 */
	public static LocalDateTime toLocalDateTime(long millis) {
		Instant instant = Instant.ofEpochMilli(millis);
		return instant.atZone(ZONE_ID_SHANG_HAI).toLocalDateTime();
	}
	
	/**
	 * 秒数转成LocalDateTime, 默认时区Asia/Shanghai
	 *
	 * @param seconds
	 * @return
	 */
	public static LocalDateTime secondsToLocalDateTime(long seconds) {
		Instant instant = Instant.ofEpochSecond(seconds);
		return instant.atZone(ZONE_ID_SHANG_HAI).toLocalDateTime();
	}
	
	/**
	 * 用+8(东八区 Asia/Shanghai)时区将LocalDate转成LocalDateTime(取当日零点)
	 * <p>
	 * H6 附带修复: 原用 ZoneId.systemDefault(), 容器常为 UTC 时与 +8 约定不一致。
	 * 现统一 +8, 与 toLocalDate(Date)/toLocalDateTime(Date) 同一时区实现。
	 *
	 * @param localDate
	 * @return LocalDateTime, localDate 为 null 时返回 null(P2-24: 与 toLocalDate(Date)、
	 * toLocalDateTime(Date) 一致——修复前这里抛 NPE, 同族三方法三种 null 约定并存)
	 */
	public static LocalDateTime toLocalDateTime(LocalDate localDate) {
		if (localDate == null) {
			return null;
		}
		long milis = localDate.atStartOfDay(ZONE_ID_SHANG_HAI).toInstant().toEpochMilli();
		return LocalDateTime.ofInstant(Instant.ofEpochMilli(milis), ZONE_ID_SHANG_HAI);
	}
	
	/**
	 * 用指定的时区将LocalDate转成LocalDateTime
	 *
	 * @param localDate
	 * @param zoneId
	 * @return LocalDateTime
	 */
	public static LocalDateTime toLocalDateTime(LocalDate localDate, ZoneId zoneId) {
		long milis = localDate.atStartOfDay(zoneId).toInstant().toEpochMilli();
		return LocalDateTime.ofInstant(Instant.ofEpochMilli(milis), zoneId);
	}
	
	/**
	 * 将 zoneId 时区里的这个本地日期的零点, 换算成东八区(CTT)的日期时间字面量
	 *
	 * @param localDate 视为 zoneId 时区中的历法日期(取其零点)
	 * @param zoneId    localDate 所处的时区
	 * @return LocalDateTime(东八区字面量)
	 */
	public static LocalDateTime toLocalDateTimeCTT(LocalDate localDate, ZoneId zoneId) {
		if (localDate == null) {
			return null;
		}
		Objects.requireNonNull(zoneId, "zoneId cannot be null!");
		//P2-24: 修复前方法体两次用 ZONE_ID_SHANG_HAI, 形参 zoneId 一次都没用——
		//实测传纽约时区拿回的仍是东八区值。现在按参数换算: 源时区零点 → 东八区同一绝对时刻的字面量
		return localDate.atStartOfDay(zoneId)
				.withZoneSameInstant(ZONE_ID_SHANG_HAI)
				.toLocalDateTime();
	}
	
	/**
	 * 用+8(东八区 Asia/Shanghai)时区将LocalDateTime转成Date对象
	 * <p>
	 * H6 附带修复: 原用 ZoneId.systemDefault(), 容器常为 UTC 时与 +8 约定不一致。
	 * 现统一 +8, 与 toLocalDateTime(Date)/toDate(LocalDateTime, ZoneId) 同一时区实现。
	 *
	 * @param localDateTime
	 * @return Date
	 */
	public static Date toDate(LocalDateTime localDateTime) {
		Instant instant = localDateTime.atZone(ZONE_ID_SHANG_HAI).toInstant();
		return Date.from(instant);
	}
	
	/**
	 * 用指定时区将LocalDateTime转成Date对象
	 *
	 * @param localDateTime
	 * @return Date
	 */
	public static Date toDate(LocalDateTime localDateTime, ZoneId zoneId) {
		Instant instant = localDateTime.atZone(zoneId).toInstant();
		return Date.from(instant);
	}
	
	/**
	 * java.sql.Date 转 java.util.Date
	 *
	 * @param date
	 * @return
	 */
	public static Date toDate(java.sql.Date date) {
		if (date == null) {
			return null;
		}
		
		return new Date(date.getTime());
	}
	
	public static LocalTime toLocalTime(String source) {
		if (isBlank(source)) {
			return null;
		}
		
		if (matches(DateConstants.PT_TIME_FORMAT, source)) {
			return LocalTime.parse(source, DateConstants.DTF_TIME_FORMAT);
		}
		if (matches(DateConstants.PT_TIME_FORMAT1, source)) {
			return LocalTime.parse(source, DateConstants.DTF_TIME_FORMAT1);
		}
		if (matches(DateConstants.PT_TIME_FORMAT2, source)) {
			return LocalTime.parse(source, DateConstants.DTF_TIME_FORMAT2);
		}
		if (matches(DateConstants.PT_TIME_FORMAT3, source)) {
			return LocalTime.parse(source, DateConstants.DTF_TIME_FORMAT3);
		}
		
		throw new UnsupportedLocalTimeFormatException(source + " does not match any known LocalTime format");
	}
	
	/**
	 * 获取当前时间点到下一个整点之间相差的毫秒数
	 *
	 * @return long
	 */
	public static long milisToNextHour() {
		Calendar calendar = Calendar.getInstance();
		//加一个小时
		calendar.add(Calendar.HOUR, 1);
		calendar.set(Calendar.MINUTE, 0);
		calendar.set(Calendar.SECOND, 0);
		calendar.set(Calendar.MILLISECOND, 0); //P2-24: 修复前没清毫秒, 实测残差=当时的毫秒位(0~999), 整点定时持续后移
		return calendar.getTimeInMillis() - System.currentTimeMillis();
	}
	
	/**
	 * 在指定日期上+天数
	 *
	 * @param date
	 * @param days
	 * @return
	 */
	public static Date datePlus(Date date, int days) {
		if (date == null) {
			return null;
		}
		Calendar calendar = Calendar.getInstance();
		calendar.setTime(date);
		calendar.add(Calendar.DATE, days);
		
		return calendar.getTime();
	}
	
	/**
	 * 在指定日期上-天数
	 *
	 * @param date
	 * @param days
	 * @return
	 */
	public static Date dateMinus(Date date, int days) {
		return datePlus(date, 0 - days);
	}
	
	/**
	 * date1 - date2 相差多少天, date1早于date2返回负数
	 *
	 * @param date1
	 * @param date2
	 * @return int
	 */
	public static long dateDiff(LocalDate date1, LocalDate date2) {
		Objects.requireNonNull(date1, "date1 cannot be null!");
		Objects.requireNonNull(date2, "date2 cannot be null!");
		return ChronoUnit.DAYS.between(date2, date1);
	}
	
	/**
	 * date1 - date2 相差多少个日历天, date1早于date2返回负数<p/>
	 * P2-4: 修复前是毫秒差整除 24 小时(TimeUnit.DAYS.convert), 相隔 23 小时、
	 * 跨两个日历日的入参返回 0, 而同名重载 dateDiff(LocalDate,LocalDate) 按日历天返回 -1——
	 * 两个重载语义不同但名字相同。现在统一按日历天: 两个 Date 先按系统默认时区
	 * 取历法日期再做 ChronoUnit.DAYS.between, 与 LocalDate 版的算法一致。
	 * 行为变更: 原来"不足 24 小时算 0 天"的调用(如同一天内两个时刻)结果可能变为 ±1。
	 *
	 * @param date1
	 * @param date2
	 * @return int
	 */
	public static long dateDiff(Date date1, Date date2) {
		Objects.requireNonNull(date1, "date1 cannot be null!");
		Objects.requireNonNull(date2, "date2 cannot be null!");
		return ChronoUnit.DAYS.between(toLocalDate(date2), toLocalDate(date1));
	}
	
	/**
	 * 在指定日期上+小时
	 *
	 * @param date
	 * @param hours
	 * @return
	 */
	public static Date hourPlus(Date date, int hours) {
		if (date == null) {
			return null;
		}
		Calendar calendar = Calendar.getInstance();
		calendar.setTime(date);
		calendar.add(Calendar.HOUR_OF_DAY, hours);
		
		return calendar.getTime();
	}
	
	/**
	 * 在指定日期上-小时
	 *
	 * @param date
	 * @param hours
	 * @return
	 */
	public static Date hourMinus(Date date, int hours) {
		return hourPlus(date, 0 - hours);
	}
	
	/**
	 * 在指定日期上+分钟
	 *
	 * @param date
	 * @param minutes
	 * @return
	 */
	public static Date minutePlus(Date date, int minutes) {
		if (date == null) {
			return null;
		}
		Calendar calendar = Calendar.getInstance();
		calendar.setTime(date);
		calendar.add(Calendar.MINUTE, minutes);
		
		return calendar.getTime();
	}
	
	/**
	 * 在指定日期上+分钟
	 *
	 * @param date
	 * @param minutes
	 * @return LocalDateTime
	 */
	public static LocalDateTime minutePlus(LocalDateTime date, int minutes) {
		if (date == null) {
			return null;
		}
		return date.plusMinutes(minutes);
	}
	
	/**
	 * 在指定日期上-分钟
	 *
	 * @param date
	 * @param minutes
	 * @return
	 */
	public static Date minuteMinus(Date date, int minutes) {
		return minutePlus(date, 0 - minutes);
	}
	
	/**
	 * 在指定日期上-分钟
	 *
	 * @param date
	 * @param minutes
	 * @return LocalDateTime
	 */
	public static LocalDateTime minuteMinus(LocalDateTime date, int minutes) {
		if (date == null) {
			return null;
		}
		return date.minusMinutes(minutes);
	}
	
	/**
	 * 在指定日期上+秒数
	 *
	 * @param date
	 * @param seconds
	 * @return
	 */
	public static Date secondPlus(Date date, int seconds) {
		if (date == null) {
			return null;
		}
		Calendar calendar = Calendar.getInstance();
		calendar.setTime(date);
		calendar.add(Calendar.SECOND, seconds);
		
		return calendar.getTime();
	}
	
	/**
	 * 在指定日期上-秒数
	 *
	 * @param date
	 * @param seconds
	 * @return
	 */
	public static Date secondMonus(Date date, int seconds) {
		return secondPlus(date, 0 - seconds);
	}
	
	/**
	 * 在指定日期上+毫秒数
	 *
	 * @param date
	 * @param millis
	 * @return
	 */
	public static Date milliSecondPlus(Date date, int millis) {
		if (date == null) {
			return null;
		}
		Calendar calendar = Calendar.getInstance();
		calendar.setTime(date);
		calendar.add(Calendar.MILLISECOND, millis);
		
		return calendar.getTime();
	}
	
	/**
	 * 在指定日期上-毫秒数
	 *
	 * @param date
	 * @param millis
	 * @return
	 */
	public static Date milliSecondMinus(Date date, int millis) {
		return milliSecondPlus(date, 0 - millis);
	}
	
	/**
	 * 用默认时区将日期字符串转成1970-1-1 00:00:00以来的毫秒数
	 *
	 * @param source
	 * @return long
	 */
	public static Long toEpochMilis(String source) {
		LocalDateTime localDateTime = toLocalDateTime(source);
		return toEpochMilis(localDateTime);
	}
	
	/**
	 * 用指定时区将LocalDateTime转成1970-1-1 00:00:00以来的毫秒数
	 *
	 * @param source
	 * @param zoneId
	 * @return long
	 */
	public static Long toEpochMilis(String source, ZoneId zoneId) {
		LocalDateTime localDateTime = toLocalDateTime(source);
		if (localDateTime == null) {
			return null;
		}
		return localDateTime.atZone(zoneId).toInstant().toEpochMilli();
	}
	
	/**
	 * 用+8(东八区 Asia/Shanghai)时区将LocalDateTime转成1970-1-1 00:00:00以来的毫秒数
	 * <p>
	 * H6 附带修复: 原用 ZoneId.systemDefault(), 容器常为 UTC 时与 +8 约定不一致。
	 * 现统一 +8, 与 toLocalDateTime(long)/toEpochMilis(String, ZoneId) 同一时区实现。
	 *
	 * @param localDateTime
	 * @return
	 */
	public static Long toEpochMilis(LocalDateTime localDateTime) {
		if (localDateTime == null) {
			return null;
		}
		return localDateTime.atZone(ZONE_ID_SHANG_HAI).toInstant().toEpochMilli();
	}
	
	/**
	 * 判断value是不是字符串形式的毫秒数
	 *
	 * @param value
	 * @return boolean
	 */
	public static boolean isTimeMillis(String value) {
		if (isBlank(value)) {
			return false;
		}
		return MILLIS_PATTERN.matcher(value).matches();
	}
	
	public static ZonedDateTime toZonedDateTime(String source) {
		try {
			return ZonedDateTime.parse(source);
		} catch (DateTimeParseException e) {
		}
		try {
			return ZonedDateTime.parse(source, DFT_UTC_DATETIME);
		} catch (DateTimeParseException e) {
		}
		log.warn("{} 转ZonedDateTime失败!", source);
		return null;
	}
	
	private static boolean isBlank(String s) {
		return s == null || "".equals(s.trim());
	}
	
	private static boolean matches(Pattern pattern, String source) {
		if (isBlank(source)) {
			return false;
		}
		Matcher matcher = pattern.matcher(source);
		return matcher.matches();
	}
}