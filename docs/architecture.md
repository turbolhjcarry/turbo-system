# 架构说明

本文描述 turbo-system 的模块划分、主要请求链路、ECN 状态机、BOM 算法与一致性策略。
数据库结构以 `src/main/resources/db/migration/V1__init_schema.sql` 为准，配置以 `application*.yml` 为准。

## 1. 模块职责

| 模块（包） | 职责 | 关键类 / 表 |
| --- | --- | --- |
| `identity` | 用户、角色、刷新令牌；登录、轮换、登出 | `User`、`Role`、`RefreshToken`、`users`、`refresh_tokens` |
| `part` | 物料主数据与版本历史、生命周期状态 | `Part`、`PartRevision`、`LifecycleState`、`parts`、`part_revisions` |
| `bom` | BOM 行维护、树展开、汇总、反查、环检测 | `BomLine`、`bom_lines` |
| `ecn` | 工程变更单、受影响物料、状态机与流转记录 | `Ecn`、`EcnAffectedItem`、`EcnTransition`、`EcnState`、`EcnEvent`、`ChangeType`、`EcnPriority` |
| `audit` | 审计日志写入与查询 | `AuditLog`、`audit_logs` |
| `common` | 统一响应、错误码、异常处理、请求追踪、安全上下文、审计注解、编号序列 | `ApiResponse`、`PageResponse`、`ErrorCode`、`GlobalExceptionHandler`、`BusinessException`、`RequestIdFilter`、`SecurityUtils`、`UserPrincipal`、`Audited`、`SequenceCounter` |
| `config` | 安全链、CORS、OpenAPI、JPA Auditing | `SecurityConfig`、`CorsConfig`、`OpenApiConfig`、`JpaAuditingConfig` |

分层约定：

- **Controller**：仅做参数绑定、权限注解与 DTO 转换，不写业务规则。
- **Service**：事务边界（`@Transactional`）、业务规则、状态机校验、缓存读写。
- **Repository**：Spring Data JPA 接口，复杂查询走 `JpaSpecificationExecutor` 动态条件。
- **Entity**：与 Flyway 建表脚本一一对应（`ddl-auto: none`，Hibernate 不建表）。

横切关注点：

- `RequestIdFilter`（`Ordered.HIGHEST_PRECEDENCE`）为每个请求生成/透传 `X-Request-Id` 写入 MDC，并回写响应头。
- `GlobalExceptionHandler` 把所有异常收敛为 `ApiResponse`，HTTP 状态取 `ErrorCode.status`。
- `@Audited(action, entityType)` 通过 AOP 在方法成功后落 `audit_logs`。
- Caffeine 缓存由 `@EnableCaching` + `spring.cache.type=caffeine` 提供，仅用于读多写少的查询结果。

## 2. 请求链路

通用链路：

```
Client
  -> RequestIdFilter            (生成 requestId, 写入 MDC, 回写响应头)
  -> Spring Security 过滤链      (JWT 解析 -> UserPrincipal + ROLE_* 权限)
  -> Controller                  (@PreAuthorize 方法级授权 + @Valid 参数校验)
  -> Service                     (@Transactional 事务)
  -> Repository                  (Spring Data JPA)
  -> H2 / MySQL 8                (Flyway 管理表结构)
```

异常统一在 `GlobalExceptionHandler` 转换为 `ApiResponse`；审计在 AOP 中旁路写入。

### 2.1 登录

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant RID as RequestIdFilter
    participant AC as AuthController
    participant AS as AuthService
    participant UR as UserRepository
    participant PE as PasswordEncoder
    participant TS as TokenService
    participant TR as RefreshTokenRepository
    participant DB as Database

    C->>RID: POST /api/v1/auth/login
    RID->>AC: 带 requestId 转发
    AC->>AS: login(username, password)
    AS->>UR: findByUsername(username)
    UR-->>AS: User 或空
    alt 用户不存在或已禁用
        AS-->>AC: BusinessException(BAD_CREDENTIALS 40102)
        AC-->>C: 401 ApiResponse(code=40102)
    else 密码校验失败
        AS->>PE: matches(raw, passwordHash)
        PE-->>AS: false
        AS-->>AC: BusinessException(BAD_CREDENTIALS 40102)
        AC-->>C: 401 ApiResponse(code=40102)
    else 校验通过
        AS->>PE: matches(raw, passwordHash)
        PE-->>AS: true
        AS->>TS: issueAccessToken(user)
        TS-->>AS: accessToken (HS256, TTL 15m)
        AS->>AS: 生成 refreshToken 明文
        AS->>TR: save(tokenHash=SHA-256, expiresAt, revoked=false)
        TR->>DB: INSERT refresh_tokens
        AS-->>AC: LoginResult(accessToken, refreshToken)
        AC-->>C: 200 ApiResponse(data)
    end
