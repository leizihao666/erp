package com.lframework.xingyun.ai.memory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * AI 会话记忆管理（Redis 存储）
 * 最多保留 5 条消息，超出后自动清除最旧的消息
 */
@Component
public class AiChatMemory implements ChatMemory {

  private static final String KEY_PREFIX = "ai:chat:memory:";
  private static final int MAX_MESSAGES = 5;

  private final StringRedisTemplate redisTemplate;

  public AiChatMemory(StringRedisTemplate redisTemplate) {
    this.redisTemplate = redisTemplate;
  }

  @Override
  public void add(String conversationId, List<Message> messages) {
    String key = KEY_PREFIX + conversationId;
    for (Message message : messages) {
      String type = message.getMessageType() != null ? message.getMessageType().name() : "USER";
      redisTemplate.opsForList().rightPush(key, type + "|" + message.getText());
    }
    // 保留最近 MAX_MESSAGES 条，超出时自动清除最旧的
    redisTemplate.opsForList().trim(key, -MAX_MESSAGES, -1);
  }

  @Override
  public List<Message> get(String conversationId) {
    String key = KEY_PREFIX + conversationId;
    List<String> items = redisTemplate.opsForList().range(key, 0, -1);
    if (items == null || items.isEmpty()) {
      return new ArrayList<>();
    }
    List<Message> messages = new ArrayList<>();
    for (String item : items) {
      int idx = item.indexOf('|');
      if (idx < 0) continue;
      String type = item.substring(0, idx);
      String text = item.substring(idx + 1);
      if ("USER".equals(type)) {
        messages.add(new UserMessage(text));
      } else {
        messages.add(new AssistantMessage(text));
      }
    }
    return messages;
  }

  @Override
  public void clear(String conversationId) {
    redisTemplate.delete(KEY_PREFIX + conversationId);
  }
}
