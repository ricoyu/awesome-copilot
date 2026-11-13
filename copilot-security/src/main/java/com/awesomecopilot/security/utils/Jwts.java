package com.awesomecopilot.security.utils;

import com.awesomecopilot.common.lang.utils.Assert;
import com.awesomecopilot.security.exception.JwtTokenParseException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.SecretKey;
import java.util.function.Consumer;

/**
 * 根据JWT Token解析Jwt对象出来
 * <p>
 * jjwt 0.12.6 的 verifyWith 只接受 SecretKey/PublicKey 两类,
 * 本门面入参从 JDK 通用的 Key 接口收窄为 SecretKey(HMAC 族), 消除强转 ClassCastException 隐患;
 * RS256 场景需要时再加 PublicKey 重载(仓内当前零调用方)
 * <p>
 * Copyright: (C), 2020/5/23 16:12
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public final class Jwts {
	
	private static final Logger log = LoggerFactory.getLogger(Jwts.class);
	
	public static JwtBuilder signingKey(SecretKey key) {
		Assert.notNull(key, "key cannot be null");
		JwtBuilder jwtBuilder = new JwtBuilder(key);
		return jwtBuilder;
	}
	
	public static class JwtBuilder {
		private final SecretKey key;
		private Consumer<Throwable> errorConsumer;
		
		private JwtBuilder(SecretKey key) {
			this.key = key;
		}
		
		public JwtBuilder onError(Consumer<Throwable> errorConsumer) {
			this.errorConsumer = errorConsumer;
			return this;
		}
		
		public Jws<Claims> parseClaimsJws(String claimsJws) {
			try {
				// jjwt 0.12 API: Jwts.parser() 返回 JwtParserBuilder, verifyWith 取代 setSigningKey, parseSignedClaims 取代 parseClaimsJws
				return io.jsonwebtoken.Jwts.parser().verifyWith(key).build().parseSignedClaims(claimsJws);
			} catch (Throwable e) {
				log.error("", e);
				if (errorConsumer != null) {
					errorConsumer.accept(e);
				} else {
					throw new JwtTokenParseException("", e);
				}
			}
			
			return null;
		}
	}
}