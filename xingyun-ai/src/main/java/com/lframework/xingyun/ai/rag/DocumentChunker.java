package com.lframework.xingyun.ai.rag;

import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

/**
 * 文档分块器
 * 策略：按段落分割，每个块约 500 字符，重叠 50 字符
 */
@Component
public class DocumentChunker {

  private static final int CHUNK_SIZE = 500;
  private static final int OVERLAP_SIZE = 50;

  /**
   * 将文档分割成适合检索的块
   */
  public List<Document> chunk(Document document) {
    String content = document.getText();
    if (content == null || content.isEmpty()) {
      return List.of();
    }

    // 按段落分割
    String[] paragraphs = content.split("\\n\\s*\\n");
    List<Document> chunks = new ArrayList<>();
    StringBuilder currentChunk = new StringBuilder();
    int chunkSize = 0;

    for (String paragraph : paragraphs) {
      if (chunkSize + paragraph.length() > CHUNK_SIZE && currentChunk.length() > 0) {
        // 当前块已满，保存并开始新块
        chunks.add(new Document(currentChunk.toString(), document.getMetadata()));
        // 保留最后 50 字符作为重叠
        int overlapStart = Math.max(0, currentChunk.length() - OVERLAP_SIZE);
        currentChunk = new StringBuilder(currentChunk.substring(overlapStart));
        chunkSize = currentChunk.length();
      }
      currentChunk.append(paragraph).append("\n\n");
      chunkSize += paragraph.length() + 2;
    }

    if (currentChunk.length() > 0) {
      chunks.add(new Document(currentChunk.toString(), document.getMetadata()));
    }

    return chunks;
  }
}
