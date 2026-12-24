# OJ 系统技术选型方案

- 文档日期：2026-12-24
- 项目阶段：从零新建
- 开发主语言：Java（Web 后端与评测调度服务）
- 整体形态：前后端分离 + 模块化单体 Web 后端 + 独立评测 Worker
- 首期范围：登录权限、题库管理、测试数据管理、代码提交、沙箱评测、提交记录
- 二期规划：ACM 比赛与排行榜（含封榜、滚榜），预留 SSE 实时推送

---

## 1. 核心决策速查表

| 层级/领域 | 最终选型 | 关键说明 |
|---|---|---|
| Java 版本 | JDK 21 LTS | Web 服务与评测 Worker 统一使用 |
| 后端框架 | Spring Boot 3.x + Spring MVC | 成熟稳定，前后端分离 REST API |
| 安全与登录 | Spring Security 6 + JWT（Nimbus JOSE） | 学号/用户名 + 密码；Access Token + Refresh Token 轮换 |
| 密码哈希 | BCrypt（cost 10～12） | 不存明文，不可逆加密 |
| 权限模型 | 固定三角色 + 服务端数据归属校验 | `STUDENT`、`TEACHER`、`ADMIN`；首期不做动态 RBAC |
| 持久层 | MyBatis-Plus（Spring Boot 3 专用 starter） | 常规 CRUD 提效，复杂 SQL 手写 |
| 数据库迁移 | Flyway | 表结构版本化管理 |
| 关系数据库 | MySQL 8.x（InnoDB，utf8mb4） | 业务数据持久化存储 |
| 缓存/会话辅助 | Redis 7 + Spring Data Redis（Lettuce） | Refresh Token、登录限流、热点缓存 |
| 消息队列 | RabbitMQ（Spring AMQP） | 评测任务削峰、结果回传、重试与死信队列 |
| 对象存储 | **阿里云对象存储 OSS**（私有读写 Bucket）+ **OSS Java SDK V2**（`com.aliyun:alibabacloud-oss-v2:0.6.2`） | 原生托管免运维，默认签名 V4；不使用 MinIO 社区版或 AIStor |
| 存储解耦方式 | 应用内部自定义 `TestDataStorage` 接口隔离 OSS SDK | 业务代码不直接散落 OSS SDK 调用，数据库只存 Object Key 不存完整 URL |
| 评测隔离 | 专用 Linux x86_64 评测机 + rootless Docker/Podman 一次性容器 | 断网、非 root、资源限额、墙钟超时、运行后销毁 |
| 前端框架 | React 18.3 + TypeScript + Vite | 与 Ant Design 5 兼容稳定 |
| UI 组件库 | Ant Design 5 | React 原生组件库，不使用 Vue 的 Element Plus |
| 代码编辑器 | Monaco Editor | 自托管静态资源与 Worker，不依赖外网 CDN |
| 服务端状态 | TanStack Query + Axios | 评测结果首期短轮询，终态停止轮询 |
| 题面渲染 | react-markdown + remark-math + rehype-katex | Markdown + LaTeX 数学公式，做好 XSS 防护 |
| 工程结构 | Maven 多模块 + pnpm 前端工程 | 后端 `oj-common`、`oj-server`、`judge-worker` |
| 部署方式 | Docker Compose（业务节点与评测节点分开） | Nginx 统一入口，评测机不公网暴露端口 |

---

## 2. 业务边界与阶段规划

| 模块 | 首期范围 | 二期或后续规划 |
|---|---|---|
| 账号来源 | 校内/班级自建账号，管理员或教师批量导入、管理员创建，不开放公众自由注册 | 按需对接学校统一身份认证（CAS/OIDC） |
| 登录方式 | 学号/用户名 + 密码；失败限流；首次登录强制修改初始密码 | 按需增加图形/滑块验证码 |
| 用户角色 | 学生/普通用户、教师/出题人、管理员 | 若职责细化再升级动态 RBAC |
| 题库 | 题目 CRUD、Markdown/LaTeX 题面、输入输出说明、样例、标签、难度、时间/内存限制、上下架 | 题目标签树、收藏、题目讨论区 |
| 测试数据 | ZIP 压缩包上传、安全解压校验、不可变版本管理、生效版本切换 | 在线单测试点编辑、测试数据 diff 工具 |
| 代码提交 | C/C++、Java、Python 提交，队列排队与评测状态轮询 | 比赛内提交、代码相似度查重 |
| 评测规则 | 传统 ACM 题型，全部测试点通过即 AC | Special Judge、函数题、OI 部分分（需单独立项评估） |
| 提交记录 | 查看自己的提交列表/详情/源码；教师与管理员按权限查看 | 按比赛、班级维度统计 |
| 比赛与排行榜 | **首期不实现** | **二期实现 ACM 规则：按解题数和罚时排名，支持封榜与赛后滚榜** |
| 明确排除（首期） | 交互题、多文件题、OI 子任务部分分、Special Judge、课程作业系统、论坛/站内信 | 后续根据真实需求决定是否加入 |

### 三种角色权限边界

| 角色 | 允许操作 | 禁止/限制操作 |
|---|---|---|
| `STUDENT` | 查看已上架公开题目、提交代码、查看自己的提交记录与代码、查看单点评测结果摘要 | 不能查看他人源码（非公开策略下）、不能修改题目与测试数据、不能访问管理接口 |
| `TEACHER` | 创建题目、编辑自己负责或被授权的题目、上传测试数据版本、查看负责题目的提交情况、请求重判 | 不能管理用户角色、不能修改未授权教师题目、不能进行系统级配置 |
| `ADMIN` | 用户创建/批量导入/禁用/重置密码、角色分配、全部题目与测试数据管理、系统级重判、查看 DLQ 与系统状态 | 高危操作需记录审计日志；不能绕过沙箱在 Web 节点直接执行代码 |

---

## 3. 总体架构设计

### 3.1 架构拓扑

```text
                         浏览器（React 18.3 + Ant Design 5）
                                      │ HTTPS
                            Nginx（静态资源 + /api 反代）
                                      │
                     Spring Boot Web API（oj-server，无状态）
                ┌───────────┬───────────┬───────────┬───────────┐
                │           │           │           │           │
            MySQL 8      Redis 7    RabbitMQ     阿里云 OSS    Flyway
          （业务数据） （会话/限流） （任务队列）  （私有 Bucket） （表结构迁移）
                                                ▲
                                                │ 1. 服务端解压安全校验后 PutObject 上传测试包
                                                │    按 Worker 位置生成预签名 GET URL（内网 Endpoint 或自定义域名）
                                                │
RabbitMQ（judge.request）                        │
          │                                      │ 4. 校验 SHA-256 后缓存到评测机本地磁盘
          ▼                                      │
  Judge Worker（judge-worker，部署在专用 Linux 评测机，可多台）
          ├── 2. 领取任务（手动 Ack，限制 prefetch）
          ├── 3. 通过短时预签名 GET URL 拉取测试数据（本地 SHA-256 缓存命中则免下载）
          ├── 5. 编译代码一次（隔离编译容器，无网络）
          ├── 6. 每个测试点启动独立一次性沙箱容器运行（断网 + CPU/内存/PID/文件限制）
          └── 7. 将评测结果发布到 RabbitMQ（judge.result）
                    │
                    ▼
       oj-server 消费 judge.result → 幂等写入 MySQL
                    │
                    ▼
       前端 TanStack Query 短轮询提交状态（终态停止轮询）
```

### 3.2 核心架构原则

