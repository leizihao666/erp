package com.lframework.xingyun.ai.form.service.impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.lframework.starter.common.exceptions.impl.DefaultClientException;
import com.lframework.starter.common.utils.CollectionUtil;
import com.lframework.starter.common.utils.StringUtil;
import com.lframework.xingyun.ai.form.dto.ReceiveSheetAiCommitBo;
import com.lframework.xingyun.ai.form.dto.ReceiveSheetAiDraftBo;
import com.lframework.xingyun.ai.form.service.ReceiveAiFormService;
import com.lframework.xingyun.ai.memory.AiDraftStorage;
import com.lframework.xingyun.basedata.entity.Product;
import com.lframework.xingyun.basedata.entity.StoreCenter;
import com.lframework.xingyun.basedata.entity.Supplier;
import com.lframework.xingyun.basedata.service.product.ProductService;
import com.lframework.xingyun.basedata.service.storecenter.StoreCenterService;
import com.lframework.xingyun.basedata.service.supplier.SupplierService;
import com.lframework.xingyun.basedata.vo.product.info.QueryProductVo;
import com.lframework.xingyun.basedata.vo.storecenter.QueryStoreCenterVo;
import com.lframework.xingyun.basedata.vo.supplier.QuerySupplierVo;
import com.lframework.xingyun.sc.entity.PurchaseConfig;
import com.lframework.xingyun.sc.entity.PurchaseOrder;
import com.lframework.xingyun.sc.entity.PurchaseOrderDetail;
import com.lframework.xingyun.sc.service.purchase.PurchaseConfigService;
import com.lframework.xingyun.sc.service.purchase.PurchaseOrderDetailService;
import com.lframework.xingyun.sc.service.purchase.PurchaseOrderService;
import com.lframework.xingyun.sc.service.purchase.ReceiveSheetService;
import com.lframework.xingyun.sc.vo.purchase.receive.CreateReceiveSheetVo;
import com.lframework.xingyun.sc.vo.purchase.receive.ReceiveProductVo;
import com.lframework.starter.web.inner.entity.SysUser;
import com.lframework.starter.web.inner.service.system.SysUserService;
import com.lframework.starter.web.inner.vo.system.user.QuerySysUserVo;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 采购收货单 AI 智能填单服务实现
 * <p>
 * 采用两步确认范式：
 * <ul>
 *   <li>parse：从自然语言提取结构化草稿（不落库）</li>
 *   <li>commit：将名称/编码解析为 ID，按 receiveRequirePurchase 分支校验后调用 {@code ReceiveSheetService.create} 落库</li>
 * </ul>
 * </p>
 */
@Slf4j
@Service
public class ReceiveAiFormServiceImpl implements ReceiveAiFormService {

  private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
  private static final int MAX_RETRY = 3;
  private static final int MAX_PAGE_SIZE = 20;
  /**
   * Redis 草稿类型（ai:draft:{type}:{draftId}）
   */
  private static final String DRAFT_TYPE_RECEIVE = "receive";

  private final ChatClient.Builder chatClientBuilder;
  private final AiDraftStorage draftStorage;
  private final StoreCenterService storeCenterService;
  private final SupplierService supplierService;
  private final SysUserService sysUserService;
  private final ProductService productService;
  private final PurchaseOrderService purchaseOrderService;
  private final PurchaseOrderDetailService purchaseOrderDetailService;
  private final PurchaseConfigService purchaseConfigService;
  private final ReceiveSheetService receiveSheetService;

  @Autowired
  public ReceiveAiFormServiceImpl(
      ChatClient.Builder chatClientBuilder,
      AiDraftStorage draftStorage,
      StoreCenterService storeCenterService,
      SupplierService supplierService,
      SysUserService sysUserService,
      ProductService productService,
      PurchaseOrderService purchaseOrderService,
      PurchaseOrderDetailService purchaseOrderDetailService,
      PurchaseConfigService purchaseConfigService,
      ReceiveSheetService receiveSheetService) {
    this.chatClientBuilder = chatClientBuilder;
    this.draftStorage = draftStorage;
    this.storeCenterService = storeCenterService;
    this.supplierService = supplierService;
    this.sysUserService = sysUserService;
    this.productService = productService;
    this.purchaseOrderService = purchaseOrderService;
    this.purchaseOrderDetailService = purchaseOrderDetailService;
    this.purchaseConfigService = purchaseConfigService;
    this.receiveSheetService = receiveSheetService;
  }

