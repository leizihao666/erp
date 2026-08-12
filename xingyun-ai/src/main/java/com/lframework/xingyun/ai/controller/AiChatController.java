package com.lframework.xingyun.ai.controller;

import com.lframework.starter.web.core.components.resp.InvokeResult;
import com.lframework.starter.web.core.components.resp.InvokeResultBuilder;
import com.lframework.starter.web.core.controller.DefaultBaseController;
import com.lframework.starter.web.core.components.security.CheckPermissionHandler;
import com.lframework.starter.web.core.components.security.PermissionCalcType;
import com.lframework.xingyun.ai.config.AiRateLimiter;
import com.lframework.xingyun.ai.dto.ExecuteRequest;
import com.lframework.xingyun.ai.memory.AiChatMemory;
import com.lframework.xingyun.ai.service.AiChatService;
import com.lframework.xingyun.ai.tools.ErpFormTool;
import com.lframework.xingyun.ai.tools.ErpOperationTool;
import com.lframework.xingyun.ai.tools.ErpQueryTool;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * AI 聊天控制器
 */
@Slf4j
@Tag(name = "AI 聊天")
@RestController
@RequestMapping("/ai")
public class AiChatController extends DefaultBaseController {

  @Autowired
  private AiChatService aiChatService;

  @Autowired
  private ErpQueryTool erpQueryTool;

  @Autowired
  private ErpOperationTool erpOperationTool;

  @Autowired
  private ErpFormTool erpFormTool;

  @Autowired
  private CheckPermissionHandler checkPermissionHandler;

  @Autowired
  private AiRateLimiter aiRateLimiter;

  @Autowired
  private AiChatMemory aiChatMemory;

  /**
   * 普通聊天（同步）
   */
  @Operation(summary = "普通聊天")
  @PostMapping("/chat")
  public InvokeResult<String> chat(@RequestBody Map<String, String> body) {
    String message = body.get("message");
    if (message == null || message.trim().isEmpty()) {
      return InvokeResultBuilder.fail("消息内容不能为空", null);
    }

    String userId = getCurrentUser().getId();

    // 限流检查
    if (!aiRateLimiter.tryAcquire(userId)) {
      return InvokeResultBuilder.fail("请求过于频繁，请稍后再试（每分钟最多 5 次）", null);
    }

    try {
      String conversationId = body.getOrDefault("conversationId",
          aiChatService.generateConversationId());

      String response = aiChatService.chat(conversationId, message, userId);
      return InvokeResultBuilder.success(response);
    } catch (Exception e) {
      log.error("AI 聊天异常", e);
      String errorMsg = "AI 回复失败";
      if (e.getMessage() != null && e.getMessage().contains("Connection refused")) {
        errorMsg = "AI 服务（LM Studio）未启动，请先启动 LM Studio 后再试";
      } else if (e.getMessage() != null && e.getMessage().contains("timed out")) {
        errorMsg = "AI 回复超时，请稍后重试";
      } else {
        errorMsg += "：" + e.getMessage();
      }
      return InvokeResultBuilder.fail(errorMsg, null);
    }
  }

  /**
   * 流式聊天（SSE）
   */
  @Operation(summary = "流式聊天")
  @GetMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public SseEmitter chatStream(@RequestParam String message,
      @RequestParam(required = false) String conversationId) {
    SseEmitter emitter = new SseEmitter(120_000L);

    try {
      if (message == null || message.trim().isEmpty()) {
        emitter.send(SseEmitter.event().data("消息内容不能为空"));
        emitter.complete();
        return emitter;
      }

      String userId = getCurrentUser().getId();

      // 限流检查
      if (!aiRateLimiter.tryAcquire(userId)) {
        emitter.send(SseEmitter.event().data("请求过于频繁，请稍后再试（每分钟最多 5 次）"));
        emitter.complete();
        return emitter;
      }

      String convId = conversationId != null ? conversationId : aiChatService.generateConversationId();

      return aiChatService.chatStream(convId, message, userId);
    } catch (Exception e) {
      log.error("SSE 聊天异常", e);
      try {
        emitter.send(SseEmitter.event().data("AI 服务连接失败，请检查 LM Studio 是否已启动"));
      } catch (Exception ignored) {
      }
      emitter.complete();
      return emitter;
    }
  }

  /**
   * 创建新会话
   */
  @Operation(summary = "创建新会话")
  @PostMapping("/chat/conversation")
  public InvokeResult<Map<String, String>> createConversation() {
    String conversationId = aiChatService.generateConversationId();
    return InvokeResultBuilder.success(Map.of("conversationId", conversationId));
  }

  /**
   * 获取会话历史消息（用于重新打开 AI 助手时恢复聊天记录）
   */
  @Operation(summary = "获取会话历史消息")
  @GetMapping("/chat/history")
  public InvokeResult<List<Map<String, String>>> getChatHistory(
      @RequestParam String conversationId) {
    try {
      List<Message> history = aiChatMemory.get(conversationId);
      List<Map<String, String>> result = new ArrayList<>();
      for (Message msg : history) {
        Map<String, String> item = new HashMap<>();
        String type = msg.getMessageType() != null ? msg.getMessageType().name() : "USER";
        String role = "USER".equalsIgnoreCase(type) ? "user" : "assistant";
        item.put("role", role);
        item.put("content", msg.getText());
        result.add(item);
      }
      return InvokeResultBuilder.success(result);
    } catch (Exception e) {
      log.error("获取会话历史失败", e);
      return InvokeResultBuilder.success(new ArrayList<>());
    }
  }

