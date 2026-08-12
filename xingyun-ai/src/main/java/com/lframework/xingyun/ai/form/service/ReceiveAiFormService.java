package com.lframework.xingyun.ai.form.service;

import com.lframework.xingyun.ai.form.dto.ReceiveSheetAiCommitBo;
import com.lframework.xingyun.ai.form.dto.ReceiveSheetAiDraftBo;

/**
 * 采购收货单 AI 智能填单服务
 *
 * <p>采用两步确认范式：</p>
 * <ul>
 *   <li>parse：从自然语言提取结构化草稿（不落库）；</li>
 *   <li>commit：将名称/编码解析为 ID，按 receiveRequirePurchase 分支校验后调用
 *   {@code ReceiveSheetService.create} 落库。</li>
 * </ul>
 */
public interface ReceiveAiFormService {

  /**
   * 从自然语言中提取收货单结构化草稿（不落库、不写 Redis）
   *
   * @param content 用户自然语言描述
   * @return 结构化草稿
   */
  ReceiveSheetAiDraftBo parse(String content);

  /**
   * 提交草稿：解析名称→ID、校验业务约束并创建收货单
   *
   * @param draft parse 阶段产出的草稿
   * @return 提交结果（收货单ID/单号/明细条数）
   */
  ReceiveSheetAiCommitBo commit(ReceiveSheetAiDraftBo draft);
}