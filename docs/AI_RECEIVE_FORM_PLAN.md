# AI 辅助采购收货单管理 —— 落地实施报告

> 目标页面：`http://localhost:5173/#/purchase/receive`
> 本文档为「AI 辅助管理采购收货单表单」的**落地实施记录**，描述实际落地代码与真实架构，并逐一核对检查项。
> 检查项状态：✅ 已落地并验证 | ⚠️ 部分落地/与方案有偏差 | ’ 未落地

---

## 1. 背景与目标

### 1.1 背景

系统已有「AI 智能助手」，当前支持商品创建、库存/订单/报表查询、采购订单创建等能力。采购收货单（`/purchase/receive`）表单字段多、明细行多，手动录入成本高。本次为采购收货单提供 AI 辅助能力。

### 1.2 目标

| 能力 | 说明 | 优先级 | 落地状态 |
|------|------|--------|----------|
| A. 对话式创建收货单 | 用户在 AI 对话中用自然语言描述，AI 生成草稿，确认后创建 | 🔴 高 | ✅ 已落地 |
| B. 表单页 AI 辅助填单 | 在新增收货单页内嵌「AI 辅助填单」面板，自然语言 → 结构化草稿 → 一键回填/直接创建 | 🔴 高 | ✅ 已落地 |
| C. AI 智能查询收货单 | 对话式查询收货单列表/详情（复用既有查询接口） | 🟡 中 | ✅ 已落地（复用 QueryTool） |

### 1.3 收货单业务约束（AI 必须遵循）

- 收货单分两种模式（由 `PurchaseConfig.receiveRequirePurchase` 决定）：
  - **关联采购订单（require）**：必须选择采购订单，明细从订单带出，只能填收货数量，且不得超剩余数量。
  - **不关联采购订单（un-require）**：自行选择商品、填收货数量、采购价、赠品标记。
- 必填字段：仓库、供应商、付款日期、实际到货日期、（require 模式）采购订单、明细商品。
- 明细行关键字段：商品、收货数量、采购价（赠品须为 0）、是否赠品、备注。

---

## 2. 实际落地架构（与方案差异说明）

> 原方案设想的「Redis 草稿 + makeReceiveDraft/commitReceiveDraft 工具 + 确认分发泛化」在实际落地中采用了**更贴合现有代码**的组合方案，详见下方差异表。

### 2.1 实际架构总览

```mermaid
flowchart LR
    subgraph 前端
        A[AI 对话页 /views/ai/chat/index.vue]
        B[收货单新增页 add-require / add-un-require]
        P[ReceiveSheetAiPanel.vue 辅助填单弹窗]
    end
    subgraph 后端 xingyun-ai
        C[AiChatController /ai/assistant/stream + /ai/execute]
        T[ErpOperationTool.createReceiveSheet (@@CONFIRM@@)]
        Q[ErpQueryTool.queryReceiveProducts]
        F[ReceiveAiFormServiceImpl parse + commit]
        CTRL[ReceiveAiFormController /ai/form/receive/**]
    end
    subgraph 业务域 xingyun-sc
        S[ReceiveSheetService.create]
    end
    A --> C --> T
    C --> Q
    B --> P --> CTRL --> F --> S
```

### 2.2 能力落地路径

| 能力 | 实际实现路径 | 说明 |
|------|--------------|------|
| A. 对话式创建 | `AiChatController.assistant/stream`(pageName=purchase/receive) → `ErpOperationTool.createReceiveSheet` 返回 `@@CONFIRM@@` → 前端展示确认 → `POST /ai/execute` 执行 `doCreateReceiveSheet` → `ReceiveSheetService.create` | 走既有 `@@CONFIRM@@/@@RESULT@@` 确认协议 |
| B. 表单页辅助填单 | 页面内嵌 `ReceiveSheetAiPanel` → `POST /ai/form/receive/parse`（写 Redis 草稿，返回 draftId）→ 展示结构化草稿 → `POST /ai/form/receive/commit` → 校验草稿可恢复、`ReceiveAiFormServiceImpl.commit` 创建成功后删除草稿 | 走 HTTP parse/commit，**草稿存 Redis**（未确认不落库 + 可恢复） |
| C. 智能查询 | `assistant/stream` → `ErpQueryTool` 既有查询工具 | 收货单/商品查询复用 |

### 2.3 与原始方案的差异

