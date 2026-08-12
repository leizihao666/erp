package com.lframework.xingyun.ai.tools;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.lframework.starter.web.core.components.tenant.TenantContextHolder;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

/**
 * 租户感知的 ToolCallback 包装器。
 * <p>
 * 在 Spring AI 调用工具方法前，自动设置租户上下文到 TenantContextHolder，
 * 确保多租户环境下的动态数据源正确路由到对应租户数据库。
 * 调用完成后清除租户上下文，避免线程污染。
 * 同时支持对 queryOrderSummary 等汇总工具的日期参数进行自动纠正。
 * </p>
 */
public class TenantAwareToolCallback implements ToolCallback {

  private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

  private final Integer tenantId;
  private final ToolCallback delegate;
  private final String userMessage;
  private final LocalDate today;

  /** 需要纠正日期的工具名称集合 */
  private static final java.util.Set<String> SUMMARY_TOOLS = java.util.Set.of(
      "queryOrderSummary", "querySaleOrderSummary", "queryRetailOrderSummary",
      "queryPurchaseOrderSummary");

  public TenantAwareToolCallback(ToolCallback delegate, Integer tenantId) {
    this(delegate, tenantId, null, null);
  }

  public TenantAwareToolCallback(ToolCallback delegate, Integer tenantId,
      String userMessage, LocalDate today) {
    this.tenantId = tenantId;
    this.delegate = delegate;
    this.userMessage = userMessage;
    this.today = today;
  }

  /**
   * 将工具实例数组转换为租户感知的 ToolCallback 数组。
   *
   * @param tenantId   当前租户ID
   * @param userMessage 用户消息（用于判断是否涉及相对日期）
   * @param today      当前业务日期
   * @param tools      工具实例数组
   * @return 包装后的 ToolCallback 数组
   */
  public static ToolCallback[] from(Integer tenantId, String userMessage,
      LocalDate today, Object... tools) {
    ToolCallback[] callbacks = ToolCallbacks.from(tools);
    ToolCallback[] wrapped = new ToolCallback[callbacks.length];
    for (int i = 0; i < callbacks.length; i++) {
      wrapped[i] = new TenantAwareToolCallback(callbacks[i], tenantId, userMessage, today);
    }
    return wrapped;
  }

  @Override
  public ToolDefinition getToolDefinition() {
    return delegate.getToolDefinition();
  }

  @Override
  public ToolMetadata getToolMetadata() {
    return delegate.getToolMetadata();
  }

  @Override
  public String call(String toolArgument) {
    Integer previousTenantId = TenantContextHolder.getTenantId();
    try {
      if (tenantId != null) {
        TenantContextHolder.setTenantId(tenantId);
      }
      String corrected = correctDateIfNeeded(toolArgument);
      return delegate.call(corrected);
    } finally {
      restoreTenant(previousTenantId);
    }
  }

  @Override
  public String call(String toolArgument, ToolContext toolContext) {
    Integer previousTenantId = TenantContextHolder.getTenantId();
    try {
      if (tenantId != null) {
        TenantContextHolder.setTenantId(tenantId);
      }
      String corrected = correctDateIfNeeded(toolArgument);
      return delegate.call(corrected, toolContext);
    } finally {
      restoreTenant(previousTenantId);
    }
  }

  private void restoreTenant(Integer previousTenantId) {
    if (previousTenantId == null) {
      TenantContextHolder.clearTenantId();
    } else {
      TenantContextHolder.setTenantId(previousTenantId);
    }
  }

  /**
   * 如果当前工具是汇总工具且用户消息中包含相对日期（如今天、昨天），
   * 则将工具参数中的日期纠正为实际业务日期。
   */
  private String correctDateIfNeeded(String toolArgument) {
    if (today == null || userMessage == null) {
      return toolArgument;
    }
    String toolName = delegate.getToolDefinition().name();
    if (!SUMMARY_TOOLS.contains(toolName)) {
      return toolArgument;
    }
    LocalDate relativeDate = resolveRelativeDate(userMessage);
    if (relativeDate == null) {
      return toolArgument;
    }
    try {
      JSONObject args;
      if (toolArgument == null || toolArgument.isBlank()) {
        args = new JSONObject();
      } else {
        args = JSON.parseObject(toolArgument);
        if (args == null) {
          args = new JSONObject();
        }
      }
      args.put("date", relativeDate.format(DATE_FMT));
      return args.toJSONString();
    } catch (Exception e) {
      return toolArgument;
    }
  }

  private LocalDate resolveRelativeDate(String message) {
    if (message == null) {
      return null;
    }
    if (message.contains("昨天") || message.contains("昨日")) {
      return today.minusDays(1);
    }
    if (message.contains("明天") || message.contains("明日")) {
      return today.plusDays(1);
    }
    if (message.contains("今天") || message.contains("今日")) {
      return today;
    }
    return null;
  }
}
