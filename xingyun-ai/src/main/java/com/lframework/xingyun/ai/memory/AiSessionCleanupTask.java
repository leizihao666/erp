package com.lframework.xingyun.ai.memory;

import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * AI 会话过期主动清理定时任务
 * 每天凌晨 2 点执行，清理已过期的会话元数据和用户列表
 */
@Slf4j
@Component
public class AiSessionCleanupTask {

  @Autowired
  private StringRedisTemplate redisTemplate;

  private static final String CONV_KEY_PREFIX = "ai:chat:memory:";
  private static final String CONV_LIST_KEY = "ai:conv:list:";
  private static final String CONV_META_KEY = "ai:conv:meta:";

  /**
   * 每天凌晨 2 点执行过期会话清理
   */
  @Scheduled(cron = "0 0 2 * * ?")
  public void cleanupExpiredSessions() {
    log.info("开始清理过期会话...");
    int cleanedCount = 0;

    // 扫描所有会话元数据 key
    Set<String> metaKeys = redisTemplate.keys(CONV_META_KEY + "*");
    if (metaKeys == null || metaKeys.isEmpty()) {
      log.info("无可清理的过期会话");
      return;
    }

    for (String metaKey : metaKeys) {
      String convId = metaKey.replace(CONV_META_KEY, "");
      String convKey = CONV_KEY_PREFIX + convId;

      // 如果会话消息 key 已不存在（TTL 过期），则清理元数据
      Boolean hasKey = redisTemplate.hasKey(convKey);
      if (hasKey != null && !hasKey) {
        // 清理元数据
        redisTemplate.delete(metaKey);

        // 从所有用户的会话列表中移除
        Set<String> userKeys = redisTemplate.keys(CONV_LIST_KEY + "*");
        if (userKeys != null) {
          for (String userKey : userKeys) {
            redisTemplate.opsForZSet().remove(userKey, convId);
          }
        }
        cleanedCount++;
      }
    }

    log.info("过期会话清理完成，共清理 {} 个会话", cleanedCount);
  }
}