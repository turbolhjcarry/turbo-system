# ADR-0001：开发/测试用 H2，生产用 MySQL 8 的双数据库 profile

- 状态：已采纳
- 日期：2026-12-03
- 相关：`src/main/resources/application.yml`、`application-dev.yml`、`application-prod.yml`、`src/test/resources/application-test.yml`、`src/main/resources/db/migration/**`

## 背景

这是一个轻量的 PLM 后端，需要同时满足两类场景：

1. 本地开发、CI 与集成测试要能「克隆即跑」，不依赖外部数据库服务，测试可重复且快速。
2. 生产环境需要稳定、可运维的关系库，团队标准化选型为 MySQL 8。

同时，表结构由 Flyway 版本化迁移管理（`V1__init_schema.sql`、`V2__demo_data.sql`），不希望为两套数据库维护两份 DDL。

## 决策

- 通过 Spring profile 切换数据源，**同一套迁移脚本**适用于两种数据库：
  - `dev`：H2 2.x 文件库 `./data/turbo`，连接参数 `MODE=MySQL;DATABASE_TO_LOWER=TRUE;AUTO_SERVER=TRUE`，便于本地重启保留数据、同时允许第二个进程连接；
  - `test`：H2 内存库，`DB_CLOSE_DELAY=-1`，每个测试上下文干净启动；
  - `prod`：MySQL 8（`mysql-connector-j`），连接信息全部来自 `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` / `DB_POOL_SIZE`。
- JPA 统一 `ddl-auto: none`，表结构只由 Flyway 负责，避免 Hibernate 在生产自动改表。
- 迁移 SQL 约束为 H2 与 MySQL 的交集：通用类型（`BIGINT`、`VARCHAR`、`DECIMAL(18,4)`、`DATETIME`、`BOOLEAN`、`TEXT`）、标准 `AUTO_INCREMENT`、显式命名约束（`uk_*`、`fk_*`）、单一性索引，不使用 MySQL 专有语法（如 `ENGINE=`、`JSON` 列、生成列）。
- 演示数据 `V2__demo_data.sql` 使用 `INSERT ... SELECT` + 子查询插入，不依赖自增 id 硬编码，保证两种库下都能正确关联。

## 权衡

优点：

- 零外部依赖即可启动与测试，CI 无需起容器，反馈快。
- 迁移脚本只有一份，结构漂移风险低。
- 演示数据随迁移自动加载，方便面试/评审直接体验 BOM 汇总。

代价：

- H2 的 MySQL 兼容模式不等于 MySQL：锁粒度、隔离级别默认值、隐式类型转换、大小写行为仍有差异，dev 下无法完全复现生产并发问题。
- 为保持可移植，放弃部分 MySQL 特性（如 `ON DUPLICATE KEY`、窗口函数之外的方言），复杂查询可能需要先测两边。
- H2 文件库只适合单人本地开发，`AUTO_SERVER` 也不适合当成共享库使用。
- 依赖 Flyway 的 `flyway-mysql` 模块才能在 MySQL 上运行迁移，版本需跟随 Flyway 主版本。

## 后果

- 新增迁移脚本必须在 H2（dev/test）与 MySQL 8 上都能执行；评审时以「双库可用」为验收条件。
- 涉及方言的 Repository 查询（如原生 SQL）必须显式验证两库；优先使用 JPQL/Criteria。
- 上线前应在真实 MySQL 8 上完整跑一遍迁移与冒烟（`docker compose up` 即可获得该环境）。
- 若未来并发/锁定行为成为重点，需要引入 MySQL 的集成测试环境，或考虑 Testcontainers 替换 `test` profile 的数据源。
- 生产明确要求通过环境变量提供 `DB_PASSWORD`，仓库与镜像中不保存任何真实凭据。
