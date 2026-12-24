# 数据库与 Redis 设计（首期）

- 数据库：MySQL 8.x，InnoDB，库/表/连接统一 `utf8mb4`（排序规则 `utf8mb4_0900_ai_ci`），时区统一（JDBC `serverTimezone=Asia/Shanghai` 或 UTC，全局一致）
- 同步约定：Flyway SQL 文件（代码阶段创建于 `oj-server/src/main/resources/db/migration/`）是实际建表依据，修改表结构时同步更新本文档
- 约束：首期不使用 MyBatis-Plus 自动建表，禁止 `ddl-auto`；所有时间字段 `DATETIME(3)`；主键统一 `BIGINT UNSIGNED AUTO_INCREMENT`

## 1. 表总览与 Flyway 脚本规划

| Flyway 文件（规划） | 包含表 | 内容 |
|---|---|---|
| `V1__init_sys_user.sql` | `sys_user` | 用户与角色表（**不在 SQL 里写死弱口令 hash**，初始管理员由启动初始化器按环境变量创建） |
| `V2__init_problem_and_testdata.sql` | `problem`、`problem_testdata` | 题目与测试数据版本表 |
| `V3__init_submission.sql` | `submission`、`submission_case` | 提交主表与测试点结果表 |
| `V4__init_audit_log.sql` | `audit_log` | 审计日志表 |

### 初始管理员初始化规则

- `AdminAccountInitializer`（`ApplicationRunner`）启动时检查 `sys_user` 中是否存在 `role='ADMIN'` 的记录。
- 若无，则读取环境变量 `INITIAL_ADMIN_USERNAME`（默认 `admin`）与 `INITIAL_ADMIN_PASSWORD`；若密码未设置则生成高熵随机密码，并在启动日志**仅打印一次**提示尽快登录修改。
- 初始管理员 `password_reset_required=1`，BCrypt（strength 10）加密入库，写一条 `audit_log`（`action=ADMIN_INIT`）。

## 2. `sys_user`（用户表）

| 字段 | 类型 | 空/默认 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `username` | VARCHAR(64) | NOT NULL | 登录账号（学号/工号/管理员账号），大小写敏感策略由 utf8mb4 collation 决定（默认不区分大小写） |
| `password_hash` | VARCHAR(100) | NOT NULL | BCrypt 哈希（60 字符） |
| `real_name` | VARCHAR(64) | NOT NULL | 姓名/昵称（校内为真实姓名） |
| `role` | VARCHAR(16) | NOT NULL | 枚举字符串：`STUDENT`、`TEACHER`、`ADMIN` |
| `status` | VARCHAR(16) | NOT NULL DEFAULT `'ACTIVE'` | 枚举字符串：`ACTIVE`、`DISABLED` |
| `password_reset_required` | TINYINT(1) | NOT NULL DEFAULT 1 | 1=下次登录必须先修改密码 |
| `created_at` | DATETIME(3) | NOT NULL DEFAULT CURRENT_TIMESTAMP(3) | 创建时间 |
| `updated_at` | DATETIME(3) | NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) | 更新时间 |

索引与约束：主键 `id`；唯一索引 `uk_sys_user_username (username)`；普通索引 `idx_sys_user_role_status (role, status)`。

## 3. `problem`（题目表）

