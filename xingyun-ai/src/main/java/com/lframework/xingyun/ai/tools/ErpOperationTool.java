package com.lframework.xingyun.ai.tools;

import com.alibaba.fastjson.JSON;
import com.lframework.starter.common.utils.StringUtil;
import com.lframework.starter.web.core.components.security.CheckPermissionHandler;
import com.lframework.starter.web.core.components.security.PermissionCalcType;
import com.lframework.xingyun.sc.service.purchase.PurchaseOrderService;
import com.lframework.xingyun.sc.service.purchase.ReceiveSheetService;
import com.lframework.xingyun.sc.service.sale.SaleOrderService;
import com.lframework.xingyun.sc.vo.purchase.CreatePurchaseOrderVo;
import com.lframework.xingyun.sc.vo.purchase.ApprovePassPurchaseOrderVo;
import com.lframework.xingyun.sc.vo.purchase.PurchaseProductVo;
import com.lframework.xingyun.sc.vo.purchase.receive.CreateReceiveSheetVo;
import com.lframework.xingyun.sc.vo.purchase.receive.ReceiveProductVo;
import com.lframework.xingyun.sc.vo.sale.CreateSaleOrderVo;
import com.lframework.xingyun.sc.vo.sale.ApprovePassSaleOrderVo;
import com.lframework.xingyun.sc.vo.sale.SaleProductVo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ERP 业务操作工具（含操作确认协议 + 权限校验）
 */
@Component
public class ErpOperationTool {

    @Autowired
    private PurchaseOrderService purchaseOrderService;

    @Autowired
    private SaleOrderService saleOrderService;

    @Autowired
    private ReceiveSheetService receiveSheetService;

    @Autowired
    private CheckPermissionHandler checkPermissionHandler;

    /**
     * 执行已确认的操作（由 /ai/execute 接口调用）
     * 执行前先校验操作权限
     */
    public String execute(String toolName, Map<String, Object> params, String userId) {
        // 根据操作类型校验权限
        String permissionCode = getPermissionCode(toolName);
        if (permissionCode != null) {
            boolean hasPermission = checkPermissionHandler.valid(PermissionCalcType.OR, false, permissionCode);
            if (!hasPermission) {
                return "@@RESULT@@" + JSON.toJSONString(Map.of(
                        "success", false,
                        "message", "您没有执行该操作的权限（需要权限：" + permissionCode + "）"
                )) + "@@";
            }
        }

        switch (toolName) {
            case "createPurchaseOrder":
                return doCreatePurchaseOrder(
                        (String) params.get("supplierId"),
                        (String) params.get("scId"),
                        (String) params.get("items"));
            case "approvePurchaseOrder":
                return doApprovePurchaseOrder((String) params.get("orderId"), userId);
            case "createSaleOrder":
                return doCreateSaleOrder(
                        (String) params.get("customerId"),
                        (String) params.get("scId"),
                        (String) params.get("items"));
            case "approveSaleOrder":
                return doApproveSaleOrder((String) params.get("orderId"), userId);
            case "createReceiveSheet":
                return doCreateReceiveSheet(
                        (String) params.get("scId"),
                        (String) params.get("supplierId"),
                        (String) params.get("receiveDate"),
                        (String) params.get("purchaserId"),
                        (String) params.get("paymentDate"),
                        (String) params.get("purchaseOrderId"),
                        (String) params.get("items"));
            default:
                return "未知操作：" + toolName;
        }
    }

    /**
     * 获取操作对应的权限码
     */
    private String getPermissionCode(String toolName) {
        switch (toolName) {
            case "createPurchaseOrder":
                return "purchase:order:create";
            case "approvePurchaseOrder":
                return "purchase:order:approve";
            case "createSaleOrder":
                return "sale:order:create";
            case "approveSaleOrder":
                return "sale:order:approve";
            case "createReceiveSheet":
                return "purchase:receive:add";
            default:
                return null;
        }
    }

