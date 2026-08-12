# 星云ERP 代码 Wiki

> 生成日期：2026-08-08
> 项目版本：1.0.0-SNAPSHOT

---

## 目录

1. [项目概述](#1-项目概述)
2. [技术栈](#2-技术栈)
3. [项目架构](#3-项目架构)
4. [模块详解](#4-模块详解)
   - 4.1 [xingyun-core —— 基础依赖与公共模型](#41-xingyun-core--基础依赖与公共模型)
   - 4.2 [xingyun-comp —— 公共组件服务层](#42-xingyun-comp--公共组件服务层)
   - 4.3 [xingyun-basedata —— 基础资料服务层](#43-xingyun-basedata--基础资料服务层)
   - 4.4 [xingyun-sc —— 供应链业务服务层](#44-xingyun-sc--供应链业务服务层)
   - 4.5 [xingyun-settle —— 结算服务层](#45-xingyun-settle--结算服务层)
   - 4.6 [xingyun-chart —— 图表服务层](#46-xingyun-chart--图表服务层)
   - 4.7 [xingyun-api —— API 接口层（单体入口）](#47-xingyun-api--api-接口层单体入口)
   - 4.8 [cloud/xingyun-cloud-api —— 云端业务服务入口](#48-cloudxingyun-cloud-api--云端业务服务入口)
   - 4.9 [cloud/xingyun-cloud-gateway —— 云端网关](#49-cloudxingyun-cloud-gateway--云端网关)
5. [模块依赖关系](#5-模块依赖关系)
6. [数据库设计](#6-数据库设计)
7. [API 设计](#7-api-设计)
8. [项目运行方式](#8-项目运行方式)
9. [关键业务流程](#9-关键业务流程)
10. [部署架构](#10-部署架构)

---

## 1. 项目概述

**星云ERP** 是面向中小企业的开源进销存管理系统后端，覆盖以下核心业务场景：

| 业务域 | 说明 |
|--------|------|
| 系统管理 | 菜单、部门、角色、用户、权限、操作日志 |
| 基础资料 | 仓库、供应商、客户、会员、商品、品牌、分类、属性 |
| 供应链 | 采购订单、收货单、退货单、销售订单、出库单、零售单 |
| 库存管理 | 库存查询、调整、盘点、预警、调拨 |
| 结算管理 | 费用单、预付款单、对账单、结算单 |
| 图表分析 | 经营统计、业务报表、图表展示 |

### 相关仓库

- 底层框架 Jugg：<https://gitee.com/lframework/jugg>
- 前端项目 xingyun-front：<https://gitee.com/lframework/xingyun-front>
- 使用说明文档：<https://www.lframework.com>

---

## 2. 技术栈

| 类别 | 技术 | 版本 |
|------|------|------|
| **语言** | Java | 21 |
| **构建工具** | Maven | 3.9+ |
| **基础框架** | Spring Boot | 3.5.0 |
| **微服务** | Spring Cloud | 2025.0.0 |
| **微服务组件** | Spring Cloud Alibaba | 2025.0.0.0 |
| **ORM** | MyBatis-Plus | 3.5.6 |
| **权限认证** | Sa-Token | 1.39.0 |
| **API 文档** | Knife4j | 4.5.0 |
| **工作流引擎** | Warm-Flow | 1.7.4 |
| **工具库** | Hutool | 5.7.17 |
| **代码简化** | Lombok | 1.18.32 |
| **消息队列** | RabbitMQ | 3.12.4+ |
| **数据库** | MySQL | 5.7.18+ |
| **缓存** | Redis | 4.0.8+ |
| **数据库迁移** | Flyway | - |
| **分页** | PageHelper | - |
| **底层框架** | Jugg | 5.0.1 |

---

## 3. 项目架构

### 3.1 整体架构图

```
┌─────────────────────────────────────────────────────────────────────┐
│                       客户端 (前端 xingyun-front)                     │
└──────────────────────────┬──────────────────────────────────────────┘
                           │ HTTP/HTTPS
                           ▼
┌─────────────────────────────────────────────────────────────────────┐
│                     API 网关层 (可选)                                  │
│              xingyun-cloud-gateway (Spring Cloud Gateway)           │
└──────────────────────────┬──────────────────────────────────────────┘
                           │
                           ▼
┌─────────────────────────────────────────────────────────────────────┐
│                     业务 API 层                                       │
│  ┌──────────────────────────────────────────────────────────────┐   │
│  │  xingyun-api (单体)  /  xingyun-cloud-api (微服务)           │   │
│  └──────────────────────────────────────────────────────────────┘   │
└──────────────────────────┬──────────────────────────────────────────┘
                           │
                           ▼
┌─────────────────────────────────────────────────────────────────────┐
│                      业务服务层                                       │
│  ┌──────────┐ ┌──────────┐ ┌──────────┐ ┌──────────┐ ┌──────────┐  │
│  │basedata  │ │   sc     │ │ settle   │ │  chart   │ │  comp    │  │
│  │基础资料   │ │ 供应链    │ │ 结算     │ │ 图表     │ │ 公共组件  │  │
│  └──────────┘ └──────────┘ └──────────┘ └──────────┘ └──────────┘  │
└──────────────────────────┬──────────────────────────────────────────┘
                           │
                           ▼
┌─────────────────────────────────────────────────────────────────────┐
│                     核心基础设施层                                    │
│  ┌──────────┐ ┌──────────┐ ┌──────────────────────────────────┐    │
│  │xingyun-  │ │ Jugg     │ │ 中间件: MySQL / Redis / RabbitMQ │    │
│  │core      │ │ 框架     │ │         / Nacos (Cloud)          │    │
│  └──────────┘ └──────────┘ └──────────────────────────────────┘    │
└─────────────────────────────────────────────────────────────────────┘
```

### 3.2 运行形态

项目支持**两种部署模式**：

| 模式 | 说明 | 适用场景 |
|------|------|----------|
| **单体模式** | 从 `xingyun-api` 统一启动，包含所有业务模块 | 本地开发、快速部署、中小规模 |
| **Cloud 模式** | `xingyun-cloud-api` + `xingyun-cloud-gateway` 双服务，接入 Nacos 注册中心与配置中心 | 生产环境、微服务化、弹性伸缩 |

### 3.3 多租户架构

项目已固定开启多租户模式：
- **主库数据源**：名称 `master`，存储平台级数据（租户信息、Quartz 调度等）
- **租户数据源**：每个租户独立 Schema，存储业务数据
- **上下文传递**：创建子线程时需使用 `DefaultCallable` 或 `DefaultRunnable` 传递租户上下文

---

## 4. 模块详解

### 4.1 xingyun-core —— 基础依赖与公共模型

**定位**：整个项目的基础依赖层，所有业务模块都直接或间接依赖此模块。

**POM 依赖**：`rabbitmq-starter`（Jugg 封装的 RabbitMQ）、`bpm-starter`（Jugg 封装的工作流）

**包结构**：

| 包路径 | 说明 | 关键类 |
|--------|------|--------|
| `core.components.timeline` | 时间线业务组件 | `ReceiveOrderTimeLineBizType` —— 收货单时间线业务类型 |
| `core.queue` | 消息队列常量 | `MqConstants` —— MQ 常量定义；`MqStringPool` —— MQ 字符串池 |
| `core.utils` | 工具类 | `SplitNumberUtil` —— 数字拆分工具 |

**说明**：xingyun-core 模块主要依赖底层 Jugg 框架（`com.lframework:jugg:5.0.1`），Jugg 提供了大量基础能力，包括：
- 基础实体类（`BaseEntity`、`BaseService`）
- 通用 CRUD 操作
- 数据权限控制
- 缓存管理
- 操作日志记录
- 分布式锁
- 验证码生成
- WebSocket 支持
- 多租户上下文

---

### 4.2 xingyun-comp —— 公共组件服务层

**定位**：提供跨业务模块的公共功能组件。

**依赖**：`xingyun-core`

**核心功能**：

| 功能 | 说明 | 关键类 |
|------|------|--------|
| **文件盒 (FileBox)** | 文件上传与管理，支持多租户文件隔离 | `FileBoxController`、`FileBoxService`、`FileBoxMapper`、`FileBox` |
| **在线 Excel** | 在线 Excel 处理与导入导出 | `OnlineExcelController`、`OnlineExcelService`、`OnlineExcel` |
| **地图定位** | 地理信息定位组件 | `MapLocationBo` |
| **订单时间线** | 订单状态变更时间线展示 | `OrderTimeLineBo` |
| **操作日志枚举** | 系统操作日志类型定义 | `SwOpLogType` |

---

### 4.3 xingyun-basedata —— 基础资料服务层

**定位**：管理 ERP 系统的基础数据，为供应链业务提供数据支撑。

**依赖**：`xingyun-core`

**业务域**：

| 业务域 | 服务接口 | 控制器 | 说明 |
|--------|----------|--------|------|
| **仓库中心** | `StoreCenterService` | `StoreCenterController` | 仓库信息管理 |
| **供应商** | `SupplierService` | `SupplierController` | 供应商信息管理 |
| **客户** | `CustomerService` | `CustomerController` | 客户信息管理 |
| **会员** | `MemberService` | `MemberController` | 会员信息管理 |
| **商品** | `ProductService` | `ProductController` | 商品信息管理（核心） |
| **商品品牌** | `ProductBrandService` | `ProductBrandController` | 品牌管理 |
| **商品分类** | `ProductCategoryService` | `ProductCategoryController` | 分类管理，支持树形结构 |
| **商品属性** | `ProductCategoryPropertyDefinitionService` | `ProductCategoryPropertyDefinitionController` | 分类属性定义 |
| **商品属性项** | `ProductCategoryPropertyItemService` | `ProductCategoryPropertyItemController` | 属性值管理 |
| **商品销售属性** | `ProductSalePropertyDefinitionService` | `ProductSalePropertyDefinitionController` | 销售属性定义 |
| **门店** | `ShopService` | `ShopController` | 门店/分店管理 |
| **库存货位** | `StockCellService` | `StockCellController` | 货位管理 |
| **库存货位商品** | `StockCellProductService` | `StockCellProductController` | 货位与商品关联 |
| **地址** | `AddressService` | `AddressController` | 地址管理 |
| **物流公司** | `LogisticsCompanyService` | `LogisticsCompanyController` | 物流商管理 |
| **付款方式** | `PayTypeService` | `PayTypeController` | 支付方式管理 |
| **打印模板** | `PrintTemplateService` | `PrintTemplateController` | 打印模板配置 |

**商品模型**：商品模块是基础资料中最复杂的部分，涉及多层结构：

```
Product (商品)
  ├── ProductBrand (品牌)
  ├── ProductCategory (分类) —— 树形结构
  │     ├── ProductCategoryPropertyDefinition (属性定义)
  │     │     └── ProductCategoryPropertyItem (属性值)
  │     └── ProductCategorySalePropertyDefinition (销售属性定义)
  │           └── ProductCategorySalePropertyItem (销售属性值)
  ├── ProductSku (SKU)
  │     └── ProductSkuSalePropertyRelation (SKU-销售属性关联)
  ├── ProductBundle (商品组合)
  ├── ProductPurchase (采购信息)
  ├── ProductSale (销售信息)
  ├── ProductRetail (零售信息)
  └── ProductCode (商品编码)
```

**关键枚举**：

| 枚举 | 说明 |
|------|------|
| `ProductType` | 商品类型 |
| `ProductSkuType` | SKU 类型 |
| `ProductSkuCodeType` | SKU 编码类型 |
| `PropertyType` | 属性类型 |
| `SettleType` | 结算方式 |
| `TaxRate` | 税率 |
| `ManageType` | 经营方式 |
| `AddressEntityType` | 地址关联实体类型 |
| `StockCellType` | 货位类型 |

---

### 4.4 xingyun-sc —— 供应链业务服务层

**定位**：项目最核心的业务模块，覆盖采购、销售、零售、库存、物流等完整供应链流程。

**依赖**：`xingyun-core`、`xingyun-basedata`

**业务域**：

#### 4.4.1 采购管理

| 模块 | 服务接口 | 说明 |
|------|----------|------|
| 采购订单 | `PurchaseOrderService` | 创建、审核、查询采购订单 |
| 收货单 | `ReceiveSheetService` | 采购收货入库管理 |
| 采购退货 | `PurchaseReturnService` | 采购退货处理 |
| 采购配置 | `PurchaseConfigService` | 采购业务参数配置 |

**采购订单状态** (`PurchaseOrderStatus`)：待审核 → 审核通过 → 部分收货 → 全部收货

**采购业务流程**：
```
采购订单 → 审核通过 → 收货单 → 入库 → 结算
    ↓ (退货)
采购退货单 → 审核通过 → 退货出库
```

#### 4.4.2 销售管理

| 模块 | 服务接口 | 说明 |
|------|----------|------|
| 销售订单 | `SaleOrderService` | 创建、审核、查询销售订单 |
| 销售出库单 | `SaleOutSheetService` | 销售出库管理 |
| 销售退货 | `SaleReturnService` | 销售退货处理 |
| 销售配置 | `SaleConfigService` | 销售业务参数配置 |

**销售订单状态** (`SaleOrderStatus`)：待审核 → 审核通过 → 部分出库 → 全部出库

#### 4.4.3 零售管理

| 模块 | 服务接口 | 说明 |
|------|----------|------|
| 零售出库单 | `RetailOutSheetService` | 零售出库管理 |
| 零售退货 | `RetailReturnService` | 零售退货处理 |
| 零售配置 | `RetailConfigService` | 零售业务参数配置 |

#### 4.4.4 库存管理

| 模块 | 服务接口/控制器 | 说明 |
|------|-----------------|------|
| 库存查询 | `ProductStockController` | 商品库存实时查询 |
| 库存日志 | `ProductStockLogController` | 库存变动流水记录 |
| 库存调整 | `StockAdjustSheetService` | 库存调整单（盘盈/盘亏） |
| 调整原因 | `StockAdjustReasonService` | 库存调整原因管理 |
| 盘点 | `TakeStockPlanService` / `PreTakeStockSheetService` / `TakeStockSheetService` | 盘点计划→预盘点→盘点单 |
| 调拨 | `ScTransferOrderService` | 仓库间调拨管理 |
| 库存预警 | `ProductStockWarningController` | 库存上下限预警通知 |

**盘点业务流程**：
```
盘点计划 → 预盘点单 → 盘点单 → 库存调整
```

#### 4.4.5 物流管理

| 模块 | 服务接口 | 说明 |
|------|----------|------|
| 物流单 | `LogisticsSheetService` | 物流单据管理 |
| 物流明细 | `LogisticsSheetDetailService` | 物流明细管理 |

#### 4.4.6 其他

| 组件 | 说明 |
|------|------|
| `OrderPayTypeService` | 订单支付方式关联 |
| `ScSelectorController` | 供应链业务选择器（通用查询） |
| `GenerateCodeTypePool` | 编码生成类型池 |

**关键枚举**：

| 枚举 | 说明 |
|------|------|
| `PurchaseOrderStatus` / `PurchaseReturnStatus` / `ReceiveSheetStatus` | 采购相关状态 |
| `SaleOrderStatus` / `SaleOutSheetStatus` / `SaleReturnStatus` | 销售相关状态 |
| `RetailOutSheetStatus` / `RetailReturnStatus` | 零售相关状态 |
| `ScTransferOrderStatus` | 调拨单状态 |
| `StockAdjustSheetStatus` / `StockAdjustSheetBizType` | 库存调整状态与类型 |
| `TakeStockPlanStatus` / `TakeStockPlanType` / `TakeStockSheetStatus` | 盘点状态 |
| `LogisticsSheetStatus` | 物流单状态 |
| `SettleStatus` | 结算状态 |
| `PreTakeStockSheetStatus` | 预盘点单状态 |
| `ProductStockBizType` | 库存变动业务类型 |

**事件系统**：

| 事件 | 说明 |
|------|------|
| `ApprovePassPurchaseOrderEvent` | 采购订单审核通过事件 |
| `ApprovePassPurchaseReturnEvent` | 采购退货审核通过事件 |
| `ApprovePassSaleOrderEvent` | 销售订单审核通过事件 |
| `ApprovePassSaleReturnEvent` | 销售退货审核通过事件 |
| `ApprovePassRetailOutSheetEvent` | 零售出库单审核通过事件 |
| `ApprovePassRetailReturnEvent` | 零售退货审核通过事件 |
| `AddStockEvent` | 增加库存事件 |
| `SubStockEvent` | 减少库存事件 |
| `DeleteTakeStockPlanEvent` | 删除盘点计划事件 |

---

### 4.5 xingyun-settle —— 结算服务层

**定位**：处理费用、预付款、对账和结算等财务相关业务。

**依赖**：`xingyun-core`、`xingyun-sc`

**业务域**：

| 业务域 | 服务接口 | 控制器 | 实体 | 说明 |
|--------|----------|--------|------|------|
| **费用结算单** | `SettleFeeSheetService` | `SettleFeeSheetController` | `SettleFeeSheet` | 各类费用管理 |
| **预付款单** | `SettlePreSheetService` | `SettlePreSheetController` | `SettlePreSheet` | 预付款管理 |
| **结算单** | `SettleSheetService` | `SettleSheetController` | `SettleSheet` | 采购/销售结算 |

**关键枚举**：

| 枚举 | 说明 |
|------|------|
| `SettleFeeSheetType` | 费用结算单类型 |
| `SettlePreSheetStatus` | 预付款单状态 |
| `SettleSheetStatus` | 结算单状态 |

---

### 4.6 xingyun-chart —— 图表服务层

**定位**：提供经营统计与图表报表功能。

**依赖**：`xingyun-core`

**核心类**：

| 类 | 说明 |
|----|------|
| `OrderChartService` | 订单图表服务接口 |
| `OrderChartServiceImpl` | 订单图表服务实现 |
| `ChartController` | 图表 API 控制器 |
| `OrderChart` | 订单图表实体 |
| `OrderDataToChartListener` | MQ 消息监听器，监听订单数据变更并更新图表 |

**工作流程**：
```
订单数据变更 → 发送 MQ 消息 → OrderDataToChartListener →
  更新 OrderChart 数据 → ChartController 提供查询 API
```

---

### 4.7 xingyun-api —— API 接口层（单体入口）

**定位**：单体部署模式的启动入口，聚合所有业务模块的 Controller，提供统一 API 接口。

**依赖**：`xingyun-comp`、`xingyun-basedata`、`xingyun-sc`、`xingyun-settle`、`xingyun-chart`、`rabbitmq-starter`

**启动类**：`XingYunApiApplication`

```java
@EnableLock(type = LockType.REDIS)          // 启用 Redis 分布式锁
@ServletComponentScan(basePackages = {"com.lframework.xingyun"})
@SpringBootApplication(scanBasePackages = {"com.lframework.xingyun"})
@MapperScan({"com.lframework.xingyun.**.mappers"})
public class XingYunApiApplication {
    public static void main(String[] args) {
        SpringApplication.run(XingYunApiApplication.class, args);
    }
}
```

**API 文档配置**：通过 Knife4j 聚合所有业务模块的 API（`GroupedOpenApi` 扫描包路径涵盖所有业务模块）。

**核心配置**（`application.yml`）：

| 配置项 | 说明 |
|--------|------|
| `server.port` | 8080 |
| `spring.session.store-type` | Redis（SESSION 存储在 Redis） |
| `sa-token.token-name` | X-Auth-Token |
| `sa-token.timeout` | 25920000 秒（30 天） |
| `sa-token.active-timeout` | 7200 秒（2 小时无操作过期） |
| `jugg.secret.key` | 敏感信息加密密钥 |
| `jugg.cache.ttl` | 公共缓存过期时间 1800 秒 |
| `mybatis-plus.mapper-locations` | `classpath*:/mappers/**/*.xml` |
| `op-logs.enabled` | 操作日志开启 |
| `op-logs.retain-days` | 操作日志保留 7 天 |

**环境配置**：

| Profile | 文件 | 说明 |
|---------|------|------|
| `self` | `application-self.yml` | 本地联调开发 |
| `dev` | `application-dev.yml` | 开发环境 |
| `test` | `application-test.yml` | 测试环境 |
| `prod` | `application-prod.yml` | 生产环境 |

---

### 4.8 cloud/xingyun-cloud-api —— 云端业务服务入口

**定位**：Cloud 模式下的业务服务入口，通过 Nacos 获取配置与注册服务。

**依赖**：`xingyun-api` 的所有业务模块 + `cloud-starter`（Spring Cloud 相关）

**启动类**：`XingYunCloudApiApplication`

**Nacos 配置**：从 Nacos 拉取 `common.yaml`、`db.yaml`、`redis.yaml`、`mq.yaml`、`xingyun-cloud-api.yaml` 等配置文件。

**服务端口**：15020

---

### 4.9 cloud/xingyun-cloud-gateway —— 云端网关

**定位**：Cloud 模式的 API 网关，统一入口、路由转发、鉴权。

**依赖**：`spring-cloud-starter-gateway`、`nacos-client`、`cloud-starter`

**启动类**：`GateWayApplication`

**Nacos 配置**：从 Nacos 拉取 `xingyun-cloud-gateway.yaml` 配置。

**服务端口**：15000

---

## 5. 模块依赖关系

### 5.1 依赖拓扑图

```
xingyun-api (单体入口)
  ├── xingyun-comp (公共组件)
  │     └── xingyun-core (核心依赖)
  ├── xingyun-basedata (基础资料)
  │     └── xingyun-core
  ├── xingyun-sc (供应链)
  │     ├── xingyun-core
  │     └── xingyun-basedata
  ├── xingyun-settle (结算)
  │     ├── xingyun-core
  │     └── xingyun-sc
  ├── xingyun-chart (图表)
  │     └── xingyun-core
  └── rabbitmq-starter (Jugg MQ)

cloud/xingyun-cloud-api (云端服务)
  └── xingyun-api (所有业务模块)

cloud/xingyun-cloud-gateway (云端网关)
  └── Spring Cloud Gateway + Nacos
```

### 5.2 模块依赖表

| 模块 | 直接依赖 | 间接依赖 |
|------|----------|----------|
| `xingyun-core` | Jugg 框架 (`parent`, `rabbitmq-starter`, `bpm-starter`) | - |
| `xingyun-comp` | `xingyun-core` | Jugg |
| `xingyun-basedata` | `xingyun-core` | Jugg |
| `xingyun-sc` | `xingyun-core`, `xingyun-basedata` | Jugg |
| `xingyun-settle` | `xingyun-core`, `xingyun-sc` | Jugg、basedata |
| `xingyun-chart` | `xingyun-core` | Jugg |
| `xingyun-api` | 所有业务模块 + `rabbitmq-starter` | 全部 |
| `cloud/xingyun-cloud-api` | 所有业务模块 + `cloud-starter` | 全部 + Nacos |
| `cloud/xingyun-cloud-gateway` | `gateway-starter` + `nacos-client` | Nacos |

---

## 6. 数据库设计

### 6.1 数据库迁移

项目使用 Flyway 进行数据库版本管理，迁移脚本位于 `xingyun-api/src/main/resources/db/migration/`：

```
db/migration/
  ├── platform/         # 平台级数据库（主库）
  │     └── V1.0__init.sql
  └── tenant/           # 租户级数据库
        └── V1.0__init.sql
```

### 6.2 平台数据库（platform）

平台数据库存储全局性数据：

| 表 | 说明 |
|----|------|
| `sys_open_domain` | 开放域配置 |
| `tenant` | 租户信息 |
| `qrtz_*` | Quartz 调度相关表（约 12 张） |

### 6.3 租户数据库（tenant）

每个租户拥有独立的 Schema，存储业务数据。主要表包括：

**系统管理**：
| 表 | 说明 |
|----|------|
| `sys_menu` | 菜单权限 |
| `sys_role` | 角色 |
| `sys_user` | 用户 |
| `sys_dept` | 部门 |
| `sys_dict` / `sys_dict_item` | 数据字典 |

**业务表**（分布在各个业务模块中，通过 MyBatis-Plus 实体映射）：

| 实体 | 对应模块 | 说明 |
|------|----------|------|
| `StoreCenter` | basedata | 仓库中心 |
| `Supplier` | basedata | 供应商 |
| `Customer` | basedata | 客户 |
| `Member` | basedata | 会员 |
| `Product` | basedata | 商品 |
| `ProductBrand` | basedata | 商品品牌 |
| `ProductCategory` | basedata | 商品分类 |
| `ProductSku` | basedata | SKU |
| `Shop` | basedata | 门店 |
| `PurchaseOrder` | sc | 采购订单 |
| `ReceiveSheet` | sc | 收货单 |
| `SaleOrder` | sc | 销售订单 |
| `SaleOutSheet` | sc | 销售出库单 |
| `RetailOutSheet` | sc | 零售出库单 |
| `ProductStock` | sc | 商品库存 |
| `LogisticsSheet` | sc | 物流单 |
| `SettleFeeSheet` | settle | 费用结算单 |
| `SettlePreSheet` | settle | 预付款单 |
| `SettleSheet` | settle | 结算单 |
| `OrderChart` | chart | 订单图表数据 |

---

## 7. API 设计

### 7.1 API 规范

- **API 文档**：Knife4j（Swagger），访问路径 `/doc.html`
- **认证方式**：Sa-Token，Token 名称为 `X-Auth-Token`（Header 或 Cookie）
- **响应格式**：遵循 Jugg 框架的统一响应格式
- **分页**：PageHelper，参数 `pageIndex` 和 `pageSize`

### 7.2 API 分组

通过 Knife4j `GroupedOpenApi` 聚合所有业务模块的 API，统一在 `星云ERP` 分组下展示：

| 扫描包路径 | 模块 |
|------------|------|
| `com.lframework.xingyun.api` | 系统管理（API 模块自身） |
| `com.lframework.xingyun.basedata` | 基础资料 |
| `com.lframework.xingyun.chart` | 图表分析 |
| `com.lframework.xingyun.comp` | 公共组件 |
| `com.lframework.xingyun.sc` | 供应链 |
| `com.lframework.xingyun.settle` | 结算 |

### 7.3 主要 API 端点

**基础资料**：

| 端点 | 控制器 | 说明 |
|------|--------|------|
| `/basedata/store-center/**` | `StoreCenterController` | 仓库中心 CRUD |
| `/basedata/supplier/**` | `SupplierController` | 供应商 CRUD |
| `/basedata/customer/**` | `CustomerController` | 客户 CRUD |
| `/basedata/member/**` | `MemberController` | 会员 CRUD |
| `/basedata/product/**` | `ProductController` | 商品 CRUD |
| `/basedata/product/brand/**` | `ProductBrandController` | 品牌 CRUD |
| `/basedata/product/category/**` | `ProductCategoryController` | 分类 CRUD |
| `/basedata/shop/**` | `ShopController` | 门店 CRUD |
| `/basedata/address/**` | `AddressController` | 地址 CRUD |
| `/basedata/logistics/company/**` | `LogisticsCompanyController` | 物流公司 CRUD |
| `/basedata/pay-type/**` | `PayTypeController` | 付款方式 CRUD |

**供应链**：

| 端点 | 控制器 | 说明 |
|------|--------|------|
| `/sc/purchase/order/**` | `PurchaseOrderController` | 采购订单管理 |
| `/sc/purchase/receive/**` | `ReceiveSheetController` | 收货单管理 |
| `/sc/purchase/return/**` | `PurchaseReturnController` | 采购退货管理 |
| `/sc/sale/order/**` | `SaleOrderController` | 销售订单管理 |
| `/sc/sale/out/**` | `SaleOutSheetController` | 销售出库管理 |
| `/sc/sale/return/**` | `SaleReturnController` | 销售退货管理 |
| `/sc/retail/out/**` | `RetailOutSheetController` | 零售出库管理 |
| `/sc/retail/return/**` | `RetailReturnController` | 零售退货管理 |
| `/sc/stock/product/**` | `ProductStockController` | 库存查询 |
| `/sc/stock/log/**` | `ProductStockLogController` | 库存日志 |
| `/sc/stock/adjust/**` | `StockAdjustSheetController` | 库存调整 |
| `/sc/stock/take/**` | `TakeStockPlanController` 等 | 库存盘点 |
| `/sc/stock/transfer/**` | `ScTransferOrderController` | 库存调拨 |
| `/sc/stock/warning/**` | `ProductStockWarningController` | 库存预警 |
| `/sc/logistics/**` | `LogisticsSheetController` | 物流管理 |

**结算**：

| 端点 | 控制器 | 说明 |
|------|--------|------|
| `/settle/fee-sheet/**` | `SettleFeeSheetController` | 费用结算单管理 |
| `/settle/pre-sheet/**` | `SettlePreSheetController` | 预付款单管理 |
| `/settle/sheet/**` | `SettleSheetController` | 结算单管理 |

**图表**：

| 端点 | 控制器 | 说明 |
|------|--------|------|
| `/chart/**` | `ChartController` | 图表数据查询 |

**公共组件**：

| 端点 | 控制器 | 说明 |
|------|--------|------|
| `/comp/sw/file-box/**` | `FileBoxController` | 文件盒管理 |
| `/comp/sw/online-excel/**` | `OnlineExcelController` | 在线 Excel |

---

## 8. 项目运行方式

### 8.1 环境要求

| 组件 | 版本要求 |
|------|----------|
| JDK | 21 |
| Maven | 3.9+ |
| MySQL | 5.7.18+ |
| Redis | 4.0.8+ |
| RabbitMQ | 3.12.4+ |
| Nacos（Cloud 模式） | - |

### 8.2 构建全部模块

```bash
mvn clean package -DskipTests
```

### 8.3 单体模式启动

**本地联调（推荐）**：
```bash
mvn -pl xingyun-api -am spring-boot:run -Dspring-boot.run.profiles=self
```

**使用 Maven Profile**：
```bash
mvn -pl xingyun-api -am spring-boot:run -Pdev
```

### 8.4 Cloud 模式启动

**构建云端模块**：
```bash
mvn -pl cloud/xingyun-cloud-api -am package -DskipTests
mvn -pl cloud/xingyun-cloud-gateway -am package -DskipTests
```

**Docker 镜像构建**：
```bash
# 以 xingyun-cloud-api 为例
mvn -pl cloud/xingyun-cloud-api -am package -DskipTests
cd cloud/xingyun-cloud-api
sh build-image.sh
```

### 8.5 Docker 运行

**单体后端容器**：
```bash
mvn -pl xingyun-api -am package -DskipTests
docker build -t xingyun-api:local -f xingyun-api/target/Dockerfile xingyun-api/target
```

**Cloud 模式**：各模块目录下提供 `compose.yaml`，支持 `docker compose` 部署。

更多详情见：
- [docs/docker-monolith.md](docs/docker-monolith.md) —— 单体 Docker 部署
- [docs/docker-cloud.md](docs/docker-cloud.md) —— Cloud 模式 Docker 部署

### 8.6 启动脚本

`xingyun-api` 模块提供启动/停止脚本：
- `src/main/resources/scripts/start.sh`
- `src/main/resources/scripts/stop.sh`

---

## 9. 关键业务流程

### 9.1 采购流程

```
┌─────────────────────────────────────────────────────────────────┐
│                        采购业务流程                               │
├─────────────────────────────────────────────────────────────────┤
│                                                                  │
│  采购订单 ──审核──▶ 收货单 ──入库──▶ 库存增加 ──结算──▶ 结算单    │
│     │                                                           │
│     │ (退货)                                                    │
│     └──▶ 采购退货单 ──审核──▶ 退货出库 ──▶ 库存减少              │
│                                                                  │
└─────────────────────────────────────────────────────────────────┘
```

### 9.2 销售流程

```
┌─────────────────────────────────────────────────────────────────┐
│                        销售业务流程                               │
├─────────────────────────────────────────────────────────────────┤
│                                                                  │
│  销售订单 ──审核──▶ 销售出库单 ──出库──▶ 库存减少 ──结算──▶ 结算单│
│     │                                                           │
│     │ (退货)                                                    │
│     └──▶ 销售退货单 ──审核──▶ 退货入库 ──▶ 库存增加              │
│                                                                  │
└─────────────────────────────────────────────────────────────────┘
```

### 9.3 库存盘点流程

```
┌─────────────────────────────────────────────────────────────────┐
│                        库存盘点流程                               │
├─────────────────────────────────────────────────────────────────┤
│                                                                  │
│  盘点计划 ──▶ 预盘点单 ──▶ 盘点单 ──▶ 库存调整单                  │
│                                        │                        │
│                                        ├── 盘盈 → 增加库存       │
│                                        └── 盘亏 → 减少库存       │
│                                                                  │
└─────────────────────────────────────────────────────────────────┘
```

### 9.4 库存调拨流程

```
┌─────────────────────────────────────────────────────────────────┐
│                        库存调拨流程                               │
├─────────────────────────────────────────────────────────────────┤
│                                                                  │
│  调拨单 ──▶ 出库（减少调出仓库存）──▶ 入库（增加调入仓库存）      │
│                                                                  │
└─────────────────────────────────────────────────────────────────┘
```

### 9.5 事件驱动架构

关键业务操作（如订单审核通过）通过 Spring 事件机制驱动后续流程：

```
订单审核通过
  └──▶ ApprovePassOrderEvent 事件发布
        ├──▶ 更新订单状态
        ├──▶ 更新库存（AddStockEvent / SubStockEvent）
        ├──▶ 发送 MQ 消息（RabbitMQ）
        │     └──▶ OrderDataToChartListener 更新图表数据
        └──▶ 记录操作日志
```

---

## 10. 部署架构

### 10.1 单体部署

```
┌──────────────────────────────────────────────┐
│                 服务器节点                      │
│                                               │
│  ┌──────────────────────────────────┐         │
│  │        xingyun-api.jar           │         │
│  │  (Spring Boot, 端口 8080)        │         │
│  └──────────────────────────────────┘         │
│                                               │
├──────────────────────────────────────────────┤
│                   外部中间件                    │
│  ┌──────┐  ┌──────┐  ┌──────────┐           │
│  │MySQL │  │Redis │  │RabbitMQ  │           │
│  └──────┘  └──────┘  └──────────┘           │
└──────────────────────────────────────────────┘
```

### 10.2 Cloud 部署

```
                          ┌─────────────┐
                          │   Nacos     │
                          │ 注册中心/   │
                          │  配置中心    │
                          └──────┬──────┘
                                 │
┌────────────────────────────────────────────────────────────┐
│                    服务器节点                               │
│                                                            │
│  ┌─────────────────────────┐    ┌──────────────────────┐   │
│  │ xingyun-cloud-gateway   │    │ xingyun-cloud-api    │   │
│  │ (Spring Cloud Gateway)  │───▶│ (Spring Boot)        │   │
│  │ 端口 15000              │    │ 端口 15020           │   │
│  └─────────────────────────┘    └──────────────────────┘   │
│                                                            │
├────────────────────────────────────────────────────────────┤
│                     外部中间件                               │
│  ┌──────┐  ┌──────┐  ┌──────────┐  ┌────────────────────┐ │
│  │MySQL │  │Redis │  │RabbitMQ  │  │ Nacos              │ │
│  └──────┘  └──────┘  └──────────┘  └────────────────────┘ │
└────────────────────────────────────────────────────────────┘
```

---

## 附录

### A. 项目目录结构总览

```
xingyun/
├── pom.xml                        # 父 POM，模块管理
├── README.md                      # 项目说明
├── xingyun-core/                  # 基础依赖与公共模型
├── xingyun-comp/                  # 公共组件服务层
├── xingyun-basedata/              # 基础资料服务层
├── xingyun-sc/                    # 供应链业务服务层
├── xingyun-settle/                # 结算服务层
├── xingyun-chart/                 # 图表服务层
├── xingyun-api/                   # 单体模式启动入口
│   ├── src/main/java/.../XingYunApiApplication.java
│   ├── src/main/resources/application.yml
│   ├── src/main/resources/application-{profile}.yml
│   ├── src/main/resources/db/migration/platform/
│   ├── src/main/resources/db/migration/tenant/
│   ├── Dockerfile
│   └── compose.yaml
└── cloud/
    ├── xingyun-cloud-api/         # Cloud 模式业务服务
    │   ├── src/main/java/.../XingYunCloudApiApplication.java
    │   ├── src/main/resources/application.yml
    │   ├── Dockerfile
    │   └── compose.yaml
    └── xingyun-cloud-gateway/     # Cloud 模式网关
        ├── src/main/java/.../GateWayApplication.java
        ├── src/main/resources/application.yml
        ├── Dockerfile
        └── compose.yaml
```

### B. 各模块代码层结构

每个业务模块（basedata、sc、settle、chart、comp）遵循统一的分层架构：

```
模块名/
├── bo/             # Business Object —— 业务对象，用于组装响应数据
├── controller/     # Controller —— 接收 HTTP 请求
├── dto/            # Data Transfer Object —— 数据传输对象
├── entity/         # Entity —— 数据库实体映射
├── enums/          # Enum —— 枚举定义
├── events/         # Event —— 事件定义与监听器
├── excel/          # Excel —— 导入导出模型与监听器
├── impl/           # ServiceImpl —— 服务实现类
├── mappers/        # Mapper —— MyBatis-Plus 数据访问接口
├── service/        # Service —— 服务接口
└── vo/             # View Object —— 前端请求参数封装
```

### C. 底层 Jugg 框架核心能力

| 能力 | 说明 |
|------|------|
| `BaseEntity` | 基础实体类，提供 `id`、`createBy`、`createTime`、`updateBy`、`updateTime` 等公共字段 |
| `BaseService` | 基础服务接口，提供通用 CRUD 方法 |
| 分布式锁 (`@EnableLock`) | 基于 Redis 的分布式锁 |
| 操作日志 | 自动记录用户操作日志 |
| 数据权限 | 基于数据权限注解的过滤控制 |
| 缓存管理 | 基于 `@Cacheable` 的统一缓存管理 |
| 多租户 | 多数据源路由，租户上下文自动传递 |
| 验证码 | 图形验证码生成与校验 |
| WebSocket | 支持 WebSocket 通信 |
| 编码生成 | 雪花算法 ID 生成器 |
| 参数校验 | 基于 JSR-303 的参数校验封装 |