| 原则 | 说明 |
|---|---|
| Web 永不执行用户代码 | `oj-server` 只做业务与调度，不编译、不运行提交代码，不挂载 Docker Socket |
| 评测与业务进程解耦 | `judge-worker` 独立部署在专用 Linux 评测机；评测高峰只扩 Worker，不影响 Web 响应 |
| Worker 不直连核心业务库 | Worker 只持有 RabbitMQ 消费/生产权限，不持有长期 OSS AK/SK；测试包通过 `oj-server` 下发的短时预签名 GET URL 拉取，结果由 `oj-server` 写 MySQL |
| 提交接口快速返回 | 提交落库 + 投递队列后立即返回 `submissionId`，同步请求不等待评测结束 |
| 测试数据版本不可变 | 同一题目每次上传测试包生成新版本和不可变 Key，历史提交关联具体版本，保证可复现 |
| 评测机本地缓存测试包 | 以测试包 SHA-256 为缓存键缓存解压目录，避免数百次提交重复下载同一个测试包 |
| 存储访问收口 | 业务代码只依赖自定义 `TestDataStorage` 接口，底层用阿里云 OSS Java SDK V2 实现；Object Key 与桶名配置化，数据库不存完整 URL |

---

## 4. 后端技术选型明细

| 分类 | 选型 | 具体用途与约束 |
|---|---|---|
| 开发语言 | JDK 21 LTS（Temurin 或 Corretto） | 固定团队开发镜像与生产基础镜像版本 |
| 构建工具 | Maven 3.9+（提交 Maven Wrapper） | 后端多模块统一管理依赖版本 |
| 模块划分 | `oj-common`、`oj-server`、`judge-worker` | `oj-common` 只放消息 DTO、枚举、常量，不放数据库 Entity，避免模块强耦合 |
| Web 框架 | Spring Boot 3.x + Spring MVC | REST Controller、全局异常处理、统一响应结构 |
| 参数校验 | Jakarta Validation（Bean Validation） | Controller `@Validated` + DTO 注解；分页大小设硬上限（如最大 100） |
| 安全框架 | Spring Security 6 | SecurityFilterChain、方法安全 `@PreAuthorize` |
| JWT 处理 | Spring Security OAuth2 Resource Server + Nimbus JOSE JWT | JWT 签名与校验；对称 HMAC 密钥长度至少 256 bit，通过环境变量注入 |
| 密码哈希 | `BCryptPasswordEncoder`（strength 10～12） | 登录接口不泄露“用户不存在”与“密码错误”的差异细节 |
| ORM | MyBatis-Plus（`mybatis-plus-spring-boot3-starter`） | 简单 CRUD 用 MP；统计和复杂筛选写 XML/注解 SQL，避免过度复杂 Wrapper |
| 数据库迁移 | Flyway（`flyway-core` + `flyway-mysql`） | 脚本命名 `V1__init.sql` 递增；生产禁止 `ddl-auto` 自动改表 |
| 数据库连接池 | HikariCP（Spring Boot 默认） | 配置最大连接数、超时；压测确认连接池大小 |
| 缓存客户端 | Spring Data Redis（Lettuce） | Refresh Token 哈希存储、限流计数、热点缓存 |
| MQ 客户端 | Spring AMQP | Publisher Confirm、手动 Ack、消费者预取数、死信交换机配置 |
| OSS 客户端 | 阿里云 OSS Java SDK V2（`com.aliyun:alibabacloud-oss-v2:0.6.2`） | 包名根路径 `com.aliyun.sdk.service.oss2.*`；`OSSClient` 为单例 Bean（`AutoCloseable`，停机时关闭），使用 `presign` 签发预签名 URL；不使用旧版 V1 `aliyun-sdk-oss` 与 `io.minio:minio` |
| API 文档 | springdoc-openapi | 生成 OpenAPI 文档；生产环境关闭或加管理员鉴权 |
| 工具库控制 | 克制引入（如确需可用 Hutool 局部工具或 Apache Commons 单模块） | 避免大而全工具类导致隐式行为与安全漏洞面扩大 |
| 代码质量 | Checkstyle / Spotless（可选）+ Maven 编译警告 | CI 中统一格式化与静态检查 |

---

## 5. 登录、JWT 与账号安全设计

### 5.1 Token 方案

| 项目 | 设计 | 细节 |
|---|---|---|
| Access Token | JWT，有效期 15～30 分钟 | 前端保存在内存（不落 `localStorage`），请求头 `Authorization: Bearer <token>` 携带 |
| Refresh Token | 随机高熵字符串（或带 JTI 的令牌），有效期 7 天 | 通过 `HttpOnly; Secure; SameSite=Lax; Path=/api/auth/refresh` Cookie 下发，前端 JS 读不到 |
| 刷新方式 | 每次刷新执行 **Refresh Token Rotation（令牌轮换）** | 旧 Refresh Token 立即失效，返回新 Access Token 与新 Refresh Cookie |
| Redis 记录 | Key 存 Refresh Token 哈希/JTI；Value 存用户 ID、会话家族 ID、创建时间；TTL 等于令牌有效期 | 不存明文 Token；Redis 故障时有降级策略（如短暂拒绝刷新并提示重新登录，不绕过校验） |
| 注销登录 | 删除 Redis 中对应 Refresh Token，清除 Cookie | Access Token 因寿命短自然过期；如需立即生效可维护短期黑名单（按 Access JTI，TTL 等于剩余有效期） |
| 改密/封禁 | 删除该用户所有会话家族 Key，禁用账号时 `sys_user.status` 立即生效 | 资源服务器或关键接口检查账号启用状态，防封禁后仍刷接口 |
| 重放检测 | 已使用/已吊销的 Refresh Token 再次提交时，吊销同一会话家族全部令牌 | 防止攻击者窃取旧 Refresh Token 后与正常用户抢用 |
| 刷新接口防 CSRF | Cookie `SameSite=Lax` + 要求自定义请求头（如 `X-Requested-With: XMLHttpRequest`） | 若前端跨域部署则配置严格 CORS 白名单并启用 CSRF Token；推荐 Nginx 同域部署 |

### 5.2 前端 Axios 刷新策略

| 场景 | 行为 |
|---|---|
| 普通请求收到 401 | 尝试调用 `/api/auth/refresh`（带 Cookie）换新 Access Token，成功后重放原请求一次 |
| 并发请求同时收到 401 | 使用 single-flight 模式共享同一个刷新 Promise，避免同时发起多次刷新导致令牌互相覆盖 |
| 刷新失败（Refresh 过期/被吊销） | 清空内存用户状态，跳转登录页并携带回跳地址 |
| 登录/刷新接口自身返回 401 | 不进入重试循环，直接回登录流程 |

### 5.3 账号与导入安全

| 项目 | 规则 |
|---|---|
| 批量导入 | CSV 模板字段（学号、姓名、初始角色等）；后端逐行校验格式与重复学号；返回导入成功/失败明细 |
| 初始密码 | 系统生成随机初始密码或教师指定初始密码；数据库只存 BCrypt 哈希；`password_reset_required=true` |
| 首次登录 | 若 `password_reset_required=true`，仅允许访问修改密码接口，改密成功后才能访问业务接口 |
| 密码策略 | 最少 8～10 位（校内场景可配），修改密码需验证旧密码；重置他人密码仅管理员可用 |
| 登录防爆破 | Redis 按 `IP` 和 `学号` 双维度限流；例如同一学号 10 分钟内连续失败 5 次锁定 10 分钟 |
| 审计日志 | 记录管理员创建用户、重置密码、改角色、上传/切换测试数据版本、手动重判等敏感操作 |

---

## 6. 前端技术选型明细

