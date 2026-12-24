---
name: manage-oj-docs
version: "1.0.1"
description: OJ 项目文档维护与项目设计导览规范。当在本项目中了解或介绍 OJ 项目背景、项目结构、架构设计、模块边界、接口设计、表结构设计或技术选型，或讨论需求范围、开始新功能开发、修改代码、新增或调整 REST API、修改数据库表或 Flyway 脚本、调整任务进度、做验收测试、变更技术选型，以及提到文档管理、写文档、查文档、初始化文档时使用。规定 docs/ 目录地图、只读导览顺序、文档与代码同步规则及自检流程。
---

# OJ 项目文档管理

## 目标

约定 `docs/` 目录结构、只读导览路径、文档模板和同步规则，使维护者能快速准确理解项目设计，并使文档与后端代码保持一致。

## 运行位置与脚本调用约定

本 Skill 源目录统一存放在 `<项目根>/.qoder/skills/manage-oj-docs/`（该路径只是存放位置，内容本身不绑定特定智能体厂商）。在 Qoder 中也可被安装为用户级 Skill（如 `~/.qoder-cn/skills/manage-oj-docs/`）；其他智能体（Claude Code、Codex、Cursor、Copilot、Gemini CLI 等）可通过根目录 `AGENTS.md` 的指引直接阅读本 `SKILL.md` 并运行脚本。因此：

- 下文所有脚本路径均指**本 SKILL.md 所在目录（Skill Base Directory）下的绝对路径**，不要写死项目内 `.qoder/skills/...` 相对路径。
- 调用脚本时显式传 `--root <OJ 项目根目录绝对路径>`；不传时脚本会自动从当前工作目录向上查找包含 `docs/INDEX.md` 或 `TECH_STACK.md` 的目录。
- **只读了解项目设计时**：若当前工作区没有 `docs/`（例如只安装了 Skill 文件夹），直接阅读本 Skill 目录下的 `assets/baseline/` 快照，**不要**往工作区写入文件。
- **只有用户明确要求初始化或补齐文档时**，才执行 `python3 <SKILL_BASE_DIR>/scripts/bootstrap_docs.py --root <项目根>` 从包内快照补齐缺失文档（默认只补缺失文件、绝不覆盖已有文件），再阅读 `docs/INDEX.md`。

## 文档目录地图（位于项目根目录 `docs/` 下）

| 路径 | 内容 | 何时读写 |
|---|---|---|
| `TECH_STACK.md`（项目根目录） | 技术选型 | 技术栈变更时更新（重大偏离先写 ADR） |
| `docs/INDEX.md` | 文档总索引、当前里程碑、文档状态看板；所有新增 md 必须在此登记相对链接 | 新增/移动文档、里程碑切换时 |
| `docs/requirements/phase-1.md` | 首期范围、角色权限矩阵、验收口径、明确不做项 | 需求范围确认或变更时 |
| `docs/research/<topic>.md` | 早期调研、竞品分析、全量功能愿景等背景素材（需在文首注明非当期范围契约，并链接 `requirements/`） | 收到新调研/需求来源材料时归档，不得散落项目根目录 |
| `docs/architecture/overview.md` | Maven 模块边界、包结构、部署拓扑、登录/上传/评测调用时序 | 新增模块或跨模块流程变化时 |
| `docs/architecture/sandbox.md` | 沙箱隔离参数、评测镜像与工具链版本、时间与内存统计口径 | 调整沙箱/评测逻辑或镜像时 |
| `docs/database/schema.md` | 表清单、字段含义与约束、索引、枚举值说明 | 每次新增或修改 Flyway 迁移脚本时 |
| `docs/api/conventions.md` | 统一响应体、错误码段位、分页参数、JWT/Refresh Cookie 约定、角色鉴权规则 | 接口公共约定变化时 |
| `docs/api/<module>.md` | 各模块 REST 接口契约（当前模块：`auth`、`users`、`problems`、`testdata`、`submissions`） | 新增、修改或废弃任何 Controller 接口时 |
| `docs/testing/acceptance.md` | 后端验收用例清单（对应测试类/方法或 `.http` 用例）与实际执行结果 | 跑完测试或验收后更新 |
| `docs/progress/roadmap.md` | 里程碑拆解、任务状态表、当前下一步、阻塞项 | 开始任务、完成任务、发现阻塞时 |
| `docs/decisions/NNNN-title.md` | ADR 架构决策记录（四位递增编号） | 推翻既有决策、偏离选型、做重要取舍时 |
| `docs/CHANGELOG.md` | 文档与范围变更流水（按日期倒序追加） | 范围或接口契约发生实质变更时 |

## 快速理解项目（只读导览）

1. **事实来源优先级**：只要当前仓库存在 `docs/` 与 `TECH_STACK.md`，一律以**仓库内当前文件**为准；`assets/baseline/` 只是打包时的离线快照，绝不用于覆盖仓库已有文档。
2. **按需阅读，够用就停**：不要一次性把全部文档塞进上下文，按下面的顺序逐层深入：

