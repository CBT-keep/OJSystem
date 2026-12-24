# 认证模块 API 契约（auth）

- 模块前缀：`/api/auth`
- 通用约定：见 [conventions.md](conventions.md)
- 涉及表：[`sys_user`](../database/schema.md) 与 Redis Key（见 [../architecture/overview.md](../architecture/overview.md) 第 7 节）

## 接口总览

| 方法 | 路径 | 说明 | 允许角色 |
|---|---|---|---|
| POST | `/api/auth/login` | 账号密码登录，返回 Access Token 并下发 Refresh Cookie | 未登录（公开） |
| POST | `/api/auth/refresh` | 用 Refresh Cookie 轮换令牌（需自定义头） | 持有有效 Refresh Cookie |
| POST | `/api/auth/logout` | 登出并吊销当前会话家族全部 Refresh Token | 已登录用户（允许强制改密状态访问） |
| POST | `/api/auth/password/change` | 修改本人密码（含首次强制改密） | 已登录用户（含强制改密状态） |
| GET | `/api/auth/me` | 获取当前登录用户信息 | 已登录用户（含强制改密状态） |

## 1. 登录

- 方法/路径：`POST /api/auth/login`
- 权限：公开（不携带 JWT）
- 限流：先查 Redis `auth:login_fail:ip:{ip}`（10 分钟内失败 ≥20 次锁）与 `auth:login_fail:acct:{username}`（10 分钟内失败 ≥5 次锁），命中返回 `42900`

### 请求参数

| 位置 | 字段 | 类型 | 必填 | 校验规则与说明 |
|---|---|---|---|---|
| Body | `username` | string | 是 | trim 后长度 1～64 |
| Body | `password` | string | 是 | 长度 1～72（BCrypt 字节上限约束，明文不在日志打印） |

### 处理规则

1. 按 `username` 查 `sys_user`；用户不存在时也执行一次固定 BCrypt 哈希比对（防时间侧信道探测账号），统一失败抛 `40101` 并给 IP/账号计数 +1。
2. `status=DISABLED` 返回 `40102`（不增加密码错误计数；校内场景允许明确提示账号已禁用）。
3. 验证成功：清除该账号和该 IP 的登录失败计数。生成 `familyId`（新 UUID）、Access JWT（30 分钟）与 256 bit 随机 Refresh Token，按 [../database/schema.md](../database/schema.md) 的 Redis 结构写入（TTL 7 天）。普通登录成功不写 `audit_log`，避免高频日志撑大表体积；`audit_log` 只记录管理员敏感操作。

### 响应与 Cookie

- 响应头 `Set-Cookie: refresh_token=<明文Token>; HttpOnly; SameSite=Lax; Path=/api/auth; Max-Age=604800`（生产加 `Secure`）。

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "accessToken": "eyJ...",
    "tokenType": "Bearer",
    "expiresIn": 1800,
    "user": {
      "id": 1,
      "username": "admin",
      "realName": "系统管理员",
      "role": "ADMIN",
      "passwordResetRequired": true
    }
  }
}
```

## 2. 刷新令牌

- 方法/路径：`POST /api/auth/refresh`
- 权限：Cookie 中的 `refresh_token`；必须携带请求头 `X-Requested-With: XMLHttpRequest`，否则返回 `40300`

### 处理规则（令牌轮换与重放检测）

1. 计算 Cookie 值 SHA-256（小写 hex）`rtHash`，查 Redis `auth:rt:{rtHash}`。
2. **命中**：从 Hash 读 `userId` 与 `familyId`；查 `sys_user` 确认 `status=ACTIVE`（禁用则 `40102`）。删除 `auth:rt:{rtHash}` 并从 `auth:fam:{familyId}` 移除该成员 → 生成新 `rtHash'` 与 Access JWT 写入同一家族（TTL 重置 7 天），下发新 Cookie 与新 Access Token。
3. **未命中但携带的 Cookie 格式合法**：视为**重放攻击或已轮换旧令牌重放**——若 Redis 记录中存在“已使用令牌哈希标记”（实现方式：轮换时不立即物理删除，而是将 `auth:rt:{oldHash}` 改名为 `auth:used:{oldHash}` 存 `familyId` 并设 TTL 10 分钟），查到 `auth:used:{rtHash}` 则判定重放，立即删除 `auth:fam:{familyId}` 内全部 token 及 `auth:user_fams:{userId}` 中对应家族，清空家族内所有 Refresh Token 并返回 `40103`（清 Cookie）。若 `auth:used` 也不存在（纯伪造/超期），仅返回 `40103` 并清 Cookie。

## 3. 登出

- 方法/路径：`POST /api/auth/logout`
- 权限：允许携带有效 Access Token（推荐）或仅凭有效 Refresh Cookie；同样要求 `X-Requested-With: XMLHttpRequest` 头
- 处理规则：优先从 Access Token 的 `sid` 获取 `familyId`；若无 Access Token 则从 Cookie 的 `rtHash` 查 Redis 拿 `familyId`。删除该家族所有 Refresh Token 及 `auth:user_fams:{userId}` 中对应项，下发过期 Cookie（`Max-Age=0`）。无论原先令牌是否已失效，均返回 HTTP 200、`code=0`、`data=null`（幂等，便于客户端放心清本地状态）。

## 4. 修改密码（含首次强制改密）

- 方法/路径：`POST /api/auth/password/change`
- 权限：已登录（豁免 `40301` 拦截）

### 请求参数

| 位置 | 字段 | 类型 | 必填 | 校验规则 |
|---|---|---|---|---|
| Body | `oldPassword` | string | 是 | 长度 1～72，必须与当前 `password_hash` 匹配，否则 `40104` |
| Body | `newPassword` | string | 是 | 长度 8～64 且 UTF-8 字节数 ≤72（防 BCrypt 72 字节截断）；允许与旧密码相同（不强制不同） |

### 处理规则与响应

- BCrypt 重新加密保存，`password_reset_required=0`，吊销该用户 `auth:user_fams:{userId}` 下全部 Refresh Token 家族，并下发 `Max-Age=0` 清 Cookie（改密后所有端需重新登录）。
- 写 `audit_log`（`action=PASSWORD_CHANGE`、`target_type=USER`、`target_id=本人id`，`detail_json` 不含任何密码）。
- 响应 `data`：`{"passwordChanged": true}`。

## 5. 当前用户信息

- 方法/路径：`GET /api/auth/me`
- 权限：已登录（豁免 `40301`）
- 响应 `data`：

```json
{
  "id": 12,
  "username": "20240001",
  "realName": "张三",
  "role": "STUDENT",
  "passwordResetRequired": false,
  "status": "ACTIVE"
}
```

## 联调示例

```http
### 登录
POST {{baseUrl}}/api/auth/login
Content-Type: application/json

{
  "username": "admin",
  "password": "ChangeMe123!"
}

### 刷新
POST {{baseUrl}}/api/auth/refresh
X-Requested-With: XMLHttpRequest
Cookie: refresh_token=<从上一步 Set-Cookie 复制>

### 改密
POST {{baseUrl}}/api/auth/password/change
Authorization: Bearer {{accessToken}}
Content-Type: application/json

{
  "oldPassword": "ChangeMe123!",
  "newPassword": "NewPassw0rd2026"
}
```
