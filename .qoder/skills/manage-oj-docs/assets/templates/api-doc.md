# <模块名> API 契约

- 模块前缀：`/api/...`
- 通用约定：见 [conventions.md](conventions.md)
- 关联表结构：见 [schema.md](../database/schema.md)

## 接口总览

| 方法 | 路径 | 说明 | 允许角色 |
|---|---|---|---|
| POST | `/api/...` | ... | `ADMIN` |

## 1. <接口名称>

- 方法/路径：`POST /api/...`
- 权限：登录即可 / 指定角色 / 数据归属校验规则
- 幂等与限流：无 / 说明

### 请求参数

| 位置 | 字段 | 类型 | 必填 | 校验规则与说明 |
|---|---|---|---|---|
| Body | `title` | string | 是 | 1～200 字符 |

### 响应示例

```json
{
  "code": 0,
  "message": "ok",
  "data": {}
}
```

### 错误码

| 业务错误码 | HTTP 状态 | 触发条件 |
|---|---|---|
| `4xxxx` | 400 | ... |

### 联调示例

```http
POST {{baseUrl}}/api/...
Authorization: Bearer {{accessToken}}
Content-Type: application/json

{}
```