  @Override
  public ReceiveSheetAiDraftBo parse(String content) {
    // 复用现有的 ChatClient 配置（带提示词），专门提取结构化
    String systemPrompt = buildParseSystemPrompt();
    String userPrompt = content;

    ChatClient chatClient = chatClientBuilder
        .defaultSystem(systemPrompt)
        .build();

    // 最多重试 3 次，每次重试修正畸形 JSON
    for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
      try {
        String response = chatClient.prompt()
            .user(userPrompt)
            .call()
            .content();

        JSONObject json = extractJson(response);
        if (json == null) {
          if (attempt < MAX_RETRY) {
            log.warn("AI 返回格式不正确，尝试第 {} 次重试", attempt + 1);
            continue;
          }
          throw new DefaultClientException("AI 无法解析为正确的 JSON 格式，请简化描述后重试");
        }

        ReceiveSheetAiDraftBo draft = json.toJavaObject(ReceiveSheetAiDraftBo.class);
        validateDraft(draft);
        // 生成草稿ID并写入 Redis（带类型前缀 + 30 分钟 TTL），实现「未确认不落库 + 草稿可恢复」
        draft.setDraftId(UUID.randomUUID().toString().replace("-", ""));
        draftStorage.save(DRAFT_TYPE_RECEIVE, draft.getDraftId(), JSON.toJSONString(draft));
        return draft;
      } catch (Exception e) {
        if (attempt < MAX_RETRY) {
          log.warn("AI 提取异常，尝试第 {} 次重试：{}", attempt + 1, e.getMessage());
        } else {
          throw e;
        }
      }
    }

    throw new DefaultClientException("AI 提取失败，重试多次仍无法获得正确格式");
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public ReceiveSheetAiCommitBo commit(ReceiveSheetAiDraftBo draft) {
    // 0. 校验草稿：draftId 必须存在且能在 Redis 中找回（未确认不落库 + 草稿可恢复）
    ReceiveSheetAiDraftBo stored = restoreDraft(draft);
    if (stored != null) {
      // 以 Redis 中保存的草稿为准，防止前端篡改关键字段
      draft = stored;
    }

    // 1. 根据系统配置获取采购配置（决定是 require 还是 un-require 模式）
    PurchaseConfig purchaseConfig = purchaseConfigService.get();
    Boolean requirePurchase = purchaseConfig.getReceiveRequirePurchase();

    // 2. 名称→ID 解析
    String scId = resolveStoreCenter(draft.getScName());
    String supplierId = resolveSupplier(draft.getSupplierName());
    String purchaserId = resolvePurchaser(draft.getPurchaserName());
    String purchaseOrderId = resolvePurchaseOrder(draft.getPurchaseOrderCode(), supplierId, scId);

    // 3. 业务校验：require 模式强制校验采购订单
    if (Boolean.TRUE.equals(requirePurchase)) {
      if (StringUtil.isBlank(purchaseOrderId)) {
        throw new DefaultClientException("系统配置为'必须关联采购订单'，请提供采购订单单号");
      }
    }

    // 4. 解析明细：productText → productId 并校验
    List<ReceiveProductVo> products = resolveDetails(draft.getDetails(), requirePurchase, purchaseOrderId);

    // 5. 构建 CreateReceiveSheetVo 并创建
    CreateReceiveSheetVo vo = new CreateReceiveSheetVo();
    vo.setScId(scId);
    vo.setSupplierId(supplierId);
    vo.setPurchaserId(purchaserId);
    vo.setReceiveDate(parseDate(draft.getReceiveDate()));
    if (StringUtil.isNotBlank(draft.getPaymentDate())) {
      vo.setPaymentDate(parseDate(draft.getPaymentDate()));
    }
    vo.setPurchaseOrderId(purchaseOrderId);
    vo.setProducts(products);
    vo.setDescription(draft.getDescription());
    vo.setRequired(requirePurchase);

    String sheetId = receiveSheetService.create(vo);

    // 6. 创建成功后消费（删除）Redis 草稿，避免残留
    if (StringUtil.isNotBlank(draft.getDraftId())) {
      draftStorage.delete(DRAFT_TYPE_RECEIVE, draft.getDraftId());
    }

    // 查询真实单号返回
    String code = sheetId;
    try {
      com.lframework.xingyun.sc.entity.ReceiveSheet sheet = receiveSheetService.getById(sheetId);
      if (sheet != null && StringUtil.isNotBlank(sheet.getCode())) {
        code = sheet.getCode();
      }
    } catch (Exception e) {
      log.warn("查询收货单号失败，回退为ID：{}", e.getMessage());
    }
    return ReceiveSheetAiCommitBo.of(sheetId, code, products.size());
  }

