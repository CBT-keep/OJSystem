# 后端总体架构设计

- 关联文档：技术选型 [TECH_STACK.md](../../TECH_STACK.md)、沙箱细则 [sandbox.md](sandbox.md)、表设计 [../database/schema.md](../database/schema.md)、内部接口安全依据 [ADR-0002](../decisions/0002-worker-context-pull-via-internal-api.md)

## 1. Maven 多模块结构

根工程 `oj-parent`（`packaging=pom`，统一管理 JDK 21、Spring Boot 3.x、依赖版本与编码 UTF-8），位于仓库 `backend/` 目录，即 `backend/pom.xml`；子模块为 `backend/oj-common`、`backend/oj-server`、`backend/judge-worker`，Maven Wrapper（`./mvnw`）命令均在 `backend/` 下执行。

| 模块 | 职责 | 允许依赖 | 明确不放什么 |
|---|---|---|---|
| `oj-common` | MQ 消息 DTO（`JudgeRequestMessage`、`JudgeResultMessage`）、共享枚举（`Role`、`UserStatus`、`Language`、`Difficulty`、`ProblemStatus`、`SubmissionStatus`、`CaseStatus`）、MQ 队列/交换机常量、内部 Header 常量 | 仅 Jackson 注解、Jakarta Validation API（不加 Web/DB  starter） | 数据库 Entity、Mapper、业务 Service |
| `oj-server` | Web REST API、认证与安全、用户/题目/测试包/提交业务、OSS 存储适配、RabbitMQ 生产与结果消费、Flyway 迁移、审计、定时兜底任务 | `oj-common`、Spring Web、Security、Validation、MyBatis-Plus、MySQL、Flyway、Redis、AMQP、阿里云 OSS SDK V2 `0.6.2`、springdoc-openapi | Docker 调用能力、沙箱执行逻辑、Docker Socket |
| `judge-worker` | MQ 消费评测任务、调用 `oj-server` 内部接口获取上下文、下载并缓存测试包、驱动 rootless Docker 沙箱编译与运行、比较输出、回传结果 | `oj-common`、Spring AMQP、Spring（含 `RestClient`）、Jackson | Web Controller、MySQL 驱动/Mapper（Worker 不连接业务库）、OSS 长期 AK/SK |

## 2. 代码包结构约定

`oj-server` 根包 `com.oj.server`：

| 子包 | 内容 |
|---|---|
| `config` | SecurityFilterChain、JWT、Redis、RabbitMQ、OSS Client Bean、OpenAPI、MyBatis-Plus 配置 |
| `common` | 统一响应 `ApiResponse<T>`、业务异常 `BizException`、错误码枚举、全局异常处理器、分页对象 |
| `security` | JWT 认证过滤器、`CurrentUser` 解析与 `@AuthenticationPrincipal` 适配、Refresh Cookie 工具、登录/改密拦截 |
| `auth` / `user` / `problem` / `testdata` / `submission` / `audit` | 各业务子域内部再分 `controller`、`service`、`mapper`、`entity`、`dto` |
| `storage` | `TestDataStorage` 接口与 `OssTestDataStorage` 实现（`internalClient` 上传/签发内网 URL，`publicPresignClient` 签发公网自定义域名 URL） |
| `messaging` | RabbitMQ 生产者（Publisher Confirm）与 `judge.result` 消费者（手动 Ack + 幂等落库） |
| `internalapi` | 面向 `judge-worker` 的 `/internal/api/worker/**` 接口与 `WorkerTokenFilter`（校验 `X-Worker-Token`） |
| `task` | 定时兜底任务：`PENDING` 未投递补偿、`JUDGING` 超时巡检 |

`judge-worker` 根包 `com.oj.worker`：`consumer`（监听器与手动 Ack）、`client`（`OjServerClient` 调内部接口并回传结果优先走 MQ `judge.result`）、`cache`（SHA-256 测试包缓存 + 20GB LRU 上限清理）、`sandbox`（`ProcessBuilder` 参数列表调用 docker/podman，禁止字符串拼 shell）、`language`（`LanguageJudgeStrategy` 接口与 C++/Java/Python 实现）、`judge`（编译一次、逐测试点运行、流式比较输出）。

## 3. 部署与网络拓扑

