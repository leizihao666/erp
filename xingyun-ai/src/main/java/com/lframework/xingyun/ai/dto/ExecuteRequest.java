package com.lframework.xingyun.ai.dto;

import java.util.Map;
import lombok.Data;

/**
 * 执行已确认操作的请求 DTO
 */
@Data
public class ExecuteRequest {
    /**
     * 工具名称
     */
    private String tool;

    /**
     * 工具参数
     */
    private Map<String, Object> params;
}
