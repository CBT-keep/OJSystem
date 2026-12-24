# 题目管理 API 契约（problems）

- 模块前缀：`/api/problems`
- 通用约定：见 [conventions.md](conventions.md)
- 涉及表：[problem、problem_testdata](../database/schema.md)
- 安全要求：面向用户的题目接口不返回 `object_key`、OSS URL、测试点 `.in/.out` 内容；`samples`（题面样例）属于公开信息可以返回

## 接口总览

| 方法 | 路径 | 说明 | 允许角色 |
|---|---|---|---|
| POST | `/api/problems` | 创建题目（默认 `DRAFT`） | `TEACHER`、`ADMIN` |
| GET | `/api/problems` | 分页查询题目列表（按角色过滤可见性） | 已登录用户 |
| GET | `/api/problems/{id}` | 查询题目详情 | 已登录用户（按角色过滤） |
| PUT | `/api/problems/{id}` | 全量更新题目基础信息与题面（不含测试包与状态） | 题目归属教师、`ADMIN` |
| PATCH | `/api/problems/{id}/status` | 修改题目状态（草稿/上架/归档） | 题目归属教师、`ADMIN` |
| DELETE | `/api/problems/{id}` | 逻辑删除（归档为 `ARCHIVED`，幂等） | 题目归属教师、`ADMIN` |

测试包上传/版本/生效切换接口见 [testdata.md](testdata.md)；按题目批量重判接口见 [submissions.md](submissions.md) 第 5 节。

## 字段模型

### 创建/更新请求（`ProblemUpsertRequest`）

| 字段 | 类型 | 必填 | 校验规则 |
|---|---|---|---|
| `title` | string | 是 | trim 后长度 1～200 |
| `descriptionMd` | string | 是 | 非空白，长度 ≤100000 |
| `inputMd` | string | 是 | 非空白，长度 ≤50000 |
| `outputMd` | string | 是 | 非空白，长度 ≤50000 |
| `samples` | array | 否 | 默认 `[]`，最多 10 组；每项 `{"input": "...", "output": "..."}`，`input`/`output` 均非空白且各 ≤10000 字符 |
| `timeLimitMs` | integer | 否 | 默认 `1000`，范围 `100～10000` |
| `memoryLimitMb` | integer | 否 | 默认 `256`，范围 `32～2048` |
| `difficulty` | string | 否 | `EASY`（默认）/`MEDIUM`/`HARD` |
| `tags` | array[string] | 否 | 默认 `[]`，最多 10 个；每个 trim 后 1～32 字符，服务端去重并保持顺序；禁止包含控制字符 |
| `ownerId` | long | 否 | 仅 `ADMIN` 可指定/改派为其他 `TEACHER` 或 `ADMIN` 用户 ID（校验目标用户存在且角色为 `TEACHER`/`ADMIN`，否则 `40000`）；`TEACHER` 传非本人 `ownerId` 返回 `40300` |

### 列表项（`ProblemListItem`）

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | long | 题目 ID |
| `title` | string | 标题 |
| `difficulty` | string | 难度 |
| `tags` | string[] | 标签列表（从 `tags_json` 反序列化） |
| `timeLimitMs` | int | 时间限制 |
| `memoryLimitMb` | int | 内存限制 |
| `status` | string | `DRAFT`/`PUBLISHED`/`ARCHIVED`（学生看到的恒为 `PUBLISHED`） |
| `ownerId` | long | 负责教师 ID |
| `hasActiveTestdata` | boolean | 是否已设置生效测试包（`active_testdata_id != null`） |
| `createdAt` / `updatedAt` | string | `yyyy-MM-dd HH:mm:ss` |

### 详情（`ProblemDetail`）

在 `ProblemListItem` 基础上增加：

| 字段 | 类型 | 说明 |
|---|---|---|
| `descriptionMd` / `inputMd` / `outputMd` | string | 题面 Markdown |
| `samples` | array | `[{"input":"...","output":"..."}]` |
| `activeTestdataVersion` | integer / null | 当前生效测试包版本号；**仅题目归属教师或 ADMIN 可见**，学生恒为 `null` |

## 1. 创建题目

- 方法/路径：`POST /api/problems`
- 权限：`TEACHER`、`ADMIN`
- 处理规则：
  - `TEACHER` 创建时 `owner_id` 强制为当前用户 ID（即使传了别的 `ownerId` 按参数规则处理：非本人抛 `40300`）。
  - 新建题目初始 `status='DRAFT'`、`active_testdata_id=NULL`。
  - 写 `audit_log`（`action=PROBLEM_CREATE`、`target_type=PROBLEM`、`target_id=新题目ID`）。
- 响应 `data`：`ProblemDetail`（HTTP 200，`code=0`）。

## 2. 分页列表

- 方法/路径：`GET /api/problems`
- 权限：已登录用户（豁免规则之外的强制改密用户仍被 `40301` 拦截）
- Query 参数：