| 维护者想了解的内容 | 阅读顺序（位于项目根目录） |
|---|---|
| 项目全貌、当前里程碑与文档入口 | `docs/INDEX.md`（含“快速定位规则”表）→ `docs/progress/roadmap.md` |
| 首期做什么、不做什么、角色权限 | `docs/requirements/phase-1.md` |
| 技术栈与关键技术约束 | `TECH_STACK.md`（偏离选型的原因查 `docs/decisions/`） |
| 模块划分、包结构、部署拓扑、登录/上传/评测调用链 | `docs/architecture/overview.md` |
| 评测机隔离、镜像、编译运行与时间内存口径 | `docs/architecture/sandbox.md` |
| 表结构、索引、枚举与 Redis 数据模型 | `docs/database/schema.md` |
| 接口通用约定与某模块接口 | `docs/api/conventions.md` + 对应的 `docs/api/<module>.md` |
| 关键架构取舍的原因 | `docs/decisions/` 下对应 ADR |

3. `docs/research/` 下的调研资料只代表早期愿景与背景，**不得当作首期范围或验收依据**；判断范围以 `docs/requirements/phase-1.md` 为准。

## 执行流程

### 1. 改代码之前（先读后写）

1. 读 `docs/INDEX.md` 和 `docs/progress/roadmap.md`，确认当前里程碑、正在做的任务与下一步。
2. 读本次涉及模块的 `docs/api/<module>.md`、`docs/database/schema.md` 相关段落，以及 `docs/requirements/phase-1.md` 的边界。不凭聊天记忆臆造字段名、接口路径或角色权限。
3. 若是新功能或需求有歧义：先把规格补进 `docs/requirements/` 或对应模块文档（可用 `assets/templates/feature-spec.md`），接口先写契约草稿，再写代码。

### 2. 写代码过程中（契约对齐）

- **接口事实与契约一致**：Controller 的路径、请求/响应 DTO 字段名、校验注解、状态码、错误码必须与 `docs/api/<module>.md` 一致。实现中发现契约不合理时，改代码的同时改文档，并在 `docs/CHANGELOG.md` 记一笔。
- **数据库与文档一致**：表结构以 `src/main/resources/db/migration/` 下的 Flyway SQL 为执行事实（命名 `V<n>__<desc>.sql`，版本号严格递增、不修改已合并的历史迁移文件）；`docs/database/schema.md` 必须同步描述新表/新列/新索引和枚举值。
- **技术选型不跑偏**：以根目录 `TECH_STACK.md` 为准（JDK 21、Spring Boot 3、Spring Security 6 + JWT、MyBatis-Plus、Flyway、MySQL 8、Redis 7、RabbitMQ、阿里云 OSS Java SDK V2 `0.6.2`）。若确需偏离，先按 `assets/templates/adr.md` 新增 ADR 再实施。
- **不做前端**：当前阶段只做后端。不生成 React/Vue 页面或前端工程；接口联调产物用 OpenAPI（springdoc-openapi）、`curl` 示例或 IntelliJ `.http` 文件。

### 3. 完成代码后同步更新文档

在宣布任务完成之前完成以下检查与更新：

1. 接口有变化 → 更新 `docs/api/<module>.md`（用 `assets/templates/api-doc.md` 的接口条目格式），并附上可运行的 `curl` 或 `.http` 请求示例。
2. 表/字段变化 → 更新 `docs/database/schema.md`。
3. 任务有推进 → 更新 `docs/progress/roadmap.md` 中对应任务状态（只允许 `TODO`、`DOING`、`DONE`、`BLOCKED`）。标 `DONE` 的前提是对应测试或验收命令**实际运行通过**；未跑通只能保持 `DOING` 并在备注写明原因。
4. 测试/验收执行过 → 把执行命令与通过情况写入 `docs/testing/acceptance.md`。
5. 范围、接口契约或选型发生较大变化 → 在 `docs/CHANGELOG.md` 顶部追加一行记录，并同步 `docs/INDEX.md` 的看板。

### 4. 自检

运行 `python3 <SKILL_BASE_DIR>/scripts/check_docs.py --root <项目根>` 检查文档内部相对链接、任务状态枚举和索引登记，确认输出 `OK`。

## 写作规范

- 全部使用中文；**表格优先**，短句，不写大段废话；不贴整段 Java 源码，只写字段表、关键约束与请求示例。
- 文档之间一律使用相对路径链接（例如从 `docs/api/auth.md` 链接表结构写 `../database/schema.md`），保证 GitHub/IDE 可直接跳转。
- 安全约束写进接口契约：测试数据的 Object Key、OSS 凭证和预签名下载 URL 不返回给普通前端或选手接口；Worker 下载链接只在服务端内部或授权任务链路使用。

## 资源

- `assets/templates/feature-spec.md`：功能模块需求与设计规格模板
- `assets/templates/api-doc.md`：模块 REST API 文档模板
- `assets/templates/adr.md`：架构决策记录（ADR）模板
- `assets/baseline/`（打包分发时自动注入当前 `TECH_STACK.md` 与 `docs/` 快照）：供 `bootstrap_docs.py` 在新工作区补齐缺失文档
- `scripts/check_docs.py`：文档链接、任务状态、INDEX 登记自检脚本（支持 `--root`）
- `scripts/bootstrap_docs.py`：从 `assets/baseline/` 按项目相对路径补齐缺失 `TECH_STACK.md` 与 `docs/` 文件（默认不覆盖已有文件）