| 字段 | 类型 | 空/默认 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 题目 ID |
| `title` | VARCHAR(200) | NOT NULL | 题目标题 |
| `description_md` | MEDIUMTEXT | NOT NULL | 题目描述（Markdown，含 LaTeX 源文本，纯文本存储不渲染 HTML） |
| `input_md` | MEDIUMTEXT | NOT NULL | 输入说明 |
| `output_md` | MEDIUMTEXT | NOT NULL | 输出说明 |
| `samples_json` | JSON | NOT NULL | 样例数组，如 `[{"input":"1 2\n","output":"3\n"}]`，0～10 组 |
| `time_limit_ms` | INT UNSIGNED | NOT NULL DEFAULT 1000 | 单测试点基准时间限制 ms，范围 100～10000 |
| `memory_limit_mb` | INT UNSIGNED | NOT NULL DEFAULT 256 | 单测试点内存上限 MB，范围 32～2048 |
| `difficulty` | VARCHAR(16) | NOT NULL DEFAULT `'EASY'` | `EASY`、`MEDIUM`、`HARD` |
| `tags_json` | JSON | NOT NULL | 规范化字符串数组，如 `["dp","greedy"]`，最多 10 个、去重去空格、每个 ≤32 字符 |
| `status` | VARCHAR(16) | NOT NULL DEFAULT `'DRAFT'` | `DRAFT`、`PUBLISHED`、`ARCHIVED` |
| `owner_id` | BIGINT UNSIGNED | NOT NULL | 负责教师用户 ID（逻辑外键指向 `sys_user.id`） |
| `active_testdata_id` | BIGINT UNSIGNED | NULL | 当前生效测试包版本 ID（逻辑外键指向 `problem_testdata.id`）；上架前必须非空 |
| `created_at` | DATETIME(3) | NOT NULL DEFAULT CURRENT_TIMESTAMP(3) | 创建时间 |
| `updated_at` | DATETIME(3) | NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) | 更新时间 |

索引与约束：主键 `id`；索引 `idx_problem_status_id (status, id)`、`idx_problem_owner (owner_id)`。
说明：`active_testdata_id` 用逻辑外键而非物理外键，避免与 `problem_testdata` 形成循环约束；Service 层必须保证该 ID 属于当前 `problem.id`。

## 4. `problem_testdata`（测试数据版本表）

| 字段 | 类型 | 空/默认 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 测试包版本记录 ID |
| `problem_id` | BIGINT UNSIGNED | NOT NULL | 所属题目 ID |
| `version` | INT UNSIGNED | NOT NULL | 题目内单调递增版本号（1, 2, 3…） |
| `object_key` | VARCHAR(255) | NOT NULL | OSS 相对 Key：`problems/{problemId}/versions/{version}/testdata.zip`，不存完整 URL |
| `sha256` | CHAR(64) | NOT NULL | ZIP 文件整体 SHA-256 十六进制小写 |
| `size_bytes` | BIGINT UNSIGNED | NOT NULL | ZIP 字节数 |
| `case_count` | INT UNSIGNED | NOT NULL | 校验得到的测试点数量 |
| `created_by` | BIGINT UNSIGNED | NOT NULL | 上传人 ID |
| `created_at` | DATETIME(3) | NOT NULL DEFAULT CURRENT_TIMESTAMP(3) | 上传时间 |

索引与约束：唯一索引 `uk_testdata_problem_version (problem_id, version)`、`uk_testdata_object_key (object_key)`；普通索引 `idx_testdata_problem (problem_id, id)`。
不可变规则：本表记录只插入不修改不删除；题目换包通过新增行 + 更新 `problem.active_testdata_id` 完成。

## 5. `submission`（提交主表）

| 字段 | 类型 | 空/默认 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 提交 ID |
| `user_id` | BIGINT UNSIGNED | NOT NULL | 提交用户 ID |
| `problem_id` | BIGINT UNSIGNED | NOT NULL | 题目 ID |
| `testdata_id` | BIGINT UNSIGNED | NOT NULL | 提交时锁定的测试数据版本 ID（评测始终使用该版本） |
| `language` | VARCHAR(16) | NOT NULL | `CPP`、`JAVA`、`PYTHON` |
| `source_code` | MEDIUMTEXT | NOT NULL | 源码文本，UTF-8 编码字节数 ≤ 65536 |
| `code_sha256` | CHAR(64) | NOT NULL | 源码 SHA-256 |
| `status` | VARCHAR(16) | NOT NULL DEFAULT `'PENDING'` | `PENDING`、`JUDGING`、`AC`、`WA`、`TLE`、`MLE`、`RE`、`CE`、`SE` |
| `time_ms` | INT UNSIGNED | NULL | 已运行测试点最大耗时 ms（终态写入） |
| `memory_kb` | INT UNSIGNED | NULL | 已运行测试点最大内存 KB（终态写入） |
| `error_message` | VARCHAR(8192) | NULL | 编译错误或系统错误摘要（≤8192 字符） |
| `rejudge_seq` | INT UNSIGNED | NOT NULL DEFAULT 0 | 重判批次序号，每次重判 +1，用于幂等过滤迟到结果 |
| `created_at` | DATETIME(3) | NOT NULL DEFAULT CURRENT_TIMESTAMP(3) | 提交时间 |
| `finished_at` | DATETIME(3) | NULL | 进入终态时间 |

