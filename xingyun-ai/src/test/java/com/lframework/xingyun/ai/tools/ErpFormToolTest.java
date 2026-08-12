package com.lframework.xingyun.ai.tools;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lframework.starter.web.core.utils.IdUtil;
import com.lframework.xingyun.basedata.entity.ProductBrand;
import com.lframework.xingyun.basedata.entity.ProductCategory;
import com.lframework.xingyun.basedata.service.customer.CustomerService;
import com.lframework.xingyun.basedata.service.product.ProductBrandService;
import com.lframework.xingyun.basedata.service.product.ProductCategoryService;
import com.lframework.xingyun.basedata.service.product.ProductService;
import com.lframework.xingyun.basedata.service.supplier.SupplierService;
import com.lframework.xingyun.basedata.vo.product.brand.QueryProductBrandVo;
import com.lframework.xingyun.basedata.vo.product.info.CreateProductVo;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.ai.tool.annotation.ToolParam;

class ErpFormToolTest {

  private ErpFormTool tool;
  private ProductService productService;
  private ProductCategoryService productCategoryService;
  private ProductBrandService productBrandService;

  @BeforeEach
  void setUp() throws Exception {
    tool = new ErpFormTool();
    productService = mock(ProductService.class);
    productCategoryService = mock(ProductCategoryService.class);
    productBrandService = mock(ProductBrandService.class);
    setField("productService", productService);
    setField("productCategoryService", productCategoryService);
    setField("productBrandService", productBrandService);
    setField("customerService", mock(CustomerService.class));
    setField("supplierService", mock(SupplierService.class));
  }

  @Test
  void createsProductImmediatelyWithDistinctShortCodesAndDefaults() {
    ProductCategory category = new ProductCategory();
    category.setId("category-id");
    category.setName("饮料");
    when(productCategoryService.getAllProductCategories()).thenReturn(List.of(category));
    when(productService.create(any(CreateProductVo.class))).thenReturn("product-id");

    String result = tool.createProduct("矿泉水550ml", "饮料", null,
        new BigDecimal("0.2"), new BigDecimal("2"), new BigDecimal("3"),
        null, null, null, null);

    ArgumentCaptor<CreateProductVo> productCaptor = ArgumentCaptor.forClass(CreateProductVo.class);
    verify(productService).create(productCaptor.capture());
    CreateProductVo product = productCaptor.getValue();
    String skuCode = product.getSkus().get(0).getCode();

    assertTrue(product.getCode().matches("G\\d{10}"));
    assertTrue(skuCode.matches("P\\d{10}"));
    assertNotEquals(product.getCode(), skuCode);
    assertTrue(result.contains("已成功录入"));
    assertTrue(result.contains("规格：550ml"));
    assertTrue(result.contains("单位：个"));
  }

  @Test
  void createsMissingCategoryAndBrandWithShortCodes() {
    when(productCategoryService.getAllProductCategories()).thenReturn(List.of());
    when(productBrandService.query(any(QueryProductBrandVo.class))).thenReturn(List.of());
    when(productService.create(any(CreateProductVo.class))).thenReturn("product-id");

    String result;
    try (MockedStatic<IdUtil> idUtil = mockStatic(IdUtil.class)) {
      idUtil.when(IdUtil::getId).thenReturn("category-id", "brand-id");
      result = tool.createProduct("矿泉水", "饮料", "测试品牌",
          BigDecimal.ONE, BigDecimal.TEN, BigDecimal.TEN, null, null, null, null);
    }

    ArgumentCaptor<ProductCategory> categoryCaptor = ArgumentCaptor.forClass(ProductCategory.class);
    ArgumentCaptor<ProductBrand> brandCaptor = ArgumentCaptor.forClass(ProductBrand.class);
    verify(productCategoryService).save(categoryCaptor.capture());
    verify(productBrandService).save(brandCaptor.capture());
    assertTrue(categoryCaptor.getValue().getCode().matches("C\\d{10}"));
    assertTrue(brandCaptor.getValue().getCode().matches("B\\d{10}"));
    assertTrue(result.contains("已成功录入"));
  }

  @Test
  void marksDefaultedToolParametersAsOptional() throws Exception {
    Method method = ErpFormTool.class.getMethod("createProduct", String.class, String.class,
        String.class, BigDecimal.class, BigDecimal.class, BigDecimal.class,
        String.class, String.class, String.class, String.class);

    for (int parameterIndex : List.of(2, 6, 7, 8, 9)) {
      ToolParam annotation = method.getParameters()[parameterIndex].getAnnotation(ToolParam.class);
      assertFalse(annotation.required());
    }
  }

  private void setField(String name, Object value) throws Exception {
    Field field = ErpFormTool.class.getDeclaredField(name);
    field.setAccessible(true);
    field.set(tool, value);
  }
}