| 分类 | 选型 | 说明与注意事项 |
|---|---|---|
| 核心框架 | React 18.3 + TypeScript（strict 模式开启） | 选 React 18.3 可避开 Ant Design 5 在 React 19 下的额外兼容补丁配置 |
| 构建工具 | Vite 6/7（选用稳定兼容 Node 22 LTS 的版本） | 开发代理 `/api` 到本地 Spring Boot；生产构建纯静态资源 |
| 包管理器 | pnpm | 锁定 `pnpm-lock.yaml`；统一团队 Node LTS 版本 |
| UI 组件库 | Ant Design 5 | 布局、表格、表单、Upload、Modal、Tag、Statistic 等 |
| 代码编辑器 | Monaco Editor（`@monaco-editor/react`） | 配置 Vite 打包 `monaco-editor` workers 本地资源，支持 C++/Java/Python 语法高亮 |
| 路由 | React Router | 公共路由、登录路由、角色保护路由；路由守卫只负责体验，不代替后端鉴权 |
| 服务端状态 | TanStack Query | 管理题目列表、题目详情、提交列表/详情缓存；提交处于非终态时启用 `refetchInterval` |
| 轻量客户端状态 | Zustand（可选） | 仅保存当前用户摘要、主题等少量状态；不把所有接口数据塞进全局 Store |
| HTTP 客户端 | Axios | 统一拦截器注入 Access Token、处理 401 刷新、转换后端错误码结构 |
| 题面 Markdown | react-markdown + remark-math + rehype-katex | 渲染公式；默认关闭原始 HTML（`skipHtml` 或不允许 `rehype-raw`），防存储型 XSS |
| 样式方案 | Ant Design token 定制 + CSS Modules（或 Tailwind 少量布局类，二选一即可） | 避免多套样式体系混用；保持代码简洁优先 CSS Modules |
| 上传组件 | Ant Design Upload 自定义请求（走 Axios） | 上传测试包显示进度；超限在前端预检，后端仍必须强校验 |
| 测试 | Vitest + React Testing Library；Playwright 做 E2E | 覆盖登录刷新、提交轮询、教师上传测试包等核心流程 |

### 评测结果短轮询规则

| 状态 | 前端行为 |
|---|---|
| `PENDING`（排队中） | 每 2 秒轮询一次提交详情；离开页面自动取消查询 |
| `JUDGING`（评测中） | 每 1～2 秒轮询一次；可展示已完成的测试点数与当前状态 |
| 终态（`AC`、`WA`、`TLE`、`MLE`、`RE`、`CE`、`SE`） | 停止轮询，展示总状态、耗时、内存、编译信息摘要与各测试点结果 |

---

## 7. 数据库设计（首期核心表）

| 表名 | 核心字段 | 索引与约束说明 |
|---|---|---|
| `sys_user` | `id`、`student_no`（或 username）、`password_hash`、`real_name`、`role`、`status`、`password_reset_required`、`created_at`、`updated_at` | `uk_student_no` 唯一索引；`role` 存枚举字符串 |
| `problem` | `id`、`title`、`description_md`、`input_md`、`output_md`、`samples_json`（或独立样例表）、`time_limit_ms`、`memory_limit_mb`、`difficulty`、`status`、`owner_id`、`created_at`、`updated_at` | 索引 `(status, id)`、`owner_id`；题面字段用 `TEXT/MEDIUMTEXT` |
| `problem_tag` / `problem_tag_rel`（可选，或首期用 JSON 标签字段） | 标签名与题目关联 | 若首期标签功能简单，先存规范化字符串/JSON 并控制长度，避免过度建表 |
| `problem_testdata` | `id`、`problem_id`、`version`、`object_key`、`sha256`、`size_bytes`、`case_count`、`created_by`、`created_at` | `uk_problem_version (problem_id, version)` 唯一；`object_key` 唯一 |
| `problem_active_testdata`（或在 `problem` 表存 `active_testdata_id`） | 当前生效的测试数据版本 ID | 外键或逻辑外键指向 `problem_testdata.id`，切换版本在事务内完成 |
| `submission` | `id`、`user_id`、`problem_id`、`testdata_id`、`language`、`source_code`、`code_sha256`、`status`、`time_ms`、`memory_kb`、`error_message`、`rejudge_seq`、`created_at`、`finished_at` | 索引 `(user_id, id)`、`(problem_id, status)`、`(status, created_at)`；`source_code` 用 `MEDIUMTEXT` 且限制最大 64KB |
| `submission_case` | `id`、`submission_id`、`case_index`、`status`、`time_ms`、`memory_kb` | `uk_submission_case (submission_id, case_index)` 唯一 |
| `audit_log` | `id`、`operator_id`、`action`、`target_type`、`target_id`、`detail_json`、`ip`、`created_at` | 索引 `(operator_id, created_at)`、`(target_type, target_id)` |

### 数据库使用约束

| 约束项 | 规则 |
|---|---|
| 字符集 | 库、表、连接统一 `utf8mb4`（注意不要用 `utf8` 三字节字符集，题面可能有 Emoji/特殊符号） |
| 分页 | 所有列表接口强制分页；提交记录默认按 ID 倒序（或创建时间倒序 + ID 倒序防同秒分页漂移） |
| 事务 | 业务写操作在 Service 层加 `@Transactional`；不要把下载文件、调用外部 HTTP 等慢 IO 放在数据库长事务里 |
| 逻辑删除 | 题目可采用 `status = ARCHIVED` 归档而非物理删除，防止历史提交失去关联题目 |
| 字段变更 | 一律通过 Flyway SQL 迁移，禁止依赖 MyBatis-Plus 自动建表 |

---

## 8. 测试数据存储方案

### 8.1 为什么不用 MinIO

| 问题 | 已核实的现状 |
|---|---|
| 开源社区版停止维护 | `minio/minio` GitHub 仓库已 `archived: true`，README 声明不再维护；官方定价页 FAQ 明确写明 MinIO OSS 已到 **end of life**，不再有 Bug 修复与安全补丁 |
| 官方分发收缩 | 社区版自 2025 年 10 月起仅源码分发，官方不再提供预编译二进制；2026 年 Docker Hub 官方 `minio/minio` 与 `minio/mc` 仓库被报道移除 |
| 免费功能缩水 | 2025 年 5 月社区版移除大量 Web 管理控制台功能，仅保留基础对象浏览 |
| AIStor 是商业闭源软件 | AIStor（含 AIStor Free）使用商业软件许可而非开源协议；Free 限单节点、无静态加密、禁止再分发，且依赖 License 文件与续期，过期后可能只读或拒绝服务 |

### 8.2 最终存储选型