```text
本地/校内开发（无前端）：
  开发者本机 (macOS/Linux)
    ├── IntelliJ / .http / Swagger UI (访问 http://localhost:8080)
    ├── oj-server (Spring Boot, 端口 8080)
    ├── judge-worker (Java 进程，建议仅在原生 Linux 上运行沙箱)
    └── docker-compose.dev.yml 启动：MySQL 8 (3306)、Redis 7 (6379)、RabbitMQ (5672 / 管理 15672)
    └── 外部依赖：阿里云 OSS Bucket（oj-testdata-dev 开发桶）

生产/验收环境（后续）：
  Nginx (80/443，只反代 /api 与 /v3/api-docs 或按配置关闭文档) ── 不反代 /internal/** ──> oj-server
  oj-server ── 内网 Endpoint (同地域 ECS) 或 自定义域名 HTTPS ──> 阿里云 OSS
  judge-worker (专用原生 Linux x86_64 评测机，rootless Docker)
      ├── 出站 -> RabbitMQ (5672，校内受信网或 TLS)
      ├── 出站 -> oj-server 内网地址:8080 /internal/api/worker/**（X-Worker-Token）
      └── 出站 -> OSS（同地域 ECS 走内网 Endpoint 预签名 URL；校外走自定义域名 HTTPS 预签名 URL）
```

## 4. 核心调用时序

### 4.1 登录与令牌轮换

1. `POST /api/auth/login`：校验账号存在、`status=ACTIVE`、BCrypt 匹配（统一模糊报错防枚举）；检查 Redis 失败计数未锁。
2. 生成 Access JWT（30 分钟，`sub=userId`、`role`、`sid` 会话家族 ID）与随机 Refresh Token（256 bit），Refresh Token 只把 SHA-256 哈希写 Redis（结构见 [../database/schema.md](../database/schema.md)），通过 `Set-Cookie` 下发。
3. 前端/客户端请求业务接口带 `Authorization: Bearer <accessToken>`；Access 过期调 `POST /api/auth/refresh`（带 Cookie 与 `X-Requested-With` 头）轮换：旧 Refresh 哈希立即删除，签发新对；若提交已不存在的 Refresh 哈希且属于重放判定场景，吊销整个 `familyId` 下全部令牌。

### 4.2 测试包上传与版本生效

1. 教师/管理员 `POST /api/problems/{id}/testdata`（multipart `file` + `activate` 参数）。
2. `oj-server` 校验归属与大小上限（压缩包 ≤100MB）→ 解压到独立临时目录做 Zip Slip/软链接/数量/解压总大小校验并核对 `{i}.in`/`{i}.out` 连续配对 → 计算 ZIP 的 SHA-256。
3. 事务外先上传 OSS（不可变 Key `problems/{problemId}/versions/{version}/testdata.zip`，`version` 用数据库生成或先查最大版本+1 加唯一约束兜底重试）；上传成功后在短事务内插入 `problem_testdata` 行（版本冲突则重新分配版本重传一次，失败抛 500/409 并清理临时目录），`activate=true` 时同事务更新 `problem.active_testdata_id`。
4. 无论成功失败都清理服务端临时解压目录；未上传 OSS 成功的不写 `problem_testdata`。

### 4.3 提交与评测主链路

1. `POST /api/submissions`：校验题目 `PUBLISHED` 且 `active_testdata_id` 非空、源码 UTF-8 字节 ≤65536、`Language` 合法；Redis `SET submit:lock:{userId} NX PX` 做提交间隔限制（默认 5000ms，可配 0 关闭）。
2. 事务写入 `submission`（`status=PENDING`、`testdata_id=problem.active_testdata_id`、`rejudge_seq=0`、`code_sha256`）→ 提交事务后投递 `judge.request`（Publisher Confirm；落库与投递靠 `PENDING` 超时补偿任务兜底一致性）。
3. `judge-worker` 收到 `JudgeRequestMessage`（只含 `submissionId`、`rejudgeSeq`、`testdataId`、`language`、`traceId`、`publishedAt`）→ 调 `oj-server` 内部接口 `POST /internal/api/worker/context` 获取源码、题目限制与预签名下载 URL；若服务端返回 409（任务已过期重判/已取消）则直接 Ack 跳过。
4. Worker 检查本地 `cache/{sha256}/` 解压缓存是否存在且校验清单完整；未命中则下载 ZIP 到临时文件、核对 SHA-256 后原子解压到缓存目录（防并发重复下载用按 SHA-256 加锁）。
5. 在提交独立工作目录启动编译容器编译一次 → 编译失败直接组装 `CE` 结果；编译成功则按测试点顺序逐点启动全新一次性运行容器 → 得到各点状态与汇总状态 → 向 `judge.result` 发布 `JudgeResultMessage` 并等待 Publisher Confirm 成功后手动 Ack `judge.request`。
6. `oj-server` 消费 `judge.result`：事务内按 `submissionId` 查行并比对 `rejudge_seq`（不等则忽略迟到结果），更新 `submission` 终态/耗时/内存/`finished_at`，删除该提交旧 `submission_case` 并批量插入本次 `cases`；提交事务后手动 Ack。

