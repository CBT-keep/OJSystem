# 首期后端开发路线与进度

- 状态列取值规则：`TODO`（未开始）、`DOING`（进行中）、`DONE`（已实跑测试通过）、`BLOCKED`（有外部阻塞，需在备注写原因）
- 更新要求：开始任务改为 `DOING`，代码、测试与文档同步完成后再改为 `DONE`
- 关联文档：范围 [../requirements/phase-1.md](../requirements/phase-1.md)、验收 [../testing/acceptance.md](../testing/acceptance.md)

## 当前下一步

进入 **M2-2 登录接口**：M2-1 已完成（安全配置、HS256 JWT 签发/校验、按 `sub` 查库校验状态与最新角色、`@PreAuthorize` 与 `40300` 映射，15 个安全测试通过）；下一步实现 `POST /api/auth/login`（Redis 双限流、BCrypt、Refresh Cookie 下发）。

## M0 首期文档与规范（里程碑状态：DONE）

| 编号 | 任务 | 状态 | 产出/备注 |
|---|---|---|---|
| M0-1 | 建立 `docs/` 目录规范与文档模板 | DONE | 需求、架构、数据库、API、测试、进度与 ADR 分类目录及模板已建立 |
| M0-2 | 生成 `docs/` 全套首期需求/架构/沙箱/表设计/API/测试/进度/ADR 文档 | DONE | `docs/INDEX.md` 已索引全部子文档（含 `CHANGELOG.md`），通过 `check_docs.py` |
| M0-3 | 确认首期范围（纯后端 + 6 项补充范围全纳入） | DONE | 2026-12-24 评审确认，见 ADR-0001 |

## M1 工程初始化与环境（里程碑状态：DONE）

| 编号 | 任务 | 状态 | 验收标准/产出 |
|---|---|---|---|
| M1-1 | 初始化 Maven 多模块（`oj-parent`、`oj-common`、`oj-server`、`judge-worker`）与 Maven Wrapper | DONE | `backend/` 下四模块骨架；JDK 21 执行 `./mvnw clean package` 通过（2026-12-26）；锁定 Spring Boot 3.5.16、MyBatis-Plus 3.5.19、springdoc 2.10.3、OSS SDK 0.6.2 |
| M1-2 | 编写 `docker-compose.dev.yml`（MySQL 8、Redis 7、RabbitMQ 带管理插件）与 `.env.example`、`docker/judge-runtime/Dockerfile` | DONE | MySQL 8.4 / Redis 7.4（AOF）/ RabbitMQ 3.13-management 一键启动全部 healthy（2026-12-27）；`.env` 已由根 `.gitignore` 忽略；`oj-judge-runtime:1.0.0` 构建通过且 g++ 13.3 / OpenJDK 21 / Python 3.12 三语言编译运行实测可用，详见 [../testing/acceptance.md](../testing/acceptance.md)；原生 Linux x86_64 构建留待 M4-7 复验 |
| M1-3 | 编写 Flyway V1～V4 迁移脚本与 `AdminAccountInitializer` 初始管理员种子 | DONE | `oj-server/src/main/resources/db/migration/` 下 V1～V4 建成 6 张表；`AdminAccountInitializer` 实现初始管理员 BCrypt 入库、强制改密、`ADMIN_INIT` 审计与未设密码时随机生成并仅打印一次；Testcontainers MySQL 8.4 测试 7 个通过（2026-12-27），覆盖从零迁移与字段/类型/索引核对，详见 [../testing/acceptance.md](../testing/acceptance.md) |
| M1-4 | 实现统一 `ApiResponse`、错误码枚举、`GlobalExceptionHandler`、分页封装、Jackson 时间格式、`traceId` MDC 拦截器、springdoc-openapi | DONE | `common` 下 `ApiResponse`/`ErrorCode`/`BizException`/`GlobalExceptionHandler`/`PageQuery`/`PageResult`/`TraceIdFilter` 与 `config` 下 `JacksonConfig`/`OpenApiConfig`/`WebConfig`（移除 XML 转换器，接口统一 JSON）；`40000`/`40100`/`50000`、分页校验、TraceId、时间格式单测通过，`oj-server` 共 19 个测试通过（2026-12-27），详见 [../testing/acceptance.md](../testing/acceptance.md) |
| M1-5 | 实现 `TestDataStorage` 接口与 `OssTestDataStorage`（`OSSClient` 单例、内外网双客户端 `presign`） | DONE | `storage` 下 `TestDataStorage` 与 `OssTestDataStorage`、`config` 下 `OssProperties`/`OssConfig`（`internalOssClient` 与按自定义域名条件创建的 `publicPresignClient`，`region` 为空时不装配）；Mock 单测 6 个通过（2026-12-27），覆盖上传参数、失败包装 50000、内网/公网预签名客户端选择、默认 TTL 与缺失公网配置报错；真实 OSS 集成测试 `OssTestDataStorageIT` 已提供并默认跳过，待配置真实凭证后实跑 |

