# 文档变更记录

按日期倒序记录需求范围、接口契约、表结构和重要技术方案的变更。

| 日期 | 变更类型 | 摘要 | 关联文档 |
|---|---|---|---|
| 2026-12-24 | 协作规范 | 新增跨工具入口 `AGENTS.md`（及 `CLAUDE.md`）；`manage-oj-docs` Skill 升至 1.0.1，补充只读项目导览顺序，明确仅用户要求时才执行 bootstrap 写入，并将 Skill 源码纳入 Git 共享 | 根目录 `AGENTS.md`、[INDEX.md](INDEX.md) |
| 2026-12-24 | 调研材料归档 | 将早期调研和功能清单文档整理到 `docs/research/` 下，注明仅作背景参考，不作为首期验收依据 | [INDEX.md](INDEX.md)、[research/oj-research.md](research/oj-research.md)、[research/oj-feature-elements.md](research/oj-feature-elements.md) |
| 2026-12-24 | 文档初始化 | 建立首期后端需求、架构、数据库、API、测试与进度文档；确认首期只做后端，纳入最小测试数据与用户管理、结果查询和超时巡检 | [INDEX.md](INDEX.md)、[decisions/0001-backend-first-scope.md](decisions/0001-backend-first-scope.md)、[decisions/0002-worker-context-pull-via-internal-api.md](decisions/0002-worker-context-pull-via-internal-api.md) |
