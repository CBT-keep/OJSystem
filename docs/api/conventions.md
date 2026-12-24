# API 通用约定

- 基础前缀：业务接口 `/api`；Worker 内部接口 `/internal`（不经 Nginx 公网反代）
- 请求与响应编码：`UTF-8`，`Content-Type: application/json`（文件上传接口为 `multipart/form-data`）
- 关联文档：[../database/schema.md](../database/schema.md)（枚举与字段口径）、[auth.md](auth.md)

## 1. 统一响应结构

所有 JSON 接口（含出错时）返回固定三字段结构 `ApiResponse<T>`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `code` | integer | `0` 表示成功；非 0 为业务错误码（见第 2 节） |
| `message` | string | 简短可读提示（中文或英文固定短语），不泄露堆栈、SQL 或内部路径 |
| `data` | any / null | 成功时业务数据；失败时一般为 `null`（仅 `code=40000` 时为字段错误数组） |

成功示例：

```json
{
  "code": 0,
  "message": "ok",
  "data": { "id": 1 }
}
```

参数错误示例：

```json
{
  "code": 40000,
  "message": "参数校验失败",
  "data": [
    { "field": "title", "message": "长度必须在 1 到 200 之间" }
  ]
}
```

HTTP 状态码与 `code` 段位同步返回（成功统一 HTTP 200；异常同时写正确 HTTP 状态码，方便 `curl`/`RestClient` 直接判断）。

## 2. HTTP 状态码与错误码总表

| 业务 `code` | HTTP | 含义 | 典型场景 |
|---|---|---|---|
| `0` | 200 | 成功 | 正常响应（创建资源也返回 200） |
| `40000` | 400 | 参数校验失败 | Bean Validation 失败、枚举反序列化失败、分页参数超限、`data` 带字段错误列表 |
| `40100` | 401 | 未登录或 Access Token 无效/过期 | 缺少 `Authorization: Bearer`、签名错误、JWT 过期 |
| `40101` | 401 | 用户名或密码错误 | 登录失败统一提示（不区分用户不存在/密码错） |
| `40102` | 401 | 账号已被禁用 | 登录时或携带 Token 请求时账号 `status=DISABLED` |
| `40103` | 401 | Refresh Token 无效、过期或触发重放保护 | `/api/auth/refresh` 失败；Cookie 已清除 |
| `40104` | 401 | 原密码错误 | 修改密码时 `oldPassword` 不匹配 |
| `40300` | 403 | 无操作权限 | 角色不满足 `@PreAuthorize` 或修改他人资源被拒绝 |
| `40301` | 403 | 需先修改密码 | `password_reset_required=1` 访问非豁免接口（前端后续按此 code 跳改密页） |
| `40302` | 403 | Worker 内部接口鉴权失败 | `X-Worker-Token` 错误或从禁止来源访问 `/internal/**` |
| `40410` | 404 | 题目不存在或对当前用户不可见 | 学生访问草稿/归档题、教师访问无权限题详情；防 ID 探测 |
| `40420` | 404 | 测试数据版本不存在或不属于该题目 | 切换生效版本传错 `testdataId` |
| `40430` | 404 | 提交记录不存在或对当前用户不可见 | 学生查看他人提交详情 |
| `40440` | 404 | 用户不存在 | 管理员操作不存在的用户 ID |
| `40901` | 409 | 用户名已存在 | 管理员建号或 CSV 导入行内冲突 |
| `40910` | 409 | 题目未配置生效测试包，不能上架 | `status` 切到 `PUBLISHED` 时 `active_testdata_id` 为空 |
| `40911` | 409 | 当前状态不允许该操作 | 归档题目上传测试包、重判正在排队/评测中的任务等 |
| `40912` | 409 | 题目非上架状态，不能提交代码 | 提交到 `DRAFT`/`ARCHIVED` 题 |
| `40930` | 409 | 评测任务上下文已过期 | Worker 请求的 `rejudgeSeq` 已落后或提交已是终态（Worker 收到直接 Ack 丢弃） |
| `41300` | 413 | 上传大小超限 | 测试包 ZIP 超过 100MB（或 Spring multipart 上限触发） |
| `42200` | 422 | 业务内容校验失败 | ZIP 解压超限/Zip Slip/软链接/缺少 `.out`/编号不连续、CSV 文件编码或表头非法 |
| `42900` | 429 | 登录失败次数过多被锁定 | IP 或账号维度触发 Redis 限流 |
| `42901` | 429 | 提交过于频繁 | 距上次提交小于最小间隔（默认 5 秒） |
| `50000` | 500 | 服务器内部错误 | 未捕获异常、OSS 上传失败等；日志记完整堆栈与 `traceId`，响应只给通用提示 |
| `50300` | 503 | 依赖暂时不可用 | Redis 故障导致 Refresh 校验拒绝、MQ Publisher Confirm 超时 |