    @Tool(description = "创建采购订单。注意：此操作需要用户确认，返回确认请求格式。")
    public String createPurchaseOrder(
            @ToolParam(description = "供应商ID") String supplierId,
            @ToolParam(description = "仓库ID") String scId,
            @ToolParam(description = "商品明细，JSON数组格式：[{productId, purchaseNum, purchasePrice}]") String items) {
        // 返回确认请求格式，不直接执行
        Map<String, Object> confirmData = new HashMap<>();
        confirmData.put("tool", "createPurchaseOrder");
        confirmData.put("params", Map.of(
                "supplierId", supplierId,
                "scId", scId,
                "items", items
        ));
        confirmData.put("summary", String.format("创建采购订单：供应商ID=%s，仓库ID=%s", supplierId, scId));
        
        return "@@CONFIRM@@" + JSON.toJSONString(confirmData) + "@@";
    }

    @Tool(description = "审批通过采购订单。注意：此操作需要用户确认，返回确认请求格式。")
    public String approvePurchaseOrder(
            @ToolParam(description = "订单ID") String orderId) {
        // 返回确认请求格式，不直接执行
        Map<String, Object> confirmData = new HashMap<>();
        confirmData.put("tool", "approvePurchaseOrder");
        confirmData.put("params", Map.of("orderId", orderId));
        confirmData.put("summary", String.format("审批通过采购订单：订单ID=%s", orderId));
        
        return "@@CONFIRM@@" + JSON.toJSONString(confirmData) + "@@";
    }

    @Tool(description = "创建销售订单。注意：此操作需要用户确认，返回确认请求格式。")
    public String createSaleOrder(
            @ToolParam(description = "客户ID") String customerId,
            @ToolParam(description = "仓库ID") String scId,
            @ToolParam(description = "商品明细，JSON数组格式：[{productId, orderNum, taxPrice, oriPrice}]") String items) {
        // 返回确认请求格式，不直接执行
        Map<String, Object> confirmData = new HashMap<>();
        confirmData.put("tool", "createSaleOrder");
        confirmData.put("params", Map.of(
                "customerId", customerId,
                "scId", scId,
                "items", items
        ));
        confirmData.put("summary", String.format("创建销售订单：客户ID=%s，仓库ID=%s", customerId, scId));
        
        return "@@CONFIRM@@" + JSON.toJSONString(confirmData) + "@@";
    }

    @Tool(description = "审批通过销售订单。注意：此操作需要用户确认，返回确认请求格式。")
    public String approveSaleOrder(
            @ToolParam(description = "订单ID") String orderId) {
        // 返回确认请求格式，不直接执行
        Map<String, Object> confirmData = new HashMap<>();
        confirmData.put("tool", "approveSaleOrder");
        confirmData.put("params", Map.of("orderId", orderId));
        confirmData.put("summary", String.format("审批通过销售订单：订单ID=%s", orderId));
        
        return "@@CONFIRM@@" + JSON.toJSONString(confirmData) + "@@";
    }

    @Tool(description = "创建采购收货单。注意：此操作需要用户确认，返回确认请求格式。")
    public String createReceiveSheet(
            @ToolParam(description = "仓库ID（必填）") String scId,
            @ToolParam(description = "供应商ID（必填）") String supplierId,
            @ToolParam(description = "收货日期（必填），格式 yyyy-MM-dd，例如：2026-08-12") String receiveDate,
            @ToolParam(description = "商品明细（必填），JSON数组格式：[{productId, purchasePrice, receiveNum, purchaseOrderDetailId}]") String items,
            @ToolParam(description = "采购员ID（可选）", required = false) String purchaserId,
            @ToolParam(description = "付款日期（可选），格式 yyyy-MM-dd", required = false) String paymentDate,
            @ToolParam(description = "采购订单ID（可选，关联采购订单时必填）", required = false) String purchaseOrderId) {
        // 返回确认请求格式，不直接执行
        Map<String, Object> confirmData = new HashMap<>();
        confirmData.put("tool", "createReceiveSheet");
        confirmData.put("params", Map.of(
                "scId", scId,
                "supplierId", supplierId,
                "receiveDate", receiveDate,
                "purchaserId", purchaserId == null ? "" : purchaserId,
                "paymentDate", paymentDate == null ? "" : paymentDate,
                "purchaseOrderId", purchaseOrderId == null ? "" : purchaseOrderId,
                "items", items
        ));
        confirmData.put("summary", String.format("创建采购收货单：供应商ID=%s，仓库ID=%s，收货日期=%s", supplierId, scId, receiveDate));

        return "@@CONFIRM@@" + JSON.toJSONString(confirmData) + "@@";
    }

