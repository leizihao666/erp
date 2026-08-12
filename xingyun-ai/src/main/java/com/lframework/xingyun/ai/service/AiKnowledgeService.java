package com.lframework.xingyun.ai.service;

import com.lframework.xingyun.ai.rag.DocumentChunker;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 知识库管理服务
 */
@Slf4j
@Service
public class AiKnowledgeService {

  @Autowired
  private VectorStore vectorStore;

  @Autowired
  private DocumentChunker documentChunker;

  /**
   * 上传文档到知识库
   *
   * @param file     文档文件（TXT/Markdown）
   * @param category 文档分类（manual/faq/business）
   */
  public void uploadDocument(MultipartFile file, String category) {
    try {
      // 1. 读取文档内容
      String content = new String(file.getBytes(), StandardCharsets.UTF_8);

      // 2. 创建 Document 对象，附带元数据
      Document doc = new Document(content, Map.of(
          "source", file.getOriginalFilename(),
          "category", category,
          "uploadTime", LocalDateTime.now().toString()
      ));

      // 3. 分块
      List<Document> chunks = documentChunker.chunk(doc);

      // 4. 写入向量数据库（自动调用 embedding 生成向量）
      vectorStore.add(chunks);

      log.info("知识库文档上传成功：{}, 分类：{}, 分块数：{}", file.getOriginalFilename(), category,
          chunks.size());
    } catch (IOException e) {
      log.error("文档上传失败", e);
      throw new RuntimeException("文档上传失败", e);
    }
  }

  /**
   * 清空知识库
   */
  public void clearKnowledgeBase() {
    vectorStore.delete(new ArrayList<>());
    log.info("知识库已清空");
  }
}
