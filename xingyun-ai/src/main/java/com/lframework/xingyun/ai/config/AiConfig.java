package com.lframework.xingyun.ai.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * AI 配置
 */
@Configuration
public class AiConfig {

  @Bean
  public ChatClient chatClient(ChatClient.Builder builder) {
    return builder
        .defaultSystem("你是一位精通进销存ERP业务的资深顾问。回答简洁专业，基于真实数据，不要编造。")
        .build();
  }

  /**
   * 内存向量存储（演示用，数据不持久化）
   * 生产环境建议替换为 Redis/PGVector
   */
  @Bean
  public VectorStore vectorStore(EmbeddingModel embeddingModel) {
    return SimpleVectorStore.builder(embeddingModel).build();
  }
}
