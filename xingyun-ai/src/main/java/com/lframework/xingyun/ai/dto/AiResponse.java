package com.lframework.xingyun.ai.dto;

import lombok.Data;

/**
 * AI 结构化响应 DTO
 */
@Data
public class AiResponse {

  /**
   * 响应类型：NORMAL（普通回复） / CONFIRM（需要用户确认的操作）
   */
  private String type = "NORMAL";

  /**
   * AI 回复内容
   */
  private String content;

  /**
   * 操作确认信息（仅 type=CONFIRM 时有值）
   */
  private ConfirmAction confirmAction;

  @Data
  public static class ConfirmAction {
    /**
     * 工具名称
     */
    private String tool;

    /**
     * 操作描述
     */
    private String description;

    /**
     * 操作参数（JSON 字符串）
     */
    private String params;
  }
}
