package com.awesomecopilot.search8x.exception;

/**
 * Elasticsearch 操作统一异常
 * <p>
 * 替代原有 17 个零调用点的细粒度异常类, 统一包装 ES 操作中的
 * IOException 和 ElasticsearchException(服务端错误).
 * <p>
 * ES 8.x 客户端的 ElasticsearchException 是 RuntimeException 子类,
 * 原先只 catch IOException 的写法会绕过服务端错误, 本类配合 multi-catch
 * 同时捕获 IOException | ElasticsearchException, 确保服务端错误不被遗漏.
 *
 * @author Rico Yu ricoyu520@gmail.com
 */
public class ElasticsearchOperationException extends RuntimeException {

    public ElasticsearchOperationException(String message) {
        super(message);
    }

    public ElasticsearchOperationException(String message, Throwable cause) {
        super(message, cause);
    }
}
