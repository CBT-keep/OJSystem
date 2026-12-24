# AGENTS.md — 智能体通用入口（跨工具）

本文件面向所有编程智能体（Qoder、Claude Code、Codex、Cursor、GitHub Copilot、Gemini CLI 等）。`.qoder/` 只是本仓库选用的 Skill 存放路径，里面的规则与脚本均可跨工具使用。

## 项目一句话

校内/班级在线评测系统（OJ）。**当前阶段只做后端，不做前端**；当前处于设计文档就绪、准备工程初始化阶段（实时进度以 [docs/progress/roadmap.md](docs/progress/roadmap.md) 和 [docs/INDEX.md](docs/INDEX.md) 为准）。技术栈以 [TECH_STACK.md](TECH_STACK.md) 为唯一准绳（JDK 21、Spring Boot 3、Spring Security 6 + JWT、MyBatis-Plus、Flyway、MySQL 8、Redis 7、RabbitMQ、阿里云 OSS）。

## 目录速览

```text
.
├── AGENTS.md / CLAUDE.md              # 跨工具入口（CLAUDE.md 直接导入本文件）
├── TECH_STACK.md                      # 技术选型准绳
├── docs/                              # 项目设计与契约文档（唯一事实来源）
└── .qoder/skills/manage-oj-docs/      # 文档维护与导览 Skill（厂商中立，含 Python 脚本）
    ├── SKILL.md                       # 完整维护规范与只读导览流程
    ├── scripts/                       # check_docs.py / bootstrap_docs.py / package.py
    └── assets/                        # 写作模板（打包时注入 baseline 快照）
```

## 快速理解项目（只读，不写入任何文件）

按需逐层阅读，够用就停，不要一次性读取全部文档：

| 想了解的内容 | 阅读顺序 |
|---|---|
| 项目全貌与导航 | [docs/INDEX.md](docs/INDEX.md)（含“快速定位规则”表）→ [docs/progress/roadmap.md](docs/progress/roadmap.md) |
| 首期范围、权限矩阵、明确不做项 | [docs/requirements/phase-1.md](docs/requirements/phase-1.md) |
| 模块边界、包结构、部署拓扑、调用时序 | [docs/architecture/overview.md](docs/architecture/overview.md) |
| 评测沙箱与判题口径 | [docs/architecture/sandbox.md](docs/architecture/sandbox.md) |
| 数据库表、索引、枚举 | [docs/database/schema.md](docs/database/schema.md) |
| 接口契约 | [docs/api/conventions.md](docs/api/conventions.md) + 对应模块 `docs/api/<module>.md` |
| 关键架构决策原因 | `docs/decisions/` 下 ADR（如 MQ 轻量 ID + Worker 内网拉取上下文） |

注意：`docs/research/` 是早期调研愿景，**仅作背景，不是首期验收依据**。若你在不含 `docs/` 的孤立环境单独阅读了 Skill，可读取 Skill 内 `assets/baseline/` 快照；只要仓库有 `docs/`，一律以仓库内文档为准。

## 开发/改文档硬性规则

参与非琐碎的需求讨论、编码或文档修改前，请先阅读并遵守 [.qoder/skills/manage-oj-docs/SKILL.md](.qoder/skills/manage-oj-docs/SKILL.md)。核心约束摘要：

1. **契约同步**：接口路径、DTO 字段、错误码、权限与 [docs/api/](docs/api/) 保持一致；改动接口或规则时同步更新对应模块文档，实质变更在 [docs/CHANGELOG.md](docs/CHANGELOG.md) 顶部追加记录。
2. **数据库迁移**：表结构以 `src/main/resources/db/migration/V<n>__<desc>.sql` 为执行事实，版本号递增，**不修改已合并的历史迁移文件**；同步更新 [docs/database/schema.md](docs/database/schema.md)。
3. **选型不跑偏**：测试数据存阿里云 OSS，不引入 MinIO/RustFS；重大选型偏离先在 `docs/decisions/` 新增四位递增编号的 ADR。
4. **范围纪律**：首期不做前端；新增或移动 `docs/` 下 `.md` 必须在 [docs/INDEX.md](docs/INDEX.md) 登记相对链接。
5. **状态诚实**：任务状态只用 `TODO` / `DOING` / `DONE` / `BLOCKED`；标 `DONE` 必须有实际运行通过的测试或验收命令，未跑通保持 `DOING` 并写明原因。
6. **安全红线**：测试数据 Object Key、OSS 凭证和预签名下载 URL 不返回给普通前端或选手接口；Worker 下载链接仅限服务端内部链路。
7. **完成前自检**（在项目根目录执行，输出 `OK` 才算文档合格）：

```bash
python3 .qoder/skills/manage-oj-docs/scripts/check_docs.py --root .
```
