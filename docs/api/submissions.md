# 代码提交与评测结果 API 契约（submissions）

- 模块前缀：`/api/submissions`（另含 1 个 `/api/problems/{id}/rejudge` 与 Worker 内部接口 `/internal/api/worker/**`）
- 通用约定：见 [conventions.md](conventions.md)
- 评测链路与 MQ 契约：[../architecture/overview.md](../architecture/overview.md)；沙箱与状态口径：[../architecture/sandbox.md](../architecture/sandbox.md)；Worker 内部接口设计依据：[ADR-0002](../decisions/0002-worker-context-pull-via-internal-api.md)
- 涉及表：[submission、submission_case、problem](../database/schema.md)

## 接口总览

| 方法 | 路径 | 说明 | 允许角色 |
|---|---|---|---|
| POST | `/api/submissions` | 提交代码（落库 + 投递评测队列） | 已登录用户（`STUDENT`/`TEACHER`/`ADMIN`） |
| GET | `/api/submissions` | 分页查询提交列表（不含源码，按角色过滤） | 已登录用户（按角色过滤） |
| GET | `/api/submissions/{id}` | 查询提交详情（含源码与测试点结果） | 本人 / 归属题目教师 / `ADMIN` |
| POST | `/api/submissions/{id}/rejudge` | 单条提交重判（使用当前生效测试包版本） | 归属题目教师、`ADMIN` |
| POST | `/api/problems/{problemId}/rejudge` | 按题目批量重判 | 归属题目教师、`ADMIN` |
| POST | `/internal/api/worker/context` | Worker 拉取判题上下文与短 TTL 预签名下载 URL | 仅持有效 `X-Worker-Token` 的 Worker |

## 1. 提交代码

- 方法/路径：`POST /api/submissions`
- 权限：已登录且 `password_reset_required=false`（学生、教师、管理员均可提交以验证题目）
- 幂等与限流：Redis `SET submit:lock:{userId} value NX PX {intervalMs}`，同一用户两次提交最小间隔默认 **5 秒**（配置 `app.judge.min-submit-interval-ms`，测试环境可设为 0）；未抢到锁返回 `42901`

### 请求参数

| 位置 | 字段 | 类型 | 必填 | 校验规则 |
|---|---|---|---|---|
| Body | `problemId` | long | 是 | 正整数 |
| Body | `language` | string | 是 | `CPP`、`JAVA`、`PYTHON`（大小写严格，非法返回 `40000`） |
| Body | `sourceCode` | string | 是 | 非空白；UTF-8 字节数 ≤65536（64KB），超限返回 `40000`；不允许 NUL 字符 `\u0000` |

### 处理规则

1. 查题目：不存在或当前用户不可见返回 `40410`。学生访问非 `PUBLISHED` 题目返回 `40410`；教师或管理员访问自己有权限查看但非 `PUBLISHED` 的题目并提交代码返回 `40912`。
2. 检查 `problem.active_testdata_id` 非空且对应 `problem_testdata` 存在，否则返回 `40910`（即使题目标了上架也做防御检查）。
3. 短事务插入 `submission`：`user_id`、`problem_id`、`testdata_id=problem.active_testdata_id`（锁定版本）、`language`、`source_code`、`code_sha256`、`status='PENDING'`、`rejudge_seq=0`；写 `audit_log`（`SUBMISSION_CREATE`）。
4. 事务提交后（`TransactionSynchronization.afterCommit` 或直接 Service 事务提交返回后）投递 `JudgeRequestMessage` 到 `judge.request`（Publisher Confirm）。投递失败只记 ERROR 日志与指标，**不回滚已落库的提交**，由 `PendingSubmissionCompensator` 定时任务在 60 秒后补投。
- 响应 `data`：`{"submissionId": 1001, "status": "PENDING"}`。

## 2. 提交列表（不含源码）

