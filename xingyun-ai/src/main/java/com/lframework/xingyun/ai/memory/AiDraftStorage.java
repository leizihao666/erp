package com.lframework.xingyun.ai.memory;

import java.util.concurrent.TimeUnit;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * AI 草稿存储（Redis）
 *
 * 用于两步确认（parse/commit）范式：parse 阶段把未确认数据暂存 Redis，commit 阶段取回后落库。
 * key 采用带类型前缀规范：ai:draft:{type}:{draftId}，TTL 默认 30 分钟。
 */
@Component
public class AiDraftStorage {

  private static final String KEY_PREFIX = "ai:draft:";

  private static final long DEFAULT_TTL_MINUTES = 30;

  private final StringRedisTemplate redisTemplate;

  public AiDraftStorage(StringRedisTemplate redisTemplate) {
    this.redisTemplate = redisTemplate;
  }

  /**
   * 保存草稿
   *
   * @param type    草稿类型（如 receive / product）
   * @param draftId 草稿ID
   * @param data    草稿内容（JSON 字符串）
   */
  public void save(String type, String draftId, String data) {
    save(type, draftId, data, DEFAULT_TTL_MINUTES);
  }

  /**
   * 保存草稿（自定义 TTL）
   */
  public void save(String type, String draftId, String data, long ttlMinutes) {
    redisTemplate.opsForValue().set(key(type, draftId), data, ttlMinutes, TimeUnit.MINUTES);
  }

  /**
   * 读取草稿，不存在/过期返回 null
   */
  public String get(String type, String draftId) {
    return redisTemplate.opsForValue().get(key(type, draftId));
  }

  /**
   * 删除草稿
   */
  public void delete(String type, String draftId) {
    redisTemplate.delete(key(type, draftId));
  }

  private String key(String type, String draftId) {
    return KEY_PREFIX + type + ":" + draftId;
  }
}