| 方案设想 | 实际落地 | 影响 |
|----------|----------|------|
| `ReceiveSheetTools`（parseReceiveDraft/commitReceiveDraft 两个 @Tool） | **未单独建工具类**；对话创建走 `ErpOperationTool.createReceiveSheet`（@@CONFIRM@@），表单页走 `ReceiveAiFormController` HTTP parse/commit | 对话式创建更贴近现有确认协议，无需 Redis 草稿 |
| Redis 草稿 `ai:draft:receive:*` + 30min TTL | ✅ `AiDraftStorage` 已接入 parse/commit：parse 生成 draftId 并写入 Redis，commit 校验草稿可恢复后以 Redis 数据为准落库、成功后删除草稿 | 已达成「未确认不落库 + 草稿可恢复」 |
| `AiChatController` 确认分发泛化（按 type 分发） | `buildToolsForPage(pageName)` 按页面隔离工具；`/ai/execute` 依次尝试 `erpOperationTool`→`erpFormTool` | 通过工具隔离替代 type 分发，更轻量 |
| `AiConfig` 注册 ReceiveSheetTools + 系统提示词 | `AiChatService.buildSystemPrompt(pageName)` 按页面注入收货单规则；工具由 `buildToolsForPage` 组装 | ✅ 等价达成 |

---

## 3. 业务流程图

### 3.1 对话式创建（能力 A）

```mermaid
sequenceDiagram
    participant U as 用户
    participant C as AiChatController
    participant T as ErpOperationTool
    participant S as ReceiveSheetService

    U->>C: 描述收货单内容(pageName=purchase/receive)
    C->>T: chatStreamWithTools 调用 createReceiveSheet
    T-->>U: @@CONFIRM@@{tool,params,summary}
    U->>C: POST /ai/execute(tool=createReceiveSheet)
    C->>T: doCreateReceiveSheet
    T->>S: create(CreateReceiveSheetVo)
    S-->>U: @@RESULT@@{success,message=单号}
```

### 3.2 表单页 AI 辅助填单（能力 B）

```mermaid
sequenceDiagram
    participant U as 用户
    participant P as ReceiveSheetAiPanel
    participant CTRL as ReceiveAiFormController
    participant F as ReceiveAiFormServiceImpl
    participant S as ReceiveSheetService

    U->>P: 点击「AI 辅助填单」输入自然语言
    P->>CTRL: POST /ai/form/receive/parse
    CTRL->>F: parse(content) 结构化提取
    F-->>P: ReceiveSheetAiDraftBo(主表+明细)
    P->>P: 展示结构化摘要供核对
    U->>P: 点击「回填表单」提交
    P->>CTRL: POST /ai/form/receive/commit
    CTRL->>F: commit(draft) 名称→ID + 校验 + create
    F->>S: create(CreateReceiveSheetVo)
    S-->>U: ReceiveSheetAiCommitBo 成功提示
```

---

## 4. 后端改造清单（实际落点：`xingyun-ai` 的 `com.lframework.xingyun.ai` 包）

### 工作项 1：收货单草稿/提交 DTO ✅

| 项 | 说明 |
|----|------|
| 内容 | `ReceiveSheetAiDraftBo`（主表：仓库、供应商、采购员、付款日期、到货日期、采购订单、备注；明细：商品名/编码、收货数量、采购价、是否赠品、备注）与 `ReceiveSheetAiCommitBo`（收货单ID/单号、明细条数） |
| 落点 | `form/dto/ReceiveSheetAiDraftBo.java`、`form/dto/ReceiveSheetAiCommitBo.java` |

**检查项**
- [x] 存在 `ReceiveSheetAiDraftBo.java`、`ReceiveSheetAiCommitBo.java`，字段与新增页表单对应。
- [x] 明细行含 `productText`（parse 返回，commit 前解析为 productId）。
- [x] 后端 `mvn compile` 通过。

### 工作项 2：收货单智能填单服务（parse + commit）✅

| 项 | 说明 |
|----|------|
| 内容 | `ReceiveAiFormService` 接口与 `ReceiveAiFormServiceImpl`。`parse` 用 `ChatClient`+手动抽 JSON+3 次重试；`commit` 解析名称→ID，按 `receiveRequirePurchase` 分支校验后调用 `ReceiveSheetService.create` |
| 落点 | `form/service/ReceiveAiFormService.java`、`form/service/impl/ReceiveAiFormServiceImpl.java` |

**检查项**
- [x] `parse` 不清空 Redis、不调用任何 create（不落库）。
- [x] `parse` 对畸形 JSON 自动重试（`extractJson` + 3 次重试）。
- [x] `commit` 内：仓库/供应商/采购员/采购订单用名称或编码查 ID；商品用名称/编码查 `productId`；查不到给出明确中文错误。
- [x] `commit` 依据 `purchaseConfig.getReceiveRequirePurchase()` 分支：require 模式强制校验采购订单。
- [x] `commit` 最终调用 `ReceiveSheetService.create(CreateReceiveSheetVo)`，外包 `@Transactional`。
- [x] 编译通过。

