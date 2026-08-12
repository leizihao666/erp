package com.lframework.xingyun.ai.controller;

import com.lframework.starter.web.core.components.resp.InvokeResult;
import com.lframework.starter.web.core.components.resp.InvokeResultBuilder;
import com.lframework.starter.web.core.controller.DefaultBaseController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 会话管理控制器
 */
@Slf4j
@Tag(name = "AI 会话管理")
@RestController
@RequestMapping("/ai/conversation")
public class AiConversationController extends DefaultBaseController {

  @Autowired
  private StringRedisTemplate redisTemplate;

  private static final String CONV_LIST_KEY = "ai:conv:list:";
  private static final String CONV_META_KEY = "ai:conv:meta:";

  @Operation(summary = "创建新会话")
  @PostMapping("/create")
  public InvokeResult<Map<String, String>> createConversation(
      @RequestParam(required = false) String title) {
    String convId = UUID.randomUUID().toString().replace("-", "");
    String userId = getCurrentUser().getId();

    // 保存到用户会话列表（ZSet，按时间排序）
    redisTemplate.opsForZSet().add(CONV_LIST_KEY + userId, convId, System.currentTimeMillis());

    // 保存会话元数据
    String displayTitle = (title != null && !title.isEmpty()) ? title : "新会话";
    Map<String, String> meta = new HashMap<>();
    meta.put("title", displayTitle);
    meta.put("createdAt", LocalDateTime.now().toString());
    redisTemplate.opsForHash().putAll(CONV_META_KEY + convId, meta);

    Map<String, String> result = new HashMap<>();
    result.put("conversationId", convId);
    result.put("title", displayTitle);
    return InvokeResultBuilder.success(result);
  }

  @Operation(summary = "获取用户会话列表")
  @GetMapping("/list")
  public InvokeResult<List<ConversationInfo>> listConversations() {
    String userId = getCurrentUser().getId();
    Set<String> convIds = redisTemplate.opsForZSet()
        .reverseRange(CONV_LIST_KEY + userId, 0, 99);

    List<ConversationInfo> list = new ArrayList<>();
    if (convIds != null) {
      for (String convId : convIds) {
        Map<Object, Object> meta = redisTemplate.opsForHash()
            .entries(CONV_META_KEY + convId);
        if (!meta.isEmpty()) {
          ConversationInfo info = new ConversationInfo();
          info.setConversationId(convId);
          info.setTitle((String) meta.getOrDefault("title", "新会话"));
          info.setCreatedAt((String) meta.getOrDefault("createdAt", ""));
          list.add(info);
        }
      }
    }
    return InvokeResultBuilder.success(list);
  }

  @Data
  public static class ConversationInfo {
    private String conversationId;
    private String title;
    private String createdAt;
  }
}