| 层级 | 选型 | 说明 |
|---|---|---|
| 云存储服务 | **阿里云对象存储 OSS** | 原生托管，无需在业务服务器维护存储进程与磁盘 RAID |
| Java SDK | **OSS Java SDK V2**：`com.aliyun:alibabacloud-oss-v2:0.6.2` | Maven Central 已核实最新 release 为 `0.6.2`（元数据更新于 2026-12-01）；默认签名版本 V4；生产锁定版本号，禁止用 SNAPSHOT |
| 禁用 SDK | 旧版 V1 `aliyun-sdk-oss`（`com.aliyun.oss.OSSClient`）与 `io.minio:minio` | V2 包根路径为 `com.aliyun.sdk.service.oss2.*`，API 模型与 V1 不兼容，不混用 |
| SDK 客户端生命周期 | `OSSClient`（`AutoCloseable`）注册为 Spring 单例 Bean，销毁时 `close()` | 客户端创建/销毁开销大，禁止每次请求新建；默认 `retryMaxAttempts=3`、`connectTimeout=5s`、`readWriteTimeout=20s` |
| 业务解耦接口 | `TestDataStorage`（自定义接口，方法如 `put`、`exists`、`presignGet`） | 只在 `oj-server` 内部实现与调用 OSS SDK，业务 Service 和数据库不感知 endpoint/域名细节 |
| Bucket 划分与权限 | 生产 `oj-testdata`、开发测试 `oj-testdata-dev`；读写权限（ACL）设为**私有读写（private）**，开启**阻止公共访问** | 禁止匿名公开读；如需存放公开静态附件另建独立 Bucket，不与测试数据混用 |
| 存储类型与生命周期 | 首期选**标准存储**（LRS 本地冗余即可，跨可用区高可用可选 ZRS） | 生命周期规则**只配置清理未完成分片上传任务**（`AbortIncompleteMultipartUpload`，如 7 天过期清理），**禁止配置自动过期删除测试数据 Object 的规则** |
| 备份增强（可选） | 依赖不可变 Key + 定期 `ossutil` 增量同步到异机/NAS；高要求场景可开启 Bucket 版本控制或跨区域复制 | Object Key 本身按版本不可变、不覆盖写，是防误覆盖的第一道防线 |

Maven 依赖（只引入 `oj-server` 模块）：

```xml
<dependency>
    <groupId>com.aliyun</groupId>
    <artifactId>alibabacloud-oss-v2</artifactId>
    <version>0.6.2</version>
</dependency>
```

客户端配置（`0.6.2` 源码已核实 `OSSClient` 实现 `Presignable`，`PresignResult` 位于 `com.aliyun.sdk.service.oss2.models` 包）：

```java
import com.aliyun.sdk.service.oss2.OSSClient;
import com.aliyun.sdk.service.oss2.PresignOptions;
import com.aliyun.sdk.service.oss2.credentials.EnvironmentVariableCredentialsProvider;
import com.aliyun.sdk.service.oss2.models.GetObjectRequest;
import com.aliyun.sdk.service.oss2.models.PresignResult;
import java.time.Duration;

// 1) 内网客户端：用于 oj-server 上传对象，以及给同地域 ECS 上的 Worker 签发内网下载 URL
OSSClient internalClient = OSSClient.newBuilder()
        .credentialsProvider(new EnvironmentVariableCredentialsProvider()) // 读取 OSS_ACCESS_KEY_ID / OSS_ACCESS_KEY_SECRET
        .region("cn-hangzhou")
        .useInternalEndpoint(true)
        .build();

// 2) 自定义域名客户端：给校外/非阿里云 Worker 签发公网 HTTPS 下载 URL（域名需在 OSS 控制台绑定并托管证书）
OSSClient publicPresignClient = OSSClient.newBuilder()
        .credentialsProvider(new EnvironmentVariableCredentialsProvider())
        .region("cn-hangzhou")
        .endpoint("https://oss-files.example.com")
        .useCName(true)
        .build();

// 生成预签名下载 URL（默认签名 V4）
PresignResult result = internalClient.presign(
        GetObjectRequest.newBuilder().bucket("oj-testdata").key(objectKey).build(),
        PresignOptions.newBuilder().expiration(Duration.ofMinutes(10)).build());
// 使用 result.url() 下载；result.method() 为 GET；若 result.signedHeaders() 非空，下载请求必须原样携带这些 Header
```

### 8.3 阿里云 OSS 接入限制与注意事项

| 项目 | 官方规则（已核实）与应对方案 |
|---|---|
| 2025-03-20 默认公网域名访问限制 | **2025-03-20 00:00（北京时间）之后新开通 OSS 服务的账号**，访问**中国内地地域** Bucket 时，若使用默认公网 Endpoint（`oss-cn-<region>.aliyuncs.com`），调用数据类 API（PutObject、GetObject 等，**含默认公网域名上的预签名 URL**）会被拒绝，返回 HTTP 400，错误码 `PublicEndpointForbidden`（EC `0048-00000401`）。应对：① 服务端与 Worker 在同地域 ECS 上走**内网 Endpoint**；② 必须公网访问数据 API 时走**已绑定的自定义域名** |
| 内网访问（推荐主链路） | 同地域阿里云 ECS 访问 OSS 使用内网 Endpoint（`oss-<region>-internal.aliyuncs.com`）或 `.region("...").useInternalEndpoint(true)`；**内网出/入方向流量费全免**（仅按请求次数收请求费）。注意：内网 Endpoint **只能同地域阿里云内网解析连通**，开发者 Mac 笔记本、学校机房非阿里云机器**不能开启** `useInternalEndpoint(true)` |
| 自定义域名（CNAME）公网访问规则 | 自定义域名**仅供公网（互联网）访问，不能用于内网访问**；域名绑定在**中国内地 Bucket** 上要求域名已完成 **ICP 备案**（非中国内地 Bucket 如香港/新加坡不要求 ICP 备案，但跨境访问延迟与丢包更高，且下载计公网流量费）；**必须先在 OSS 控制台绑定域名，再去 DNS 服务商添加 CNAME 记录**（顺序反了校验不通过）；OSS 严格校验请求 `Host` 头；不支持泛域名与中文域名；单 Bucket 最多绑定 100 个自定义域名，一个自定义域名同一时刻只能绑定一个 Bucket |
| HTTPS 证书与强制加密 | 默认 Bucket 域名天然支持 HTTPS；**自定义域名需在 OSS 控制台开启“证书托管”上传 SSL 证书**（或启用 CDN 后在 CDN 控制台配置证书），否则 `https://` 自定义域名握手失败。建议使用 Bucket Policy 强制要求 HTTPS 访问（拒绝非 TLS 请求） |
| RAM 最小权限与凭证隔离 | 不使用阿里云主账号 AK/SK。为 `oj-server` 创建专用 RAM 用户（或在 ECS 上绑定 RAM 角色），自定义策略仅放行 `oss:PutObject`、`oss:GetObject` 于资源 `acs:oss:*:*:oj-testdata/problems/*`（`HeadObject` 复用 `oss:GetObject` 权限）；正常业务流程不需要 `oss:ListObjects` 和 `oss:DeleteObject`（测试数据不可变、不物理删除），不授予。凭证通过环境变量 `OSS_ACCESS_KEY_ID`、`OSS_ACCESS_KEY_SECRET` 注入（`EnvironmentVariableCredentialsProvider`），`.env` 不入库；Judge Worker 不配置长期 OSS AK/SK |
| 流量计费与成本控制 | 入方向流量（公网/内网上传）**免费**；内网出方向流量**免费**（4xx/5xx 响应也不产生流量费）；**公网出方向流量（`NetworkOut`）按 GB 收费**，具体单价以阿里云 OSS 官方定价页为准，可购买**下行流量包**抵扣（下行流量包只抵扣公网出流量，不抵扣存储费与请求费）。控制手段：Worker 按 SHA-256 本地缓存不可变测试包（同一版本每台 Worker 只下载一次）+ 同地域优先内网拉包 + 预签名 URL 短有效期 + 阿里云费用预算与流量告警 |

### 8.4 测试包上传与对象 Key 规范

