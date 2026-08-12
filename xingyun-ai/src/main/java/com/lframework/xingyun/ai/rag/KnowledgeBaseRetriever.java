package com.lframework.xingyun.ai.rag;

import java.util.List;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 知识库检索器（RAG 核心）
 */
@Component
public class KnowledgeBaseRetriever {

  private static final int TOP_K = 5;
  private static final double SIMILARITY_THRESHOLD = 0.5;

  @Autowired
  private VectorStore vectorStore;

  /**
   * 检索与问题最相关的知识库文档
   *
   * @param query 用户问题
   * @return 相关文档块列表（含元数据）
   */
  public List<Document> retrieve(String query) {
    SearchRequest request = SearchRequest.builder()
        .query(query)
        .topK(TOP_K)
        .similarityThreshold(SIMILARITY_THRESHOLD)
        .build();

    return vectorStore.similaritySearch(request);
  }

  /**
   * 将检索结果格式化为上下文字符串
   */
  public String formatContext(List<Document> documents) {
    if (documents == null || documents.isEmpty()) {
      return "";
    }

    StringBuilder sb = new StringBuilder();
    sb.append("【知识库参考资料】\n\n");
    for (int i = 0; i < documents.size(); i++) {
      Document doc = documents.get(i);
      String source = doc.getMetadata() != null
          ? (String) doc.getMetadata().getOrDefault("source", "未知来源")
          : "未知来源";
      sb.append("--- 文档 ").append(i + 1).append("（来源：").append(source).append("）---\n");
      sb.append(doc.getText()).append("\n\n");
    }
    return sb.toString();
  }
}