| 参数 | 必填 | 说明 |
|---|---|---|
| `page` / `size` | 否 | 默认 1 / 20，`size` ≤100 |
| `keyword` | 否 | ≤100 字符，参数绑定模糊匹配 `title`（MyBatis-Plus `like`，不字符串拼 SQL） |
| `difficulty` | 否 | `EASY`/`MEDIUM`/`HARD` |
| `tag` | 否 | ≤32 字符，用参数绑定 `JSON_CONTAINS(tags_json, JSON_QUOTE(#{tag}))` 过滤 |
| `status` | 否 | 仅 `TEACHER`/`ADMIN` 生效；`STUDENT` 传任何 `status` 均强制按 `PUBLISHED` 查询 |
| `mine` | 否 | 布尔值，默认 `false`；`TEACHER` 传 `true` 时强制追加 `owner_id = 当前用户ID`；`STUDENT` 传 `mine` 忽略 |

- 可见性规则（SQL 条件）：
  - `STUDENT`：`status = 'PUBLISHED'`。
  - `TEACHER`：`status = 'PUBLISHED' OR owner_id = :currentUserId`（再叠加显式传入的合法 `status` 过滤）。
  - `ADMIN`：无强制状态限制（可叠加 `status` 过滤）。
- 响应 `data`：分页对象，`records` 为 `ProblemListItem`。

## 3. 题目详情

- 方法/路径：`GET /api/problems/{id}`
- 权限与可见性：
  - `STUDENT` 仅可查看 `status='PUBLISHED'` 的题目，否则返回 `40410`（不泄露草稿是否存在）。
  - `TEACHER` 可查看 `PUBLISHED` 题目或 `owner_id=自己` 的非公开题目；其他教师的 `DRAFT`/`ARCHIVED` 返回 `40410`。
  - `ADMIN` 全部可见。
- 响应 `data`：`ProblemDetail`。首期题目详情直查 MySQL，不启用 Redis 题目缓存（减少测试包切换与题目编辑的缓存一致性问题）。

## 4. 全量更新题目

- 方法/路径：`PUT /api/problems/{id}`
- 权限：`ADMIN` 或（`TEACHER` 且 `problem.owner_id == 当前用户ID`）
- 处理规则：
  - 题目不存在 → `40410`；存在但教师非归属人 → `40300`（写操作按 [conventions.md](conventions.md) 越权规则返回 403）。
  - 更新请求中的所有字段（未传可选字段按请求默认值覆盖，因此客户端应提交完整表单）；**不修改** `status` 与 `active_testdata_id`。
  - 若修改 `ownerId` 改派负责人，仅 `ADMIN` 可用。
  - 写 `audit_log`（`PROBLEM_UPDATE`）。
- 响应 `data`：更新后的 `ProblemDetail`。

## 5. 修改题目状态

- 方法/路径：`PATCH /api/problems/{id}/status`
- 权限：`ADMIN` 或归属教师（同上，不存在 `40410`、非归属教师 `40300`）

### 请求 Body

```json
{ "status": "PUBLISHED" }
```

- 合法值：`DRAFT`、`PUBLISHED`、`ARCHIVED`。

### 状态机规则

| 目标状态 | 前置校验 | 说明 |
|---|---|---|
| `DRAFT` | 无（同状态幂等成功） | 可从 `PUBLISHED` 或 `ARCHIVED` 退回草稿；退回后学生不可见（`40410`） |
| `PUBLISHED` | 校验 `active_testdata_id` 非空且对应 `problem_testdata` 行存在且属于本题目，否则返回 `40910` | 上架必须已有测试数据，防止线上空数据提交报错 |
| `ARCHIVED` | 无（逻辑归档） | 学生不可见、禁止新提交（`40912`）；历史提交与测试包版本记录全部保留 |

- 写 `audit_log`（`PROBLEM_STATUS_CHANGE`，`detail_json` 记录 `oldStatus`、`newStatus`）。
- 响应 `data`：更新后的 `ProblemDetail`。

## 6. 删除（逻辑归档）

- 方法/路径：`DELETE /api/problems/{id}`
- 权限：`ADMIN` 或归属教师
- 处理规则：等价于将 `status` 更新为 `ARCHIVED`（即使已是 `ARCHIVED` 也幂等返回成功）；不执行物理 `DELETE FROM problem`，避免影响 `submission` 历史记录关联；写 `audit_log`（`PROBLEM_STATUS_CHANGE` 记录归档）。
- 响应 `data`：`null`。

## 联调示例

```http
### 教师创建题目
POST {{baseUrl}}/api/problems
Authorization: Bearer {{accessToken}}
Content-Type: application/json

{
  "title": "A + B Problem",
  "descriptionMd": "给定两个整数 $a, b$，输出它们的和。",
  "inputMd": "一行两个整数 $a, b$（$|a|,|b| \\le 10^9$）。",
  "outputMd": "一行一个整数表示 $a+b$。",
  "samples": [ { "input": "1 2\n", "output": "3\n" } ],
  "timeLimitMs": 1000,
  "memoryLimitMb": 256,
  "difficulty": "EASY",
  "tags": ["入门"]
}
```
