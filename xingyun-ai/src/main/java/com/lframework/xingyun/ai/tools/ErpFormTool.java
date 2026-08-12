package com.lframework.xingyun.ai.tools;

import com.alibaba.fastjson.JSON;
import com.lframework.starter.common.exceptions.impl.DefaultClientException;
import com.lframework.starter.common.utils.CollectionUtil;
import com.lframework.starter.common.utils.StringUtil;
import com.lframework.starter.web.core.utils.IdUtil;
import com.lframework.xingyun.basedata.entity.Customer;
import com.lframework.xingyun.basedata.entity.ProductBrand;
import com.lframework.xingyun.basedata.entity.ProductCategory;
import com.lframework.xingyun.basedata.entity.ProductSalePropertyDefinition;
import com.lframework.xingyun.basedata.entity.ProductSalePropertyItem;
import com.lframework.xingyun.basedata.entity.Supplier;
import com.lframework.xingyun.basedata.service.customer.CustomerService;
import com.lframework.xingyun.basedata.service.product.ProductBrandService;
import com.lframework.xingyun.basedata.service.product.ProductCategorySalePropertyRelationService;
import com.lframework.xingyun.basedata.service.product.ProductCategoryService;
import com.lframework.xingyun.basedata.service.product.ProductSalePropertyDefinitionService;
import com.lframework.xingyun.basedata.service.product.ProductSalePropertyItemService;
import com.lframework.xingyun.basedata.service.product.ProductService;
import com.lframework.xingyun.basedata.service.supplier.SupplierService;
import com.lframework.xingyun.basedata.vo.customer.CreateCustomerVo;
import com.lframework.xingyun.basedata.vo.product.info.CreateProductVo;
import com.lframework.xingyun.basedata.vo.product.info.ProductSkuVo;
import com.lframework.xingyun.basedata.vo.product.saleproperty.CreateProductSalePropertyDefinitionVo;
import com.lframework.xingyun.basedata.vo.product.saleproperty.QueryProductSalePropertyDefinitionVo;
import com.lframework.xingyun.basedata.vo.product.saleproperty.item.CreateProductSalePropertyItemVo;
import com.lframework.xingyun.basedata.vo.supplier.CreateSupplierVo;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * ERP 智能填单工具（商品录入）
 * 支持自然语言描述 → 自动创建商品，含分类/品牌自动创建、SKU必填校验
 */
@Slf4j
@Component
public class ErpFormTool {

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductCategoryService productCategoryService;

    @Autowired
    private ProductBrandService productBrandService;

    @Autowired
    private ProductSalePropertyDefinitionService productSalePropertyDefinitionService;

    @Autowired
    private ProductSalePropertyItemService productSalePropertyItemService;

    @Autowired
    private ProductCategorySalePropertyRelationService productCategorySalePropertyRelationService;

    @Autowired
    private CustomerService customerService;

    @Autowired
    private SupplierService supplierService;

    /**
     * 执行已确认的填单操作（由 /ai/execute 接口调用）
     */
    public String execute(String toolName, Map<String, Object> params) {
        switch (toolName) {
            case "createProduct":
                return doCreateProduct(params);
            case "createCustomer":
                return doCreateCustomer(params);
            case "createSupplier":
                return doCreateSupplier(params);
            default:
                return "未知操作：" + toolName;
        }
    }

