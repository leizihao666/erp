package com.lframework.xingyun.ai.form.dto;

import java.io.Serializable;
import lombok.Data;

/**
 * 采购收货单 AI 提交结果 BO（commit 阶段产物）
 */
@Data
public class ReceiveSheetAiCommitBo implements Serializable {

  private static final long serialVersionUID = 1L;

  /**
   * 收货单ID
   */
  private String id;

  /**
   * 收货单号
   */
  private String code;

  /**
   * 明细条数
   */
  private Integer detailCount;

  public static ReceiveSheetAiCommitBo of(String id, String code, Integer detailCount) {
    ReceiveSheetAiCommitBo bo = new ReceiveSheetAiCommitBo();
    bo.setId(id);
    bo.setCode(code);
    bo.setDetailCount(detailCount);
    return bo;
  }
}