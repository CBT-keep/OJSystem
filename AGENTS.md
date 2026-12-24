# AGENTS.md

本文件供编程智能体（Qoder、Claude Code、Codex、Cursor、GitHub Copilot、Gemini CLI 等）阅读。文档维护规则与脚本存放在 `.qoder/skills/manage-oj-docs/`，内容与脚本不依赖特定智能体工具。

## 项目概况

校内/班级在线评测系统（OJ），当前阶段只做后端，不做前端。目前设计文档已就绪，下一步进入工程初始化（进度见 [docs/progress/roadmap.md](docs/progress/roadmap.md) 与 [docs/INDEX.md](docs/INDEX.md)）。技术栈见 [TECH_STACK.md](TECH_STACK.md)：JDK 21、Spring Boot 3、Spring Security 6 + JWT、MyBatis-Plus、Flyway、MySQL 8、Redis 7、RabbitMQ、阿里云 OSS。

## 目录结构

```text
.
├── AGENTS.md / CLAUDE.md              # 智能体阅读入口（CLAUDE.md 引用本文件）
├── TECH_STACK.md                      # 技术选型
├── docs/                              # 需求、架构、数据库、接口与进度文档
└── .qoder/skills/manage-oj-docs/      # 文档维护 Skill（规则、脚本与模板）
    ├── SKILL.md                       # 文档维护规范与阅读顺序
    ├── scripts/                       # check_docs.py / bootstrap_docs.py / package.py
    └── assets/                        # 写作模板（打包时写入 baseline 快照）
```

## 阅读顺序

按需查阅，不必一次读完全部文档：

| 想了解的内容 | 阅读顺序 |
|---|---|
| 文档索引与当前进度 | [docs/INDEX.md](docs/INDEX.md) → [docs/progress/roadmap.md](docs/progress/roadmap.md) |
| 首期范围、角色权限与不做项 | [docs/requirements/phase-1.md](docs/requirements/phase-1.md) |
| 模块划分、包结构、部署拓扑、调用时序 | [docs/architecture/overview.md](docs/architecture/overview.md) |
| 评测沙箱与判题参数 | [docs/architecture/sandbox.md](docs/architecture/sandbox.md) |
| 数据表、索引与枚举 | [docs/database/schema.md](docs/database/schema.md) |
| 接口约定与模块接口 | [docs/api/conventions.md](docs/api/conventions.md) 与对应的 `docs/api/<module>.md` |
| 架构决策背景 | `docs/decisions/` 下的 ADR |

`docs/research/` 是早期调研资料，不作为首期范围或验收依据。仓库内存在 `docs/` 和 `TECH_STACK.md` 时，以仓库内文件为准；Skill 中的 `assets/baseline/` 是打包时的文档副本，供缺少 `docs/` 的环境只读查阅。

## 开发与文档约定

进行需求讨论、编码或修改文档前，先阅读 [.qoder/skills/manage-oj-docs/SKILL.md](.qoder/skills/manage-oj-docs/SKILL.md)。主要约定如下：

1. 接口路径、请求/响应字段、错误码和权限应与 [docs/api/](docs/api/) 下对应文档一致。接口或规则变更时同步更新文档，并在 [docs/CHANGELOG.md](docs/CHANGELOG.md) 顶部记录。
2. 表结构以 `src/main/resources/db/migration/V<n>__<desc>.sql` 为准，版本号递增，已合并的历史迁移文件不修改；变更后同步更新 [docs/database/schema.md](docs/database/schema.md)。
3. 测试数据使用阿里云 OSS，不引入 MinIO/RustFS。调整技术选型前，先在 `docs/decisions/` 下新增四位递增编号的 ADR。
4. 首期不开发前端页面。新增或移动 `docs/` 下的 Markdown 文件时，需在 [docs/INDEX.md](docs/INDEX.md) 中登记相对链接。
5. 任务状态取值仅限 `TODO`、`DOING`、`DONE`、`BLOCKED`。测试或验收命令实际运行通过后才能标为 `DONE`，未通过时保持 `DOING` 并注明原因。
6. 测试数据的 Object Key、OSS 凭证和预签名下载 URL 不返回给普通前端或选手接口；Worker 的下载链接仅在服务端内部使用。
7. 文档修改完成后，在项目根目录运行自检脚本，确认输出 `OK`：

```bash
python3 .qoder/skills/manage-oj-docs/scripts/check_docs.py --root .
```