  /**
   * 清空会话历史消息
   */
  @Operation(summary = "清空会话历史消息")
  @PostMapping("/chat/clear")
  public InvokeResult<Boolean> clearChatHistory(@RequestParam String conversationId) {
    try {
      aiChatMemory.clear(conversationId);
      return InvokeResultBuilder.success(Boolean.TRUE);
    } catch (Exception e) {
      log.error("清空会话历史失败", e);
      return InvokeResultBuilder.fail("清空会话历史失败：" + e.getMessage(), null);
    }
  }

  /**
   * 智能助手（同步，带工具调用）
   */
  @Operation(summary = "智能助手（同步，带工具调用）")
  @PostMapping("/assistant")
  public InvokeResult<String> assistant(@RequestBody Map<String, String> body) {
    String message = body.get("message");
    if (message == null || message.trim().isEmpty()) {
      return InvokeResultBuilder.fail("消息内容不能为空", null);
    }

    String userId = getCurrentUser().getId();

    // 限流检查
    if (!aiRateLimiter.tryAcquire(userId)) {
      return InvokeResultBuilder.fail("请求过于频繁，请稍后再试（每分钟最多 5 次）", null);
    }

    try {
      String conversationId = body.getOrDefault("conversationId",
          aiChatService.generateConversationId());

      String response = aiChatService.chatWithTools(conversationId, message, userId,
          erpQueryTool, erpOperationTool, erpFormTool);
      return InvokeResultBuilder.success(response);
    } catch (Exception e) {
      log.error("AI 智能助手异常", e);
      String errorMsg = "AI 回复失败";
      if (e.getMessage() != null && e.getMessage().contains("Connection refused")) {
        errorMsg = "AI 服务（LM Studio）未启动，请先启动 LM Studio 后再试";
      } else if (e.getMessage() != null && e.getMessage().contains("timed out")) {
        errorMsg = "AI 回复超时，请稍后重试";
      } else {
        errorMsg += "：" + e.getMessage();
      }
      return InvokeResultBuilder.fail(errorMsg, null);
    }
  }

  /**
   * 智能助手（SSE 流式，带工具调用）
   */
  @Operation(summary = "智能助手（SSE 流式，带工具调用）")
  @GetMapping(value = "/assistant/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public SseEmitter assistantStream(@RequestParam String message,
      @RequestParam(required = false) String conversationId,
      @RequestParam(required = false) String pageName) {
    SseEmitter emitter = new SseEmitter(120_000L);

    try {
      if (message == null || message.trim().isEmpty()) {
        emitter.send(SseEmitter.event().data("消息内容不能为空"));
        emitter.complete();
        return emitter;
      }

      String userId = getCurrentUser().getId();

      // 限流检查
      if (!aiRateLimiter.tryAcquire(userId)) {
        emitter.send(SseEmitter.event().data("请求过于频繁，请稍后再试（每分钟最多 5 次）"));
        emitter.complete();
        return emitter;
      }

      String convId = conversationId != null ? conversationId : aiChatService.generateConversationId();

      Object[] tools = buildToolsForPage(pageName);

      return aiChatService.chatStreamWithTools(convId, message, userId, pageName, tools);
    } catch (Exception e) {
      log.error("SSE 智能助手异常", e);
      try {
        String errorMsg = "AI 服务连接失败";
        if (e.getMessage() != null && e.getMessage().contains("Connection refused")) {
          errorMsg = "AI 服务（LM Studio）未启动，请先启动 LM Studio 后再试";
        } else {
          errorMsg += "：" + e.getMessage();
        }
        emitter.send(SseEmitter.event().data(errorMsg));
      } catch (Exception ignored) {
      }
      emitter.complete();
      return emitter;
    }
  }

  /**
   * 根据页面名组装工具集，避免向单页面暴露全部工具（降低轻量模型误用概率）
   */
  private Object[] buildToolsForPage(String pageName) {
    if ("purchase/receive".equals(pageName)) {
      // 采购收货页：查询工具（含查可采购商品）+ 收货单操作工具
      return new Object[]{erpQueryTool, erpOperationTool};
    }
    if ("product/info/add".equals(pageName)) {
      // 商品新增页：查询工具（分类/品牌/商品）+ 智能填单工具
      return new Object[]{erpQueryTool, erpFormTool};
    }
    // 默认：全部工具
    return new Object[]{erpQueryTool, erpOperationTool, erpFormTool};
  }
  @Operation(summary = "执行已确认的业务操作")
  @PostMapping("/execute")
  public InvokeResult<String> execute(@RequestBody ExecuteRequest request) {
    if (request.getTool() == null || request.getTool().trim().isEmpty()) {
      return InvokeResultBuilder.fail("操作名称不能为空", (String) null);
    }

    try {
      String userId = getCurrentUser().getId();
      String result;

      // 先尝试 erpOperationTool（采购订单等操作）
      result = erpOperationTool.execute(request.getTool(), request.getParams(), userId);
      // 如果 erpOperationTool 不认识此操作，尝试 erpFormTool（商品录入等操作）
      if (result != null && result.startsWith("未知操作")) {
        result = erpFormTool.execute(request.getTool(), request.getParams());
      }

      return InvokeResultBuilder.success(result);
    } catch (Exception e) {
      log.error("执行操作异常", e);
      return InvokeResultBuilder.fail("操作执行失败：" + e.getMessage(), null);
    }
  }
}