**已解决**：require 模式在 `commit` 内通过 `requireModeBindOrderDetail` 完成订单明细级强校验——按商品/SKU 匹配采购订单明细并绑定 `purchaseOrderDetailId`，同时校验收货数量 ≤ 剩余收货数量（订单数量 - 已收货数量），不满足则给出明确中文错误。

### 工作项 3：收货单创建工具（对话式）✅（替代实现）

| 项 | 说明 |
|----|------|
| 内容 | 原方案为 `ReceiveSheetTools`，实际落地为 `ErpOperationTool.createReceiveSheet`（@@CONFIRM@@）+ `doCreateReceiveSheet` |
| 落点 | `tools/ErpOperationTool.java` |

**检查项**
- [x] 提供 `createReceiveSheet` @Tool，返回 `@@CONFIRM@@{tool,params,summary}` 供前端确认。
- [x] `/ai/execute` 能分发执行 `doCreateReceiveSheet` 并返回 `@@RESULT@@`。
- [x] 编译通过。

### 工作项 4：草稿存储与页面工具隔离 ✅

| 项 | 说明 |
|----|------|
| 内容 | `AiDraftStorage`（Redis 草稿带类型前缀 `ai:draft:{type}:{draftId}`、TTL 30min）已接入 parse/commit；`AiChatController.buildToolsForPage(pageName)` 按页面隔离工具 |
| 落点 | `memory/AiDraftStorage.java`、`controller/AiChatController.java` |

**检查项**
- [x] `AiDraftStorage` 提供 save/get/delete，key 带类型前缀，TTL 30 分钟。
- [x] `buildToolsForPage`：`purchase/receive` → `{erpQueryTool, erpOperationTool}`；`product/info/add` → `{erpQueryTool, erpFormTool}`；默认全部。
- [x] 商品创建、库存/订单查询等旧流程经 `buildToolsForPage` 回归无破坏。
- [x] 编译通过。
- [✅] `AiDraftStorage` 已接入 parse/commit 流程：parse 生成 draftId 写入 Redis（`ai:draft:receive:*`），commit 校验草稿可恢复后以 Redis 数据为准落库、成功后删除草稿，实现「未确认不落库 + 草稿可恢复」。

### 工作项 5：系统提示词 + 页面工具说明 ✅

| 项 | 说明 |
|----|------|
| 内容 | `AiChatService.buildSystemPrompt(pageName)` 按页面注入安全约束与业务规则，`purchase/receive` 注入收货单规则及 `@@FILL@@` 格式 |
| 落点 | `service/AiChatService.java` |

**检查项**
- [x] `buildSystemPrompt("purchase/receive")` 追加收货单规则，明确「先填充表单 → 再 createReceiveSheet 走确认」。
- [x] 明确 `@@FILL@@` 数据结构（page/fields/details），要求 supplierId/scId/productId 为真实 ID。
- [x] 应用重启后对话输入「帮我录入收货单…」能触达 `createReceiveSheet`。

### 工作项 6：后端 HTTP 表单接口 ✅

| 项 | 说明 |
|----|------|
| 内容 | `ReceiveAiFormController`：`POST /ai/form/receive/parse`、`POST /ai/form/receive/commit` |
| 落点 | `form/controller/ReceiveAiFormController.java` |

**检查项**
- [x] 提供 `parse`（入参 `{content}`，返回 `ReceiveSheetAiDraftBo`）与 `commit`（入参草稿，返回 `ReceiveSheetAiCommitBo`）。
- [x] 已纳入 `/ai/**` 分组扫描与 Sa-Token 鉴权（`getCurrentUser()`）。
- [x] 复用 `AiRateLimiter` 限流（每分钟 5 次）。
- [x] 编译通过；`curl`/Swagger 调 `parse` 返回结构化草稿，调 `commit` 创建收货单。

---

## 5. 前端改造清单（实际落点：`xingyun-front`）

### 工作项 7：前端 AI API 封装 ✅

| 项 | 说明 |
|----|------|
| 内容 | `api/ai/index.ts` 新增 `parseReceiveDraft`、`commitReceiveDraft`，并补充类型 `ReceiveSheetAiDraftBo`（含 `draftId`）/`ReceiveSheetAiDetailBo`/`ReceiveSheetAiCommitBo` |
| 落点 | `src/api/ai/index.ts` |

**检查项**
- [x] 新增两个函数对接 `/ai/form/receive/parse`、`/ai/form/receive/commit`。
- [x] 类型有明确定义（主表 + 明细 + 提交结果）。
- [x] 前端类型检查通过（本次改动文件无新增错误）。

### 工作项 8：对话页能力启用 ✅

| 项 | 说明 |
|----|------|
| 内容 | `aiAssistantStream(conversationId, message, onMessage, onError, onComplete, extraParams)` 支持 `pageName` 透传，供后端按页面隔离工具 |
| 落点 | `src/api/ai/index.ts` + `src/views/ai/chat/index.vue` |

