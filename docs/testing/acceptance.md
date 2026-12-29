# 测试策略与验收清单

- 当前执行情况：M1-3 数据库迁移与初始管理员种子、M1-4 统一响应与异常处理单测、M1-5 OSS 存储适配 Mock 单测、M2-1 JWT 工具与安全过滤器测试已执行通过（2026-12-29）；真实 OSS 集成测试 `OssTestDataStorageIT` 已提供但默认跳过（待配置真实凭证）；其余业务用例尚未执行（结果统一标 `未执行`，跑通后更新并记录日期与命令）
- 关联文档：[requirements/phase-1.md](../requirements/phase-1.md)、各模块 API 契约（[conventions.md](../api/conventions.md)、[auth.md](../api/auth.md)、[users.md](../api/users.md)、[problems.md](../api/problems.md)、[testdata.md](../api/testdata.md)、[submissions.md](../api/submissions.md)）

## 1. 测试分层与环境约定

| 层级 | 工具与依赖 | 覆盖范围 | 运行命令（代码阶段提供） |
|---|---|---|---|
| 单元测试 | JUnit 5、Mockito、Spring Boot Test（`@WebMvcTest`） | 密码/限流/轮换逻辑、角色与归属校验、ZIP 安全解压边界、统一异常映射、Worker 输出比较器与状态汇总 | `./mvnw test` |
| 集成测试（中间件真实容器） | Testcontainers（`mysql:8.4` 固定小版本、`redis:7`、固定 RabbitMQ 3.13 镜像）+ Spring Boot Test | Flyway V1～V4 从零迁移、登录/Refresh 并发轮换与重放吊销、提交落库 + MQ 收发 + 手动 Ack/DLQ、结果幂等与迟到忽略、卡死巡检任务 | `./mvnw -pl oj-server test` |
| OSS 存储测试 | 业务单测 Mock `TestDataStorage`；真实 OSS 测试用独立 Profile 或 `@EnabledIfEnvironmentVariable("OSS_IT_ENABLED")` 开启 | PutObject + 内网/自定义域名 `presignGet` 下载并比对 SHA-256；错误凭证/过期 URL 拒绝；测试用独立 `oj-testdata-dev` Bucket + 运行唯一前缀隔离并在测后尽力清理 | `OSS_IT_ENABLED=true ./mvnw -pl oj-server -am test -Dtest=OssTestDataStorageIT -Dsurefire.failIfNoSpecifiedTests=false`（需先配环境变量凭证） |
| 沙箱安全与判题实测 | 原生 Linux x86_64（Ubuntu 24.04）+ rootless Docker + 固定镜像 `oj-judge-runtime:1.0.0` | 三语言 `AC/WA/TLE/MLE/RE/CE`、墙钟强杀、恶意代码资源隔离、容器残留清理、测试包 SHA-256 缓存命中不重复下载 | Worker 集成测试标签 `sandbox-it`，在 Linux 评测机手动触发 |
| 端到端接口联调（无前端） | IntelliJ HTTP Client（`.http` 文件）或 `curl` 脚本 + Swagger UI | 跨角色完整业务流程（见第 3 节场景） | 按 `oj-server/src/test/http/` 下编号顺序执行 |

## 2. 关键自动化验收用例矩阵

> “结果”列只填：`未执行`、`通过`、`失败`（并附日期/备注）。

