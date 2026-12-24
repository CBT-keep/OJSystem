# 用户管理 API 契约（users，仅 ADMIN）

- 模块前缀：`/api/users`
- 通用约定：见 [conventions.md](conventions.md)
- 涉及表：[sys_user](../database/schema.md)、[audit_log](../database/schema.md)
- 非目标：不开放普通用户自助注册；教师不能创建账号或修改他人角色

## 接口总览

| 方法 | 路径 | 说明 | 允许角色 |
|---|---|---|---|
| GET | `/api/users` | 分页查询用户列表（支持角色/状态/关键词过滤） | `ADMIN` |
| POST | `/api/users` | 创建单个用户 | `ADMIN` |
| POST | `/api/users/import` | CSV 批量导入用户（逐行处理，部分失败不回滚整批） | `ADMIN` |
| PATCH | `/api/users/{id}/status` | 启用或禁用账号 | `ADMIN` |
| PUT | `/api/users/{id}/role` | 修改用户角色 | `ADMIN` |
| POST | `/api/users/{id}/password-reset` | 管理员重置指定用户密码并强制下次改密 | `ADMIN` |

## 用户响应 DTO（`UserResponse`，不含 `passwordHash`）

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | long | 用户 ID |
| `username` | string | 登录账号 |
| `realName` | string | 姓名 |
| `role` | string | `STUDENT` / `TEACHER` / `ADMIN` |
| `status` | string | `ACTIVE` / `DISABLED` |
| `passwordResetRequired` | boolean | 是否需强制改密 |
| `createdAt` | string | ISO-8601 本地时间字符串 `yyyy-MM-ddTHH:mm:ss.SSS`（或项目统一 Jackson 格式，见下） |

> 全局 Jackson 日期序列化统一格式：`yyyy-MM-dd HH:mm:ss`（时区 `Asia/Shanghai`，在 `application.yml` 配置 `spring.jackson.date-format` 与 `time-zone`），所有 API 文档中的时间字段均用该字符串格式。

## 1. 分页查询用户

- 方法/路径：`GET /api/users`
- 权限：`ADMIN`
- Query 参数：

| 参数 | 必填 | 说明 |
|---|---|---|
| `page` / `size` | 否 | 分页约定见 [conventions.md](conventions.md)（默认 1 / 20，size ≤100） |
| `role` | 否 | `STUDENT`、`TEACHER`、`ADMIN`，非法值返回 `40000` |
| `status` | 否 | `ACTIVE`、`DISABLED` |
| `keyword` | 否 | 长度 ≤64，对 `username` 或 `real_name` 做参数绑定模糊匹配 |

- 响应 `data`：分页对象，`records` 为 `UserResponse` 列表。

## 2. 创建单个用户

- 方法/路径：`POST /api/users`
- 权限：`ADMIN`

### 请求参数

| 位置 | 字段 | 类型 | 必填 | 校验规则 |
|---|---|---|---|---|
| Body | `username` | string | 是 | trim 后 1～64 字符，仅允许字母、数字、下划线、短横线、点（正则 `^[a-zA-Z0-9_.-]{1,64}$`） |
| Body | `realName` | string | 是 | trim 后 1～64 字符 |
| Body | `role` | string | 是 | `STUDENT`、`TEACHER`、`ADMIN` |
| Body | `initialPassword` | string | 否 | 不传或空串则由系统生成 12 位随机密码；若传则 8～64 字符且 UTF-8 ≤72 字节 |

### 规则与响应

- 用户名已存在 → `40901`。
- BCrypt 入库，`status=ACTIVE`、`password_reset_required=1`。写 `audit_log`（`USER_CREATE`）。
- 响应 `data`：`UserResponse` 外加一个字段 `generatedInitialPassword`（仅当后端代生成时返回明文一次供管理员分发；若管理员传入则该字段为 `null`）。

## 3. CSV 批量导入

- 方法/路径：`POST /api/users/import`
- Content-Type：`multipart/form-data`
- 权限：`ADMIN`

### 请求参数

