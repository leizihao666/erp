package com.lframework.xingyun.ai.controller;

import com.lframework.starter.web.core.components.resp.InvokeResult;
import com.lframework.starter.web.core.components.resp.InvokeResultBuilder;
import com.lframework.starter.web.core.controller.DefaultBaseController;
import com.lframework.xingyun.ai.service.AiKnowledgeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * AI 知识库管理控制器
 */
@Tag(name = "AI 知识库")
@RestController
@RequestMapping("/ai/knowledge")
public class AiKnowledgeController extends DefaultBaseController {

  @Autowired
  private AiKnowledgeService aiKnowledgeService;

  /**
   * 上传文档到知识库
   */
  @Operation(summary = "上传文档到知识库")
  @PostMapping("/upload")
  public InvokeResult<Void> upload(
      @RequestParam MultipartFile file,
      @RequestParam(defaultValue = "manual") String category) {
    aiKnowledgeService.uploadDocument(file, category);
    return InvokeResultBuilder.success();
  }

  /**
   * 清空知识库
   */
  @Operation(summary = "清空知识库")
  @DeleteMapping("/clear")
  public InvokeResult<Void> clear() {
    aiKnowledgeService.clearKnowledgeBase();
    return InvokeResultBuilder.success();
  }
}