- 方法/路径：`GET /api/submissions`
- 权限：已登录用户
- Query 参数：

| 参数 | 必填 | 说明 |
|---|---|---|
| `page` / `size` | 否 | 默认 1 / 20，`size` ≤100 |
| `problemId` | 否 | 按题目过滤 |
| `status` | 否 | 按提交状态过滤（合法枚举见 [schema.md](../database/schema.md)） |
| `language` | 否 | `CPP`/`JAVA`/`PYTHON` |
| `userId` | 否 | 指定用户过滤；`STUDENT` 传非本人 ID 直接返回 `40300` |

- 可见范围基础条件（再叠加可选过滤条件）：
  - `STUDENT`：`submission.user_id = 当前用户ID`。
  - `TEACHER`：`submission.user_id = 当前用户ID OR problem.owner_id = 当前用户ID`（SQL 联表 `problem` 或子查询参数绑定实现）。
  - `ADMIN`：全表。
- 响应 `data`：分页对象，列表项字段：`id`、`problemId`、`userId`、`language`、`status`、`timeMs`、`memoryKb`、`rejudgeSeq`、`createdAt`、`finishedAt`（**列表不返回 `sourceCode` 与 `errorMessage`，避免大字段拖慢列表**）。

## 3. 提交详情（含源码与测试点摘要）

- 方法/路径：`GET /api/submissions/{id}`
- 权限与可见性（不可见统一返回 `40430` 防 ID 探测）：
  - `STUDENT`：仅 `submission.user_id == 自己`。
  - `TEACHER`：`submission.user_id == 自己` **或** `problem.owner_id == 自己`。
  - `ADMIN`：全部。