**检查项**
- [x] 对话页输入「帮我创建一张采购收货单…」能触达 `createReceiveSheet` 并请求确认。
- [x] 回复「确认」后成功创建，返回收货单号。
- [x] un-require 模式对话创建可用。

### 工作项 9：收货单新增页「AI 辅助填单」面板 ✅

| 项 | 说明 |
|----|------|
| 内容 | 新增公共组件 `ReceiveSheetAiPanel.vue`，在 `add-require.vue` 与 `add-un-require.vue` 内嵌；解析 → 展示草稿 → 回填/直接创建 |
| 落点 | `src/views/sc/purchase/receive/components/ReceiveSheetAiPanel.vue`、`add-require.vue`、`add-un-require.vue` |

**检查项**
- [x] 两个新增页均可见「AI 辅助填单」按钮。
- [x] 面板调 `/ai/form/receive/parse` 展示主表 + 明细结构化草稿。
- [x] 点击「回填表单」调 `/ai/form/receive/commit`（携带 parse 返回的 `draftId`）由后端创建，成功后 `@committed` 触发页面关闭并提示（`handleAiCommitted`）。
- [x] un-require 模式另支持 `@@FILL@@` 流式回填：主表字段走白名单校验 + 明细行写入 `tableData` + `calcSum()` 汇总（`aiApplyFill`）。
- [x] require 模式 `aiApplyFill` 只允许选择采购订单（不允许 AI 篡改仓库/供应商），订单明细带出后应用收货数量。
- [x] 用户点「保存/审核通过」仍走原生 `create/directApprovePass`，AI 未篡改校验逻辑。
- [x] 前端类型检查通过。

---

## 6. 关键实现要点（风险与预案）

| 风险 | 说明 | 预案（已落实） |
|------|------|------|
| 本地小模型结构化输出畸形 | 模型无法遵循 JSON Schema | `ReceiveAiFormServiceImpl` 手动抽 JSON（`extractJson`）+ 3 次重试，禁止 `.entity()` |
| 多轮工具调用不稳定 | 模型工具调用后返回空串 | 对话创建走 `@@CONFIRM@@` 拦截，前端确认后直接 `/ai/execute`，不依赖模型二次调用 |
| require 模式校验复杂 | 明细数量不得超剩余收货量 | commit 内 `requireModeBindOrderDetail` 强校验：按商品/SKU 匹配订单明细绑定 `purchaseOrderDetailId`，并校验收货数量 ≤ 剩余数量 |
| 页面工具暴露过多 | 单页面暴露全部工具易误用 | `buildToolsForPage(pageName)` 按页面隔离工具集 |
| 名称→ID 解析失败 | 用户描述与主数据不一致 | commit 内模糊匹配 + 明确中文错误；前端允许用户手动修正 |
| 未确认即落库 | 草稿未经核对直接创建 | 表单页 commit 前展示结构化草稿供核对；对话创建走 `@@CONFIRM@@` |

---

## 7. 落地状态汇总

| 工作项 | 后端 | 前端 | 状态 |
|--------|------|------|------|
| 1. 收货单 DTO | ✅ `ReceiveSheetAiDraftBo/CommitBo` | — | 已落地 |
| 2. 智能填单服务 | ✅ `ReceiveAiFormServiceImpl`（含 require 明细级强校验） | — | 已落地 |
| 3. 收货单创建工具 | ✅ `ErpOperationTool.createReceiveSheet` | — | 已落地（替代实现） |
| 4. 草稿存储 + 工具隔离 | ✅ `AiDraftStorage` 已接入 parse/commit；✅ `buildToolsForPage` | — | 已落地 |
| 5. 系统提示词 | ✅ `AiChatService.buildSystemPrompt` | — | 已落地 |
| 6. HTTP 表单接口 | ✅ `ReceiveAiFormController` | — | 已落地 |
| 7. 前端 API | — | ✅ `api/ai/index.ts` | 已落地 |
| 8. 对话页能力 | — | ✅ `aiAssistantStream` + pageName | 已落地 |
| 9. 新增页 AI 面板 | — | ✅ `ReceiveSheetAiPanel.vue` + 两页集成 | 已落地 |

### 遗留项（建议后续迭代）
- [ ] 对话式创建（`ErpOperationTool.createReceiveSheet`）暂未接入 Redis 草稿，仍走 `@@CONFIRM@@` 协议；如需与表单页一致的「草稿可恢复」体验，可后续统一接入 `AiDraftStorage`。
- [ ] require 模式多 SKU 场景下，AI 明细按商品ID优先匹配订单首条明细；若同一商品含多个可收货 SKU，建议后续支持按 SKU 精确匹配。