    /**
     * AI 可调用的创建商品工具
     * 直接执行创建，无需二次确认（用户说"帮我录入"即为确认）
     */
    @Tool(description = "创建商品，根据自然语言描述直接生成并保存商品信息。SKU编号自动生成。分类和品牌不存在时自动创建。支持一个商品录入多个SKU。")
    public String createProduct(
            @ToolParam(description = "商品名称（必填）") String name,
            @ToolParam(description = "商品分类名称（必填），如果分类不存在会自动创建") String categoryName,
            @ToolParam(description = "商品品牌名称。如果商品名称中包含品牌词（如「小米手机」的品牌是「小米」，「华为MatePad」的品牌是「华为」），必须提取并传入。不传则视为无品牌。品牌不存在时会自动创建。", required = false) String brandName,
            @ToolParam(description = "采购价（元，必填）") BigDecimal purchasePrice,
            @ToolParam(description = "销售价（元，必填）") BigDecimal salePrice,
            @ToolParam(description = "零售价（元，必填）") BigDecimal retailPrice,
            @ToolParam(description = "规格组合列表（可选）。当商品有多个规格/颜色/容量组合时，用分号分隔每个组合，例如「白色64GB;白色128GB;白色256GB;黑色64GB;黑色128GB;黑色256GB」。每个组合会生成一个独立的SKU。如果不传，则只生成1个SKU。", required = false) String specSkuList,
            @ToolParam(description = "销售属性定义（可选）。当商品有多个SKU时，用格式「属性名:值1,值2;属性名:值1,值2」描述规格维度，例如「颜色:白色,黑色;存储容量:64GB,128GB,256GB」。系统会为商品分类自动创建并绑定这些销售属性，再按规格组合生成对应SKU。", required = false) String salePropertyDefs,
            @ToolParam(description = "单位（可选，不传则从商品名称中智能识别，如瓶/箱/袋/盒/罐/包/斤/个/台）", required = false) String unit,
            @ToolParam(description = "商品简称（可选，不传则自动使用商品名称）", required = false) String shortName) {
        try {
            // 解析分类名称 → ID（不存在则自动创建）
            String categoryId = resolveCategoryId(categoryName);
            if (categoryId == null) {
                return "无法解析商品分类【" + categoryName + "】，请确认分类名称是否正确。";
            }

            // 解析品牌名称 → ID（不存在则自动创建，品牌名称为空时跳过）
            String brandId = null;
            if (brandName != null && !brandName.trim().isEmpty()) {
                brandId = resolveBrandId(brandName.trim());
            }

            // 商品编号和 SKU 编号在底层必须不同，使用不同前缀避免内部重复校验失败。
            String autoProductCode = generateShortCode("G");
            String autoUnit = (unit != null && !unit.trim().isEmpty()) ? unit.trim() : autoDetectUnit(name);
            String autoShortName = (shortName != null && !shortName.trim().isEmpty()) ? shortName.trim() : name;

            // 构建 CreateProductVo
            CreateProductVo vo = new CreateProductVo();
            vo.setCode(autoProductCode);
            vo.setName(name);
            vo.setShortName(autoShortName);
            vo.setCategoryId(categoryId);
            vo.setBrandId(brandId);
            vo.setUnit(autoUnit);
            vo.setProductType(1); // NORMAL 普通商品

            // 解析规格组合，生成一个或多个 SKU
            List<ProductSkuVo> skus = new ArrayList<>();
            List<String> specCombos = parseSpecCombos(specSkuList);
            if (specCombos.isEmpty()) {
                // 无规格组合，生成单个默认 SKU
                ProductSkuVo skuVo = new ProductSkuVo();
                skuVo.setCode(generateUniqueSkuCode());
                skuVo.setPurchasePrice(purchasePrice);
                skuVo.setSalePrice(salePrice);
                skuVo.setRetailPrice(retailPrice);
                skus.add(skuVo);
                vo.setSpec(autoDetectSpec(name));
            } else {
                // 有规格组合，每个组合生成一个 SKU
                // 多 SKU 商品需要分类配置销售属性，此处自动创建并绑定
                Map<String, SalePropertyModel> propertyModels = ensureSaleProperties(categoryId,
                        salePropertyDefs, specCombos);
                for (String combo : specCombos) {
                    ProductSkuVo skuVo = new ProductSkuVo();
                    skuVo.setCode(generateUniqueSkuCode());
                    skuVo.setPurchasePrice(purchasePrice);
                    skuVo.setSalePrice(salePrice);
                    skuVo.setRetailPrice(retailPrice);
                    skuVo.setSaleProperties(resolveComboSaleProperties(combo, propertyModels));
                    skus.add(skuVo);
                }
                // 多 SKU 商品：spec 字段长度有限，仅存简短描述，完整规格由各 SKU 销售属性记录
                vo.setSpec(buildShortSpecDesc(salePropertyDefs));
            }
            vo.setSkus(skus);

            // 直接创建商品
            String productId = productService.create(vo);

            StringBuilder result = new StringBuilder();
            result.append("商品【").append(name).append("】已成功录入！\n");
            result.append("商品编号：").append(autoProductCode).append("\n");
            result.append("共").append(skus.size()).append("个SKU，SKU编号：\n");
            for (ProductSkuVo sku : skus) {
                result.append("  ").append(sku.getCode()).append("\n");
            }
            result.append("分类：").append(categoryName);
            if (brandName != null && !brandName.trim().isEmpty()) {
                result.append("，品牌：").append(brandName);
            }
            result.append("\n采购价：").append(purchasePrice).append("元");
            result.append("，销售价：").append(salePrice).append("元");
            result.append("，零售价：").append(retailPrice).append("元");
            result.append("，单位：").append(autoUnit);
            if (!specCombos.isEmpty()) {
                result.append("\n规格组合：").append(String.join("、", specCombos));
            }

            return result.toString();
        } catch (Exception e) {
            log.error("创建商品失败", e);
            return "创建商品失败：" + (e.getMessage() != null ? e.getMessage() : "未知错误") + "，请核对信息后重试。";
        }
    }

