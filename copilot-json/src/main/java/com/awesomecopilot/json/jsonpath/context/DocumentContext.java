package com.awesomecopilot.json.jsonpath.context;

/**
 *  
 * <p>
 * Copyright: Copyright (c) 2019-10-15 9:23
 * <p>
 * Company: Sexy Uncle Inc.
 * <p>
 
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public interface DocumentContext extends com.jayway.jsonpath.DocumentContext {

    // M17(2026-10-18): 原 read(String, Type) 已删除——硬强转 CopilotMappingProvider 必 CCE,
    // 全仓零调用, 属死代码。类型化读取请走 JsonPathUtils.readNode(ctx, path, Class)。

}
