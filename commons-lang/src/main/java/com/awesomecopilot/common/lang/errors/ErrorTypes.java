package com.awesomecopilot.common.lang.errors;

/**
 * 定义最常用的一些ErrorType 
 * <p>
 * 错误码规则（新增/修改错误码必须遵守）：
 * <ol>
 *   <li>接口调用成功的错误码一律为 0（见 SUCCESS）</li>
 *   <li>码值格式: 前 3 位是 HTTP status code 作为分类前缀, 其后 2 位是段内序号、不足补零, 总长恒为 5 位
 *       （如 401 段: 40101~40122; 504 段: 50401）</li>
 *   <li>仅 SUCCESS("0") 与 FAIL("1") 两个保留码不参与 HTTP 前缀分类: SUCCESS 是成功约定,
 *       FAIL 是 BusinessException/ServiceException 未指定码时的通用兜底失败码</li>
 *   <li>HTTP 前缀的选用按 status 语义: 400=请求本身不合法; 401=认证/凭证失败; 403=已认证但无权限;
 *       404=资源不存在; 405=方法不对; 429=限流/熔断; 500=服务端内部故障(含依赖组件写失败);
 *       504=服务端调用下游超时</li>
 *   <li>段内序号按枚举声明顺序递增分配; 码值对外发布后原则上不再改, 语义错误的新增替代码并标 @Deprecated</li>
 * </ol>
 * <p>
 * Copyright: Copyright (c) 2020-06-14 11:03
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public enum ErrorTypes implements ErrorType {
    
    /**
     * 执行成功
     */
    SUCCESS("0","template.process.success", "Success"),

    /**
     * 通用兜底失败码, BusinessException/ServiceException 未指定错误码时的默认值, 不参与 HTTP 前缀分类
     */
    FAIL("1","template.process.fail", "Fail"),

    //-------------------- 提交失败相关错误 400开头--------------------------------------
    /*
     * 提交数据有误, 比如应该是布尔值的, 但是传了个"on", Jackson在转换成Boolean报错
     */
    BAD_REQUEST("40001","template.bad.request", "请求参数不合法"),
    /**
     * 数据校验失败的时候msg取的是具体的校验失败的msg, 这里的"数据校验失败"其实是没有用的, 但是这里定义了error code
     */
    VALIDATION_FAIL("40002","template.bad.request", "数据校验失败"),
    DUPLICATE_SUBMISSION("40003", "duplicate.submit", "请勿重复提交"),
    MAX_UPLOAD_SIZE_EXCEEDED("40005", "max.uploadsize.exceeded", "超出最大上传文件大小限制"),
    MISSING_TENANT_ID("40006", "missing.tenant.id", "请提供租户ID"),

    //-------------------- 授权相关错误, 401 开头 --------------------------------------
    TOKEN_MISSING("40101", "template.missing.token.error", "请提供Token"),
    TOKEN_INVALID("40102", "template.invalid.token.error", "无效的Token"),
    OAUTH2_GET_TOKENKEY_ERROR("40103", "template.get.tokenkey.error", "获取token key失败"),
    TOKEN_EXPIRED("40104", "template.token.expired.error", "您尚未登录或者Token已过期, 请重新登录"),
    MISSING_IDEMPOTENT_TOKEN("40105", "missing.idempotent.token", "缺少幂等性Token"),
    USERNAME_PASSWORD_MISMATCH("40106", "template.username.password.error", "用户名或密码错误"),
    ACCOUNT_LOCKED("40107", "template.account.locked", "账户已锁定"),
    ACCOUNT_DISABLED("40108", "template.account.disabled", "账户已禁用"),
    ACCOUNT_EXPIRED("40109", "template.account.expired", "账户已过期"),
    PASSWORD_EXPIRED("40110", "template.password.expired", "密码已过期"),
    ALREADY_LOGIN("40111", "template.already.login", "该账号已在别处登录, 不允许再次登录"),
    FIRST_LOGIN("40112", "template.first.login", "该账号首次登录, 请修改密码!"),
	MISSING_AUTHORIZATION("40113", "template.missing.authorization.header", "请提供Authorization请求头"),
    RSA_DECRYPT_FAIL("40114", "template.rsa.decrypt.fail", "RSA解密失败"),
    TIMESTAMP_MISSING("40115", "template.missing.timestamp.error", "缺少timestamp参数"),
    TIMESTAMP_INVALID("40116", "template.timestamp.invalid.error", "timestamp参数必须是UNIX miliseconds"),
    INVALID_URI_ACCESS("40117", "template.invalid.uri.access", "访问的URI不合法"),
    TIMESTAMP_MISMATCH("40118", "template.timestamp.mismatch.error", "timestamp参数不匹配"),
    SMS_CODE_NOT_FOUND("40119", "template.smscode.not.found", "验证码不存在"),
    SMS_CODE_EXPIRED("40120", "template.smscode.expired", "验证码已过期"),
    API_SIGN_FAILED("40121", "template.apisign.failed", "接口签名验证失败"),
    SMS_CODE_MISMATCH("40122", "template.smscode.mismatch", "验证码错误"),

    //-------------------- 权限相关错误, 403 开头 --------------------------------------
    ACCESS_DENIED("40301", "template.access.denied", "你无权访问该资源"),

    //-------------------- 请求目标不存在, 404 开头 --------------------------------------
    NOT_FOUND("40401", "template.not.found", "Not Found"),
    //网关层找不对目标service
    GATEWAY_NOT_FOUND_SERVICE("40402", "template.service.not.found", "Service Not Found"),

    //-------------------- 请求方法不对, 405 开头 --------------------------------------
    METHOD_NOT_ALLOWED("40501", "template.method.notallowed", "Method not Allowed"),

    //-------------------- 流控相关错误, 429 开头 --------------------------------------
    TOO_MANY_REQUESTS("42900", "template.too.many.requests", "Too Many Requests"),
    FLOW_EXCEPTION("42901", "template.flow.control", "已被流控"),
    //Sentinel-Dashboard中这个叫熔断, 统一一下, 我这边也叫熔断, 不要用降级
    DEGRADE_EXCEPTION("42902", "template.flow.degrade", "已被熔断"),
    HOT_PARAM_BLOCK_EXCEPTION("42903", "template.hot.param", "已被热点参数限流"),
    SYSTEM_BLOCK_EXCEPTION("42904", "template.system.control", "已被系统规则限流"),
    AUTHORITY_BLOCK_EXCEPTION("42905", "template.authority.control", "已被授权规则限流"),
    GATEWAY_FLOW_EXCEPTION("42907", "template.gateway.flow", "已被网关限流"),
    GATEWAY_DEGRADE_EXCEPTION("42908", "template.gateway.degrade", "已被网关熔断"),

    //-------------------- 服务器内部错误, 500 开头 --------------------------------------
    /**
     * 服务器内部错误
     */
    INTERNAL_SERVER_ERROR("50001","template.internal.server.error", "服务器内部错误"),
    //-------------------- Elasticsearch相关错误(依赖组件写故障, 归 500 段)----------------
    CREATE_INDEX_FAIL("50002", "template.create.index.fail", "创建索引失败"),
    BULK_INDEX_FAIL("50003", "template.bulk.index.fail", "批量写入文档失败"),
    INSERT_DOC_FAIL("50004", "template.insert.doc.fail", "写入单个文档失败"),

    //-------------------- 服务端调用下游超时, 504 开头(Gateway Timeout) ------------------
    /**
     * 连接
     */
    CONNECT_TIMEOUT("50401","connect.timeout", "连接超时"),
    /**
     * 读超时
     */
    READ_TIMEOUT("50402","read.timeout", "读取超时");

    
    /**
     * 错误类型码
     */
    private String code;
    
    /**
     * 国际化消息模板
     */
    private String msgTemplate;
    
    /**
     * 错误类型描述信息
     */
    private String msg;

    private ErrorTypes(String code, String msgTemplate, String msg) {
        this.code = code;
        this.msgTemplate = msgTemplate;
        this.msg = msg;
    }
    
    
    @Override
    public String code() {
        return this.code;
    }
    
    @Override
    public String message() {
        return this.msg;
    }
    
    @Override
    public String msgTemplate() {
        return this.msgTemplate;
    }
    
    
}
