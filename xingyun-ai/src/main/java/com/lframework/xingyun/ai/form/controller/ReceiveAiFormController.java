package com.lframework.xingyun.ai.form.controller;

import com.lframework.starter.web.core.components.resp.InvokeResult;
import com.lframework.starter.web.core.components.resp.InvokeResultBuilder;
import com.lframework.starter.web.core.controller.DefaultBaseController;
import com.lframework.xingyun.ai.config.AiRateLimiter;
import com.lframework.xingyun.ai.form.dto.ReceiveSheetAiCommitBo;
import com.lframework.xingyun.ai.form.dto.ReceiveSheetAiDraftBo;
import com.lframework.xingyun.ai.form.service.ReceiveAiFormService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 采购收货单 AI 智能填单控制器
 */
@Slf4j
@Tag(name = "AI 收货单智能填单")
@RestController
@RequestMapping("/ai/form/receive")
public class ReceiveAiFormController extends DefaultBaseController {

  @Autowired
  private ReceiveAiFormService receiveAiFormService;

  @Autowired
  private AiRateLimiter aiRateLimiter;

  /**
   * 从自然语言提取收货单结构化草稿（不落库）
   */
  @Operation(summary = "提取收货单结构化草稿")
  @PostMapping("/parse")
  public InvokeResult<ReceiveSheetAiDraftBo> parse(@RequestBody Map<String, String> body) {
    String content = body.get("content");
    if (content == null || content.trim().isEmpty()) {
      return InvokeResultBuilder.fail("内容不能为空", null);
    }

    String userId = getCurrentUser().getId();

    // 限流检查
    if (!aiRateLimiter.tryAcquire(userId)) {
      return InvokeResultBuilder.fail("请求过于频繁，请稍后再试（每分钟最多 5 次）", null);
    }

    try {
      ReceiveSheetAiDraftBo draft = receiveAiFormService.parse(content);
      return InvokeResultBuilder.success(draft);
    } catch (Exception e) {
      log.error("AI 提取收货单草稿异常", e);
      String errorMsg = "AI 解析失败";
      if (e.getMessage() != null && e.getMessage().contains("Connection refused")) {
        errorMsg = "AI 服务（LM Studio）未启动，请先启动 LM Studio 后再试";
      } else if (e.getMessage() != null && e.getMessage().contains("timed out")) {
        errorMsg = "AI 解析超时，请稍后重试";
      } else {
        errorMsg += "：" + e.getMessage();
      }
      return InvokeResultBuilder.fail(errorMsg, null);
    }
  }

  /**
   * 提交草稿创建收货单（落库）
   */
  @Operation(summary = "提交草稿创建收货单")
  @PostMapping("/commit")
  public InvokeResult<ReceiveSheetAiCommitBo> commit(@RequestBody ReceiveSheetAiDraftBo draft) {
    String userId = getCurrentUser().getId();

    // 限流检查
    if (!aiRateLimiter.tryAcquire(userId)) {
      return InvokeResultBuilder.fail("请求过于频繁，请稍后再试（每分钟最多 5 次）", null);
    }

    try {
      ReceiveSheetAiCommitBo result = receiveAiFormService.commit(draft);
      return InvokeResultBuilder.success(result);
    } catch (Exception e) {
      log.error("AI 创建收货单异常", e);
      String errorMsg = "创建收货单失败";
      errorMsg += "：" + e.getMessage();
      return InvokeResultBuilder.fail(errorMsg, null);
    }
  }
}