```

刷新令牌轮换：`POST /api/v1/auth/refresh` 校验摘要命中且未撤销、未过期，随后将旧记录置 `revoked=true` 并写入新的 refresh token；重复使用旧令牌返回 `40104`。

### 2.2 BOM 展平与汇总

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant CT as BomController
    participant BS as BomService
    participant PR as PartRepository
    participant BR as BomLineRepository
    participant CA as CaffeineCache
    participant DB as Database

    C->>CT: GET /api/v1/parts/{id}/bom/flatten
    CT->>BS: flatten(partId)
    BS->>PR: findById(partId)
    PR-->>BS: Part 或空
    alt 物料不存在
        BS-->>CT: BusinessException(PART_NOT_FOUND 40403)
        CT-->>C: 404 ApiResponse(code=40403)
    else 物料存在
        BS->>CA: 查 flattened:{partId}
        alt 命中
            CA-->>BS: 已汇总行
        else 未命中
            BS->>BR: findByParentPartIdOrderByIdAsc(root)
            BR-->>BS: 第一层 BOM 行
            loop 深度优先逐层展开
                BS->>BS: 路径集合检测环
                BS->>BR: 查询当前子件的 BOM 行
                BR-->>BS: 子层 BOM 行
                BS->>BS: 累计数量 = 父累计数量 × 行数量
            end
            BS->>CA: 写入 flattened:{partId}
        end
        BS-->>CT: 汇总行列表
        CT-->>C: 200 ApiResponse(data)
    end
```

树展开（`/bom/tree`）与反查（`/where-used`）同样只读、可缓存；写操作（新增/修改/删除 BOM 行）必须使相关父件的缓存失效，避免读到过期结构。

## 3. ECN 状态机

六个状态、六个事件，全部 `(from, event) -> to` 规则集中定义在 `ecn` 模块内，无隐含迁移：

```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> SUBMITTED: SUBMIT
    SUBMITTED --> REVIEWING: ASSIGN_REVIEW
    REVIEWING --> APPROVED: APPROVE
    REVIEWING --> REJECTED: REJECT
    APPROVED --> IMPLEMENTED: IMPLEMENT
    REJECTED --> DRAFT: REOPEN
    IMPLEMENTED --> [*]
```

| 事件 | 允许的前置状态 | 目标状态 | 语义 |
| --- | --- | --- | --- |
| `SUBMIT` | `DRAFT` | `SUBMITTED` | 提交变更单，记录 `submitted_at` |
| `ASSIGN_REVIEW` | `SUBMITTED` | `REVIEWING` | 指派评审人，记录 `assignee_id/assignee_name` |
| `APPROVE` | `REVIEWING` | `APPROVED` | 评审通过，记录 `decided_at` |
| `REJECT` | `REVIEWING` | `REJECTED` | 评审驳回，记录 `decided_at` |
| `IMPLEMENT` | `APPROVED` | `IMPLEMENTED` | 变更实施，记录 `implemented_at` |
| `REOPEN` | `REJECTED` | `DRAFT` | 退回草稿重新编辑 |

约束与行为：

- 非法 `(当前状态, 事件)` 组合返回 `40907`（HTTP 409），不修改任何字段。
- 每次成功流转追加一条 `ecn_transitions`（`from_state`、`to_state`、`event`、`actor`、`remark`、`created_at`），只增不改，构成完整变更轨迹。
- `Ecn` 只有 `DRAFT` 状态可被 `PUT /ecns/{id}` 修改，其他状态返回 `40907`。
- 并发的两次流转由 `@Version` 拦住后到者，返回 `40908`。

