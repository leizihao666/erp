package com.lframework.xingyun.ai.tools;

import com.alibaba.fastjson.JSON;
import com.lframework.xingyun.sc.dto.purchase.PurchaseProductDto;
import com.lframework.xingyun.sc.entity.PurchaseOrder;
import com.lframework.xingyun.sc.entity.RetailOutSheet;
import com.lframework.xingyun.sc.entity.SaleOrder;
import com.lframework.xingyun.sc.service.purchase.PurchaseOrderService;
import com.lframework.xingyun.sc.service.retail.RetailOutSheetService;
import com.lframework.xingyun.sc.service.sale.SaleOrderService;
import com.lframework.xingyun.basedata.service.product.ProductService;
import com.lframework.xingyun.basedata.service.product.ProductCategoryService;
import com.lframework.xingyun.basedata.service.product.ProductBrandService;
import com.lframework.xingyun.basedata.service.customer.CustomerService;
import com.lframework.xingyun.basedata.service.supplier.SupplierService;
import com.lframework.xingyun.sc.vo.purchase.QueryPurchaseOrderVo;
import com.lframework.xingyun.sc.vo.retail.out.QueryRetailOutSheetVo;
import com.lframework.xingyun.sc.vo.sale.QuerySaleOrderVo;
import com.lframework.xingyun.basedata.vo.product.info.QueryProductVo;
import com.lframework.xingyun.basedata.vo.customer.QueryCustomerVo;
import com.lframework.xingyun.basedata.vo.supplier.QuerySupplierVo;
import com.lframework.xingyun.basedata.vo.product.brand.QueryProductBrandVo;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * ERP 数据查询工具（含异常处理和分页限制）
 */
@Component
public class ErpQueryTool {

    /** 查询结果最大条数限制 */
    private static final int MAX_PAGE_SIZE = 20;

    @Autowired
    private PurchaseOrderService purchaseOrderService;

    @Autowired
    private SaleOrderService saleOrderService;

    @Autowired
    private RetailOutSheetService retailOutSheetService;

    @Autowired
    private ProductService productService;

    @Autowired
    private CustomerService customerService;

    @Autowired
    private SupplierService supplierService;

    @Autowired
    private ProductCategoryService productCategoryService;

    @Autowired
    private ProductBrandService productBrandService;

