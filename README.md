# turbo-system

轻量级 PLM 后端：物料主数据 + 多层 BOM + ECN 工程变更 + JWT/RBAC + 审计。
面向「小而完整」的工程实践示例：一个能讲清楚领域模型、状态机、并发控制与工程化配套的 Spring Boot 服务。

[![CI](https://github.com/turbolhjcarry/turbo-system/actions/workflows/ci.yml/badge.svg)](https://github.com/turbolhjcarry/turbo-system/actions/workflows/ci.yml)

## 功能清单

| 能力 | 说明 |
| --- | --- |
| 物料主数据与版本 | 物料以 `part_number` 唯一标识，维护生命周期状态；`part_revisions` 记录版本历史与变更原因 |
| 多层 BOM | 多层展开为树、汇总（同一子件经多条路径到达时数量累加）、反查 where-used、写入时环检测 |
| ECN 工程变更 | 六态（DRAFT/SUBMITTED/REVIEWING/APPROVED/REJECTED/IMPLEMENTED）与六事件显式流转，每次流转写入 `ecn_transitions` 留痕 |
| 认证 | JWT access token + 刷新令牌轮换；刷新令牌只落库 SHA-256 摘要，支持撤销与登出 |
| RBAC | `ADMIN` / `ENGINEER` / `VIEWER` 三种角色，方法级 `@EnableMethodSecurity` + URL 级规则，写操作限 `ADMIN`/`ENGINEER` |
| 审计 | `@Audited` 注解 + AOP 写入 `audit_logs`，记录 actor、action、entityType、entityId、IP 与 requestId |
| 统一错误码 | 数字错误码 + 对应 HTTP 状态，`GlobalExceptionHandler` 统一转换 |
| 请求追踪 | `X-Request-Id` 由 `RequestIdFilter` 注入 MDC，回写响应头，串联日志、审计与错误响应 |
| 缓存 | Caffeine 本地缓存（`maximumSize=1000, expireAfterWrite=10m`），用于读多写少的查询 |
| 接口文档 | springdoc-openapi，Swagger UI 位于 `/swagger-ui.html` |
| 可观测 | Actuator `health` / `info` / `metrics` |

## 架构

```mermaid
flowchart LR
    CLIENT["客户端 / Swagger UI"] --> SEC["Security Filter Chain<br/>JWT 认证 + RBAC"]
    SEC --> CTRL["Controller 层<br/>/api/v1/**"]
    CTRL --> SVC["Service 层<br/>业务规则与事务边界"]
    SVC --> REPO["Repository 层<br/>Spring Data JPA"]
    REPO --> DB[("H2 (dev/test)<br/>MySQL 8 (prod)")]
    SVC -.-> CACHE["Caffeine Cache<br/>本地只读缓存"]
    SVC -.-> AUDIT["Audit Aspect<br/>@Audited"]
    AUDIT --> DB
    SVC -.-> SEQ["sequence_counter<br/>编号原子递增"]
    SEQ --> DB
    FLY["Flyway<br/>db/migration"] --> DB
```

- 请求进入后先经过 `RequestIdFilter`（最高优先级）与 Spring Security 过滤器链，再进入 Controller。
- 事务边界在 Service 层；Controller 只做参数绑定与 DTO 转换。
- 审计不阻塞主流程：`@Audited` 在 AOP 中落库，失败只记录告警，不影响业务返回。

详细模块划分、时序图与算法说明见 [docs/architecture.md](docs/architecture.md)。

## 技术栈

| 分类 | 选型 | 版本 |
| --- | --- | --- |
| 语言 / 运行时 | Java | 17 |
| 框架 | Spring Boot | 3.3.5 |
| Web | Spring MVC + Bean Validation | 随 Boot |
| 安全 | Spring Security + jjwt | jjwt 0.12.6 |
| 持久化 | Spring Data JPA (Hibernate) + Flyway | Boot 管理 / flyway-mysql |
| 数据库 | H2 2.x（dev/test，MySQL 兼容模式）、MySQL 8（prod） | - |
| 缓存 | Caffeine | Boot 管理 |
| 文档 | springdoc-openapi (webmvc-ui) | 2.6.0 |
| 测试 | JUnit 5 + MockMvc + spring-security-test | 随 Boot |
| 构建 | Maven（`finalName=turbo-system`） | 3.9+ |

## 快速开始

环境要求：JDK 17、Maven 3.9 及以上。

```bash
mvn spring-boot:run
```

默认激活 `dev` profile：

- 数据库为 H2 文件库 `./data/turbo`（MySQL 兼容模式），首次启动由 Flyway 建表；`V2__demo_data.sql` 会写入演示物料与 BOM。
- 演示 BOM：`TP-1000 → TP-1100×1、TP-1200×1`；`TP-1200 → TP-1300×2、TP-1400×4`；`TP-1100 → TP-1300×1`（菱形结构，TP-1300 合计 3 件）。

> **演示账号**：`admin` / `Admin@123456`（可用 `TURBO_ADMIN_USERNAME`、`TURBO_ADMIN_PASSWORD`、`TURBO_ADMIN_EMAIL` 覆盖）。
> 该默认口令只用于本地演示，**部署到任何共享或生产环境前必须修改**，并同时替换 `TURBO_JWT_SECRET`。

常用地址：

| 用途 | 地址 |
| --- | --- |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/v3/api-docs |
| 健康检查 | http://localhost:8080/actuator/health |
| H2 控制台（仅 dev） | http://localhost:8080/h2-console （JDBC URL 见 `application-dev.yml`） |

打包：

```bash
mvn -B -DskipTests package
java -jar target/turbo-system.jar
```

## API 一览

统一前缀 `/api/v1`，除登录/刷新/登出外均需 `Authorization: Bearer <accessToken>`。

### 认证

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| POST | `/api/v1/auth/login` | 公开 | 用户名密码登录，返回 accessToken / refreshToken |
| POST | `/api/v1/auth/refresh` | 公开（需有效 refreshToken） | 刷新令牌轮换，旧令牌立即失效 |
| POST | `/api/v1/auth/logout` | 公开（需 refreshToken） | 撤销刷新令牌 |
| GET | `/api/v1/auth/me` | 已认证 | 返回当前用户与角色 |

### 用户管理（ADMIN）

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| POST | `/api/v1/users` | ADMIN | 创建用户，指定角色 |
| GET | `/api/v1/users` | ADMIN | 分页查询用户 |
| PATCH | `/api/v1/users/{id}/role` | ADMIN | 修改角色（ADMIN/ENGINEER/VIEWER） |
| PATCH | `/api/v1/users/{id}/enabled` | ADMIN | 启用/禁用账号 |

### 物料

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| POST | `/api/v1/parts` | ENGINEER / ADMIN | 创建物料，初始状态 DRAFT |
| GET | `/api/v1/parts` | 已认证 | 分页 + 筛选（编码、名称、分类、生命周期状态等） |
| GET | `/api/v1/parts/{id}` | 已认证 | 物料详情 |
| PUT | `/api/v1/parts/{id}` | ENGINEER / ADMIN | 修改物料（仅 DRAFT / IN_WORK 可编辑） |
| GET | `/api/v1/parts/by-number/{partNumber}` | 已认证 | 按物料编码查询，例如 `TP-1000` |
| POST | `/api/v1/parts/{id}/transitions` | ENGINEER / ADMIN | 推进行生命周期状态（非法流转返回 40907） |
| POST | `/api/v1/parts/{id}/revisions` | ENGINEER / ADMIN | 追加版本记录 |
| GET | `/api/v1/parts/{id}/revisions` | 已认证 | 版本历史 |

### BOM

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| POST | `/api/v1/parts/{id}/bom` | ENGINEER / ADMIN | 为父件新增 BOM 行（写入前做环检测） |
| PUT | `/api/v1/bom-lines/{id}` | ENGINEER / ADMIN | 修改 BOM 行（数量、位号、生效期等） |
| DELETE | `/api/v1/bom-lines/{id}` | ENGINEER / ADMIN | 删除 BOM 行 |
| GET | `/api/v1/parts/{id}/bom/tree` | 已认证 | 多层 BOM 树形展开 |
| GET | `/api/v1/parts/{id}/bom/flatten` | 已认证 | 展平并汇总同一子件的累计数量 |
| GET | `/api/v1/parts/{id}/where-used` | 已认证 | 反查直接父件（被哪些物料引用） |

### ECN

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| POST | `/api/v1/ecns` | ENGINEER / ADMIN | 创建变更单（含受影响物料），编号由序列器生成 |
| GET | `/api/v1/ecns` | 已认证 | 分页 + 按状态/优先级/负责人筛选 |
| GET | `/api/v1/ecns/{id}` | 已认证 | 变更单详情（含受影响物料与流转历史） |
| PUT | `/api/v1/ecns/{id}` | ENGINEER / ADMIN | 修改（仅 DRAFT 状态） |
| POST | `/api/v1/ecns/{id}/transitions` | ENGINEER / ADMIN | 流转：SUBMIT / ASSIGN_REVIEW / APPROVE / REJECT / IMPLEMENT / REOPEN |

### 审计（ADMIN）

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/v1/audit-logs` | ADMIN | 分页 + 按 actor / action / entityType / 时间范围筛选 |

## 统一响应格式

成功（`data` 为业务数据）：

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "id": 1,
    "partNumber": "TP-1000"
  },
  "requestId": "9f2c4a1b7e8d4c3f9a0b1c2d3e4f5a6b",
  "timestamp": "2026-01-05T08:30:00Z"
}
```

失败（HTTP 状态与 `code` 对应，`data` 为 null 时因 `non_null` 序列化策略被省略）：

```json
{
  "code": 40403,
  "message": "物料不存在",
  "requestId": "9f2c4a1b7e8d4c3f9a0b1c2d3e4f5a6b",
  "timestamp": "2026-01-05T08:30:01Z"
}
```

参数校验失败时 `data` 携带字段级明细：

```json
{
  "code": 40001,
  "message": "partNumber: 不能为空; quantity: 必须大于 0",
  "data": {
    "partNumber": "不能为空",
    "quantity": "必须大于 0"
  },
  "requestId": "9f2c4a1b7e8d4c3f9a0b1c2d3e4f5a6b",
  "timestamp": "2026-01-05T08:30:02Z"
}
```

`requestId` 取请求头 `X-Request-Id`（缺失或超长时由服务端生成），并同时回写到响应头，可直接用于日志检索与审计关联。

### 错误码分段

| 分段 | 含义 | 具体码 |
| --- | --- | --- |
| 0 | 成功 | `0 ok` |
| 4000x | 请求/参数 | `40001` 参数校验失败、`40002` 请求体格式错误 |
| 4010x | 认证 | `40101` 未认证或凭证失效、`40102` 用户名或密码错误、`40103` 令牌无效/过期、`40104` 刷新令牌失效 |
| 4030x | 权限 | `40301` 无权执行该操作 |
| 404xx | 资源不存在 | `40401` 通用、`40402` 用户、`40403` 物料、`40404` 变更单、`40405` BOM 行 |
| 409xx | 冲突 | `40901` 资源状态冲突、`40902` 用户名占用、`40903` 邮箱占用、`40904` 物料编码已存在、`40905` BOM 关系已存在、`40906` BOM 循环引用、`40907` 当前状态不允许该操作、`40908` 乐观锁冲突、`40909` 并发修改冲突 |
| 4220x | 业务规则 | `42201` 业务规则不满足 |
| 5000x | 服务端 | `50001` 服务器内部错误 |

## 环境变量

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `SERVER_PORT` | `8080` | HTTP 端口 |
| `SPRING_PROFILES_ACTIVE` | `dev` | `dev` / `prod` / `test` |
| `TURBO_JWT_SECRET` | dev 内置演示值 | JWT 签名密钥，HS256 要求至少 32 字节；**生产必须替换** |
| `TURBO_ACCESS_TOKEN_TTL` | `PT15M` | access token 有效期，ISO-8601 Duration |
| `TURBO_REFRESH_TOKEN_TTL` | `P7D` | refresh token 有效期 |
| `TURBO_ADMIN_USERNAME` | `admin` | 引导管理员用户名 |
| `TURBO_ADMIN_PASSWORD` | `Admin@123456` | 引导管理员口令；**生产必须替换** |
| `TURBO_ADMIN_EMAIL` | `admin@turbo.local` | 引导管理员邮箱 |
| `TURBO_BOOTSTRAP_ENABLED` | `true` | 是否在启动时创建引导管理员（生产可按需关闭） |
| `TURBO_CORS_ORIGINS` | `http://localhost:5173,http://localhost:3000` | 允许的跨域来源，逗号分隔 |
| `DB_URL` | `jdbc:mysql://localhost:3306/turbo?...` | 仅 prod 生效的 JDBC URL |
| `DB_USERNAME` | `turbo` | prod 数据库用户 |
| `DB_PASSWORD` | 空 | prod 数据库口令，必须通过环境变量注入 |
| `DB_POOL_SIZE` | `20` | Hikari 最大连接数 |

## 用 curl 体验 BOM 汇总

```bash
# 1) 登录拿 token（需要 jq；没有 jq 时可从响应里手动复制 data.accessToken）
TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"Admin@123456"}' | jq -r '.data.accessToken')

# 2) 按编码取顶层物料，确认 id
curl -s http://localhost:8080/api/v1/parts/by-number/TP-1000 \
  -H "Authorization: Bearer $TOKEN" | jq '.data | {id, partNumber, name}'

# 3) 展平并汇总（id 换成上一步返回的 id，演示数据通常为 1）
curl -s http://localhost:8080/api/v1/parts/1/bom/flatten \
  -H "Authorization: Bearer $TOKEN" | jq '.data'
```

汇总结果中 `TP-1300` 的累计数量为 **3**：`TP-1100×1` 贡献 1，`TP-1200×1` 下 `TP-1300×2` 贡献 2，合计 3；`TP-1400` 为 `TP-1200` 下的 4 件。返回结构示意：

```json
[
  { "partId": 2, "partNumber": "TP-1100", "name": "Motor Controller", "totalQuantity": 1.0000, "unit": "PCS" },
  { "partId": 3, "partNumber": "TP-1200", "name": "Gearbox Housing", "totalQuantity": 1.0000, "unit": "PCS" },
  { "partId": 4, "partNumber": "TP-1300", "name": "Bearing 6204-2RS", "totalQuantity": 3.0000, "unit": "PCS" },
  { "partId": 5, "partNumber": "TP-1400", "name": "Bolt M8x30", "totalQuantity": 4.0000, "unit": "PCS" }
]
```

更完整的端到端示例（建物料 → 建 BOM → 树/汇总/反查 → ECN 六态流转 → 查审计）见 [docs/api-examples.http](docs/api-examples.http)，可直接在 IntelliJ HTTP Client 中顺序执行。

## 生产部署

使用 `docker compose` 启动 MySQL 8 + 应用（prod profile）：

```bash
cp .env.example .env
# 编辑 .env：至少替换 TURBO_JWT_SECRET、DB_PASSWORD、MYSQL_ROOT_PASSWORD、TURBO_ADMIN_PASSWORD
docker compose up -d --build
docker compose logs -f app
```

- 生成密钥：`openssl rand -base64 48`。
- 应用容器以非 root 用户运行，端口 `8080`，JVM 参数通过 `JAVA_OPTS` 注入。
- `app` 依赖 MySQL healthcheck 通过后才启动；数据卷 `mysql-data` 持久化数据库。
- 不使用 compose 时也可直接 `docker build -t turbo-system . && docker run --rm -p 8080:8080 --env-file .env turbo-system`。

## 目录结构

```
turbo-system/
├── .github/workflows/ci.yml        # JDK 17 + Maven 缓存 + mvn verify
├── docs/
│   ├── architecture.md             # 模块、时序、状态机、算法、错误码
│   ├── api-examples.http           # 可直接执行的端到端示例
│   └── adr/                        # 架构决策记录
├── src/main/java/com/turbo/system/
│   ├── common/                     # 统一响应、错误码、异常、请求追踪、审计注解、安全上下文、序列器
│   ├── config/                     # Security、CORS、OpenAPI、JPA Auditing
│   ├── identity/                   # 用户、角色、刷新令牌
│   ├── part/                       # 物料与版本
│   ├── bom/                        # BOM 行与 BOM 算法
│   ├── ecn/                        # 工程变更单与状态机
│   └── audit/                      # 审计日志
├── src/main/resources/
│   ├── application.yml             # 公共配置，profile 开关与 turbo.* 参数
│   ├── application-dev.yml         # H2 文件库
│   ├── application-prod.yml        # MySQL 8 + 连接池
│   └── db/migration/               # V1 建表、V2 演示数据
├── src/test/java/com/turbo/system/ # JUnit 5 + MockMvc 集成测试基座
├── Dockerfile                      # 多阶段构建，非 root 运行
├── docker-compose.yml              # mysql:8.0 + app
├── .env.example                    # 环境变量模板
├── CONTRIBUTING.md                 # 协作约定
└── pom.xml
```

## 设计取舍

- **H2 / MySQL 双 profile**：本地与 CI 无需外部依赖，生产使用 MySQL 8。代价是迁移 SQL 必须保持可移植（不使用 MySQL 专有语法），详见 [ADR-0001](docs/adr/0001-dual-database-profile.md)。
- **ECN 用显式流转而非散落的 if/switch**：允许的 `(from, event) → to` 集中定义，非法流转统一返回 `40907`，每次流转写入 `ecn_transitions`，天然可审计可测试，详见 [ADR-0002](docs/adr/0002-ecn-explicit-state-machine.md)。
- **BOM 环检测用路径集合**：DFS 时维护当前路径上的物料 id 集合，命中即抛 `40906`，空间 O(深度)；与「展开一次 + 顺手检测」同一次遍历完成，避免额外的全图算法。汇总使用累计数量（父件数量 × 子行数量递归向下），菱形结构按路径累加而非去重。
- **乐观锁而非悲观锁**：`Part`、`BomLine`、`User`、`Ecn` 均带 `@Version`，并发写冲突返回 `40908`，由前端提示刷新重试；避免长事务与数据库行锁。
- **编号原子递增 + 唯一约束兜底**：ECN 编号由 `sequence_counter` 的 `UPDATE ... SET counter_value = counter_value + 1` 原子自增，`uk_ecns_code`、`uk_parts_number` 等唯一约束兜住任何残余竞争（映射为 `409xx`）。
- **刷新令牌只存摘要**：库中保存令牌的 SHA-256 十六进制摘要，泄露数据库也无法直接冒用；轮换后旧令牌标记 `revoked`。
- **统一响应 + requestId**：所有响应共用 `ApiResponse`，错误码分段固定，便于前端与网关统一处理。

## Roadmap

- **Redis 缓存**：当前仅 Caffeine 单机缓存，多实例部署时替换为 Redis 以共享缓存与失效。
- **MQ 事件**：ECN 状态变更、BOM 变更发布领域事件，解耦下游通知与报表。
- **BOM 与 ECN 联动生效**：ECN 审批通过/实施时自动应用受影响物料的 BOM 变更（当前 BOM 编辑与 ECN 流程相互独立）。
- **Kubernetes 部署**：在现有镜像与 compose 基础上补充 Helm Chart、探针与 HPA。
- **更细的权限与审批人校验**：按分类/项目维度的数据权限，ECN 审批人约束。

## 文档

- [docs/architecture.md](docs/architecture.md)：模块职责、时序图、状态机、BOM 算法、并发与错误码。
- [docs/api-examples.http](docs/api-examples.http)：端到端 API 示例。
- [docs/adr](docs/adr/)：架构决策记录。
- [CONTRIBUTING.md](CONTRIBUTING.md)：分支、提交与 PR 约定。