## 5. RabbitMQ 拓扑与消息契约

| 项 | 配置值 |
|---|---|
| 业务交换机 | `oj.judge.exchange`（`direct`，durable） |
| 死信交换机 | `oj.judge.dlx`（`direct`，durable） |
| 主队列 | `judge.request`（routingKey `judge.request`）、`judge.result`（routingKey `judge.result`），均 durable |
| 重试队列 | `judge.request.retry`（routingKey `judge.request.retry`，TTL 10000ms，`x-dead-letter-exchange=oj.judge.exchange` 回流主队列）、`judge.result.retry` 同理 |
| 死信队列 | `judge.request.dlq`（routingKey `judge.request.dlq`）、`judge.result.dlq`（routingKey `judge.result.dlq`） |
| 消费者参数 | `acknowledge-mode: manual`；Worker `prefetch = maxConcurrentSubmissions`（默认 6）；`oj-server` 结果消费者 `prefetch=20` |
| 重试策略 | 基础设施异常（OSS 下载超时/5xx、内部接口 5xx、DB 瞬断）走 retry 队列最多 3 次（读 `x-death` count），超限或不可恢复异常路由到 DLQ；`CE/WA/TLE` 等业务终态不重试 |

`JudgeRequestMessage` 字段：`submissionId`(Long,必填)、`rejudgeSeq`(Integer,必填)、`testdataId`(Long,必填)、`language`(String,必填)、`traceId`(String,必填)、`publishedAt`(Long,epoch ms)。

`JudgeResultMessage` 字段：`submissionId`(Long)、`rejudgeSeq`(Integer)、`status`(String，终态之一 `AC/WA/TLE/MLE/RE/CE/SE`)、`timeMs`(Integer)、`memoryKb`(Integer)、`errorMessage`(String,可空,截断 ≤8192 字符)、`traceId`(String)、`finishedAt`(Long,epoch ms)、`cases`(数组：`{caseIndex:Integer, status:String, timeMs:Integer, memoryKb:Integer}`)。详细 REST 回传兜底见 [../api/submissions.md](../api/submissions.md)。

## 6. 定时兜底任务（`oj-server` `task` 包）

| 任务 | 默认周期 | 逻辑 |
|---|---|---|
| `PendingSubmissionCompensator` | 每 30 秒 | 查 `status=PENDING` 且 `created_at < now-60s`（或上次补偿超 60s）的提交，重新投递 `judge.request`（携带原 `rejudge_seq`），重复投递由 Worker 上下文校验与结果幂等吸收 |
| `JudgingTimeoutInspector` | 每 60 秒 | 查 `status=JUDGING` 且超过阈值（默认 15 分钟，可配置）仍未进入终态的提交，标记为 `SE`（`error_message="评测超时，系统自动回收"`）。首期超时后直接判失败不重投，避免 Worker 异常时反复重投 |

## 7. Redis 使用规划

| Key 模式 | 类型 | TTL | 用途 |
|---|---|---|---|
| `auth:rt:{tokenSha256}` | Hash：`userId`、`familyId` | 7 天 | Refresh Token 校验与轮换 |
| `auth:fam:{familyId}` | Set（成员为 `tokenSha256`） | 7 天（每次轮换刷新） | 重放或登出时定位同一家族全部 Refresh Token |
| `auth:user_fams:{userId}` | Set（成员为 `familyId`） | 7 天（每次轮换刷新） | 改密/禁用账号/管理员重置密码时吊销该用户全部会话 |
| `auth:login_fail:ip:{ip}` | String 计数 | 10 分钟（首次失败设置） | IP 维度登录失败限流（如 20 次锁 10 分钟） |
| `auth:login_fail:acct:{username}` | String 计数 | 10 分钟 | 账号维度失败限流（5 次锁 10 分钟） |
| `submit:lock:{userId}` | String（`SET NX PX`） | 默认 5000ms | 防连点/防刷提交间隔锁 |