| 项目 | 规则 |
|---|---|
| Object Key | `problems/{problemId}/versions/{version}/testdata.zip`（不可变路径，禁止覆盖） |
| Key 中版本来源 | 数据库在事务内生成递增版本号，或使用 `UUID/雪花ID` 目录保证唯一，避免并发上传撞 Key |
| 压缩包大小上限 | 默认压缩包不超过 100MB（可配置）；Nginx `client_max_body_size` 与后端 Spring multipart 上限保持一致 |
| 解压安全限制 | 解压后总大小 ≤ 1GB（可配）；文件数 ≤ 5000；单文件 ≤ 100MB；拒绝软链接、绝对路径与包含 `..` 的路径（防 Zip Slip） |
| 文件命名约定 | 标准格式为 `{index}.in` 与 `{index}.out`（`1.in/1.out` 起连续编号），或包内 `manifest.json` 显式声明测试点顺序与可选单点限制 |
| 哈希校验 | 上传完成计算整个压缩包的 SHA-256 存入 `problem_testdata.sha256`；Worker 下载后必须核对 SHA-256 |
| 上传链路与入库顺序 | 浏览器 → Spring Boot multipart 上传 → 后端隔离临时目录解压安全与配对校验（每个 `.in` 必须有对应 `.out`）→ 校验通过后通过 `internalClient` PutObject 上传原始 ZIP 到 OSS → 提交数据库版本记录；失败不留半成品生效版本，清理临时目录。浏览器不直传 OSS（避免 CORS、公网域名限制与凭证暴露） |
| object_key 落库规范 | 数据库 `problem_testdata.object_key` 只存相对 Key（如 `problems/12/versions/3/testdata.zip`），不存带域名/Endpoint 的完整 URL，域名切换不影响历史数据 |
| 预签名 URL 下发 | 下载 URL 有效期建议 5～10 分钟，仅供 Judge Worker 使用；浏览器不能直接拿到测试数据下载链接。**同地域 ECS Worker**：用 `internalClient`（`useInternalEndpoint(true)`）签发内网预签名 URL，走内网免流量费；**校外/非阿里云 Worker（含本地联调）**：用 `publicPresignClient`（自定义 CNAME 域名 + `useCName(true)`）签发 HTTPS 公网预签名 URL，走公网并计 `NetworkOut` 流量费（靠本地 SHA-256 缓存保证每版本只拉一次） |
| 测试数据保密 | 前端题目详情接口不返回测试数据 Object Key 或预签名 URL；提交详情只返回允许公开的评测摘要 |

---

## 9. 消息队列与评测任务链路

| 项目 | 设计规则 |
|---|---|
| 中间件 | RabbitMQ，开启持久化（durable queue、persistent message） |
| 交换机与队列 | 直接交换机（或 Topic）路由到 `judge.request` 与 `judge.result`；各配对应的 `.retry` 与 `.dlx/.dlq` |
| 消息体内容 | 轻量 JSON：`submissionId`、`judgeVersion`（或重判批次号 `rejudgeSeq`）、`language`、`traceId`；不传源码与测试文件内容 |
| 生产确认 | 开启 Publisher Confirm；提交记录与投递的一致性通过“状态核对补偿任务”兜底（定时扫描长时间处于 `PENDING` 但未投递成功的提交补投） |
| 消费确认 | Worker 设置 `acknowledge-mode: manual`；只有成功把结果发布到 `judge.result`（且收到 Broker Confirm）后才对请求消息 Ack |
| 公平分发 | Worker 设置 `prefetch = maxConcurrentSubmissions`（如本机并发上限 6 则 prefetch=6），避免单机囤积任务 |
| 重试边界 | 网络抖动、OSS 临时 5xx/429 或请求超时、数据库/MQ 短暂不可用等基础设施异常才有限重试（如 3 次指数退避）；编译错误、WA、TLE 等业务结果不重试整个任务 |
| 幂等消费 | `submission` 携带单调递增 `rejudge_seq`（重判序号）；结果消息携带对应 `rejudgeSeq`，`oj-server` 落库时检查只接受当前最新序号结果，忽略过期 Worker 的迟到结果 |
| 卡死任务恢复 | 提交状态为 `JUDGING` 但超过最大预期时间（如 10～15 分钟）未收到结果，由定时巡检标记 `SE` 或重新投递；Worker 容器本身必须有硬超时 |
| 死信队列 | 重试耗尽进入 DLQ；接监控告警（队列消息数 > 0 持续一定时间告警）；管理端支持查看原因后重投 |

---

## 10. 评测沙箱与多语言运行时

### 10.1 评测机与容器隔离

| 项目 | 强制要求 |
|---|---|
| 宿主机 | 专用 Linux x86_64（Ubuntu 22.04/24.04 LTS），不与 Web、MySQL 混部；不存放业务数据库密钥 |
| 容器运行时 | rootless Docker 或 rootless Podman；优先使用 rootless 降低容器逃逸后的宿主机权限 |
| 生命周期 | **每个测试点一个全新容器**，运行完立即强制删除；工作目录独立创建、用完清理，禁止跨测试点共享可写目录 |
| 网络 | `--network=none`（编译阶段与运行阶段均断网；下载测试数据由 Worker 在宿主机侧完成后挂载进容器） |
| 用户与权限 | 容器内非 root 用户运行；`--cap-drop=ALL`、`--security-opt=no-new-privileges`、`--pids-limit=32`（或 64） |
| 文件系统 | 根文件系统 `--read-only`；单独提供限额 `tmpfs`（如 `/tmp` 限 32～64MB，`noexec` 视语言需要谨慎设置，不要影响正常临时文件） |
| 资源限制 | `--memory`（硬内存上限）、`--memory-swap` 等于 memory（禁 swap）、`--cpus`（如 1 核）、`ulimit -f`（限制输出文件最大字节数）、stdout/stderr 采集字节上限（防无限输出撑爆内存） |
| 超时双保险 | 容器/进程内部 CPU 时间软限制 + Worker 外层墙钟超时（wall timeout，如 `timeLimit * 2 + 2s` 兜底），超时立即 `kill` 并回收容器 |
| 系统调用防护 | 保留默认 seccomp profile（必要时进一步收紧）；不开放 privileged、不挂载宿主机敏感目录、不挂载 Docker Socket |
| 参数传递安全 | 所有命令和参数以数组/参数列表传给 `ProcessBuilder` 或容器 SDK，**禁止拼接字符串走 `/bin/sh -c`** |
| 源码路径安全 | 文件名固定（如 `Main.cpp`、`Main.java`、`main.py`），不直接使用用户上传的任意文件名作为路径 |

### 10.2 三种语言评测规则

| 语言 | 固定工具链版本 | 编译阶段 | 运行阶段与资源口径 |
|---|---|---|---|
| C++ | GCC 13 或 GCC 14（固定一个主版本写进评测镜像） | `g++ -O2 -std=c++17 -pipe -static`（如静态链接环境稳定可用 static，否则动态）产出可执行文件；编译限时如 10s、限内存 512MB | 运行容器不再挂载编译器目录；测运行时间/峰值内存；编译失败返回 `CE` 与截断后的编译器 stderr（如最多前 8KB，防敏感路径/超长报错刷屏） |
| Java | OpenJDK 21（Temurin），固定小版本或基础镜像 digest | 源码入口类名规范（如 `Main.java` 公共类 `Main`）；`javac -encoding UTF-8` 编译到独立 classes 目录；编译限时 20s | 运行命令形如 `java -Xmx256m -Dfile.encoding=UTF-8 -cp ... Main`；容器内存上限须显著大于 `-Xmx`（例如题目内存 256MB 时 `-Xmx256m`、容器限 384～512MB），否则 JVM 堆外开销容易误判 MLE |
| Python | CPython 3.12（固定镜像小版本） | 源码复制到干净运行目录（可选 `py_compile` 做快速语法检查，语法错误判 `CE`） | `python3 -B -u main.py`（`-B` 禁止写字节码缓存适配只读目录，`-u` 无缓冲输出）；语言时间倍率与内存附加余量做成配置（如时间倍率 2～3 倍，由题目配置或全局默认决定） |