## 4. BOM 算法

数据结构：`bom_lines(parent_part_id, child_part_id, quantity DECIMAL(18,4), ...)`，`uk_bom_lines_parent_child` 保证同一父子关系只有一行。

### 4.1 树展开（`/bom/tree`）

对父件递归查子行；节点输出 `partId`、`partNumber`、`name`、`revision`、`quantity`、`children`，层级由嵌套结构隐含，不单独返回 level 或 findNumber。`quantity` 是该节点在直接父件下的单件用量，不是累计值。单层子件只查一次 `findByParentPartIdOrderByIdAsc`，按 `id` 升序保证结果稳定（便于快照对比与测试）。

### 4.2 汇总（`/bom/flatten`）

深度优先遍历，累计数量 `acc(child) = Σ acc(parent) × line.quantity`。同一子件经多条路径到达时**累加**，不做去重——演示数据中 `TP-1300` 同时出现在 `TP-1100` 与 `TP-1200` 下：

```
TP-1000
├── TP-1100 ×1  -> TP-1300 ×1   => TP-1300 贡献 1
└── TP-1200 ×1  -> TP-1300 ×2   => TP-1300 贡献 2
                -> TP-1400 ×4   => TP-1400 合计 4
TP-1300 合计 = 1 + 2 = 3
```

数量使用 `BigDecimal`（库中 `DECIMAL(18,4)`），避免浮点误差；汇总结果保留原始精度，不做四舍五入截断。

### 4.3 环检测

写入 BOM 行前做环检测：从待插入的 `child` 出发沿 BOM 向下搜索，若可达 `parent`，则说明插入会形成环，返回 `40906`。

展开/汇总时同样使用**路径集合**（`Set<Long>`）保护：DFS 进入节点前加入集合、回溯时移除，命中集合即视为环。相较「先拓扑排序再展开」，路径集合：

- 只需 O(深度) 额外空间，不需要建整图；
- 与展开共用同一次遍历，避免重复查询；
- 能对历史脏数据（绕过校验写入的环）提供兜底，防止无限递归。

反查（`/where-used`）沿 `child_part_id` 向上查直接父件（`findByChildPartId` + `countByChildPartId` 用于判断是否仍被引用）；如需完整上层路径可在此基础上做同样的 DFS。

### 4.4 复杂度

单次展开查询次数与 BOM 行数同阶（每层一次 `findByParentPartId`），时间复杂度 O(V + E)，V 为可达物料数、E 为可达 BOM 行数。缓存命中时退化为 O(1) 读取。

## 5. 并发与一致性

| 机制 | 位置 | 行为 |
| --- | --- | --- |
| 乐观锁 `@Version` | `Part`、`BomLine`、`User`、`Ecn` | 版本不匹配抛 `OptimisticLockingFailureException`，统一映射为 `40908`；前端刷新后重试 |
| 编号原子递增 | `sequence_counter` + `UPDATE ... SET counter_value = counter_value + 1` | ECN 编号（`code`，由序列名 `ECN` 生成）在数据库端原子自增，避免「先查后写」竞态；`V2` 初始化 `ECN=0` |
| 唯一约束兜底 | `uk_ecns_code`、`uk_parts_number`、`uk_users_username`、`uk_users_email`、`uk_bom_lines_parent_child`、`uk_part_revisions_part_rev`、`uk_refresh_tokens_hash` | 任何残余竞争由数据库拒绝，`DataIntegrityViolationException` 映射为 `40901`（业务层可提前给出更精确的 `40902`/`40904` 等） |
| 事务边界 | Service 层 `@Transactional` | 一次流转 = 更新 `ecns` + 插入 `ecn_transitions`，同事务提交 |
| 刷新令牌轮换 | `refresh_tokens` | 旧令牌 `revoked=true` 后不可复用，重复使用返回 `40104` |
| 缓存一致性 | Caffeine（10 分钟写过期） | 写操作主动失效相关键，过期时间作为最终兜底 |

已知限制：

- Caffeine 为进程内缓存，多实例部署时各实例缓存独立（见 Roadmap 的 Redis 方案）。
- H2 与 MySQL 的锁/隔离级别细节不同，dev 下无法完全复现生产并发行为，关键并发路径依赖集成测试与唯一约束保障。