索引与约束：主键 `id`；索引 `idx_submission_user_id (user_id, id)`、`idx_submission_problem_status (problem_id, status)`、`idx_submission_status_created (status, created_at)`。

## 6. `submission_case`（提交测试点结果表）

| 字段 | 类型 | 空/默认 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `submission_id` | BIGINT UNSIGNED | NOT NULL | 所属提交 ID |
| `case_index` | INT UNSIGNED | NOT NULL | 测试点序号（从 1 开始） |
| `status` | VARCHAR(16) | NOT NULL | 单点终态：`AC`、`WA`、`TLE`、`MLE`、`RE`、`SE` |
| `time_ms` | INT UNSIGNED | NOT NULL DEFAULT 0 | 该点耗时 ms |
| `memory_kb` | INT UNSIGNED | NOT NULL DEFAULT 0 | 该点峰值内存 KB |

索引与约束：唯一索引 `uk_submission_case (submission_id, case_index)`。
写入规则：`oj-server` 在单个事务内接收结果时先校验 `rejudge_seq` 匹配，然后删除该 `submission_id` 的全部旧行并批量插入新行（因为 `stopOnFirstError=true`，只存实际运行的点）。

## 7. `audit_log`（审计日志表）

| 字段 | 类型 | 空/默认 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `operator_id` | BIGINT UNSIGNED | NULL | 操作人 ID；系统自动任务（如初始种子、超时兜底）为 NULL |
| `action` | VARCHAR(64) | NOT NULL | 如 `ADMIN_INIT`、`USER_CREATE`、`USER_IMPORT`、`USER_STATUS_CHANGE`、`USER_ROLE_CHANGE`、`PASSWORD_RESET`、`PASSWORD_CHANGE`、`PROBLEM_CREATE`、`PROBLEM_UPDATE`、`PROBLEM_STATUS_CHANGE`、`TESTDATA_UPLOAD`、`TESTDATA_ACTIVATE`、`SUBMISSION_CREATE`、`REJUDGE`、`JUDGE_TIMEOUT` |
| `target_type` | VARCHAR(32) | NOT NULL | `USER`、`PROBLEM`、`SUBMISSION`、`SYSTEM` |
| `target_id` | VARCHAR(64) | NOT NULL | 目标 ID 字符串 |
| `detail_json` | JSON | NULL | 变更前后摘要（不写入明文密码、Refresh Token、JWT 或源码全文） |
| `ip` | VARCHAR(45) | NULL | 客户端 IP（兼容 IPv6） |
| `created_at` | DATETIME(3) | NOT NULL DEFAULT CURRENT_TIMESTAMP(3) | 操作时间 |

索引与约束：索引 `idx_audit_operator_time (operator_id, created_at)`、`idx_audit_target (target_type, target_id)`。

## 8. 枚举值总表（与 `oj-common` Java enum 名称一致）

| 枚举类 | 合法值 |
|---|---|
| `Role` | `STUDENT`, `TEACHER`, `ADMIN` |
| `UserStatus` | `ACTIVE`, `DISABLED` |
| `Language` | `CPP`, `JAVA`, `PYTHON` |
| `Difficulty` | `EASY`, `MEDIUM`, `HARD` |
| `ProblemStatus` | `DRAFT`, `PUBLISHED`, `ARCHIVED` |
| `SubmissionStatus` | `PENDING`, `JUDGING`, `AC`, `WA`, `TLE`, `MLE`, `RE`, `CE`, `SE` |
| `CaseStatus` | `AC`, `WA`, `TLE`, `MLE`, `RE`, `SE` |
