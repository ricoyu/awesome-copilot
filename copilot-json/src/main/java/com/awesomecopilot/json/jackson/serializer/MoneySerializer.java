package com.awesomecopilot.json.jackson.serializer;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * 将BigDecimal输出成货币形式：12,333.23
 * <p>
 * M6 修复(2026-10-18): 不再走 MathUtils.format2Currency(依赖 JVM 默认 Locale + HALF_EVEN), 改为
 * 显式 Locale.US 符号 + HALF_UP 舍入, 与 @Precision 口径一致; DecimalFormat 非线程安全,
 * 用 ThreadLocal 复用, 避免每对象 new.
 * <p>
 * Copyright: Copyright (c) 2019-10-15 9:59
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class MoneySerializer extends JsonSerializer<BigDecimal> {

	/**
	 * 固定 US Locale 符号: 小数点 '.', 千分位 ',', 避免 JVM 默认 Locale 影响
	 * (德语环境会输出 "12.333,23" 静默变金额)
	 */
	private static final DecimalFormatSymbols US_SYMBOLS = new DecimalFormatSymbols(Locale.US);

	/**
	 * ThreadLocal 复用 DecimalFormat: 非线程安全对象不能跨线程共享, 但同一线程内可复用.
	 */
	private static final ThreadLocal<DecimalFormat> CURRENCY_FORMAT = ThreadLocal.withInitial(() -> {
		DecimalFormat df = new DecimalFormat(",##0.00", US_SYMBOLS);
		df.setRoundingMode(RoundingMode.HALF_UP);
		return df;
	});

	@Override
	public void serialize(BigDecimal value, JsonGenerator jgen, SerializerProvider provider) throws IOException,
			JsonProcessingException {
		if (value == null) {
			jgen.writeString("0.00");
			return;
		}
		jgen.writeString(CURRENCY_FORMAT.get().format(value));
	}

}