    @Tool(description = "查询采购订单列表，支持按订单号、供应商ID、日期范围筛选。每页最多返回20条。")
    public String queryPurchaseOrder(
            @ToolParam(description = "订单号（可选）", required = false) String orderCode,
            @ToolParam(description = "供应商ID（可选）", required = false) String supplierId,
            @ToolParam(description = "仓库ID（可选）", required = false) String scId,
            @ToolParam(description = "创建起始日期（可选），格式 yyyy-MM-dd，例如：2026-08-11", required = false) String startDate,
            @ToolParam(description = "创建截止日期（可选），格式 yyyy-MM-dd，例如：2026-08-11", required = false) String endDate,
            @ToolParam(description = "页码，默认1", required = false) Integer pageIndex,
            @ToolParam(description = "每页条数，默认10，最大20", required = false) Integer pageSize) {
        try {
            int actualPageSize = Math.min(pageSize != null ? pageSize : 10, MAX_PAGE_SIZE);
            int actualPageIndex = pageIndex != null ? pageIndex : 1;

            QueryPurchaseOrderVo vo = new QueryPurchaseOrderVo();
            vo.setCode(orderCode);
            vo.setSupplierId(supplierId);
            vo.setScId(scId);

            // 解析日期范围
            if (startDate != null && !startDate.trim().isEmpty()) {
                vo.setCreateStartTime(LocalDate.parse(startDate.trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd")).atStartOfDay());
            }
            if (endDate != null && !endDate.trim().isEmpty()) {
                vo.setCreateEndTime(LocalDate.parse(endDate.trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd")).atTime(LocalTime.MAX));
            }

            var result = purchaseOrderService.query(actualPageIndex, actualPageSize, vo);

            return String.format(
                    "共 %d 条记录，当前展示第 %d-%d 条（共 %d 页）：\n%s",
                    result.getTotalCount(),
                    (actualPageIndex - 1) * actualPageSize + 1,
                    Math.min(actualPageIndex * actualPageSize, result.getTotalCount()),
                    result.getTotalPage(),
                    JSON.toJSONString(result.getDatas()));
        } catch (Exception e) {
            return "查询采购订单失败：" + e.getMessage() + "，请核对查询条件后重试。";
        }
    }

    @Tool(description = "根据仓库和商品编号/名称关键字查询可采购商品（用于采购收货录入）。返回商品编号/名称/规格/单位/采购价/库存等真实数据。每页最多返回20条。")
    public String queryReceiveProducts(
            @ToolParam(description = "仓库ID（必填）") String scId,
            @ToolParam(description = "商品编号或名称关键字（必填）") String condition) {
        try {
            if (condition == null || condition.trim().isEmpty()) {
                return "请输入商品编号或名称关键字后再查询。";
            }
            if (scId == null || scId.trim().isEmpty()) {
                return "请先提供仓库ID。";
            }
            var result = purchaseOrderService.queryPurchaseByCondition(1, MAX_PAGE_SIZE, scId, condition.trim(), Boolean.FALSE);
            java.util.List<PurchaseProductDto> datas = result == null ? null : result.getDatas();
            if (datas == null || datas.isEmpty()) {
                return "未找到匹配的可采购商品，请更换关键字后重试。";
            }
            return String.format("共 %d 条记录：\n%s", result.getTotalCount(), JSON.toJSONString(datas));
        } catch (Exception e) {
            return "查询可采购商品失败：" + e.getMessage() + "，请核对仓库和关键字后重试。";
        }
    }

    /**
     * 统计销售订单和零售订单汇总信息。
     */
    @Tool(description = "同时查询销售订单和零售订单，返回两类订单的精确总数、金额、数量和明细。用户只说订单、商品订单或同时查询销售与零售订单时使用。日期可选；未指定日期时查询全部现有订单，明确指定日期时才按 yyyy-MM-dd 过滤。")
    public String queryOrderSummary(
            @ToolParam(description = "日期（可选），格式 yyyy-MM-dd；用户未指定日期时不要传此参数", required = false) String date) {
        try {
            LocalDate queryDate = parseOptionalDate(date);

            QuerySaleOrderVo saleVo = new QuerySaleOrderVo();
            QueryRetailOutSheetVo retailVo = new QueryRetailOutSheetVo();
            applyDateRange(saleVo, queryDate);
            applyDateRange(retailVo, queryDate);

            List<SaleOrder> saleOrders = emptyIfNull(saleOrderService.query(saleVo));
            List<RetailOutSheet> retailOrders = emptyIfNull(retailOutSheetService.query(retailVo));

            BigDecimal saleAmount = saleOrders.stream()
                    .map(SaleOrder::getTotalAmount)
                    .filter(java.util.Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal retailAmount = retailOrders.stream()
                    .map(RetailOutSheet::getTotalAmount)
                    .filter(java.util.Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal saleNum = saleOrders.stream()
                    .map(SaleOrder::getTotalNum)
                    .filter(java.util.Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal retailNum = retailOrders.stream()
                    .map(RetailOutSheet::getTotalNum)
                    .filter(java.util.Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            String scope = queryDate == null ? "全部现有" : queryDate.toString();
            StringBuilder sb = new StringBuilder();
            sb.append("【").append(scope).append("订单汇总】\n");
            sb.append("订单总数：").append(saleOrders.size() + retailOrders.size()).append(" 笔\n");
            sb.append("销售订单：").append(saleOrders.size()).append(" 笔，金额=")
                    .append(formatAmount(saleAmount)).append("元，数量=").append(formatNumber(saleNum)).append("\n");
            sb.append("零售订单：").append(retailOrders.size()).append(" 笔，金额=")
                    .append(formatAmount(retailAmount)).append("元，数量=").append(formatNumber(retailNum)).append("\n");
            sb.append("合计金额：").append(formatAmount(saleAmount.add(retailAmount))).append("元\n\n");

            appendSaleOrderDetails(sb, saleOrders);
            sb.append("\n");
            appendRetailOrderDetails(sb, retailOrders);
            return sb.toString();
        } catch (DateTimeParseException e) {
            return "日期格式错误，请使用 yyyy-MM-dd 格式，例如：2026-08-12。";
        } catch (Exception e) {
            return "查询订单汇总失败：" + e.getMessage() + "，请稍后重试。";
        }
    }

    @Tool(description = "查询零售订单列表，支持按订单号、会员ID、仓库ID和日期范围筛选。每页最多返回20条。")
    public String queryRetailOrder(
            @ToolParam(description = "订单号（可选）", required = false) String orderCode,
            @ToolParam(description = "会员ID（可选）", required = false) String memberId,
            @ToolParam(description = "仓库ID（可选）", required = false) String scId,
            @ToolParam(description = "创建起始日期（可选），格式 yyyy-MM-dd", required = false) String startDate,
            @ToolParam(description = "创建截止日期（可选），格式 yyyy-MM-dd", required = false) String endDate,
            @ToolParam(description = "页码（可选，默认1）", required = false) Integer pageIndex,
            @ToolParam(description = "每页条数（可选，默认10，最大20）", required = false) Integer pageSize) {
        try {
            int actualPageSize = Math.min(pageSize != null ? pageSize : 10, MAX_PAGE_SIZE);
            int actualPageIndex = pageIndex != null ? pageIndex : 1;
            QueryRetailOutSheetVo vo = new QueryRetailOutSheetVo();
            vo.setCode(orderCode);
            vo.setMemberId(memberId);
            vo.setScId(scId);
            if (startDate != null && !startDate.trim().isEmpty()) {
                vo.setCreateStartTime(LocalDate.parse(startDate.trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd")).atStartOfDay());
            }
            if (endDate != null && !endDate.trim().isEmpty()) {
                vo.setCreateEndTime(LocalDate.parse(endDate.trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd")).atTime(LocalTime.MAX));
            }
            var result = retailOutSheetService.query(actualPageIndex, actualPageSize, vo);
            return String.format("共 %d 条记录，当前展示第 %d-%d 条（共 %d 页）：\n%s",
                    result.getTotalCount(),
                    result.getTotalCount() == 0 ? 0 : (actualPageIndex - 1) * actualPageSize + 1,
                    Math.min(actualPageIndex * actualPageSize, result.getTotalCount()),
                    result.getTotalPage(), JSON.toJSONString(result.getDatas()));
        } catch (Exception e) {
            return "查询零售订单失败：" + e.getMessage() + "，请核对查询条件后重试。";
        }
    }

    @Tool(description = "查询零售订单汇总，返回订单总数、总金额、总数量和明细。日期可选；未指定日期时查询全部现有零售订单。")
    public String queryRetailOrderSummary(
            @ToolParam(description = "日期（可选），格式 yyyy-MM-dd；未指定日期时不要传", required = false) String date) {
        try {
            LocalDate queryDate = parseOptionalDate(date);
            QueryRetailOutSheetVo vo = new QueryRetailOutSheetVo();
            applyDateRange(vo, queryDate);
            List<RetailOutSheet> orders = emptyIfNull(retailOutSheetService.query(vo));
            BigDecimal totalAmount = orders.stream()
                    .map(RetailOutSheet::getTotalAmount)
                    .filter(java.util.Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal totalNum = orders.stream()
                    .map(RetailOutSheet::getTotalNum)
                    .filter(java.util.Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            StringBuilder sb = new StringBuilder();
            sb.append("【").append(queryDate == null ? "全部现有" : queryDate).append("零售订单汇总】\n");
            sb.append("订单总数：").append(orders.size()).append(" 笔\n");
            sb.append("零售总金额：").append(formatAmount(totalAmount)).append(" 元\n");
            sb.append("零售总数量：").append(formatNumber(totalNum)).append("\n\n");
            appendRetailOrderDetails(sb, orders);
            return sb.toString();
        } catch (DateTimeParseException e) {
            return "日期格式错误，请使用 yyyy-MM-dd 格式，例如：2026-08-12。";
        } catch (Exception e) {
            return "查询零售订单汇总失败：" + e.getMessage() + "，请稍后重试。";
        }
    }

    /**
     * 按日期统计采购订单汇总信息
     */
    @Tool(description = "按日期查询采购订单汇总，统计指定日期的采购订单总数、总金额、总数量。日期格式为 yyyy-MM-dd，例如：2026-08-11")
    public String queryPurchaseOrderSummary(
            @ToolParam(description = "日期（必填），格式 yyyy-MM-dd，例如：2026-08-11") String date) {
        try {
            if (date == null || date.trim().isEmpty()) {
                return "日期不能为空，请提供日期（格式：yyyy-MM-dd）。";
            }

            // 解析日期
            LocalDate queryDate;
            try {
                queryDate = LocalDate.parse(date.trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd"));
            } catch (DateTimeParseException e) {
                return "日期格式错误，请使用 yyyy-MM-dd 格式，例如：2026-08-11。";
            }

            // 设置查询时间范围：当天的 00:00:00 ~ 23:59:59
            QueryPurchaseOrderVo vo = new QueryPurchaseOrderVo();
            vo.setCreateStartTime(queryDate.atStartOfDay());
            vo.setCreateEndTime(queryDate.atTime(LocalTime.MAX));

            // 查询所有符合条件的订单（不分页）
            List<PurchaseOrder> orders = purchaseOrderService.query(vo);

            if (orders == null || orders.isEmpty()) {
                return String.format("【%s】没有找到采购订单。", date);
            }

            // 统计汇总
            int totalOrders = orders.size();
            BigDecimal totalAmount = BigDecimal.ZERO;
            BigDecimal totalNum = BigDecimal.ZERO;
            BigDecimal totalGiftNum = BigDecimal.ZERO;

            for (PurchaseOrder order : orders) {
                if (order.getTotalAmount() != null) {
                    totalAmount = totalAmount.add(order.getTotalAmount());
                }
                if (order.getTotalNum() != null) {
                    totalNum = totalNum.add(order.getTotalNum());
                }
                if (order.getTotalGiftNum() != null) {
                    totalGiftNum = totalGiftNum.add(order.getTotalGiftNum());
                }
            }

            // 构建结果
            StringBuilder sb = new StringBuilder();
            sb.append("【").append(date).append(" 采购订单汇总】\n");
            sb.append("订单总数：").append(totalOrders).append(" 笔\n");
            sb.append("采购总金额：").append(totalAmount.setScale(2, BigDecimal.ROUND_HALF_UP)).append(" 元\n");
            sb.append("采购总数量：").append(totalNum.setScale(2, BigDecimal.ROUND_HALF_UP)).append("\n");
            sb.append("赠品总数量：").append(totalGiftNum.setScale(2, BigDecimal.ROUND_HALF_UP)).append("\n\n");

            // 列出每笔订单概要
            sb.append("订单明细：\n");
            for (int i = 0; i < orders.size(); i++) {
                PurchaseOrder o = orders.get(i);
                sb.append((i + 1)).append(". ");
                sb.append("单号=").append(o.getCode());
                sb.append("，金额=").append(o.getTotalAmount() != null ? o.getTotalAmount().setScale(2, BigDecimal.ROUND_HALF_UP) : "0.00").append("元");
                sb.append("，数量=").append(o.getTotalNum() != null ? o.getTotalNum().setScale(2, BigDecimal.ROUND_HALF_UP) : "0");
                sb.append("，状态=").append(o.getStatus() != null ? o.getStatus().getCode() : "未知");
                sb.append("，创建时间=").append(o.getCreateTime() != null ? o.getCreateTime().toString().replace("T", " ") : "未知");
                sb.append("\n");
            }

            return sb.toString();
        } catch (Exception e) {
            return "查询采购订单汇总失败：" + e.getMessage() + "，请核对查询条件后重试。";
        }
    }

    @Tool(description = "查询销售订单列表，支持按订单号、客户ID、日期范围筛选。每页最多返回20条。")
    public String querySaleOrder(
            @ToolParam(description = "订单号（可选）", required = false) String orderCode,
            @ToolParam(description = "客户ID（可选）", required = false) String customerId,
            @ToolParam(description = "仓库ID（可选）", required = false) String scId,
            @ToolParam(description = "创建起始日期（可选），格式 yyyy-MM-dd，例如：2026-08-11", required = false) String startDate,
            @ToolParam(description = "创建截止日期（可选），格式 yyyy-MM-dd，例如：2026-08-11", required = false) String endDate,
            @ToolParam(description = "页码，默认1", required = false) Integer pageIndex,
            @ToolParam(description = "每页条数，默认10，最大20", required = false) Integer pageSize) {
        try {
            int actualPageSize = Math.min(pageSize != null ? pageSize : 10, MAX_PAGE_SIZE);
            int actualPageIndex = pageIndex != null ? pageIndex : 1;

            QuerySaleOrderVo vo = new QuerySaleOrderVo();
            vo.setCode(orderCode);
            vo.setCustomerId(customerId);
            vo.setScId(scId);

            // 解析日期范围
            if (startDate != null && !startDate.trim().isEmpty()) {
                vo.setCreateStartTime(LocalDate.parse(startDate.trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd")).atStartOfDay());
            }
            if (endDate != null && !endDate.trim().isEmpty()) {
                vo.setCreateEndTime(LocalDate.parse(endDate.trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd")).atTime(LocalTime.MAX));
            }

            var result = saleOrderService.query(actualPageIndex, actualPageSize, vo);

            return String.format(
                    "共 %d 条记录，当前展示第 %d-%d 条（共 %d 页）：\n%s",
                    result.getTotalCount(),
                    (actualPageIndex - 1) * actualPageSize + 1,
                    Math.min(actualPageIndex * actualPageSize, result.getTotalCount()),
                    result.getTotalPage(),
                    JSON.toJSONString(result.getDatas()));
        } catch (Exception e) {
            return "查询销售订单失败：" + e.getMessage() + "，请核对查询条件后重试。";
        }
    }

    /**
     * 按日期统计销售订单汇总信息
     */
    @Tool(description = "查询销售订单汇总，统计订单总数、总金额和总数量。日期可选；未指定日期时查询全部现有销售订单。")
    public String querySaleOrderSummary(
            @ToolParam(description = "日期（可选），格式 yyyy-MM-dd；未指定日期时不要传", required = false) String date) {
        try {
            LocalDate queryDate = parseOptionalDate(date);

            QuerySaleOrderVo vo = new QuerySaleOrderVo();
            applyDateRange(vo, queryDate);

            // 查询所有符合条件的订单（不分页）
            List<SaleOrder> orders = saleOrderService.query(vo);

            if (orders == null || orders.isEmpty()) {
                return String.format("【%s】没有找到销售订单。", queryDate == null ? "全部现有" : queryDate);
            }

            // 统计汇总
            int totalOrders = orders.size();
            BigDecimal totalAmount = BigDecimal.ZERO;
            BigDecimal totalNum = BigDecimal.ZERO;
            BigDecimal totalGiftNum = BigDecimal.ZERO;

            for (SaleOrder order : orders) {
                if (order.getTotalAmount() != null) {
                    totalAmount = totalAmount.add(order.getTotalAmount());
                }
                if (order.getTotalNum() != null) {
                    totalNum = totalNum.add(order.getTotalNum());
                }
                if (order.getTotalGiftNum() != null) {
                    totalGiftNum = totalGiftNum.add(order.getTotalGiftNum());
                }
            }

            // 构建结果
            StringBuilder sb = new StringBuilder();
            sb.append("【").append(queryDate == null ? "全部现有" : queryDate).append(" 销售订单汇总】\n");
            sb.append("订单总数：").append(totalOrders).append(" 笔\n");
            sb.append("销售总金额：").append(totalAmount.setScale(2, BigDecimal.ROUND_HALF_UP)).append(" 元\n");
            sb.append("销售总数量：").append(totalNum.setScale(2, BigDecimal.ROUND_HALF_UP)).append("\n");
            sb.append("赠品总数量：").append(totalGiftNum.setScale(2, BigDecimal.ROUND_HALF_UP)).append("\n\n");

            // 列出每笔订单概要
            sb.append("订单明细：\n");
            for (int i = 0; i < orders.size(); i++) {
                SaleOrder o = orders.get(i);
                sb.append((i + 1)).append(". ");
                sb.append("单号=").append(o.getCode());
                sb.append("，金额=").append(o.getTotalAmount() != null ? o.getTotalAmount().setScale(2, BigDecimal.ROUND_HALF_UP) : "0.00").append("元");
                sb.append("，数量=").append(o.getTotalNum() != null ? o.getTotalNum().setScale(2, BigDecimal.ROUND_HALF_UP) : "0");
                sb.append("，状态=").append(o.getStatus() != null ? o.getStatus().getCode() : "未知");
                sb.append("，创建时间=").append(o.getCreateTime() != null ? o.getCreateTime().toString().replace("T", " ") : "未知");
                sb.append("\n");
            }

            return sb.toString();
        } catch (DateTimeParseException e) {
            return "日期格式错误，请使用 yyyy-MM-dd 格式，例如：2026-08-12。";
        } catch (Exception e) {
            return "查询销售订单汇总失败：" + e.getMessage() + "，请核对查询条件后重试。";
        }
    }

    @Tool(description = "查询商品信息，支持按商品编号、名称、分类、品牌、日期范围查询。每页最多返回20条。")
    public String queryProduct(
            @ToolParam(description = "商品编号（可选）") String code,
            @ToolParam(description = "商品名称（可选）") String name,
            @ToolParam(description = "分类ID（可选）") String categoryId,
            @ToolParam(description = "品牌ID（可选）") String brandId,
            @ToolParam(description = "创建起始日期（可选），格式 yyyy-MM-dd，例如：2026-08-11") String startDate,
            @ToolParam(description = "创建截止日期（可选），格式 yyyy-MM-dd，例如：2026-08-11") String endDate,
            @ToolParam(description = "页码，默认1") Integer pageIndex,
            @ToolParam(description = "每页条数，默认10，最大20") Integer pageSize) {
        try {
            int actualPageSize = Math.min(pageSize != null ? pageSize : 10, MAX_PAGE_SIZE);
            int actualPageIndex = pageIndex != null ? pageIndex : 1;

            QueryProductVo vo = new QueryProductVo();
            vo.setCode(code);
            vo.setName(name);
            vo.setCategoryId(categoryId);
            vo.setBrandId(brandId);

            // 解析日期范围
            if (startDate != null && !startDate.trim().isEmpty()) {
                vo.setStartTime(LocalDate.parse(startDate.trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd")).atStartOfDay());
            }
            if (endDate != null && !endDate.trim().isEmpty()) {
                vo.setEndTime(LocalDate.parse(endDate.trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd")).atTime(LocalTime.MAX));
            }

            var result = productService.query(actualPageIndex, actualPageSize, vo);

            return String.format(
                    "共 %d 条记录：\n%s",
                    result.getTotalCount(),
                    JSON.toJSONString(result.getDatas()));
        } catch (Exception e) {
            return "查询商品信息失败：" + e.getMessage() + "，请核对查询条件后重试。";
        }
    }

    @Tool(description = "查询客户信息，支持按客户编号或名称查询。每页最多返回20条。")
    public String queryCustomer(
            @ToolParam(description = "客户编号（可选）") String code,
            @ToolParam(description = "客户名称（可选）") String name,
            @ToolParam(description = "页码，默认1") Integer pageIndex,
            @ToolParam(description = "每页条数，默认10，最大20") Integer pageSize) {
        try {
            int actualPageSize = Math.min(pageSize != null ? pageSize : 10, MAX_PAGE_SIZE);
            int actualPageIndex = pageIndex != null ? pageIndex : 1;

            QueryCustomerVo vo = new QueryCustomerVo();
            vo.setCode(code);
            vo.setName(name);

            var result = customerService.query(actualPageIndex, actualPageSize, vo);

            return String.format(
                    "共 %d 条记录：\n%s",
                    result.getTotalCount(),
                    JSON.toJSONString(result.getDatas()));
        } catch (Exception e) {
            return "查询客户信息失败：" + e.getMessage() + "，请核对查询条件后重试。";
        }
    }

    @Tool(description = "查询供应商信息，支持按供应商编号或名称查询。每页最多返回20条。")
    public String querySupplier(
            @ToolParam(description = "供应商编号（可选）") String code,
            @ToolParam(description = "供应商名称（可选）") String name,
            @ToolParam(description = "页码，默认1") Integer pageIndex,
            @ToolParam(description = "每页条数，默认10，最大20") Integer pageSize) {
        try {
            int actualPageSize = Math.min(pageSize != null ? pageSize : 10, MAX_PAGE_SIZE);
            int actualPageIndex = pageIndex != null ? pageIndex : 1;

            QuerySupplierVo vo = new QuerySupplierVo();
            vo.setCode(code);
            vo.setName(name);

            var result = supplierService.query(actualPageIndex, actualPageSize, vo);

            return String.format(
                    "共 %d 条记录：\n%s",
                    result.getTotalCount(),
                    JSON.toJSONString(result.getDatas()));
        } catch (Exception e) {
            return "查询供应商信息失败：" + e.getMessage() + "，请核对查询条件后重试。";
        }
    }

    @Tool(description = "查询商品分类列表，支持按名称查询。每页最多返回20条。")
    public String queryProductCategory(
            @ToolParam(description = "分类名称（可选）") String name) {
        try {
            var allCategories = productCategoryService.getAllProductCategories();
            if (name != null && !name.isEmpty()) {
                allCategories = allCategories.stream()
                        .filter(c -> c.getName() != null && c.getName().contains(name))
                        .collect(java.util.stream.Collectors.toList());
            }
            // 限制最多返回20条
            if (allCategories.size() > 20) {
                allCategories = allCategories.subList(0, 20);
            }
            return String.format("共 %d 条记录：\n%s", allCategories.size(), JSON.toJSONString(allCategories));
        } catch (Exception e) {
            return "查询商品分类失败：" + e.getMessage() + "，请核对查询条件后重试。";
        }
    }

    @Tool(description = "查询商品品牌列表，支持按编号或名称查询。每页最多返回20条。")
    public String queryProductBrand(
            @ToolParam(description = "品牌编号（可选）") String code,
            @ToolParam(description = "品牌名称（可选）") String name) {
        try {
            QueryProductBrandVo vo = new QueryProductBrandVo();
            vo.setCode(code);
            vo.setName(name);

            var result = productBrandService.query(1, 20, vo);

            return String.format(
                    "共 %d 条记录：\n%s",
                    result.getTotalCount(),
                    JSON.toJSONString(result.getDatas()));
        } catch (Exception e) {
            return "查询商品品牌失败：" + e.getMessage() + "，请核对查询条件后重试。";
        }
    }

    @Tool(description = "查询数据看板/仪表盘汇总，统计系统内商品总数、客户总数、供应商总数、商品分类数、商品品牌数。")
    public String queryDashboardSummary() {
        try {
            // 商品总数
            QueryProductVo productVo = new QueryProductVo();
            var productResult = productService.query(1, 1, productVo);
            long totalProducts = productResult.getTotalCount();

            // 客户总数
            QueryCustomerVo customerVo = new QueryCustomerVo();
            var customerResult = customerService.query(1, 1, customerVo);
            long totalCustomers = customerResult.getTotalCount();

            // 供应商总数
            QuerySupplierVo supplierVo = new QuerySupplierVo();
            var supplierResult = supplierService.query(1, 1, supplierVo);
            long totalSuppliers = supplierResult.getTotalCount();

            // 商品分类数
            var allCategories = productCategoryService.getAllProductCategories();
            int totalCategories = allCategories.size();

            // 商品品牌数
            var brandResult = productBrandService.query(new QueryProductBrandVo());
            int totalBrands = brandResult.size();

            StringBuilder sb = new StringBuilder();
            sb.append("【系统数据看板】\n");
            sb.append("📊 商品总数：").append(totalProducts).append(" 个\n");
            sb.append("📊 客户总数：").append(totalCustomers).append(" 个\n");
            sb.append("📊 供应商总数：").append(totalSuppliers).append(" 个\n");
            sb.append("📊 商品分类数：").append(totalCategories).append(" 个\n");
            sb.append("📊 商品品牌数：").append(totalBrands).append(" 个\n");

            return sb.toString();
        } catch (Exception e) {
            return "查询数据看板失败：" + e.getMessage() + "，请稍后重试。";
        }
    }

    @Tool(description = "查询商品统计信息，按分类统计各分类下的商品数量。")
    public String queryProductStatistics() {
        try {
            var allCategories = productCategoryService.getAllProductCategories();
            StringBuilder sb = new StringBuilder();
            sb.append("【商品分类统计】\n");
            int totalProducts = 0;

            for (var category : allCategories) {
                QueryProductVo vo = new QueryProductVo();
                vo.setCategoryId(category.getId());
                var result = productService.query(1, 1, vo);
                long count = result.getTotalCount();
                if (count > 0) {
                    sb.append("- ").append(category.getName()).append("：").append(count).append(" 个商品\n");
                    totalProducts += count;
                }
            }

            sb.append("合计：").append(totalProducts).append(" 个商品\n");
            return sb.toString();
        } catch (Exception e) {
            return "查询商品统计失败：" + e.getMessage() + "，请稍后重试。";
        }
    }

    private LocalDate parseOptionalDate(String date) {
        if (date == null || date.trim().isEmpty()) {
            return null;
        }
        return LocalDate.parse(date.trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd"));
    }

    private void applyDateRange(QuerySaleOrderVo vo, LocalDate date) {
        if (date != null) {
            vo.setCreateStartTime(date.atStartOfDay());
            vo.setCreateEndTime(date.atTime(LocalTime.MAX));
        }
    }

    private void applyDateRange(QueryRetailOutSheetVo vo, LocalDate date) {
        if (date != null) {
            vo.setCreateStartTime(date.atStartOfDay());
            vo.setCreateEndTime(date.atTime(LocalTime.MAX));
        }
    }

    private <T> List<T> emptyIfNull(List<T> values) {
        return values == null ? List.of() : values;
    }

    private String formatAmount(BigDecimal value) {
        return value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private String formatNumber(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private void appendSaleOrderDetails(StringBuilder sb, List<SaleOrder> orders) {
        sb.append("销售订单明细：\n");
        if (orders.isEmpty()) {
            sb.append("无\n");
            return;
        }
        int limit = Math.min(orders.size(), MAX_PAGE_SIZE);
        for (int i = 0; i < limit; i++) {
            SaleOrder order = orders.get(i);
            appendOrderLine(sb, i + 1, order.getCode(), order.getTotalAmount(),
                    order.getTotalNum(), order.getStatus() == null ? null : order.getStatus().getCode(),
                    order.getCreateTime());
        }
        appendOmittedCount(sb, orders.size(), limit);
    }

    private void appendRetailOrderDetails(StringBuilder sb, List<RetailOutSheet> orders) {
        sb.append("零售订单明细：\n");
        if (orders.isEmpty()) {
            sb.append("无\n");
            return;
        }
        int limit = Math.min(orders.size(), MAX_PAGE_SIZE);
        for (int i = 0; i < limit; i++) {
            RetailOutSheet order = orders.get(i);
            appendOrderLine(sb, i + 1, order.getCode(), order.getTotalAmount(),
                    order.getTotalNum(), order.getStatus() == null ? null : order.getStatus().getCode(),
                    order.getCreateTime());
        }
        appendOmittedCount(sb, orders.size(), limit);
    }

    private void appendOrderLine(StringBuilder sb, int index, String code, BigDecimal amount,
            BigDecimal num, Integer status, LocalDateTime createTime) {
        sb.append(index).append(". 单号=").append(code)
                .append("，金额=").append(formatAmount(amount == null ? BigDecimal.ZERO : amount)).append("元")
                .append("，数量=").append(formatNumber(num == null ? BigDecimal.ZERO : num))
                .append("，状态=").append(status == null ? "未知" : status)
                .append("，创建时间=").append(createTime == null ? "未知" : createTime.toString().replace("T", " "))
                .append("\n");
    }

    private void appendOmittedCount(StringBuilder sb, int total, int displayed) {
        if (total > displayed) {
            sb.append("另有 ").append(total - displayed).append(" 笔未展开。\n");
        }
    }
}
