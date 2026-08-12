package com.lframework.xingyun.ai.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lframework.xingyun.sc.entity.RetailOutSheet;
import com.lframework.xingyun.sc.entity.SaleOrder;
import com.lframework.xingyun.sc.service.retail.RetailOutSheetService;
import com.lframework.xingyun.sc.service.sale.SaleOrderService;
import com.lframework.xingyun.sc.vo.retail.out.QueryRetailOutSheetVo;
import com.lframework.xingyun.sc.vo.sale.QuerySaleOrderVo;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.tool.annotation.ToolParam;

class ErpQueryToolTest {

  private ErpQueryTool tool;
  private SaleOrderService saleOrderService;
  private RetailOutSheetService retailOutSheetService;

  @BeforeEach
  void setUp() throws Exception {
    tool = new ErpQueryTool();
    saleOrderService = mock(SaleOrderService.class);
    retailOutSheetService = mock(RetailOutSheetService.class);
    setField("saleOrderService", saleOrderService);
    setField("retailOutSheetService", retailOutSheetService);
  }

  @Test
  void combinesAllExistingSaleAndRetailOrdersWithExactTotal() {
    SaleOrder saleOrder = saleOrder("SO001", "10.00", "2", LocalDateTime.of(2026, 8, 10, 9, 0));
    RetailOutSheet firstRetail = retailOrder("RO001", "3.00", "1", LocalDateTime.of(2026, 8, 11, 10, 0));
    RetailOutSheet secondRetail = retailOrder("RO002", "7.00", "4", LocalDateTime.of(2026, 8, 12, 11, 0));
    when(saleOrderService.query(any(QuerySaleOrderVo.class))).thenReturn(List.of(saleOrder));
    when(retailOutSheetService.query(any(QueryRetailOutSheetVo.class)))
        .thenReturn(List.of(firstRetail, secondRetail));

    String result = tool.queryOrderSummary(null);

    ArgumentCaptor<QuerySaleOrderVo> saleCaptor = ArgumentCaptor.forClass(QuerySaleOrderVo.class);
    ArgumentCaptor<QueryRetailOutSheetVo> retailCaptor = ArgumentCaptor.forClass(QueryRetailOutSheetVo.class);
    verify(saleOrderService).query(saleCaptor.capture());
    verify(retailOutSheetService).query(retailCaptor.capture());
    assertNull(saleCaptor.getValue().getCreateStartTime());
    assertNull(saleCaptor.getValue().getCreateEndTime());
    assertNull(retailCaptor.getValue().getCreateStartTime());
    assertNull(retailCaptor.getValue().getCreateEndTime());
    assertTrue(result.contains("订单总数：3 笔"));
    assertTrue(result.contains("销售订单：1 笔"));
    assertTrue(result.contains("零售订单：2 笔"));
    assertTrue(result.contains("合计金额：20.00元"));
  }

  @Test
  void appliesDateOnlyWhenItIsProvided() {
    when(saleOrderService.query(any(QuerySaleOrderVo.class))).thenReturn(List.of());
    when(retailOutSheetService.query(any(QueryRetailOutSheetVo.class))).thenReturn(List.of());

    tool.queryOrderSummary("2026-08-12");

    ArgumentCaptor<QuerySaleOrderVo> saleCaptor = ArgumentCaptor.forClass(QuerySaleOrderVo.class);
    ArgumentCaptor<QueryRetailOutSheetVo> retailCaptor = ArgumentCaptor.forClass(QueryRetailOutSheetVo.class);
    verify(saleOrderService).query(saleCaptor.capture());
    verify(retailOutSheetService).query(retailCaptor.capture());
    assertEquals(LocalDateTime.of(2026, 8, 12, 0, 0), saleCaptor.getValue().getCreateStartTime());
    assertEquals(LocalDateTime.of(2026, 8, 12, 23, 59, 59, 999_999_999),
        saleCaptor.getValue().getCreateEndTime());
    assertEquals(saleCaptor.getValue().getCreateStartTime(), retailCaptor.getValue().getCreateStartTime());
    assertEquals(saleCaptor.getValue().getCreateEndTime(), retailCaptor.getValue().getCreateEndTime());
  }

  @Test
  void marksCombinedSummaryDateAsOptional() throws Exception {
    Method method = ErpQueryTool.class.getMethod("queryOrderSummary", String.class);
    ToolParam annotation = method.getParameters()[0].getAnnotation(ToolParam.class);
    assertFalse(annotation.required());
  }

  private SaleOrder saleOrder(String code, String amount, String num, LocalDateTime createTime) {
    SaleOrder order = new SaleOrder();
    order.setCode(code);
    order.setTotalAmount(new BigDecimal(amount));
    order.setTotalNum(new BigDecimal(num));
    order.setCreateTime(createTime);
    return order;
  }

  private RetailOutSheet retailOrder(String code, String amount, String num,
      LocalDateTime createTime) {
    RetailOutSheet order = new RetailOutSheet();
    order.setCode(code);
    order.setTotalAmount(new BigDecimal(amount));
    order.setTotalNum(new BigDecimal(num));
    order.setCreateTime(createTime);
    return order;
  }

  private void setField(String name, Object value) throws Exception {
    Field field = ErpQueryTool.class.getDeclaredField(name);
    field.setAccessible(true);
    field.set(tool, value);
  }
}