## M2 登录链路与最小用户管理（里程碑状态：DOING）

| 编号 | 任务 | 状态 | 验收标准/产出 |
|---|---|---|---|
| M2-1 | Spring Security 6 配置、`JWT_SECRET` HS256 签发/校验过滤器（每次查库校验用户状态与最新角色）、`@PreAuthorize` | DONE | 满足 [../api/conventions.md](../api/conventions.md) 第 4、5 节；`SecurityConfig`、`JwtUtils`（HS256，claims 为 iss/sub/sid/jti/iat/exp）、`JwtAuthenticationFilter`（按 `sub` 查库校验状态与最新角色，禁用/不存在返回 `40102`）、`GlobalExceptionHandler` 方法级鉴权拒绝返回 `40300`；`JwtUtilsTest` 6 个 + `SecurityFilterTest` 9 个通过（2026-12-29，`oj-server` 共 41 个测试 40 通过 1 跳过），详见 [../testing/acceptance.md](../testing/acceptance.md) |
| M2-2 | 登录接口（IP/账号 Redis 双限流、BCrypt、防时间侧信道）与 Refresh Cookie 下发 | TODO | `auth.md` 第 1 节；用例 U01、U02 通过 |
| M2-3 | Refresh Token Redis 家族模型、轮换与重放吊销、登出、强制改密拦截与改密接口、`GET /api/auth/me` | TODO | 用例 U03、U04 通过 |
| M2-4 | 管理员用户管理接口（分页查、单个建号、CSV 导入、启停、改角色、重置密码）与 `audit_log` 落库 | TODO | 用例 U05、U06、U07 通过；`users.md` 契约一致 |

## M3 题目 CRUD 与测试数据版本管理（里程碑状态：TODO）

| 编号 | 任务 | 状态 | 验收标准/产出 |
|---|---|---|---|
| M3-1 | 题目 CRUD、角色可见性 SQL 过滤、标签 JSON 规范化、状态机与逻辑归档 | TODO | 用例 P01、P02、P03 通过；`problems.md` 契约一致 |
| M3-2 | ZIP 安全解压与配对校验器（Zip Slip/软链接/炸弹/文件数/配对连续性） | TODO | 用例 T01 全量通过（含恶意 ZIP 样本测试） |
| M3-3 | 测试包上传 OSS、递增版本分配并发兜底、版本列表与生效切换事务 | TODO | 用例 T02 通过；非归属教师与学生越权拦截通过 |

## M4 代码提交、沙箱评测与结果回传（里程碑状态：TODO）

| 编号 | 任务 | 状态 | 验收标准/产出 |
|---|---|---|---|
| M4-1 | RabbitMQ 拓扑声明（主/重试/DLX 队列、Confirm、手动 Ack）、提交落库与投递、`PENDING` 补偿任务 | TODO | 提交返回 `submissionId`；模拟 Broker 短时不可用补投成功 |
| M4-2 | `/internal/api/worker/context` 内部接口、`X-Worker-Token` 常量时间校验、`JUDGING` 状态标记与 `40930` 过期短路 | TODO | 用例 Q03 通过；Nginx 样例配置屏蔽 `/internal/` |
| M4-3 | Worker `OjServerClient`、测试包下载与 SHA-256 校验、按 SHA-256 本地缓存（并发锁 + 20GB LRU 上限） | TODO | 缓存命中不重复 HTTP 下载；SHA-256 不匹配拒绝运行并重试 |
| M4-4 | rootless Docker 沙箱封装（`ProcessBuilder` 参数列表、超时 `docker rm -f` 兜底）与三语言编译/运行策略、流式输出比较器 | TODO | 符合 [../architecture/sandbox.md](../architecture/sandbox.md) 命令与参数表；本地非 Linux 时单测 Mock 命令执行器 |
| M4-5 | Worker 逐点评测循环与 `JudgeResultMessage` Confirm 后 Ack；`oj-server` `judge.result` 幂等消费落库 | TODO | 用例 Q01 通过；Worker 中途 kill 不丢任务 |
| M4-6 | 提交列表/详情权限过滤、提交间隔限流、单条/按题目重判、`JUDGING` 超时标 `SE` 巡检 | TODO | 用例 S02、Q02 通过 |
| M4-7 | 原生 Linux 评测机上三语言全终态与沙箱恶意代码安全集实测，跑通全流程 `.http` 脚本并更新验收结果 | TODO | 用例 S01、S03 在 Linux 实跑通过，[../testing/acceptance.md](../testing/acceptance.md) 更新为真实执行结果 |

## 后续阶段（非首期，不在本表排期开发）

- React 18.3 + Ant Design 5 前端（题面 Markdown 渲染、Monaco 提交页、测试包上传页、管理后台）。
- SSE 实时评测状态推送、ACM 比赛/排行榜/封榜滚榜、Special Judge 等（见 `TECH_STACK.md` 第 2、15 节）。