- 响应 `data`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` / `problemId` / `userId` / `testdataId` | long | 关联 ID（`testdataId` 仅为数字版本记录 ID，不泄露 Key） |
| `language` | string | `CPP`/`JAVA`/`PYTHON` |
| `sourceCode` | string | 源码原文（仅上述有权限角色可见） |
| `status` | string | `PENDING`/`JUDGING`/`AC`/`WA`/`TLE`/`MLE`/`RE`/`CE`/`SE` |
| `timeMs` / `memoryKb` | integer/null | 非终态为 `null`；终态为已运行测试点最大值 |
| `errorMessage` | string/null | 编译错误或系统错误摘要（≤8192 字符，已清理宿主机路径） |
| `rejudgeSeq` | int | 当前重判批次号 |
| `createdAt` / `finishedAt` | string/null | `yyyy-MM-dd HH:mm:ss` |
| `cases` | array | 已运行测试点列表：`[{"caseIndex":1,"status":"AC","timeMs":3,"memoryKb":2048}]`（首期只在终态一次性写入测试点结果，`PENDING`/`JUDGING` 时恒为 `[]`） |

> 轮询约定（供后续前端或 `.http` 调用参考）：非终态每 1～2 秒 GET 一次本接口，进入 `AC/WA/TLE/MLE/RE/CE/SE` 后停止轮询。

## 4. 单条重判

- 方法/路径：`POST /api/submissions/{id}/rejudge`
- 权限：`ADMIN` 或 `problem.owner_id == 当前教师ID`（提交不存在 `40430`；存在但教师非该题负责人返回 `40300`）
- 请求 Body：无（空 body）
- 处理规则：
  - 若当前状态为 `PENDING` 或 `JUDGING`，返回 `40911`（避免同一条并发重判打架；首期重判仅针对终态或 `SE` 任务）。
  - 重判统一使用题目当前的 `active_testdata_id` 对应的测试包版本（方便修复测试数据后重测；若 `active_testdata_id` 为空返回 `40910`）。事务内更新 `submission`：`testdata_id = problem.active_testdata_id`、`rejudge_seq = rejudge_seq + 1`、`status='PENDING'`、`time_ms=NULL`、`memory_kb=NULL`、`error_message=NULL`、`finished_at=NULL`，删除该提交旧的 `submission_case` 行。写 `audit_log`（`REJUDGE`）。
  - 事务提交后发送新 `JudgeRequestMessage`（携带新 `rejudgeSeq` 与新 `testdataId`）。旧 `rejudgeSeq` 的迟到结果在 `judge.result` 消费端被直接忽略并 Ack。
- 响应 `data`：`{"submissionId": 1001, "rejudgeSeq": 1, "status": "PENDING"}`。

## 5. 按题目批量重判

- 方法/路径：`POST /api/problems/{problemId}/rejudge`
- 权限：`ADMIN` 或 `problem.owner_id == 当前教师ID`（题目不存在 `40410`、教师非归属 `40300`）
- 请求 Body：

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `onlyStatuses` | string[] | 否 | 只重判处于这些状态的提交（合法值为 `SubmissionStatus` 中非 `PENDING`/`JUDGING` 的状态）；不传或空数组默认重判该题全部处于终态（含 `SE`）的提交；忽略非法枚举值返回 `40000` |

- 处理规则：
  - 题目当前 `active_testdata_id` 为空返回 `40910`。
  - 查符合范围的提交 ID（排除正在 `PENDING`/`JUDGING` 的记录），按每批 200 条在事务内批量 `UPDATE submission SET rejudge_seq=rejudge_seq+1, testdata_id=:新testdataId, status='PENDING', time_ms=NULL, memory_kb=NULL, error_message=NULL, finished_at=NULL WHERE id IN (...) AND status NOT IN ('PENDING','JUDGING')`，并删除对应旧 `submission_case`。每批事务提交后立即发送该批新 `JudgeRequestMessage`（单批内某条投递失败不阻断后续批次，靠补偿任务补投）。
  - 写一条汇总 `audit_log`（`action=REJUDGE`、`target_type=PROBLEM`、`target_id=题目ID`，`detail_json` 记 `rejudgeCount`）。
- 响应 `data`：`{"problemId": 1, "rejudgeCount": 128}`。

## 6. Worker 内部接口（`/internal/api/worker/**`）

**安全约束**：
- 所有 `/internal/**` 接口由专用 `WorkerTokenFilter` 处理，要求请求头 `X-Worker-Token` 与环境变量 `WORKER_INTERNAL_TOKEN` 常量时间比对（`MessageDigest.isEqual`）一致；不匹配返回 `40302`。
- 该路径**不走用户 JWT 认证成功豁免**，普通用户即使带有效 JWT 也不能访问。
- Nginx 配置 `location /internal/ { return 404; }`（公网直接不反代）；开发直连 `localhost:8080` 时由 Filter 自身保证安全，生产另加安全组/内网网段限制来源 IP。

### `POST /internal/api/worker/context`

- 请求 Header：`X-Worker-Token: <token>`、`Content-Type: application/json`
- 请求 Body：

```json
{ "submissionId": 1001, "rejudgeSeq": 0 }
```

- 处理规则：
  1. 查 `submission`：不存在返回 `40430`。
  2. 校验 `submission.rejudge_seq == 请求 rejudgeSeq`，且 `submission.status` 处于 `PENDING` 或 `JUDGING`（终态说明结果已被其他重复消费者写过或已被重判覆盖）→ 不满足则返回 `40930`（Worker 收到 40930 直接 Ack 消息，不评测不重试）。若处于 `PENDING`，顺手将其条件更新为 `JUDGING`（`UPDATE submission SET status='JUDGING' WHERE id=? AND rejudge_seq=? AND status='PENDING'`，多 Worker 并发消费重复消息时保证只有一个或都以同批次状态评测，结果落库幂等）。**简化一致性**：允许多个拿到同 `rejudgeSeq` 的 Worker 都评测（队列 prefetch 正常只会发给一个消费者，只有重投才会并发），最后 `judge.result` 落库时按 `submission_id + rejudge_seq` 幂等覆盖同批次结果即可，不额外做复杂抢占锁。
  3. 查该 `submission.testdata_id` 对应的 `problem_testdata` 记录（注意：用 `submission.testdata_id` 而不是题目当前 `active_testdata_id`，保证锁版评测！重判时已同步更新 `submission.testdata_id`）。
  4. 根据 `app.oss.worker-download-via-internal` 选择内网或自定义域名 OSS 客户端调用 `TestDataStorage.presignGet(objectKey, Duration.ofMinutes(10))` 生成 10 分钟有效期的预签名 GET URL。

- 响应 `data`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `submissionId` / `rejudgeSeq` | long / int | 回显任务标识 |
| `language` | string | `CPP`/`JAVA`/`PYTHON` |
| `sourceCode` | string | 源码文本 |
| `timeLimitMs` / `memoryLimitMb` | int | 题目时间/内存限制 |
| `testdataId` | long | 本批次锁定的测试包版本记录 ID |
| `caseCount` | int | 期望测试点数量（Worker 校验实际点数是否一致） |
| `testdataDownloadUrl` | string | 现签的 OSS GET 预签名 URL（10 分钟有效，仅发给鉴权通过的 Worker） |
| `testdataMethod` | string | 固定 `"GET"` |
| `testdataSha256` | string | 期望的 ZIP SHA-256，Worker 下载后强校验 |
| `testdataSizeBytes` | long | 期望 ZIP 大小 |

## 7. 评测结果回传（走 RabbitMQ，不走公开 HTTP）

- Worker 在拿到编译/运行终态后，构造 `JudgeResultMessage`（字段定义见 [../architecture/overview.md](../architecture/overview.md) 第 5 节）发送到 `oj.judge.exchange`（routingKey `judge.result`），收到 Publisher Confirm 成功后手动 Ack `judge.request` 消息。
- 若发送 `judge.result` 未收到 Confirm 或连接中断：Worker **不 Ack** 原 `judge.request`（让其超时/重连后重新入队或 nack 重投），避免“结果没发出去但任务消息丢了”。
- `oj-server` 的 `judge.result` 消费者处理规则（手动 Ack）：
  1. 事务内 `SELECT ... FOR UPDATE` 锁 `submission` 行：若不存在直接 Ack 丢弃（记 warn）；若 `message.rejudgeSeq != db.rejudge_seq` → 不修改任何数据，提交后 Ack（旧批次迟到忽略）。
  2. 若当前 `db.status` 已是终态且 `db.rejudge_seq == message.rejudgeSeq`（重复消费同一批次结果）→ 不重复插入（直接覆盖幂等或跳过；采用跳过策略，保证第一次落库结果不被后到的抖动重复写覆盖 `finished_at`），提交后 Ack。
  3. 正常落库：更新 `status`、`time_ms`、`memory_kb`、`error_message`（兜底截断到 8192 字符）、`finished_at`（当前时间或消息时间戳转时间，取服务端当前时间防 Worker 时钟漂移）；删除 `submission_id` 旧 `submission_case` 后批量插入 `message.cases`（校验 `cases` 非空时仅允许单点状态属于 `CaseStatus`）。
  4. 事务提交成功后手动 Ack；数据库瞬时异常时 nack 进入 `judge.result.retry`（最多 3 次后进 `judge.result.dlq`）。

## 联调示例

```http
### 学生提交 C++ 代码
POST {{baseUrl}}/api/submissions
Authorization: Bearer {{studentAccessToken}}
Content-Type: application/json

{
  "problemId": 1,
  "language": "CPP",
  "sourceCode": "#include <iostream>\nint main(){long long a,b;std::cin>>a>>b;std::cout<<a+b<<\"\\n\";return 0;}\n"
}

### 查询提交详情
GET {{baseUrl}}/api/submissions/1001
Authorization: Bearer {{studentAccessToken}}
```