### 10.3 时间与内存统计口径

| 指标 | 采集方式 | 判定说明 |
|---|---|---|
| 墙钟时间 | Worker 侧 `System.nanoTime()` 包住整个进程运行并强制超时回收 | 防 `sleep`、阻塞 IO 等不占 CPU 却拖住评测机的代码；墙钟超过硬阈值直接终止 |
| CPU 时间 | 子进程 `rusage` 或 cgroup `cpu.stat`（读取 `usage_usec`） | 作为 ACM 判题耗时主口径更合理；需在 Linux 评测机上实测校准容器开销 |
| 峰值内存 | cgroup memory peak（`memory.peak`）或进程 `ru_maxrss` 汇总 | 按语言配置基础运行时附加内存余量（尤其 Java/Python）；上限判定与限制值保持同一套口径 |
| 输出比较 | 逐测试点流式读取输出并与 `.out` 比较，限制最大读取字节数 | 默认采用常见 OJ 比较策略：忽略每行末尾空格与文件末尾多余空行（做成全局可配常量）；超出期望输出大小阈值快速判 `WA`/`OLE` 类结果 |
| 提前终止 | 默认首个非 AC 测试点即停止后续测试点（`stopOnFirstError=true`） | 节省评测机资源；`submission_case` 只记录实际运行的测试点，未运行点不伪造状态 |

---

## 11. Redis 使用规划

| 阶段 | 用途 | 数据结构/过期策略 | 注意事项 |
|---|---|---|---|
| 首期 | Refresh Token 存储与轮换吊销 | String/Hash（Key 为 Token 哈希），TTL 与 Refresh Token 一致 | 必须设置合理内存上限与淘汰策略（会话 Key 不能随意被 `allkeys-lru` 淘汰，优先按前缀隔离实例或配置 `volatile-ttl` 策略评估） |
| 首期 | 登录失败计数与 IP/账号限流 | String 计数 + TTL，或 Lua 脚本原子限流 | 限流逻辑用 Lua 保证“计数 + 过期”原子性 |
| 首期 | 高频只读题目详情缓存（可选） | String JSON，TTL 5～10 分钟 | 题目编辑或上下架时主动失效；只缓存公开上架题目，不缓存未公开测试数据信息 |
| 首期 | 防重复提交短锁（可选） | `SET NX PX` 实现短时幂等锁（如同一用户同一题目 1 秒内重复点击合并） | 仅优化体验，不代替数据库与队列幂等 |
| 二期 | ACM 实时排行榜缓存 | Redis ZSet + Hash 辅助 | 数据以 MySQL 为准，Redis 榜单可从数据库重算恢复 |
| 持久化 | 开启 AOF（appendonly yes） | 合理配置 `appendfsync everysec` | 会话类数据可接受极端情况下丢失后要求重新登录 |

---

## 12. 部署与运维方案（Docker Compose）

### 12.1 双节点角色拆分

| 节点 | 部署内容 | 网络与访问要求 |
|---|---|---|
| 业务与中间件节点 | Nginx、`oj-server`、MySQL 8、Redis 7、RabbitMQ（对象存储使用外部阿里云 OSS，**不在业务节点自建存储进程**） | 仅 Nginx 的 80/443 对公网开放；数据库、Redis、MQ 只在内网或宿主机回环暴露；`oj-server` 出站访问 OSS（同地域 ECS 走 OSS 内网 Endpoint） |
| 评测机节点（1 台起步，可多机） | `judge-worker` + rootless Docker/Podman + 评测基础运行环境 | 不公网暴露任何端口；仅允许出站访问业务节点的 RabbitMQ 以及 OSS 下载地址（同地域 ECS 走 OSS 内网 Endpoint；校外/跨地域机器走自定义域名 HTTPS 443） |

### 12.2 业务节点 Compose 服务清单

| 服务 | 镜像/构建 | 关键配置 |
|---|---|---|
| `nginx` | 固定稳定版本 Nginx 镜像 | 挂载前端 `dist` 只读卷与自定义 `nginx.conf`；SPA fallback `try_files $uri /index.html`；`client_max_body_size` 对齐测试包上限；配置 HTTPS 与 gzip/brotli |
| `oj-server` | 本地多阶段 Docker 构建（Maven 构建 + JRE 21 运行时） | 注入 DB、Redis、RabbitMQ、OSS、JWT 环境变量；JVM 参数 `-XX:MaxRAMPercentage=70`；配置健康检查接口；生产建议固定堆/内存比例并限制容器内存 |
| `mysql` | 固定 MySQL 8.x 小版本镜像 | 独立数据卷；`utf8mb4`；强 root 密码与独立应用账号（最小权限）；开启慢查询日志阈值；配置定时备份 |
| `redis` | 固定 Redis 7.x 镜像 | 开启 AOF；设置访问密码；仅内网访问 |
| `rabbitmq` | 固定 RabbitMQ 3.13+ 版本镜像（带管理插件版便于内网排查） | 管理端口 15672 仅内网绑定；业务使用独立 vhost 和最小权限用户 |

`oj-server` 的 OSS 环境变量约定：

| 环境变量 | 示例/默认值 | 说明 |
|---|---|---|
| `OSS_REGION` | `cn-hangzhou` | Bucket 所在地域 ID（用于 V4 签名与内网 Endpoint 解析） |
| `OSS_BUCKET` | `oj-testdata`（生产）/ `oj-testdata-dev`（开发） | 私有读写 Bucket 名称 |
| `OSS_ACCESS_KEY_ID` / `OSS_ACCESS_KEY_SECRET` | 无默认值，必须通过 `.env`（不入库）或 Secret 注入 | 专用 RAM 用户最小权限凭证；若绑定 ECS RAM 角色则按 RAM 角色凭证方案获取 |
| `OSS_USE_INTERNAL_ENDPOINT` | 生产 ECS `true`；本地开发 `false` | `true` 时主客户端启用 `useInternalEndpoint(true)`；非阿里云机器不能设为 `true` |
| `OSS_PUBLIC_CUSTOM_DOMAIN` | 如 `https://oss-files.example.com`（可为空） | 已绑定 OSS 并完成证书托管的自定义域名；非空时额外创建 `useCName(true)` 客户端给校外 Worker 签发公网 HTTPS 下载 URL |
| `OSS_PRESIGN_EXPIRE_MINUTES` | 默认 `10` | 预签名下载 URL 有效期（分钟） |

### 12.3 版本与发布约束

| 项目 | 约束 |
|---|---|
| 镜像标签 | 所有第三方服务禁止在生产 Compose 使用 `latest`；关键镜像锁定小版本或 digest |
| 配置管理 | `.env` 不入库；提供 `.env.example` 模板只写变量名与示例假值；生产密钥通过部署机受限权限文件或 Secret 管理注入 |
| 数据库变更 | `oj-server` 启动时 Flyway 自动执行迁移（生产建议先备份再发布，大表变更单独评估锁表风险） |
| 滚动与停机 | 首期单实例 `oj-server` 更新允许短暂停机；更新前确认队列消息持久化，停机不会丢提交 |
| 时区与时间同步 | 所有容器统一 `TZ=Asia/Shanghai`（或统一 UTC 由前端格式化，二选一并保持一致），宿主机开启 NTP 时间同步（比赛罚时与 JWT 过期强依赖准确时钟） |

### 12.4 数据备份策略

