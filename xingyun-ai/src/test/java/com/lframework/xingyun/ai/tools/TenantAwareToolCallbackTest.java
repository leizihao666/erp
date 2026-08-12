package com.lframework.xingyun.ai.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.alibaba.fastjson.JSON;
import com.lframework.starter.web.core.components.tenant.TenantContextHolder;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

class TenantAwareToolCallbackTest {

  @Test
  void setsAndClearsTenantOnWorkerThread() {
    AtomicReference<Integer> currentTenant = new AtomicReference<>();
    ToolCallback delegate = mock(ToolCallback.class);

    try (MockedStatic<TenantContextHolder> context = tenantContext(currentTenant)) {
      when(delegate.call("input")).thenAnswer(invocation -> {
        assertEquals(1000, currentTenant.get());
        return "result";
      });

      TenantAwareToolCallback callback = new TenantAwareToolCallback(delegate, 1000);

      assertEquals("result", callback.call("input"));
      assertNull(currentTenant.get());
    }
  }

  @Test
  void restoresPreviousTenantAfterExecution() {
    AtomicReference<Integer> currentTenant = new AtomicReference<>(2000);
    ToolCallback delegate = mock(ToolCallback.class);

    try (MockedStatic<TenantContextHolder> context = tenantContext(currentTenant)) {
      when(delegate.call("input")).thenAnswer(invocation -> {
        assertEquals(1000, currentTenant.get());
        return "result";
      });

      TenantAwareToolCallback callback = new TenantAwareToolCallback(delegate, 1000);

      assertEquals("result", callback.call("input"));
      assertEquals(2000, currentTenant.get());
    }
  }

  @Test
  void clearsTenantWhenToolFails() {
    AtomicReference<Integer> currentTenant = new AtomicReference<>();
    ToolCallback delegate = mock(ToolCallback.class);

    try (MockedStatic<TenantContextHolder> context = tenantContext(currentTenant)) {
      when(delegate.call("input")).thenThrow(new IllegalStateException("failed"));
      TenantAwareToolCallback callback = new TenantAwareToolCallback(delegate, 1000);

      assertThrows(IllegalStateException.class, () -> callback.call("input"));
      assertNull(currentTenant.get());
    }
  }

  @Test
  void correctsRelativeDateBeforeCallingSummaryTool() {
    AtomicReference<Integer> currentTenant = new AtomicReference<>();
    ToolCallback delegate = mock(ToolCallback.class);
    ToolDefinition definition = mock(ToolDefinition.class);
    when(definition.name()).thenReturn("queryOrderSummary");
    when(delegate.getToolDefinition()).thenReturn(definition);

    try (MockedStatic<TenantContextHolder> context = tenantContext(currentTenant)) {
      when(delegate.call(Mockito.anyString())).thenAnswer(invocation -> {
        String toolInput = invocation.getArgument(0);
        assertEquals("2026-08-11", JSON.parseObject(toolInput).getString("date"));
        return "result";
      });

      TenantAwareToolCallback callback = new TenantAwareToolCallback(
          delegate, 1000, "查询今天的订单", LocalDate.of(2026, 8, 11));

      assertEquals("result", callback.call("{}"));
      assertNull(currentTenant.get());
    }
  }

  @Test
  void doesNotAddDateWhenUserDidNotSpecifyOne() {
    AtomicReference<Integer> currentTenant = new AtomicReference<>();
    ToolCallback delegate = mock(ToolCallback.class);
    ToolDefinition definition = mock(ToolDefinition.class);
    when(definition.name()).thenReturn("queryOrderSummary");
    when(delegate.getToolDefinition()).thenReturn(definition);

    try (MockedStatic<TenantContextHolder> context = tenantContext(currentTenant)) {
      when(delegate.call("{}")).thenReturn("result");
      TenantAwareToolCallback callback = new TenantAwareToolCallback(
          delegate, 1000, "查询现在有的商品订单", LocalDate.of(2026, 8, 12));

      assertEquals("result", callback.call("{}"));
      assertNull(currentTenant.get());
    }
  }

  private MockedStatic<TenantContextHolder> tenantContext(
      AtomicReference<Integer> currentTenant) {
    MockedStatic<TenantContextHolder> context = mockStatic(TenantContextHolder.class);
    context.when(TenantContextHolder::getTenantId).thenAnswer(invocation -> currentTenant.get());
    context.when(() -> TenantContextHolder.setTenantId(Mockito.any()))
        .thenAnswer(invocation -> {
          currentTenant.set(invocation.getArgument(0));
          return null;
        });
    context.when(TenantContextHolder::clearTenantId).thenAnswer(invocation -> {
      currentTenant.set(null);
      return null;
    });
    return context;
  }
}
