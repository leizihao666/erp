package com.lframework.xingyun.ai.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * AI 审计日志
 */
@Slf4j
@Component
public class AiAuditLogger {

  /**
   * 记录 AI 对话审计日志
   *
   * @param userId       用户ID
   * @param conversationId 会话ID
   * @param prompt       用户输入
   * @param response     AI 回复
   * @param toolsCalled  调用的工具列表
   */
  public void log(String userId, String conversationId, String prompt, String response,
      String toolsCalled) {
    log.info("AI审计 | 用户={} | 会话={} | 输入={} | 回复={} | 工具={}",
        userId, conversationId, truncate(prompt, 200), truncate(response, 500), toolsCalled);
  }

  private String truncate(String text, int maxLen) {
    if (text == null) return "";
    return text.length() > maxLen ? text.substring(0, maxLen) + "..." : text;
  }
}