| 数据 | 备份内容 | 建议频率与保留 |
|---|---|---|
| MySQL | 全量逻辑备份（`mysqldump --single-transaction` 或物理备份工具）+ binlog（如需点对点恢复） | 每日全量；保留最近 7 天日备 + 最近 4 周周备；备份文件存到非本机目录 |
| 测试数据（阿里云 OSS） | 对象不可变（按版本 Key 保存）+ 定期使用 `ossutil` 增量同步到异机/NAS（或开启跨区域复制增强容灾） | 每日增量；每次大规模比赛前额外备份一次；每月抽查一个历史版本下载恢复并校验 SHA-256 |
| Redis / RabbitMQ | Redis AOF/RDB 常规持久化；RabbitMQ 定义/队列参数导出备份（消息本身无需长期备份） | 随主机快照或定时任务；队列堆积期间不做破坏性重启 |
| 源码与配置 | Git 远端仓库 + 生产 Compose/环境模板脱敏归档 | 每次发布打 Tag |

### 12.5 开发与生产环境差异

| 环境 | 部署方式 | 注意事项 |
|---|---|---|
| 本地开发（macOS arm64） | `docker-compose.dev.yml` **只起 MySQL、Redis、RabbitMQ**（无需本地对象存储容器）；前后端在本机 IDE/Vite 热更新运行 | 本地 `oj-server` 连接阿里云开发测试 Bucket（如 `oj-testdata-dev`）：默认公网域名对 2025-03-20 后新账号的内地 Bucket 会被 `PublicEndpointForbidden` 拦截，因此需配置已备案并绑定证书的自定义域名客户端（`OSS_PUBLIC_CUSTOM_DOMAIN` + `useCName(true)`），`OSS_USE_INTERNAL_ENDPOINT` 必须设为 `false`。若学校开发机不想备案域名，可在真实 OSS 集成测试外临时将存储适配层替换为本地临时目录实现，但生产与联调验收必须用真实 OSS |
| 评测联调环境 | 一台 Linux 虚拟机或局域网 Linux 主机跑 `judge-worker` | 校外/局域网 Worker 通过 `oj-server` 下发的自定义域名 HTTPS 预签名 URL 拉取测试包；验证本地 SHA-256 缓存命中后不重复产生公网下载。macOS Docker Desktop 的容器隔离行为与原生 Linux cgroup 存在差异，**判题耗时、内存和沙箱安全验收必须在原生 Linux 评测机执行** |
| 生产环境 | 业务节点 Compose（优先同地域阿里云 ECS）+ 独立 Linux 评测机 | 同地域 ECS 场景下服务端上传与 Worker 拉包全部走 OSS 内网（免公网流量费且无需自定义域名）；跨机 RabbitMQ 建议启用 TLS，公网 OSS 预签名 URL 强制 HTTPS；宿主机开启 NTP 时钟同步，避免预签名 URL 因机器时钟偏差提前失效或被拒绝 |

---

## 13. 测试、质量与可观测性

| 分类 | 工具/方案 | 重点覆盖内容 |
|---|---|---|
| 后端单元测试 | JUnit 5、Mockito、Spring Boot Test（`@WebMvcTest` / `@ServiceTest` 按层测试） | JWT 签发校验、Refresh 轮换与重放检测、角色越权、测试包校验逻辑 |
| 集成测试 | Testcontainers（MySQL 8、Redis 7、RabbitMQ） | Flyway 迁移脚本从零执行、提交幂等落库、队列 Confirm/Ack/DLQ；**不用 Testcontainers 模拟 OSS**（容器无法复现阿里云 RAM 鉴权、V4 签名与 `PublicEndpointForbidden`/CNAME 域名策略） |
| OSS 存储测试 | 单元测试 Mock `TestDataStorage` 接口 + **按需开启真实 OSS 集成测试**（独立 Maven Profile 或 `@EnabledIfEnvironmentVariable`） | 连接独立开发/测试 Bucket（`oj-testdata-dev`）并使用 CI 专用最小权限 RAM 凭证，每次测试以唯一前缀隔离 Object Key、测后清理；覆盖 Put/Head/Get、内网与自定义域名预签名 GET 下载、过期 URL 与错误凭证拒绝路径 |
| 测试包安全测试 | 构造 Zip Slip、ZIP 炸弹、超大文件、软链接、缺少 `.out`、编号断档的 ZIP | 全部应被安全拒绝且不落库为生效版本、不在磁盘残留临时文件 |
| 沙箱安全测试集 | 恶意代码库：死循环、`sleep`、fork 炸弹、疯狂 malloc、写满磁盘、向 stdout 疯狂打印、尝试 socket 联网、读取 `/etc` 或探测环境变量 | 均能在限制内终止，宿主机与其他并行评测任务不受影响 |
| 并发与幂等测试 | 模拟同一消息重复投递 2 次、Worker 处理中途 kill、重判后旧结果迟到 | 数据库无重复测试点记录，旧批次结果不覆盖新重判结果 |
| 前端测试 | Vitest + Testing Library；Playwright E2E | 401 并发刷新只触发一次 Refresh、终态停止轮询、教师上传测试包完整流程 |
| 日志规范 | SLF4J + Logback JSON；MDC 贯穿 `traceId`、`submissionId` | 编译器完整报错只写服务端受限日志或截断存储，前端只展示截断后的必要信息 |
| 指标监控 | Actuator + Micrometer（按需接 Prometheus + Grafana） | HTTP 耗时/错误率、JVM 内存、RabbitMQ 队列积压与 DLQ 数、`PENDING/JUDGING` 超时提交数、各语言评测耗时、OSS 上传下载失败率与 OSS 外网流出流量（`NetworkOut`）用量 |
| 告警 | 校内邮件/Webhook/群机器人（简单实现即可） | DLQ 非空、评测队列持续积压超阈值、磁盘空间不足、证书/备份任务失败 |

---

## 14. 容量估算与比赛峰值设计

### 14.1 概念区分

| 指标 | 说明 |
|---|---|
| 数百人同时在线/提交 | 不等于同一秒要同时跑几百份程序。Web 接收请求并写入 RabbitMQ 很轻松，压力集中在评测 Worker 的执行速度 |
| 提交接口目标 | 单机 Spring Boot 接收代码并落库入队可支撑每秒数十到上百次写入（源码限制 64KB 内），远超人工点击提交速率 |
| 评测吞吐瓶颈 | 单题运行耗时 × 测试点数量 × 编程语言开销。例如 C++ 单点 0.05s、10 个点约 0.5s（含容器启动开销可能到 1～2s）；Java 单容器启动与 JVM 启动开销明显更高 |

### 14.2 容量与削峰建议

| 项目 | 建议 |
|---|---|
| 评测机并发数 | 按内存先算账：8C32G 评测机建议同时运行 4～8 个 Java 评测容器（或等效资源 C/C++ 8～12 个），给宿主系统和 Worker 预留 8GB 以上内存 |
| 横向扩容 | 比赛前如果实测吞吐量不足，直接增加 `judge-worker` 节点加入同一 `judge.request` 队列即可线性分担（在 OSS 拉包带宽与 RabbitMQ 网络未成为瓶颈前） |
| 测试包缓存 | Worker 本地缓存测试包解压目录（上限可配，如 20GB，按 LRU 清理），比赛期间同一题几百次提交只下载一次压缩包 |
| 队列削峰 | 开赛后队列出现几十到几百条积压是正常且安全的现象；前端显示“排队中”，不要通过无限加单机并发把评测机内存打爆导致大面积 MLE/宿主机 OOM |
| 防刷提交 | 可配置同一用户提交最小间隔（如 5～10 秒一次，首期可做软限制，二期比赛做成比赛级规则），防脚本恶意刷爆队列 |
| 代码编译缓存（可选优化） | 首期每个提交只编译一次然后跑所有测试点；不要每个测试点重新编译。跨提交编译缓存收益与风险并存，首期不做 |