## 6. 缓存策略

- 配置：`spring.cache.type=caffeine`，`maximumSize=1000`，`expireAfterWrite=10m`。
- 适用：按编码查物料、BOM 树/汇总等读多写少、可容忍短暂过期的查询。
- 不适用：审计日志分页查询、ECN 详情等强实时/带权限上下文的数据，避免缓存泄露与一致性问题。
- 失效：BOM 行增删改、物料状态流转后主动驱逐对应键。

## 7. 错误码表

| code | HTTP | 枚举 | 含义 |
| --- | --- | --- | --- |
| 0 | 200 | `OK` | 成功 |
| 40001 | 400 | `VALIDATION_FAILED` | 参数校验失败（`data` 含字段明细） |
| 40002 | 400 | `MALFORMED_REQUEST` | 请求体格式错误 / 参数类型不匹配 |
| 40101 | 401 | `UNAUTHORIZED` | 未认证或凭证已失效 |
| 40102 | 401 | `BAD_CREDENTIALS` | 用户名或密码错误 |
| 40103 | 401 | `TOKEN_INVALID` | 令牌无效或已过期 |
| 40104 | 401 | `REFRESH_TOKEN_REVOKED` | 刷新令牌已失效 |
| 40301 | 403 | `FORBIDDEN` | 无权执行该操作 |
| 40401 | 404 | `NOT_FOUND` | 资源不存在 |
| 40402 | 404 | `USER_NOT_FOUND` | 用户不存在 |
| 40403 | 404 | `PART_NOT_FOUND` | 物料不存在 |
| 40404 | 404 | `ECN_NOT_FOUND` | 变更单不存在 |
| 40405 | 404 | `BOM_LINE_NOT_FOUND` | BOM 行不存在 |
| 40901 | 409 | `CONFLICT` | 资源状态冲突 / 数据约束冲突 |
| 40902 | 409 | `USERNAME_TAKEN` | 用户名已被占用 |
| 40903 | 409 | `EMAIL_TAKEN` | 邮箱已被占用 |
| 40904 | 409 | `PART_NUMBER_TAKEN` | 物料编码已存在 |
| 40905 | 409 | `BOM_LINE_EXISTS` | 该 BOM 关系已存在 |
| 40906 | 409 | `BOM_CYCLE_DETECTED` | BOM 结构存在循环引用 |
| 40907 | 409 | `INVALID_STATE_TRANSITION` | 当前状态不允许该操作 |
| 40908 | 409 | `OPTIMISTIC_LOCK_CONFLICT` | 乐观锁冲突，需刷新重试 |
| 40909 | 409 | `CONCURRENT_MODIFICATION` | 并发修改冲突 |
| 42201 | 422 | `BUSINESS_RULE_VIOLATION` | 业务规则不满足 |
| 50001 | 500 | `INTERNAL_ERROR` | 服务器内部错误 |

## 8. 配置分层

| 文件 | 内容 |
| --- | --- |
| `application.yml` | 端口、profile 激活、Jackson（`non_null`、ISO-8601 时间）、JPA（`ddl-auto: none`、UTC）、Flyway、Caffeine 规格、Actuator、springdoc、`turbo.*`（JWT TTL、CORS、bootstrap 管理员） |
| `application-dev.yml` | H2 文件库 `./data/turbo`（`MODE=MySQL`、`DATABASE_TO_LOWER=TRUE`、`AUTO_SERVER=TRUE`），开启 `/h2-console` |
| `application-prod.yml` | MySQL 8 JDBC URL（全部由 `DB_*` 环境变量注入）、Hikari 连接池、关闭 H2 控制台、`forward-headers-strategy: framework` |
| `application-test.yml` | H2 内存库、关闭 bootstrap 管理员、固定测试密钥 |

`turbo.bootstrap.enabled=true` 时应用启动会确保引导管理员存在，账号密码来自 `TURBO_ADMIN_USERNAME` / `TURBO_ADMIN_PASSWORD` / `TURBO_ADMIN_EMAIL`，生产环境必须覆盖默认值。
