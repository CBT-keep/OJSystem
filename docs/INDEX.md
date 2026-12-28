# OJ 项目文档总索引

- 当前阶段：**首期后端开发（不做前端）**
- 当前里程碑：**M1 工程初始化（M1-1～M1-5 已完成），下一步进入 M2 登录链路**
- 技术选型：[TECH_STACK.md](../TECH_STACK.md)
- 文档同步约定：修改接口、表结构或需求范围时，同步更新对应模块文档与 [CHANGELOG.md](CHANGELOG.md)

## 文档清单与状态

> 表中“文档状态”使用任务状态枚举：`TODO` / `DOING` / `DONE`（文档已写齐并通过自检）/ `BLOCKED`。

| 文档 | 说明 | 文档状态 |
|---|---|---|
| [research/oj-research.md](research/oj-research.md) | 早期产品调研（市场对比、用户、功能全景、风险与长周期规划）；非首期范围契约 | DONE |
| [research/oj-feature-elements.md](research/oj-feature-elements.md) | OJ 平台功能全景清单（角色、题库、评测、比赛、社区、基础设施）；非首期必做清单 | DONE |
| [requirements/phase-1.md](requirements/phase-1.md) | 首期后端范围、角色权限、验收标准、明确不做项 | DONE |
| [architecture/overview.md](architecture/overview.md) | Maven 模块边界、包结构、部署拓扑、核心链路时序、MQ 契约、Redis Key、内部接口安全 | DONE |
| [architecture/sandbox.md](architecture/sandbox.md) | 评测机与容器隔离参数、评测镜像、三语言编译运行命令、时间/内存/输出比较口径 | DONE |
| [database/schema.md](database/schema.md) | 6 张核心表字段/索引/枚举、Flyway 脚本规划、初始管理员初始化、Redis 数据模型 | DONE |
| [api/conventions.md](api/conventions.md) | 统一响应体、HTTP 与业务错误码、分页、JWT/Refresh Cookie、CSRF 与改密拦截约定 | DONE |
| [api/auth.md](api/auth.md) | 登录、刷新、登出、修改密码、当前用户信息 | DONE |
| [api/users.md](api/users.md) | 管理员用户管理最小集（建号、CSV 导入、启停、角色、重置密码） | DONE |
| [api/problems.md](api/problems.md) | 题目 CRUD、上下架/归档、按题目批量重判、按角色可见性过滤 | DONE |
| [api/testdata.md](api/testdata.md) | 测试包 ZIP 上传安全校验、OSS 不可变版本、版本列表与生效切换 | DONE |
| [api/submissions.md](api/submissions.md) | 提交代码、提交列表/详情轮询、单提交重判、Worker 内部判题上下文与结果回传接口 | DONE |
| [testing/acceptance.md](testing/acceptance.md) | 测试分层策略、各模块验收用例与 `.http` 脚本规划、实际执行记录 | DONE |
| [progress/roadmap.md](progress/roadmap.md) | 里程碑 M0～M4 任务拆解、状态与当前下一步 | DONE |
| [decisions/0001-backend-first-scope.md](decisions/0001-backend-first-scope.md) | ADR-0001：首期只做后端，纳入最小测试数据与用户管理，统一文档目录规范 | DONE |
| [decisions/0002-worker-context-pull-via-internal-api.md](decisions/0002-worker-context-pull-via-internal-api.md) | ADR-0002：MQ 只传轻量任务 ID，Worker 经内网接口动态拉取源码与短 TTL 预签名 URL | DONE |
| [CHANGELOG.md](CHANGELOG.md) | 文档与范围变更流水（按日期倒序） | DONE |

## 快速定位规则

| 你要做什么 | 必读文档 |
|---|---|
| 写登录、JWT、拦截器代码 | [api/auth.md](api/auth.md)、[api/conventions.md](api/conventions.md)、[database/schema.md](database/schema.md) |
| 写用户/管理员接口 | [api/users.md](api/users.md)、[requirements/phase-1.md](requirements/phase-1.md) |
| 写题目接口 | [api/problems.md](api/problems.md) |
| 写测试包上传/生效或 OSS 存储适配 | [api/testdata.md](api/testdata.md)、[architecture/overview.md](architecture/overview.md) |
| 写提交接口、Worker 消费、判题沙箱 | [api/submissions.md](api/submissions.md)、[architecture/sandbox.md](architecture/sandbox.md)、[decisions/0002-worker-context-pull-via-internal-api.md](decisions/0002-worker-context-pull-via-internal-api.md) |
| 改表结构 | 先写新 Flyway 迁移，再更新 [database/schema.md](database/schema.md)，禁止改已执行迁移文件 |
| 判断某功能本期做不做 | [requirements/phase-1.md](requirements/phase-1.md) 与对应模块规格中的“非目标” |
| 查早期产品调研与全量功能愿景 | [research/oj-research.md](research/oj-research.md)、[research/oj-feature-elements.md](research/oj-feature-elements.md)（仅作背景，不可直接当首期验收依据） |