---

## 15. 二期扩展预留设计

| 扩展项 | 首期预留方式 | 二期实现要点 |
|---|---|---|
| ACM 比赛与提交关联 | `submission` 保持纯粹的“题目 + 代码 + 测试数据版本”判题模型；比赛用独立关联表 `contest_submission(submission_id, contest_id, ...)` | 比赛提交仍走同一评测队列，仅附加比赛上下文与访问控制 |
| 实时排行榜 | 提交终态落库时预留发布领域事件（Spring ApplicationEvent 或本地消息表） | Redis ZSet/Hash 维护榜单缓存，MySQL 事务数据可全量重建榜单 |
| 封榜与滚榜 | 提交记录有精确 `created_at` 与 `submission` 状态历史（或重判不影响首次 AC 时间口径的设计） | 封榜后公榜只展示封榜时刻快照，后台保留真实榜；赛后按事件序列生成滚榜播放数据 |
| SSE 实时推送 | 提交状态变更逻辑收敛在统一的 SubmissionService 状态更新入口 | 后续由该入口发布状态变更事件，通过 SSE 推送给订阅前端；轮询接口保留作降级 |
| 更多语言 | 语言使用枚举 + 策略接口（`LanguageJudgeStrategy` 定义编译与运行命令、资源倍率） | 新增语言实现策略 + 评测镜像预装运行时，不改动队列与提交主流程 |
| Special Judge / 多文件 | 测试包校验器与比较器抽象成接口（首期只实现标准输出比较器） | 后续增加 SPJ 编译与沙箱内受限执行逻辑，但仍严格隔离 SPJ 与选手程序交互权限 |

---

## 16. 主要风险与应对清单

| 风险 | 影响 | 应对措施 |
|---|---|---|
| 新账号默认公网域名受限（`PublicEndpointForbidden`）/ 域名无 ICP 备案 | 2025-03-20 后新开通 OSS 的账号无法用默认公网域名读写内地 Bucket；无已备案域名则无法绑定内地 Bucket 自定义域名供校外 Worker 公网拉包 | 优先把业务与评测 Worker 部署在同地域阿里云 ECS，走内网 Endpoint（无需自定义域名即可上传与内网拉包）；若需校外 Worker 拉包，提前准备已完成 ICP 备案的域名并在 OSS 控制台先绑定、配 CNAME、托管 SSL 证书；或评估非中国内地 Bucket（免备案但跨境延迟高、计公网流量费） |
| 公网拉包导致 OSS 外网流出流量费超支 | 校外 Worker 缓存未命中、测试包版本频繁变更或预签名链接泄露时产生公网 `NetworkOut` 流量费 | 同地域 ECS 强制走内网 Endpoint；Worker 按 SHA-256 本地缓存不可变测试包；Bucket 保持私有、预签名 URL 仅 5～10 分钟有效；设置阿里云预算/流量告警，必要时购买下行流量包 |
| OSS Java SDK V2 处于 0.x 版本演进期 | 小版本升级可能调整接口或行为细节 | 锁定 `0.6.2` 版本；业务只依赖 `TestDataStorage` 接口；升级前跑真实 OSS 集成测试验收 |
| 老教程误导使用 `minio/minio` 或旧 SDK | CI 构建拉不到镜像，或误引入无补丁旧版本/混用两代 OSS SDK | 仓库文档与 Compose 模板明确禁用 MinIO CE/AIStor；评审检查不引入 `minio` 镜像、`io.minio` 依赖和旧版 `aliyun-sdk-oss`（V1）依赖 |
| Refresh Token Cookie 使用不当引发 CSRF/XSS | 会话被盗用 | Token 放 `HttpOnly` Cookie、限制 `Path` 与 `SameSite=Lax`；刷新接口要求自定义 Header；题面禁用原始 HTML；依赖定期升级 |
| Worker 高负载下内存耗尽导致批量 MLE | 比赛时大面积误判 MLE | 限制单机并发与 `prefetch`；Java 容器限额与 `-Xmx` 分离；监控宿主机可用内存与 cgroup OOM kill 事件，OOM kill 与正常 MLE 区分处理 |
| 用户代码沙箱逃逸或资源滥用 | 危害评测机与其他任务 | rootless 运行时、非 root、`--network=none`、cap-drop、seccomp、只读根文件系统、tmpfs 限额、墙钟强杀；评测机专机专用、无核心业务凭证、不公网暴露管理端口 |
| 队列重复投递或迟到结果 | 状态回退、重复测试点数据 | 手动 Ack + 数据库唯一约束 + `rejudge_seq` 版本号幂等校验 |

---

## 17. 对象存储选型说明

对象存储早期评估过 MinIO 和自建 RustFS。MinIO 开源社区版已停止维护（见 8.1 节），自建存储则需要额外维护存储进程、磁盘和备份，最终选择阿里云 OSS 私有 Bucket。

业务代码通过自定义 `TestDataStorage` 接口访问存储，不直接依赖 OSS SDK。后续如需更换存储服务，替换接口实现并调整配置即可。

## 18. 存储选型核实参考链接

阿里云 OSS 官方文档与依赖元数据：

- OSS Java SDK V2 总览（Maven 依赖与快速开始）：https://help.aliyun.com/zh/oss/developer-reference/oss-sdk-for-java-2-0/
- 使用预签名 URL 上传（Java SDK V2，`PresignOptions` / 依赖说明）：https://help.aliyun.com/zh/oss/developer-reference/presign-put-object-java-sdk-v2
- 使用预签名 URL 下载（Java SDK V2，`oss:GetObject` 权限与 `GetObjectRequest` 示例）：https://help.aliyun.com/zh/oss/developer-reference/presign-get-object-java-sdk-v2
- 通过 Bucket 默认域名访问 OSS（内外网域名格式、`useInternalEndpoint`、内网流量免费、HTTPS）：https://help.aliyun.com/zh/oss/user-guide/access-oss-via-bucket-domain-name
- 访问域名与网络连接概述（内网直连说明）：https://help.aliyun.com/zh/oss/user-guide/access-and-network-overview
- 地域和 Endpoint（含 2025-03-20 起新账号默认公网 Endpoint 访问内地 Bucket 限制说明）：https://help.aliyun.com/zh/oss/user-guide/regions-and-endpoints
- 通过自定义域名访问 OSS（ICP 备案要求、先绑定后 CNAME、证书托管、仅公网访问）：https://help.aliyun.com/zh/oss/user-guide/access-buckets-via-custom-domain-names
- OSS 流量费用说明（入方向免费、内网出方向免费、公网 `NetworkOut` 计费、下行流量包抵扣范围）：https://help.aliyun.com/zh/oss/traffic-fees
- Maven Central `alibabacloud-oss-v2` 版本元数据（核实 `0.6.2` release）：https://repo1.maven.org/maven2/com/aliyun/alibabacloud-oss-v2/maven-metadata.xml
- 阿里云 OSS Java SDK V2 官方 GitHub 仓库：https://github.com/aliyun/alibabacloud-oss-java-sdk-v2

历史背景资料（8.1 节说明为什么不采用 MinIO）：

- MinIO 官方归档仓库（README 声明不再维护）：https://github.com/minio/minio
- MinIO 官方定价页 FAQ（明确 MinIO OSS End of Life，AIStor 商业许可与 Free 限制）：https://min.io/pricing
- MinIO AIStor 官方许可证文档（过期只读/离线规则、Free 无静态加密等）：https://docs.min.io/aistor/operations/licenses/