    /**
     * 解析规格组合字符串（分号分隔），返回规格组合列表
     * 例如："白色64GB;白色128GB;黑色256GB" → ["白色64GB", "白色128GB", "黑色256GB"]
     * 无效输入返回空列表
     */
    private List<String> parseSpecCombos(String specSkuList) {
        List<String> result = new ArrayList<>();
        if (specSkuList == null || specSkuList.trim().isEmpty()) {
            return result;
        }
        String[] parts = specSkuList.split(";");
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

    /**
     * 真正执行创建商品（由 execute 方法调用）
     */
    private String doCreateProduct(Map<String, Object> params) {
        try {
            String name = (String) params.get("name");
            String categoryId = (String) params.get("categoryId");
            String brandId = (String) params.get("brandId");
            String skuCode = (String) params.get("skuCode");
            String productCode = (String) params.get("productCode");
            String spec = (String) params.get("spec");
            String unit = (String) params.get("unit");
            String shortName = (String) params.get("shortName");

            BigDecimal purchasePrice = params.get("purchasePrice") != null
                    ? new BigDecimal(params.get("purchasePrice").toString())
                    : null;
            BigDecimal salePrice = params.get("salePrice") != null
                    ? new BigDecimal(params.get("salePrice").toString())
                    : null;
            BigDecimal retailPrice = params.get("retailPrice") != null
                    ? new BigDecimal(params.get("retailPrice").toString())
                    : null;

            // 参数校验
            if (name == null || name.trim().isEmpty()) {
                return "@@RESULT@@" + JSON.toJSONString(Map.of(
                        "success", false, "message", "商品名称不能为空")) + "@@";
            }
            if (categoryId == null || categoryId.trim().isEmpty()) {
                return "@@RESULT@@" + JSON.toJSONString(Map.of(
                        "success", false, "message", "商品分类不能为空")) + "@@";
            }
            if (skuCode == null || skuCode.trim().isEmpty()) {
                return "@@RESULT@@" + JSON.toJSONString(Map.of(
                        "success", false, "message", "SKU编号不能为空")) + "@@";
            }

            // 构建 CreateProductVo
            CreateProductVo vo = new CreateProductVo();
            vo.setCode(StringUtil.isNotBlank(productCode) ? productCode : generateShortCode("G"));
            vo.setName(name);
            vo.setShortName(shortName);
            vo.setCategoryId(categoryId);
            vo.setBrandId(brandId);
            vo.setSpec(spec);
            vo.setUnit(unit);
            vo.setProductType(1); // NORMAL 普通商品

            // 构建 SKU 列表（必填）
            List<ProductSkuVo> skus = new ArrayList<>();
            ProductSkuVo skuVo = new ProductSkuVo();
            skuVo.setCode(skuCode);
            skuVo.setPurchasePrice(purchasePrice);
            skuVo.setSalePrice(salePrice);
            skuVo.setRetailPrice(retailPrice);
            skus.add(skuVo);
            vo.setSkus(skus);

            // 调用 Service 创建商品
            String productId = productService.create(vo);

            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", true,
                    "message", "商品创建成功，商品ID=" + productId + "，名称=" + name + "，SKU=" + skuCode
            )) + "@@";
        } catch (Exception e) {
            log.error("执行创建商品失败", e);
            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", false,
                    "message", "创建商品失败：" + (e.getMessage() != null ? e.getMessage() : "未知错误")
            )) + "@@";
        }
    }

    /**
     * AI 可调用的创建客户工具
     * 返回 @@CONFIRM@@ 格式，等待用户确认后执行
     */
    @Tool(description = "创建客户，根据自然语言描述生成客户信息。注意：此操作需要用户确认，返回确认请求格式。客户编号和简码如果不提供，系统会自动生成默认值。")
    public String createCustomer(
            @ToolParam(description = "客户名称（必填）") String name,
            @ToolParam(description = "联系人（可选）") String contact,
            @ToolParam(description = "联系电话（可选）") String telephone,
            @ToolParam(description = "电子邮箱（可选）") String email,
            @ToolParam(description = "地址（可选）") String address,
            @ToolParam(description = "备注（可选）") String description) {
        try {
            // 自动生成默认值
            String autoCode = "CUST_AUTO" + System.currentTimeMillis();
            String autoMnemonic = name.length() > 10 ? name.substring(0, 10) : name;
            int autoSettleType = 1; // 默认结算方式：任意指定

            // 构建确认数据
            Map<String, Object> confirmData = new HashMap<>();
            confirmData.put("tool", "createCustomer");

            Map<String, Object> params = new HashMap<>();
            params.put("name", name);
            params.put("code", autoCode);
            params.put("mnemonicCode", autoMnemonic);
            params.put("settleType", autoSettleType);
            params.put("contact", contact);
            params.put("telephone", telephone);
            params.put("email", email);
            params.put("address", address);
            params.put("description", description);
            confirmData.put("params", params);

            StringBuilder summary = new StringBuilder();
            summary.append("创建客户：");
            summary.append("名称=").append(name);
            if (contact != null && !contact.trim().isEmpty()) {
                summary.append("，联系人=").append(contact);
            }
            if (telephone != null && !telephone.trim().isEmpty()) {
                summary.append("，电话=").append(telephone);
            }
            confirmData.put("summary", summary.toString());

            return "@@CONFIRM@@" + JSON.toJSONString(confirmData) + "@@";
        } catch (Exception e) {
            log.error("创建客户工具异常", e);
            return "创建客户失败：" + (e.getMessage() != null ? e.getMessage() : "未知错误") + "，请核对信息后重试。";
        }
    }

    /**
     * AI 可调用的创建供应商工具
     * 返回 @@CONFIRM@@ 格式，等待用户确认后执行
     */
    @Tool(description = "创建供应商，根据自然语言描述生成供应商信息。注意：此操作需要用户确认，返回确认请求格式。供应商编号和简码如果不提供，系统会自动生成默认值。")
    public String createSupplier(
            @ToolParam(description = "供应商名称（必填）") String name,
            @ToolParam(description = "联系人（可选）") String contact,
            @ToolParam(description = "联系电话（可选）") String telephone,
            @ToolParam(description = "电子邮箱（可选）") String email,
            @ToolParam(description = "地址（可选）") String address,
            @ToolParam(description = "备注（可选）") String description) {
        try {
            // 自动生成默认值
            String autoCode = "SUPP_AUTO" + System.currentTimeMillis();
            String autoMnemonic = name.length() > 10 ? name.substring(0, 10) : name;
            int autoManageType = 1; // 默认经营方式：经销
            int autoSettleType = 1; // 默认结算方式：任意指定

            // 构建确认数据
            Map<String, Object> confirmData = new HashMap<>();
            confirmData.put("tool", "createSupplier");

            Map<String, Object> params = new HashMap<>();
            params.put("name", name);
            params.put("code", autoCode);
            params.put("mnemonicCode", autoMnemonic);
            params.put("manageType", autoManageType);
            params.put("settleType", autoSettleType);
            params.put("contact", contact);
            params.put("telephone", telephone);
            params.put("email", email);
            params.put("address", address);
            params.put("description", description);
            confirmData.put("params", params);

            StringBuilder summary = new StringBuilder();
            summary.append("创建供应商：");
            summary.append("名称=").append(name);
            if (contact != null && !contact.trim().isEmpty()) {
                summary.append("，联系人=").append(contact);
            }
            if (telephone != null && !telephone.trim().isEmpty()) {
                summary.append("，电话=").append(telephone);
            }
            confirmData.put("summary", summary.toString());

            return "@@CONFIRM@@" + JSON.toJSONString(confirmData) + "@@";
        } catch (Exception e) {
            log.error("创建供应商工具异常", e);
            return "创建供应商失败：" + (e.getMessage() != null ? e.getMessage() : "未知错误") + "，请核对信息后重试。";
        }
    }

    /**
     * 真正执行创建客户（由 execute 方法调用）
     */
    private String doCreateCustomer(Map<String, Object> params) {
        try {
            String name = (String) params.get("name");
            String code = (String) params.get("code");
            String mnemonicCode = (String) params.get("mnemonicCode");
            Integer settleType = params.get("settleType") != null
                    ? Integer.parseInt(params.get("settleType").toString())
                    : 1;
            String contact = (String) params.get("contact");
            String telephone = (String) params.get("telephone");
            String email = (String) params.get("email");
            String address = (String) params.get("address");
            String description = (String) params.get("description");

            // 参数校验
            if (name == null || name.trim().isEmpty()) {
                return "@@RESULT@@" + JSON.toJSONString(Map.of(
                        "success", false, "message", "客户名称不能为空")) + "@@";
            }

            CreateCustomerVo vo = new CreateCustomerVo();
            vo.setCode(code);
            vo.setName(name);
            vo.setMnemonicCode(mnemonicCode);
            vo.setSettleType(settleType);
            if (contact != null && !contact.trim().isEmpty()) {
                vo.setContact(contact);
            }
            if (telephone != null && !telephone.trim().isEmpty()) {
                vo.setTelephone(telephone);
            }
            if (email != null && !email.trim().isEmpty()) {
                vo.setEmail(email);
            }
            if (address != null && !address.trim().isEmpty()) {
                vo.setAddress(address);
            }
            if (description != null && !description.trim().isEmpty()) {
                vo.setDescription(description);
            }

            String customerId = customerService.create(vo);

            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", true,
                    "message", "客户创建成功，客户ID=" + customerId + "，名称=" + name
            )) + "@@";
        } catch (Exception e) {
            log.error("执行创建客户失败", e);
            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", false,
                    "message", "创建客户失败：" + (e.getMessage() != null ? e.getMessage() : "未知错误")
            )) + "@@";
        }
    }

    /**
     * 真正执行创建供应商（由 execute 方法调用）
     */
    private String doCreateSupplier(Map<String, Object> params) {
        try {
            String name = (String) params.get("name");
            String code = (String) params.get("code");
            String mnemonicCode = (String) params.get("mnemonicCode");
            Integer manageType = params.get("manageType") != null
                    ? Integer.parseInt(params.get("manageType").toString())
                    : 1;
            Integer settleType = params.get("settleType") != null
                    ? Integer.parseInt(params.get("settleType").toString())
                    : 1;
            String contact = (String) params.get("contact");
            String telephone = (String) params.get("telephone");
            String email = (String) params.get("email");
            String address = (String) params.get("address");
            String description = (String) params.get("description");

            // 参数校验
            if (name == null || name.trim().isEmpty()) {
                return "@@RESULT@@" + JSON.toJSONString(Map.of(
                        "success", false, "message", "供应商名称不能为空")) + "@@";
            }

            CreateSupplierVo vo = new CreateSupplierVo();
            vo.setCode(code);
            vo.setName(name);
            vo.setMnemonicCode(mnemonicCode);
            vo.setManageType(manageType);
            vo.setSettleType(settleType);
            if (contact != null && !contact.trim().isEmpty()) {
                vo.setContact(contact);
            }
            if (telephone != null && !telephone.trim().isEmpty()) {
                vo.setTelephone(telephone);
            }
            if (email != null && !email.trim().isEmpty()) {
                vo.setEmail(email);
            }
            if (address != null && !address.trim().isEmpty()) {
                vo.setAddress(address);
            }
            if (description != null && !description.trim().isEmpty()) {
                vo.setDescription(description);
            }

            String supplierId = supplierService.create(vo);

            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", true,
                    "message", "供应商创建成功，供应商ID=" + supplierId + "，名称=" + name
            )) + "@@";
        } catch (Exception e) {
            log.error("执行创建供应商失败", e);
            return "@@RESULT@@" + JSON.toJSONString(Map.of(
                    "success", false,
                    "message", "创建供应商失败：" + (e.getMessage() != null ? e.getMessage() : "未知错误")
            )) + "@@";
        }
    }

    /**
     * 从商品名称中智能识别规格
     * 例如："农夫山泉矿泉水550ml" → "550ml"
     */
    private String autoDetectSpec(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "默认";
        }
        String n = name.trim().toLowerCase();
        // 匹配数字+单位模式，如 500ml, 550ml, 1L, 5L, 1kg, 500g, 350ml等
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("(\\d+(\\.\\d+)?)\\s*(ml|l|升|毫升|kg|g|斤|公斤|克|瓶|箱|袋|盒|罐|包|听|条|个)");
        java.util.regex.Matcher m = p.matcher(n);
        if (m.find()) {
            return m.group(0).trim();
        }
        return "默认";
    }

    /**
     * 从商品名称中智能识别单位
     * 例如："瓶装可乐" → "瓶", "箱装啤酒" → "箱", "现接自来水" → "个"
     */
    private String autoDetectUnit(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "个";
        }
        String n = name.trim();
        // 按优先级匹配常见单位关键字
        if (n.contains("瓶") || n.contains("听") || n.contains("罐")) return "瓶";
        if (n.contains("箱")) return "箱";
        if (n.contains("袋") || n.contains("包")) return "袋";
        if (n.contains("盒")) return "盒";
        if (n.contains("斤") || n.contains("公斤") || n.contains("kg") || n.contains("千克")) return "斤";
        if (n.contains("条")) return "条";
        if (n.contains("桶")) return "桶";
        if (n.contains("支")) return "支";
        if (n.contains("件")) return "件";
        if (n.contains("双")) return "双";
        // 默认单位
        return "个";
    }

    /**
     * 解析分类名称 → ID
     * 如果分类不存在，则自动创建
     * 注意：直接使用底层 save() 方法，避免 @OpLog AOP 在 SSE 流式线程中因缺少请求上下文而失败
     */
    private String resolveCategoryId(String categoryName) {
        if (categoryName == null || categoryName.trim().isEmpty()) {
            return null;
        }
        String trimmedName = categoryName.trim();

        // 查询所有分类，按名称精确匹配
        List<ProductCategory> allCategories = productCategoryService.getAllProductCategories();
        for (ProductCategory category : allCategories) {
            if (trimmedName.equals(category.getName())) {
                return category.getId();
            }
        }

        // 分类不存在，自动创建
        log.info("商品分类【{}】不存在，自动创建", trimmedName);
        try {
            // 使用底层 save() 插入，绕过 @OpLog AOP 避免在 SSE 非请求线程中失败
            String newId = IdUtil.getId();
            ProductCategory entity = new ProductCategory();
            entity.setId(newId);
            entity.setCode(generateShortCode("C"));
            entity.setName(trimmedName);
            entity.setAvailable(Boolean.TRUE);
            entity.setDescription("由 AI 智能填单自动创建");
            productCategoryService.save(entity);
            log.info("商品分类【{}】保存成功，ID={}", trimmedName, newId);
            
            // 尝试设置递归映射关系，失败不影响分类创建
            try {
                productCategoryService.saveRecursion(true, newId, null);
                log.info("商品分类【{}】递归映射设置成功", trimmedName);
            } catch (Exception recursionEx) {
                log.warn("商品分类【{}】递归映射设置失败，但分类已创建：{}", trimmedName, recursionEx.getMessage());
            }
            
            return newId;
        } catch (Exception e) {
            log.error("自动创建商品分类【{}】失败", trimmedName, e);
            return null;
        }
    }

    /**
     * 解析品牌名称 → ID
     * 如果品牌不存在，则自动创建
     * 注意：直接使用底层 save() 方法，避免 @OpLog AOP 在 SSE 流式线程中因缺少请求上下文而失败
     */
    private String resolveBrandId(String brandName) {
        if (brandName == null || brandName.trim().isEmpty()) {
            return null;
        }
        String trimmedName = brandName.trim();

        // 查询所有品牌，按名称精确匹配
        List<ProductBrand> allBrands = productBrandService.query(new com.lframework.xingyun.basedata.vo.product.brand.QueryProductBrandVo());
        for (ProductBrand brand : allBrands) {
            if (trimmedName.equals(brand.getName())) {
                return brand.getId();
            }
        }

        // 品牌不存在，自动创建
        log.info("商品品牌【{}】不存在，自动创建", trimmedName);
        try {
            // 使用底层 save() 插入，绕过 @OpLog AOP 避免在 SSE 非请求线程中失败
            String newId = IdUtil.getId();
            ProductBrand entity = new ProductBrand();
            entity.setId(newId);
            entity.setCode(generateShortCode("B"));
            entity.setName(trimmedName);
            entity.setShortName(trimmedName);
            entity.setAvailable(Boolean.TRUE);
            entity.setDescription("由AI智能填单自动创建");
            productBrandService.save(entity);
            log.info("商品品牌【{}】自动创建成功，ID={}", trimmedName, newId);
            return newId;
        } catch (Exception e) {
            log.error("自动创建商品品牌【{}】失败", trimmedName, e);
            return null;
        }
    }

    /**
     * 生成唯一的 SKU 编号（P + 10位随机数 = 11位，不超过数据库 varchar(20) 限制）
     */
    private String generateUniqueSkuCode() {
        return generateShortCode("P");
    }

    private String generateShortCode(String prefix) {
        long randomPart = ThreadLocalRandom.current().nextLong(10_000_000_000L);
        return prefix + String.format(Locale.ROOT, "%010d", randomPart);
    }

    /**
     * 销售属性模型：属性ID + 属性值名称 → 属性值ID 的映射
     */
    private static class SalePropertyModel {

        String propertyId;
        Map<String, String> itemIdByName = new HashMap<>();
    }

    /**
     * 确保分类已配置销售属性。
     * 为每个属性名创建/复用销售属性定义并绑定到分类，为每个值创建/复用销售属性值。
     *
     * @return 属性名 → 销售属性模型
     */
    private Map<String, SalePropertyModel> ensureSaleProperties(String categoryId,
        String salePropertyDefs, List<String> specCombos) {

        if (salePropertyDefs == null || salePropertyDefs.trim().isEmpty()) {
            throw new DefaultClientException(
                "多SKU商品需要提供销售属性定义（格式：属性名:值1,值2;属性名:值1,值2）");
        }
        Map<String, List<String>> defs = parseSalePropertyDefs(salePropertyDefs);
        if (defs.isEmpty()) {
            throw new DefaultClientException("销售属性定义格式不正确，应为「属性名:值1,值2;属性名:值1,值2」");
        }

        Map<String, SalePropertyModel> result = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : defs.entrySet()) {
            String propName = entry.getKey().trim();
            SalePropertyModel model = new SalePropertyModel();
            model.propertyId = ensureSalePropertyDefinition(categoryId, propName);
            for (String value : entry.getValue()) {
                String valueName = value.trim();
                if (valueName.isEmpty()) {
                    continue;
                }
                model.itemIdByName.put(valueName, ensureSalePropertyItem(model.propertyId, valueName));
            }
            result.put(propName, model);
        }
        return result;
    }

    /**
     * 创建或复用销售属性定义，并确保其绑定到指定分类。
     */
    private String ensureSalePropertyDefinition(String categoryId, String propName) {

        QueryProductSalePropertyDefinitionVo query = new QueryProductSalePropertyDefinitionVo();
        query.setName(propName);
        List<ProductSalePropertyDefinition> existing = productSalePropertyDefinitionService.query(query);
        if (!CollectionUtil.isEmpty(existing)) {
            // 属性定义已存在，仅需确保绑定到该分类
            productCategorySalePropertyRelationService.bindExistingProperties(categoryId,
                List.of(existing.get(0).getId()));
            return existing.get(0).getId();
        }

        // 创建属性定义并绑定到分类
        CreateProductSalePropertyDefinitionVo vo = new CreateProductSalePropertyDefinitionVo();
        vo.setCode(generateShortCode("SP"));
        vo.setName(propName);
        vo.setDescription("由AI智能填单自动创建");
        return productCategorySalePropertyRelationService.createPropertyAndBind(categoryId, vo);
    }

    /**
     * 创建或复用指定销售属性下的属性值。
     */
    private String ensureSalePropertyItem(String propertyId, String valueName) {

        List<ProductSalePropertyItem> items = productSalePropertyItemService.getByPropertyId(propertyId);
        for (ProductSalePropertyItem item : items) {
            if (valueName.equals(item.getName())) {
                return item.getId();
            }
        }

        CreateProductSalePropertyItemVo vo = new CreateProductSalePropertyItemVo();
        vo.setCode(generateShortCode("SVI"));
        vo.setName(valueName);
        vo.setPropertyId(propertyId);
        vo.setDescription("由AI智能填单自动创建");
        return productSalePropertyItemService.create(vo);
    }

    /**
     * 将单个规格组合（如「白色64GB」）解析为对应的销售属性值列表。
     */
    private List<ProductSkuVo.SalePropertyVo> resolveComboSaleProperties(String combo,
        Map<String, SalePropertyModel> propertyModels) {

        List<ProductSkuVo.SalePropertyVo> result = new ArrayList<>();
        for (Map.Entry<String, SalePropertyModel> entry : propertyModels.entrySet()) {
            SalePropertyModel model = entry.getValue();
            String matchedItemId = null;
            for (Map.Entry<String, String> item : model.itemIdByName.entrySet()) {
                if (combo.contains(item.getKey())) {
                    // 同一属性可能匹配到多个值（如值名存在包含关系），取长度更长的精确匹配
                    if (matchedItemId == null
                        || item.getKey().length() > matchedItemId.length()) {
                        matchedItemId = item.getValue();
                    }
                }
            }
            if (matchedItemId == null) {
                throw new DefaultClientException(
                    "规格组合【" + combo + "】无法匹配属性【" + entry.getKey() + "】的值");
            }
            ProductSkuVo.SalePropertyVo sp = new ProductSkuVo.SalePropertyVo();
            sp.setPropertyId(model.propertyId);
            sp.setPropertyItemId(matchedItemId);
            result.add(sp);
        }
        return result;
    }

    /**
     * 解析销售属性定义字符串，格式：属性名:值1,值2;属性名:值1,值2
     */
    private Map<String, List<String>> parseSalePropertyDefs(String defs) {

        Map<String, List<String>> result = new LinkedHashMap<>();
        if (defs == null) {
            return result;
        }
        String[] groups = defs.split(";");
        for (String group : groups) {
            int colon = group.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String propName = group.substring(0, colon).trim();
            String valuesStr = group.substring(colon + 1).trim();
            if (propName.isEmpty()) {
                continue;
            }
            List<String> values = new ArrayList<>();
            for (String v : valuesStr.split(",")) {
                if (!v.trim().isEmpty()) {
                    values.add(v.trim());
                }
            }
            if (!values.isEmpty()) {
                result.put(propName, values);
            }
        }
        return result;
    }

    /**
     * 生成多 SKU 商品的简短规格描述（spec 字段长度有限）。
     * 从销售属性定义中提取属性名，用 "/" 连接；超长则回退为「多规格」。
     */
    private String buildShortSpecDesc(String salePropertyDefs) {

        if (salePropertyDefs == null || salePropertyDefs.trim().isEmpty()) {
            return "多规格";
        }
        List<String> names = new ArrayList<>();
        Map<String, List<String>> defs = parseSalePropertyDefs(salePropertyDefs);
        for (Map.Entry<String, List<String>> entry : defs.entrySet()) {
            if (!entry.getValue().isEmpty()) {
                names.add(entry.getKey());
            }
        }
        String desc = String.join("/", names);
        return desc.length() <= 20 ? desc : "多规格";
    }
}