| 编号 | 模块 | 验收点 | 预期结果 | 对应测试位置（代码阶段创建） | 结果 |
|---|---|---|---|---|---|
| U01 | 认证 | 正确密码登录返回 Access Token 与 HttpOnly Refresh Cookie；错误密码统一 `40101` | `code=0` / `code=40101` | `auth/AuthFlowIntegrationTest` | 未执行 |
| U02 | 认证 | 连续 5 次密码错误后第 6 次正确密码也被限流返回 `42900`（10 分钟窗口） | `code=42900` | `auth/AuthFlowIntegrationTest` | 未执行 |
| U03 | 认证 | Refresh 轮换后旧 Refresh Token 再次使用触发重放保护，同一家族新 Refresh 也失效 | 均返回 `40103` | `auth/RefreshRotationIntegrationTest` | 未执行 |
| U04 | 认证 | 首次登录 `password_reset_required=1` 时访问 `/api/problems` 返回 `40301`；改密成功后旧 Refresh 全失效且可正常访问 | `40301` → `0` | `auth/PasswordChangeIntegrationTest` | 未执行 |
| U05 | 认证/用户 | 账号被 `ADMIN` 禁用后，未过期 Access Token 下一次请求立即返回 `40102` | `code=40102` | `user/UserAdminIntegrationTest` | 未执行 |
| U06 | 用户 | `STUDENT`/`TEACHER` 调 `/api/users/**` 全部返回 403；`ADMIN` 不能禁用自己或改自己角色 | `403` / `40300` | `user/UserAdminIntegrationTest` | 未执行 |
| U07 | 用户 | CSV 导入 10 行（含 2 行重复用户名、1 行角色非法）：成功 7 行失败 3 行明细准确，不回滚整批，审计日志不含明文密码 | 明细精确匹配 | `user/UserImportIntegrationTest` | 未执行 |
| P01 | 题目 | 学生列表只含 `PUBLISHED`，请求传 `status=DRAFT` 也看不到草稿；访问草稿详情返回 `40410` | 过滤与 `40410` 生效 | `problem/ProblemVisibilityIntegrationTest` | 未执行 |
| P02 | 题目 | 教师 A 不能修改/上下架教师 B 的草稿题（修改返回 `40300`，详情 `40410`）；`ADMIN` 可修改 | 越权拦截准确 | `problem/ProblemVisibilityIntegrationTest` | 未执行 |
| P03 | 题目 | 未上传/未设置生效测试包时切 `PUBLISHED` 返回 `40910`；设置后上架成功；归档后学生提交返回 `40410` | 状态机约束准确 | `problem/ProblemStatusIntegrationTest` | 未执行 |
| T01 | 测试包 | 构造 Zip Slip（`../evil`）、软链接、超 5000 文件、超 1GB 解压总量、`.in` 无对应 `.out`、编号断档 ZIP：全部返回 `42200`（超限 ZIP `42200`/`41300`），不落库版本、临时目录无残留 | 100% 拒绝且无副作用 | `testdata/TestdataZipValidatorTest` | 未执行 |
| T02 | 测试包 | 正常 3 测试点 ZIP 上传生成 v1 并激活；第二次上传生成 v2；切回 v1 后 `activeTestdataVersion=1`；用户接口响应 JSON 中不含 `objectKey` 字段 | 版本与保密性符合契约 | `testdata/TestdataFlowIntegrationTest` | 未执行 |
| S01 | 提交与评测 | 三种语言分别提交标准答案、错误答案、死循环、超内存、语法错误代码：分别得 `AC`、`WA`、`TLE`、`MLE`、`CE` | 终态准确 | Linux `sandbox/SubmissionJudgeIntegrationTest` | 未执行 |
| S02 | 提交安全 | 学生不能查看他人提交详情（`40430`）；教师只能看自己负责题目的他人提交；接口响应不含测试数据下载 URL 或 `.in/.out` 内容 | 权限与保密通过 | `submission/SubmissionPermissionTest` | 未执行 |
| S03 | 沙箱安全 | fork 炸弹（测试资源文件中预置 C/shell fork 循环样本）、疯狂 `malloc`、向 stdout 死循环打印、写大文件、创建 socket 连接外网、尝试读 `/root`：均被限额/拦截并在超时内清理，后续正常提交仍能 `AC` | 评测机不挂、无残留容器 | Linux `sandbox/SandboxEscapeTest` | 未执行 |
| Q01 | 队列与幂等 | 同一 `judge.result` 消息重复投递 2 次，`submission_case` 行数不翻倍且 `finished_at` 不变；重判后旧 `rejudgeSeq` 迟到结果被忽略 | 数据库幂等无回退 | `messaging/JudgeResultConsumerIntegrationTest` | 未执行 |
| Q02 | 卡死兜底 | 手工插入 `created_at` 为 5 分钟前的 `PENDING` 提交触发补偿投递；将 `JUDGING` 且超阈值记录由巡检标记为 `SE` | 任务恢复/收敛 | `task/SubmissionInspectorTest` | 未执行 |
| Q03 | Worker 凭证隔离 | 无 `X-Worker-Token` 或带普通用户 JWT 访问 `/internal/api/worker/context` 返回 `40302`；带正确 Token 但 `rejudgeSeq` 过期返回 `40930` | 鉴权与过期短路正确 | `internalapi/WorkerContextIntegrationTest` | 未执行 |

## 3. 无前端手工端到端验收脚本规划

代码阶段在 `oj-server/src/test/http/` 提供以下按序文件（首期用 `.http` 脚本替代前端联调）：

| 文件（规划路径，纯文本不建超链接） | 内容 |
|---|---|
| `oj-server/src/test/http/00-auth.http` | 初始 admin 登录 → 首次改密 → 重新登录拿新 token → 刷新 token |
| `oj-server/src/test/http/01-users.http` | 管理员建 `teacher01`/`student01`、导入 CSV、重置密码、越权反例 |
| `oj-server/src/test/http/02-problems-testdata.http` | 教师登录改密 → 建 A+B 题 → 上传测试包 → 切生效 → 上架；附学生/其他教师越权用例 |
| `oj-server/src/test/http/03-submissions.http` | 学生提交 AC/WA/TLE/CE 代码 → 轮询详情 → 修改测试包后重判 |
| `oj-server/src/test/http/04-testdata.zip` 生成脚本 | `scripts/make-sample-testdata.py`（生成合法的 5 测试点 ZIP 与恶意 ZIP 样例供本地联调） |

## 4. 测试执行记录

