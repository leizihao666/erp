package com.lframework.xingyun.ai.form.dto;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;
import lombok.Data;

/**
 * 采购收货单 AI 草稿 BO（parse 阶段产物，未经确认不落库）
 */
@Data
public class ReceiveSheetAiDraftBo implements Serializable {

  private static final long serialVersionUID = 1L;

  /**
   * 草稿ID（Redis 草稿存储键的一部分，parse 生成、commit 校验并消费）
   */
  private String draftId;

  /**
   * 仓库名称（解析为 scId）
   */
  private String scName;

  /**
   * 供应商名称（解析为 supplierId）
   */
  private String supplierName;

  /**
   * 采购员名称（解析为 purchaserId）
   */
  private String purchaserName;

  /**
   * 付款日期（yyyy-MM-dd）
   */
  private String paymentDate;

  /**
   * 实际到货日期（yyyy-MM-dd）
   */
  private String receiveDate;

  /**
   * 采购订单单号（解析为 purchaseOrderId，require 模式必填）
   */
  private String purchaseOrderCode;

  /**
   * 备注
   */
  private String description;

  /**
   * 明细
   */
  private List<Detail> details;

  @Data
  public static class Detail implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 商品编号或名称（解析为 productId）
     */
    private String productText;

    /**
     * 采购价（元）
     */
    private BigDecimal purchasePrice;

    /**
     * 收货数量
     */
    private BigDecimal receiveNum;

    /**
     * 是否赠品
     */
    private Boolean isGift;

    /**
     * 备注
     */
    private String description;
  }
}