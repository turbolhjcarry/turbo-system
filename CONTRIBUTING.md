# 贡献指南

## 分支命名

从 `develop` 切出，命名遵循 `类型/简短描述`：

| 前缀 | 用途 | 示例 |
| --- | --- | --- |
| `feat/` | 新功能 | `feat/ecn-transitions` |
| `fix/` | 缺陷修复 | `fix/bom-cycle-detection` |
| `chore/` | 构建、依赖、配置等杂项 | `chore/upgrade-flyway` |
| `docs/` | 文档与注释 | `docs/architecture` |

合并目标为 `develop`，发布时由 `develop` 进入 `main`。

## 提交信息（Conventional Commits）

格式：`<type>(<scope>): <subject>`

- 常用 `type`：`feat`、`fix`、`docs`、`test`、`refactor`、`build`、`ci`、`chore`。
- `scope` 取模块名：`identity`、`part`、`bom`、`ecn`、`audit`、`common`、`config`。
- `subject` 简洁描述变更意图，中文即可，不加句号。
- 破坏性变更在正文加 `BREAKING CHANGE:` 段。

示例：

```
feat(bom): 展开时按路径集合检测循环引用
fix(ecn): 修正 REJECT 后无法重新提交的问题
docs: 补充 README 与架构说明
```

## 提交前自检

```bash
# 编译 + 全部测试（CI 使用同一命令）
mvn -B verify

# 只跑某个测试类
mvn -B test -Dtest=BomServiceTest

# 仅打包（跳过测试，用于本地快速验证）
mvn -B -DskipTests package
```

约定：

- 至少保证 `mvn -B verify` 通过再提 PR；测试失败请上传对应报告而不是跳过。
- 代码风格遵循 `.editorconfig`（UTF-8、LF、4 空格缩进；YAML/JSON 用 2 空格）。
- 新增数据库结构必须走 `src/main/resources/db/migration/` 的新版本脚本，禁止修改已发布的 `V*` 脚本。
- 迁移脚本需在 H2（dev/test）与 MySQL 8 上均可执行，参考 `docs/adr/0001-dual-database-profile.md`。

## PR 流程

1. 确认关联的 issue 或需求背景，PR 描述写清「为什么改」而非只写「改了什么」。
2. 填写变更摘要、影响范围、验证方式（命令与结果截图/日志）。
3. 涉及接口变更时同步更新 `README.md` 的 API 表与 `docs/api-examples.http`。
4. 涉及架构取舍时新增 ADR（`docs/adr/NNNN-标题.md`），而不是只写在 PR 评论里。
5. 至少 1 位 reviewer 通过，CI（`.github/workflows/ci.yml`）全绿后合并；优先 squash 合并保持历史清晰。
6. 不要提交任何真实凭据；`.env` 已被忽略，示例值只能放在 `.env.example`。

## 文档同步清单

- 新增/修改接口 → `README.md` API 一览 + `docs/api-examples.http`
- 新增环境变量 → `README.md` 环境变量表 + `application*.yml`
- 修改状态机或失败语义 → `docs/architecture.md` + 相关 ADR
- 修改部署方式 → `Dockerfile`、`docker-compose.yml`、`README.md` 部署一节