## 3. 分页约定

- 请求 Query 参数：`page`（页码，从 **1** 开始，默认 `1`，最小 `1`）；`size`（每页条数，默认 `20`，范围 `1～100`，超上限直接返回 `40000`）。
- 响应 `data` 固定结构：`{"records": [...], "total": 123, "page": 1, "size": 20}`。
- 排序：题目列表默认 `id DESC`；提交列表默认 `id DESC`（ID 单调递增与创建顺序一致，避免同毫秒分页漂移）；用户列表默认 `id DESC`。

## 4. 认证、Cookie 与安全拦截

| 项 | 规则 |
|---|---|
| Access Token 传递 | 请求头 `Authorization: Bearer <jwt>`；JWT 算法 HS256，密钥从环境变量 `JWT_SECRET` 注入（≥32 字节高熵随机串，禁止写死默认值提交仓库） |
| JWT Claims | `iss="oj-server"`、`sub=String.valueOf(userId)`、`sid=会话家族 familyId(UUID)`、`jti`、`iat`、`exp`（签发后 30 分钟过期）；角色不作为唯一信任来源（见下一行） |
| 每次请求实时身份解析 | JWT 过滤器验证签名与过期后，**按 `sub` 主键查 `sys_user`**（可后续加 10 秒极短缓存，首期直查库）：账号不存在或 `status=DISABLED` → 返回 `40102`；SecurityContext 的角色与 `passwordResetRequired` 取自数据库最新值，确保**改角色/禁用立即生效**，不受 30 分钟旧 JWT 残留影响 |
| Refresh Cookie | 名称 `refresh_token`，属性 `HttpOnly; SameSite=Lax; Path=/api/auth`；`Secure` 属性由配置 `app.auth.refresh-cookie-secure` 控制（生产 HTTPS 必须 `true`，本地纯 HTTP 开发可在 dev 配置设 `false` 便于调试）。`Path=/api/auth` 同时覆盖 logout 接口，使退出登录时也能读取 Cookie 并吊销会话 |
| CSRF 防护 | 依赖 Cookie 的 `/api/auth/refresh` 与 `/api/auth/logout` 要求请求头 `X-Requested-With: XMLHttpRequest`（自定义头触发浏览器预检，非简单表单可伪造）；`SameSite=Lax` 兜底。缺少该头返回 `40300` |
| 强制改密拦截 | 认证通过后若 `password_reset_required=true`，仅放行：`POST /api/auth/password/change`、`POST /api/auth/logout`、`GET /api/auth/me`、`POST /api/auth/refresh`；其余 `/api/**` 一律返回 `40301` |
| 测试数据保密 | 面向用户的 DTO 不包含 `object_key`、OSS URL、预签名参数；提交详情的 `error_message` 在 Worker 侧清理宿主机临时目录绝对路径后再上报（统一替换为相对工作目录形式） |

## 5. 角色注解与数据归属校验分工

- Controller 方法用 `@PreAuthorize("hasRole('ADMIN')")` 或 `hasAnyRole('TEACHER','ADMIN')` 控制**功能角色门槛**。
- 涉及具体资源归属（题目 `owner_id`、提交 `user_id`）在 Service 层查询时合并条件或显式校验；查询类不可见返回对应 `404xx`（防探测），修改/管理类越权返回 `40300`（按各接口文档中的约定执行）。

## 6. `.http` 联调通用片段

代码阶段在 `oj-server/src/test/http/` 维护一组按执行顺序编号的 `.http` 文件（`http-client.env.json` 中配置 `"baseUrl": "http://localhost:8080"`，登录后把返回 token 赋给环境变量或后续请求手动引用变量）：

```http
### 登录示例
POST {{baseUrl}}/api/auth/login
Content-Type: application/json

{
  "username": "admin",
  "password": "YourInitialPassword"
}
```