  /**
   * 从 Redis 恢复草稿（校验是否可恢复/未过期）
   *
   * @param draft 前端提交的草稿（含 draftId）
   * @return Redis 中保存的草稿；若 draftId 为空或 Redis 无记录则返回 null
   */
  private ReceiveSheetAiDraftBo restoreDraft(ReceiveSheetAiDraftBo draft) {
    if (StringUtil.isBlank(draft.getDraftId())) {
      throw new DefaultClientException("缺少草稿ID，请先通过解析接口生成草稿");
    }
    String storedJson = draftStorage.get(DRAFT_TYPE_RECEIVE, draft.getDraftId());
    if (StringUtil.isBlank(storedJson)) {
      throw new DefaultClientException("草稿不存在或已过期，请重新解析后再提交");
    }
    try {
      return JSON.parseObject(storedJson, ReceiveSheetAiDraftBo.class);
    } catch (Exception e) {
      log.error("Redis 草稿反序列化失败，draftId={}", draft.getDraftId(), e);
      throw new DefaultClientException("草稿数据异常，请重新解析后再提交");
    }
  }

  /**
   * 构建 parse 阶段的系统提示词
   */
  private String buildParseSystemPrompt() {
    return """
你是一位专业的 ERP 结构化提取助手，请严格按照要求提取采购收货单信息。

提取要求：
1. 从用户描述中提取以下字段：
   - scName: 仓库名称（字符串，如果用户没提则留 null）
   - supplierName: 供应商名称（字符串，如果用户没提则留 null）
   - purchaserName: 采购员名称（字符串，如果用户没提则留 null）
   - paymentDate: 付款日期，格式必须是 yyyy-MM-dd（字符串，如果用户没提则留 null）
   - receiveDate: 实际到货日期，格式必须是 yyyy-MM-dd（字符串，用户没提则用今天）
   - purchaseOrderCode: 采购订单单号（字符串，如果用户没提则留 null）
   - description: 备注（字符串，如果用户没提则留 null）
   - details: 商品明细，是一个数组，每个元素包含：
     * productText: 商品编号或名称（必填）
     * purchasePrice: 采购价（元，数字，赠品可为 0）
     * receiveNum: 收货数量（数字，必须大于 0）
     * isGift: 是否赠品（布尔值，默认 false）
     * description: 备注（字符串，可选）

2. 输出必须是纯 JSON，不要任何额外解释、markdown 标记、``` 包裹。
3. JSON 格式必须严格正确，所有字符串用双引号。
4. 不要编造不存在的信息，用户没提到的字段就用 null。
""";
  }

  /**
   * 从 AI 响应中提取 JSON（处理畸形输出，提取第一个 { ... }）
   */
  private JSONObject extractJson(String response) {
    if (StringUtil.isBlank(response)) {
      return null;
    }
    // 移除 markdown 标记
    response = response.replaceAll("```json\\s*", "").replaceAll("```\\s*", "");
    int firstBrace = response.indexOf('{');
    int lastBrace = response.lastIndexOf('}');
    if (firstBrace < 0 || lastBrace <= firstBrace) {
      return null;
    }
    String jsonStr = response.substring(firstBrace, lastBrace + 1);
    try {
      return JSON.parseObject(jsonStr);
    } catch (Exception e) {
      log.warn("解析 JSON 失败：{}", e.getMessage());
      return null;
    }
  }

  /**
   * 校验草稿必填字段
   */
  private void validateDraft(ReceiveSheetAiDraftBo draft) {
    if (StringUtil.isBlank(draft.getScName())) {
      throw new DefaultClientException("请提供仓库名称");
    }
    if (StringUtil.isBlank(draft.getSupplierName())) {
      throw new DefaultClientException("请提供供应商名称");
    }
    if (StringUtil.isBlank(draft.getReceiveDate())) {
      // 默认今天
      draft.setReceiveDate(LocalDate.now().format(DATE_FMT));
    }
    if (CollectionUtil.isEmpty(draft.getDetails())) {
      throw new DefaultClientException("请至少提供一件商品");
    }
    for (ReceiveSheetAiDraftBo.Detail detail : draft.getDetails()) {
      if (StringUtil.isBlank(detail.getProductText())) {
        throw new DefaultClientException("存在商品明细缺少商品名称或编号，请补充");
      }
      if (detail.getReceiveNum() == null || detail.getReceiveNum().compareTo(BigDecimal.ZERO) <= 0) {
        throw new DefaultClientException("商品明细收货数量必须大于 0");
      }
    }
  }