| 日期 | 执行环境 | 命令/范围 | 结果摘要 | 备注 |
|---|---|---|---|---|
| 2026-12-29 | macOS arm64 + JDK 21 + Docker Desktop 29.9.3 | `./mvnw -pl oj-server -am test`（M2-1 安全链路 + 既有测试） | 共 45 个测试：44 通过、1 跳过（`OssTestDataStorageIT`）。`JwtUtilsTest` 6 个：claims 含 `iss/sub/sid/jti/iat/exp` 且无 `username/role`、header 固定 HS256、换密钥/篡改/过期/错误 issuer 拒绝、不足 32 字节 secret 构造失败；`SecurityFilterTest` 9 个：无 Token/坏 Token 返回 `40100`、禁用或查无此人返回 `40102`、有效用户访问受保护接口 200、非管理员访问 `@PreAuthorize("hasRole('ADMIN')")` 返回 `40300`、角色变更立即生效、公开路径免 Token；`SchemaMigrationIntegrationTest` 4 个与 `AdminAccountInitializerIntegrationTest` 3 个在补充测试密钥后通过 | 测试暴露并修复：`GlobalExceptionHandler` 兜底 `Exception` 会截住方法级鉴权 `AccessDeniedException` 导致返回 50000，已显式处理为 `40300`；两个 `@SpringBootTest` 补 `app.jwt.secret` 测试属性 |
| 2026-12-27 | macOS arm64 + JDK 21 + Docker Desktop 29.9.3 | `./mvnw -pl oj-server -am test`（M1-5 OSS 存储适配） | 共 26 个测试：25 通过、1 跳过。`OssTestDataStorageTest` 6 个通过：`put` 走内网客户端且 bucket/key/contentType/contentLength 正确、OSS 异常包装为 `50000`、非法入参拒绝；`presignGet` 按 `worker-download-via-internal` 选择内网/公网客户端、默认 TTL 取 `presign-expire-minutes`、未配置公网域名时报错清晰；`OssTestDataStorageIT` 因未设置 `OSS_IT_ENABLED` 被跳过 | 真实 OSS 集成测试待 `.env` 填入 OSS 凭证后按上表命令执行；Surefire 已配置包含 `*IT.java` 以便 `-Dtest` 可发现 |
| 2026-12-27 | macOS arm64 + JDK 21 + Docker Desktop 29.9.3 | `./mvnw -pl oj-server -am test`（M1-4 新增单测 + 既有测试） | 共 19 个测试通过：`GlobalExceptionHandlerTest` 8 个覆盖 `40000`（字段错误数组、分页 page/size 越界与非数字参数）、`40100`、业务异常自定义消息与 `50000`（响应不含内部细节）；`TraceIdFilterTest` 2 个、`JacksonConfigTest` 1 个（`yyyy-MM-dd HH:mm:ss`）、`WebConfigTest` 1 个（移除 XML 转换器）；其余 7 个为 M1-3 迁移与初始管理员测试 | 接口响应默认因 swagger 间接引入 `jackson-dataformat-xml` 会协商成 XML，已用 `WebConfig` 移除 XML 转换器统一 JSON |
| 2026-12-27 | macOS arm64 + JDK 21 + Docker Desktop 29.9.3 | `./mvnw -pl oj-server -am test`（Testcontainers `mysql:8.4`） | `SchemaMigrationIntegrationTest`（4 个）与 `AdminAccountInitializerIntegrationTest`（3 个）共 7 个测试全部通过：V1～V4 从零迁移成功，6 张表字段顺序/关键类型/索引与 [../database/schema.md](../database/schema.md) 一致；初始管理员 BCrypt 入库、`password_reset_required=1`、`ADMIN_INIT` 审计落库、重复启动幂等、未设置密码时生成高熵随机密码并在日志仅打印一次 | 本机默认 `java` 为 17，需设置 `JAVA_HOME` 指向 JDK 21 再运行 Maven；另以 `.env` 环境变量启动 `oj-server` 连接 `docker-compose.dev.yml` 的 MySQL 验证通过（V1～V4 迁移、admin 与 ADMIN_INIT 审计落库） |
| 2026-12-27 | macOS arm64 + Docker Desktop 29.9.3（Compose 5.8.0） | `docker compose -f docker-compose.dev.yml up -d` 后检查 `docker compose ps`；`docker build -t oj-judge-runtime:1.0.0 docker/judge-runtime` 并在容器内实测三语言编译运行 | MySQL 8.4.13、Redis 7.4（AOF，`PONG`）、RabbitMQ 3.13-management（管理页 HTTP 200）均 healthy；镜像内 g++ 13.3.0 / javac 21.0.13.1 / Python 3.12.3 编译运行样例输出正确，`judge` 用户 UID/GID 10001 已创建 | 本机为 macOS arm64，`linux/amd64` 模拟构建因 QEMU 下 apt 安装超时（DeadlineExceeded）未完成；原生 Linux x86_64 构建与实测留待 M4-7 |
| （待代码阶段填写） | — | — | 尚未开始执行代码测试 | 当前仅完成首期文档编写 |
