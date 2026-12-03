# ADR-0002：ECN 采用显式状态机（枚举 + 流转规则 + 流转留痕表）

- 状态：已采纳
- 日期：2026-12-03
- 相关：`src/main/java/com/turbo/system/ecn/entity/EcnState.java`、`EcnEvent.java`、`EcnTransition.java`、`ecns` / `ecn_transitions` 表

## 背景

工程变更单（ECN）需要经过「起草 → 提交 → 评审 → 批准/驳回 → 实施」的过程，并满足：

- 状态与事件固定为六态六事件：`DRAFT`、`SUBMITTED`、`REVIEWING`、`APPROVED`、`REJECTED`、`IMPLEMENTED`；事件 `SUBMIT`、`ASSIGN_REVIEW`、`APPROVE`、`REJECT`、`IMPLEMENT`、`REOPEN`。
- 非法流转必须被拒绝，并给出稳定错误码（`40907`），而不是靠 UI 约束。
- 变更过程要可审计：谁在什么时间、依据什么、把单据从哪个状态推到哪个状态。
- 实现要轻量，不引入通用工作流引擎（Activiti/Flowable 等）带来的额外运维与学习成本。

## 决策

1. **枚举建模**：`EcnState`、`EcnEvent` 使用 Java 枚举，数据库以 `VARCHAR(20)` 存字符串（`@Enumerated(EnumType.STRING)`），可读性优先、便于人工排查。
2. **规则集中声明**：允许的 `(fromState, event) -> toState` 组合在 `ecn` 模块内集中定义（表驱动），Service 只做「查规则 → 命中则执行 → 未命中抛 `INVALID_STATE_TRANSITION`」。不把判断散落在多个 `if/switch` 分支里。
3. **流转留痕表**：每次成功流转向 `ecn_transitions` 追加一行（`ecn_id`、`from_state`、`to_state`、`event`、`actor`、`remark`、`created_at`），只增不改。
4. **时间戳落到主表**：`submitted_at`、`decided_at`、`implemented_at` 随对应事件更新，便于列表筛选与报表，不用回查明细表。
5. **与编辑权限联动**：只有 `DRAFT` 可被 `PUT /ecns/{id}` 修改；其他状态修改一律 `40907`。
6. **并发保护**：`Ecn` 带 `@Version`，并发流转时后到者得到 `40908`，不会出现「同一单据被推进两次」。

状态图（六态六事件）：

```
DRAFT --SUBMIT--> SUBMITTED --ASSIGN_REVIEW--> REVIEWING
REVIEWING --APPROVE--> APPROVED --IMPLEMENT--> IMPLEMENTED
REVIEWING --REJECT--> REJECTED --REOPEN--> DRAFT
```

## 权衡

选择显式状态机而非：

- **散落的 if/switch**：可读性差、规则重叠时难排查、难以枚举全部迁移做测试。
- **通用工作流引擎**：能力过剩，需要额外表、部署与管理界面；本项目的流程固定且只有一张单据，收益不足。
- **数据库配置表存规则**：灵活但会引入「改配置即改业务语义」的风险，且缺少版本化与代码评审；当前规则变更频率低，放在代码里更可控。

优点：

- 规则单一来源，六个事件的全部 36 种组合可以被测试逐一覆盖，非法组合统一返回 `40907`。
- 变更轨迹完整，`ecn_transitions` 可支撑审计、追溯与「谁卡在哪一步」的分析。
- 无额外中间件，事务边界简单（更新主表 + 插入流转行同一事务）。

代价：

- 新增状态或事件需要改代码并补迁移（如需扩展表字段），不能纯配置完成。
- `ecn_transitions` 只增不减，长期需要归档策略（当前数据量级可忽略）。
- 流转规则若未来出现按角色/按优先级差异化的审批路径（如 URGENT 跳过评审），集中式规则需要扩展为「规则 + 条件」，复杂度会上升。

## 后果

- `POST /api/v1/ecns/{id}/transitions` 的请求语义是「事件」而非「目标状态」：客户端发送 `event`，服务端决定结果状态，避免客户端伪造状态。
- 非法事件、非法前置状态统一 `40907`；并发冲突 `40908`；单据不存在 `40404`。
- 所有状态变更必须走 transitions 接口，任何直接改 `state` 字段的路径都视为缺陷。
- 新增事件时同步更新本文档的状态图、`docs/architecture.md` 的迁移表，并补充对应单测。