| 位置 | 字段 | 类型 | 必填 | 校验规则 |
|---|---|---|---|---|
| FormData | `file` | file | 是 | CSV 文件，UTF-8（允许带 BOM），≤2MB，数据行 ≤1000 行 |

### CSV 格式与处理规则

- 首行表头必须为：`username,realName,role,initialPassword`（表头顺序固定，少列/错列整体返回 `42200`，不产生任何导入）。
- 后续每行：`initialPassword` 可留空（留空则系统生成随机密码并放入 `generatedCredentials`）；非空规则同单建。
- 解析库固定引入 `org.apache.commons:commons-csv`（版本在根 pom 属性锁定），支持字段内逗号与双引号转义；但 `username`/`realName`/`role`/`initialPassword` 内不允许换行符（防止行号混乱）。
- 逐行独立校验与插入（捕获 `DuplicateKeyException` 记为行失败 `用户名已存在`），单行失败不影响其他行提交；每行成功设置 `password_reset_required=1`。
- 整批完成后写一条汇总 `audit_log`（`USER_IMPORT`，`detail_json` 记录 `total/successCount/failureCount`，不写密码）。

### 响应 `data`

```json
{
  "total": 3,
  "successCount": 2,
  "failureCount": 1,
  "failures": [
    { "line": 4, "username": "20240001", "reason": "用户名已存在" }
  ],
  "generatedCredentials": [
    { "username": "20240003", "initialPassword": "aB9xK2mP7qR4" }
  ]
}
```

## 4. 启用 / 禁用账号

- 方法/路径：`PATCH /api/users/{id}/status`
- 权限：`ADMIN`
- 请求 Body：`{"status": "ACTIVE"}` 或 `{"status": "DISABLED"}`
- 规则：
  - 目标用户不存在 → `40440`。
  - **禁止禁用当前登录的管理员自己**（返回 `40300`），防止把自己锁在系统外。
  - 置为 `DISABLED` 时立即吊销该用户 `auth:user_fams:{userId}` 下所有 Refresh Token（Access Token 因认证过滤器每次查库读 `status` 而立即失效）。
  - 写 `audit_log`（`USER_STATUS_CHANGE`）。
- 响应 `data`：更新后的 `UserResponse`。

## 5. 修改角色

- 方法/路径：`PUT /api/users/{id}/role`
- 权限：`ADMIN`
- 请求 Body：`{"role": "TEACHER"}`（合法值 `STUDENT`/`TEACHER`/`ADMIN`）
- 规则：
  - 目标用户不存在 → `40440`。
  - **禁止修改自己的角色**（`id == 当前登录用户ID` 返回 `40300`），防止管理员误降级自己。
  - 更新 `role` 后吊销该用户全部 Refresh Token（Access Token 权限在下次请求因过滤器直查库即时刷新）。
  - 写 `audit_log`（`USER_ROLE_CHANGE`，`detail_json` 记 `oldRole`、`newRole`）。
- 响应 `data`：更新后的 `UserResponse`。

## 6. 管理员重置密码

- 方法/路径：`POST /api/users/{id}/password-reset`
- 权限：`ADMIN`
- 请求 Body：`{"newPassword": "可选，8～64字符；空则系统生成12位随机密码"}`
- 规则：
  - 目标用户不存在 → `40440`；管理员允许重置包括其他 ADMIN 在内的任意用户密码。
  - 更新 `password_hash`、`password_reset_required=1`，吊销该用户全部 Refresh Token。
  - 写 `audit_log`（`PASSWORD_RESET`，`detail_json` 不存密码）。
- 响应 `data`：`{"userId": 12, "initialPassword": "重置后的明文密码（仅本次返回一次）", "passwordResetRequired": true}`。

## 联调示例

```http
### 管理员建教师
POST {{baseUrl}}/api/users
Authorization: Bearer {{accessToken}}
Content-Type: application/json

{
  "username": "teacher01",
  "realName": "王老师",
  "role": "TEACHER",
  "initialPassword": "Teach@12345"
}
```