    /**
     * 真正执行创建采购订单（由 execute 方法调用）
     */
    private String doCreatePurchaseOrder(String supplierId, String scId, String items) {
        try {
            CreatePurchaseOrderVo vo = new CreatePurchaseOrderVo();
            vo.setSupplierId(supplierId);
            vo.setScId(scId);
            vo.setExpectArriveDate(LocalDate.now().plusDays(7)); // 默认7天后到货
            
            // 解析商品明细
            List<PurchaseProductVo> products = JSON.parseArray(items, PurchaseProductVo.class);
            vo.setProducts(products);
            
            String orderId = purchaseOrderService.create(vo);
            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", true,
                    "message", "采购订单创建成功，订单号：" + orderId
            )) + "@@";
        } catch (Exception e) {
            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", false,
                    "message", "创建采购订单失败：" + e.getMessage()
            )) + "@@";
        }
    }

    /**
     * 真正执行审批采购订单（由 execute 方法调用）
     */
    private String doApprovePurchaseOrder(String orderId, String userId) {
        try {
            ApprovePassPurchaseOrderVo vo = new ApprovePassPurchaseOrderVo();
            vo.setId(orderId);
            
            purchaseOrderService.approvePass(vo, userId);
            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", true,
                    "message", "采购订单审批通过，订单ID：" + orderId
            )) + "@@";
        } catch (Exception e) {
            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", false,
                    "message", "审批失败：" + e.getMessage()
            )) + "@@";
        }
    }

    /**
     * 真正执行创建销售订单（由 execute 方法调用）
     */
    private String doCreateSaleOrder(String customerId, String scId, String items) {
        try {
            CreateSaleOrderVo vo = new CreateSaleOrderVo();
            vo.setCustomerId(customerId);
            vo.setScId(scId);
            
            // 解析商品明细
            List<SaleProductVo> products = JSON.parseArray(items, SaleProductVo.class);
            vo.setProducts(products);
            
            String orderId = saleOrderService.create(vo);
            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", true,
                    "message", "销售订单创建成功，订单号：" + orderId
            )) + "@@";
        } catch (Exception e) {
            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", false,
                    "message", "创建销售订单失败：" + e.getMessage()
            )) + "@@";
        }
    }

    /**
     * 真正执行审批销售订单（由 execute 方法调用）
     */
    private String doApproveSaleOrder(String orderId, String userId) {
        try {
            ApprovePassSaleOrderVo vo = new ApprovePassSaleOrderVo();
            vo.setId(orderId);
            
            saleOrderService.approvePass(vo, userId);
            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", true,
                    "message", "销售订单审批通过，订单ID：" + orderId
            )) + "@@";
        } catch (Exception e) {
            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", false,
                    "message", "审批失败：" + e.getMessage()
            )) + "@@";
        }
    }

    /**
     * 真正执行创建采购收货单（由 execute 方法调用）
     */
    private String doCreateReceiveSheet(String scId, String supplierId, String receiveDate,
            String purchaserId, String paymentDate, String purchaseOrderId, String items) {
        try {
            CreateReceiveSheetVo vo = new CreateReceiveSheetVo();
            vo.setScId(scId);
            vo.setSupplierId(supplierId);
            vo.setReceiveDate(LocalDate.parse(receiveDate));
            vo.setPurchaserId(StringUtil.isBlank(purchaserId) ? null : purchaserId);
            if (StringUtil.isNotBlank(paymentDate)) {
                vo.setPaymentDate(LocalDate.parse(paymentDate));
            }
            vo.setPurchaseOrderId(StringUtil.isBlank(purchaseOrderId) ? null : purchaseOrderId);

            List<ReceiveProductVo> products = JSON.parseArray(items, ReceiveProductVo.class);
            vo.setProducts(products);

            String sheetId = receiveSheetService.create(vo);
            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", true,
                    "message", "采购收货单创建成功，单号：" + sheetId
            )) + "@@";
        } catch (Exception e) {
            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", false,
                    "message", "创建采购收货单失败：" + e.getMessage()
            )) + "@@";
        }
    }
}