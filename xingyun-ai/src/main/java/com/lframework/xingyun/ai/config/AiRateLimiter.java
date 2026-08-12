package com.lframework.xingyun.ai.config;

import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * AI 用户级限流器（基于 Redis 滑动窗口）
 * 每个用户每分钟最多 5 次 AI 调用
 */
@Slf4j
@Component
public class AiRateLimiter {

  @Autowired
  private StringRedisTemplate redisTemplate;

  /** 限流窗口大小（秒） */
  private static final int WINDOW_SIZE = 60;

  /** 窗口内最大请求数 */
  private static final int MAX_REQUESTS = 5;

  private static final String KEY_PREFIX = "ai:rate:limit:";

  /**
   * 检查用户是否被限流
   *
   * @param userId 用户 ID
   * @return true 表示允许请求，false 表示被限流
   */
  public boolean tryAcquire(String userId) {
    String key = KEY_PREFIX + userId;
    long now = System.currentTimeMillis();
    long windowStart = now - TimeUnit.SECONDS.toMillis(WINDOW_SIZE);

    // 移除窗口外的旧记录
    redisTemplate.opsForZSet().removeRangeByScore(key, 0, windowStart);

    // 获取当前窗口内的请求数
    Long count = redisTemplate.opsForZSet().zCard(key);
    if (count != null && count >= MAX_REQUESTS) {
      log.warn("用户 {} 被限流，当前窗口请求数：{}", userId, count);
      return false;
    }

    // 添加当前请求记录
    redisTemplate.opsForZSet().add(key, String.valueOf(now), now);
    // 设置 key 过期时间（窗口大小 + 10 秒缓冲）
    redisTemplate.expire(key, WINDOW_SIZE + 10, TimeUnit.SECONDS);

    return true;
  }
}