  /**
   * 解析仓库名称 → 仓库 ID
   */
  private String resolveStoreCenter(String scName) {
    if (StringUtil.isBlank(scName)) {
      return null;
    }
    QueryStoreCenterVo vo = new QueryStoreCenterVo();
    vo.setName(scName.trim());
    var result = storeCenterService.query(1, MAX_PAGE_SIZE, vo);
    if (CollectionUtil.isEmpty(result.getDatas())) {
      throw new DefaultClientException("未找到匹配的仓库【" + scName + "】，请确认名称是否正确");
    }
    // 返回第一个匹配项
    return result.getDatas().get(0).getId();
  }

  /**
   * 解析供应商名称 → 供应商 ID
   */
  private String resolveSupplier(String supplierName) {
    if (StringUtil.isBlank(supplierName)) {
      return null;
    }
    QuerySupplierVo vo = new QuerySupplierVo();
    vo.setName(supplierName.trim());
    var result = supplierService.query(1, MAX_PAGE_SIZE, vo);
    if (CollectionUtil.isEmpty(result.getDatas())) {
      throw new DefaultClientException("未找到匹配的供应商【" + supplierName + "】，请确认名称是否正确");
    }
    return result.getDatas().get(0).getId();
  }

  /**
   * 解析采购员名称 → 采购员 ID
   */
  private String resolvePurchaser(String purchaserName) {
    if (StringUtil.isBlank(purchaserName)) {
      return null;
    }
    QuerySysUserVo vo = new QuerySysUserVo();
    vo.setName(purchaserName.trim());
    var result = sysUserService.query(1, MAX_PAGE_SIZE, vo);
    if (CollectionUtil.isEmpty(result.getDatas())) {
      throw new DefaultClientException("未找到匹配的采购员【" + purchaserName + "】，请确认名称是否正确");
    }
    return result.getDatas().get(0).getId();
  }

  /**
   * 解析采购订单单号 → 采购订单 ID
   */
  private String resolvePurchaseOrder(String purchaseOrderCode, String supplierId, String scId) {
    if (StringUtil.isBlank(purchaseOrderCode)) {
      return null;
    }
    // 按单号精确查询
    com.lframework.xingyun.sc.vo.purchase.QueryPurchaseOrderVo vo = new com.lframework.xingyun.sc.vo.purchase.QueryPurchaseOrderVo();
    vo.setCode(purchaseOrderCode.trim());
    if (StringUtil.isNotBlank(supplierId)) {
      vo.setSupplierId(supplierId);
    }
    if (StringUtil.isNotBlank(scId)) {
      vo.setScId(scId);
    }
    var result = purchaseOrderService.query(1, MAX_PAGE_SIZE, vo);
    if (CollectionUtil.isEmpty(result.getDatas())) {
      throw new DefaultClientException("未找到匹配的采购订单单号【" + purchaseOrderCode + "】，请确认单号是否正确");
    }
    // 返回第一个匹配项
    return result.getDatas().get(0).getId();
  }

  /**
   * 解析商品文本（编号或名称）→ productId，并构建 ReceiveProductVo
   */
  private List<ReceiveProductVo> resolveDetails(
      List<ReceiveSheetAiDraftBo.Detail> details,
      Boolean requirePurchase,
      String purchaseOrderId) {
    List<ReceiveProductVo> result = new ArrayList<>();

    // require 模式：明细必须来自采购订单，先加载订单明细用于匹配与数量校验
    List<PurchaseOrderDetail> orderDetails = new ArrayList<>();
    if (Boolean.TRUE.equals(requirePurchase) && StringUtil.isNotBlank(purchaseOrderId)) {
      orderDetails = purchaseOrderDetailService.getByOrderId(purchaseOrderId);
    }

    for (ReceiveSheetAiDraftBo.Detail d : details) {
      String productText = StringUtil.trim(d.getProductText());
      if (StringUtil.isBlank(productText)) {
        continue;
      }

      // 先尝试按编号精确匹配
      Product product = null;
      QueryProductVo vo = new QueryProductVo();
      vo.setCode(productText);
      List<Product> products = productService.query(vo);
      if (!CollectionUtil.isEmpty(products)) {
        product = products.get(0);
      } else {
        // 编号没匹配到，尝试按名称模糊匹配
        vo = new QueryProductVo();
        vo.setName(productText);
        products = productService.query(vo);
        if (!CollectionUtil.isEmpty(products)) {
          product = products.get(0);
        }
      }

      if (product == null) {
        throw new DefaultClientException("未找到匹配的商品【" + productText + "】，请确认名称/编号是否正确");
      }

      // 构建 ReceiveProductVo
      ReceiveProductVo rpVo = new ReceiveProductVo();
      rpVo.setProductId(product.getId());
      // 对于多 SKU 商品，取第一个 SKU 的 ID（AI 辅助录入场景简化处理）
      // 如果需要精确 SKU，用户应选择后再保存
      rpVo.setSkuId(product.getId());
      rpVo.setPurchasePrice(d.getPurchasePrice());
      rpVo.setReceiveNum(d.getReceiveNum());
      rpVo.setDescription(d.getDescription());

      // require 模式：绑定采购订单明细并校验数量（明细来自订单 + 收货数量≤剩余数量）
      if (Boolean.TRUE.equals(requirePurchase)) {
        if (StringUtil.isBlank(purchaseOrderId)) {
          throw new DefaultClientException("系统配置为'必须关联采购订单'，请提供采购订单单号");
        }
        requireModeBindOrderDetail(d, rpVo, orderDetails);
      }

      result.add(rpVo);
    }

    if (CollectionUtil.isEmpty(result)) {
      throw new DefaultClientException("未解析出任何有效的商品明细，请检查描述");
    }

    return result;
  }

  /**
   * require 模式：将 AI 明细绑定到采购订单明细，并校验收货数量不超过剩余数量
   *
   * @param d             AI 草稿明细
   * @param rpVo          待构建的收货明细
   * @param orderDetails  采购订单明细列表
   */
  private void requireModeBindOrderDetail(
      ReceiveSheetAiDraftBo.Detail d,
      ReceiveProductVo rpVo,
      List<PurchaseOrderDetail> orderDetails) {
    // 按商品ID匹配采购订单明细（优先匹配相同商品，普通商品取该商品下的首条订单明细）
    PurchaseOrderDetail matchedOrderDetail = null;
    for (PurchaseOrderDetail od : orderDetails) {
      if (StringUtil.isBlank(od.getProductId())) {
        continue;
      }
      if (od.getProductId().equals(rpVo.getProductId())
          || (od.getSkuId() != null && od.getSkuId().equals(rpVo.getSkuId()))) {
        matchedOrderDetail = od;
        break;
      }
    }

    if (matchedOrderDetail == null) {
      throw new DefaultClientException("商品【" + d.getProductText() + "】不在该采购订单明细中，无法关联采购订单收货");
    }

    // 绑定订单明细ID与SKU/采购价
    rpVo.setPurchaseOrderDetailId(matchedOrderDetail.getId());
    rpVo.setSkuId(matchedOrderDetail.getSkuId());
    rpVo.setPurchasePrice(matchedOrderDetail.getTaxPrice());

    // 校验收货数量 ≤ 剩余收货数量（订单数量 - 已收货数量）
    BigDecimal orderNum = matchedOrderDetail.getOrderNum() == null ? BigDecimal.ZERO : matchedOrderDetail.getOrderNum();
    BigDecimal receivedNum = matchedOrderDetail.getReceiveNum() == null ? BigDecimal.ZERO : matchedOrderDetail.getReceiveNum();
    BigDecimal remainNum = orderNum.subtract(receivedNum);
    if (d.getReceiveNum() == null || d.getReceiveNum().compareTo(BigDecimal.ZERO) <= 0) {
      throw new DefaultClientException("商品【" + d.getProductText() + "】收货数量必须大于 0");
    }
    if (d.getReceiveNum().compareTo(remainNum) > 0) {
      throw new DefaultClientException("商品【" + d.getProductText() + "】收货数量" + d.getReceiveNum()
          + "超过剩余收货数量" + remainNum + "，请调整后重试");
    }
  }

  /**
   * 解析日期字符串
   */
  private LocalDate parseDate(String dateStr) {
    if (StringUtil.isBlank(dateStr)) {
      return null;
    }
    return LocalDate.parse(dateStr.trim(), DATE_FMT);
  }
}
