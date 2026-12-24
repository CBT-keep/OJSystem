# 测试数据版本管理 API 契约（testdata）

- 模块前缀：`/api/problems/{problemId}/testdata`（归属题目子资源）
- 通用约定：见 [conventions.md](conventions.md)
- 涉及表：[problem_testdata、problem](../database/schema.md)；OSS 规则见 [TECH_STACK.md](../../TECH_STACK.md) 第 8 节
- 安全要求：以下所有接口不返回 `object_key`、OSS 域名或预签名 URL，也不返回测试点内容

## 接口总览

| 方法 | 路径 | 说明 | 允许角色 |
|---|---|---|---|
| POST | `/api/problems/{problemId}/testdata` | 上传测试包 ZIP，安全校验后生成新版本（可选立即生效） | 归属教师、`ADMIN` |
| GET | `/api/problems/{problemId}/testdata` | 查询该题历史测试包版本列表（不含文件内容/Key） | 归属教师、`ADMIN` |
| PUT | `/api/problems/{problemId}/testdata/active` | 切换当前生效测试包版本 | 归属教师、`ADMIN` |

## 1. 上传测试包

- 方法/路径：`POST /api/problems/{problemId}/testdata`
- Content-Type：`multipart/form-data`
- 权限：`ADMIN` 或 `TEACHER` 且 `problem.owner_id == 当前用户ID`（题目不存在 `40410`，非归属教师 `40300`；`ARCHIVED` 题目拒绝上传返回 `40911`）

### 请求参数

| 位置 | 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|---|
| FormData | `file` | file | 是 | ZIP 压缩包，大小 ≤100MB（`104857600` 字节） |
| Query/Form | `activate` | boolean | 否 | 默认 `true`（上传并校验通过后直接设为当前生效版本）；`false` 时仅保存新版本不切换生效 |

### 服务端处理流水线（顺序固定，失败不落库生效版本）

1. **题目校验**：存在、非 `ARCHIVED`、调用者有归属权限。
2. **基础预检**：非空文件、大小 ≤100MB；原始文件名只用于日志记录，不拼接磁盘路径；解压库固定引入 `org.apache.commons:commons-compress`（用于准确读取 ZIP Unix mode 识别软链接，版本号实现时在根 pom 属性锁定）。
3. **安全解压到隔离临时目录**（在 `java.io.tmpdir` 下创建随机子目录，使用 `try/finally` 强制递归删除）：
   - 拒绝任何含绝对路径、盘符（`:`）、`..` 路径段或解压后规范化路径逃逸出临时目录的条目（防 Zip Slip）。
   - 拒绝 Unix 软链接/符号链接条目（通过 `ZipArchiveEntry.isUnixSymlink()` 判断）。
   - 累计普通文件数（目录条目不计）≤ **5000**；单文件解压后大小 ≤ **100MB**；全部文件解压总大小 ≤ **1GB**；任一超限返回 `42200`。
   - 解压按流式读取实际字节数累计计数并写入，不信任 ZIP 头声明的未压缩大小（防伪造 ZIP 炸弹）。
4. **测试点命名与配对校验**（扁平结构，不嵌套子目录）：
   - ZIP 内有效文件**只允许** `{index}.in` 与 `{index}.out`（全部位于压缩包根目录，不接受子目录）；系统自动忽略目录条目、`__MACOSX/` 前缀路径与 `.DS_Store`；其余任何文件名一律返回 `42200`。
   - 编号必须是从 `1` 开始连续的正整数（`1.in/1.out`、`2.in/2.out`…）：`case_count` = 测试点个数 N，要求 `1..N` 每个编号 `.in` 与 `.out` 同时存在且数量一致；存在 0 测试点、断档或缺失配对返回 `42200` 并在 `message` 说明缺失编号（非 `40000` 参数错误，`data` 为 `null`）。
5. **哈希与 OSS 上传（事务外执行，避免长事务占数据库连接）**：
   - 计算原始上传 ZIP 字节流的 SHA-256（十六进制小写）与精确字节数 `size_bytes`。
   - 生成不可变版本路径。版本号分配：在短事务/行锁内为 `problem` 行加锁（`SELECT ... FOR UPDATE` 锁定该题目行）读取 `MAX(problem_testdata.version)` 或版本序列表得下一个版本 `v`（同时在锁定期间插入版本占位或使用 `uk_testdata_problem_version` 唯一索引冲突重试机制兜底；**实现口径：先用 `SELECT MAX(version)` + 唯一索引兜底，若并发插入冲突（`DuplicateKeyException`）重新计算版本重传 OSS 新 Key，最多重试 3 次**）。
   - Object Key 固定为 `problems/{problemId}/versions/{version}/testdata.zip`；通过 `TestDataStorage.put(objectKey, zipInputStream, sizeBytes, "application/zip")` 上传到私有 Bucket `oj-testdata`（开发环境 `oj-testdata-dev`）。
   - OSS PutObject 失败：不写 `problem_testdata`、不改 `active_testdata_id`，抛 `50000` 并清理本地临时目录（已上传但未落库的孤儿对象不影响生效版本，后续定期对账清理）。
6. **落库事务**：插入 `problem_testdata`（含 `case_count`）；若 `activate=true`，同事务更新 `problem.active_testdata_id` 为新记录 ID。写 `audit_log`（`TESTDATA_UPLOAD`，若同时激活则再记一条或 `detail_json` 记 `activate=true`）。

### 响应 `data`（`TestdataVersionResponse`）

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | long | 测试包版本记录 ID |
| `problemId` | long | 所属题目 ID |
| `version` | int | 递增版本号 |
| `sha256` | string | ZIP 的 SHA-256 |
| `sizeBytes` | long | ZIP 字节数 |
| `caseCount` | int | 测试点数量 |
| `active` | boolean | 是否为当前题目生效版本（上传后按 `activate` 参数与最终切换结果计算） |
| `createdBy` | long | 上传人 ID |
| `createdAt` | string | `yyyy-MM-dd HH:mm:ss` |

## 2. 版本列表

- 方法/路径：`GET /api/problems/{problemId}/testdata`
- 权限：归属教师或 `ADMIN`（`STUDENT` 一律 `40300`）
- 返回规则：按 `version DESC` 返回全部版本列表（版本数一般很少，不分页或套用普通分页均可——**固定不分页，直接返回 `List<TestdataVersionResponse>` 数组放在 `data` 中**，每条 `active` 按 `problem.active_testdata_id` 实时计算）。

## 3. 切换生效版本

- 方法/路径：`PUT /api/problems/{problemId}/testdata/active`
- 权限：归属教师或 `ADMIN`

### 请求参数

| 位置 | 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|---|
| Body | `testdataId` | long | 是 | `problem_testdata.id`（不是 `version` 序号） |

### 处理规则

- 题目不存在 `40410`；非归属教师 `40300`；`testdataId` 不存在或不属于该 `problemId` → `40420`。
- 允许切换为历史任一有效版本（例如新版测试包有瑕疵时回滚到旧版本，版本记录本身仍不可变）；允许对 `ARCHIVED` 题目切换以便查看旧数据，但题目仍需先切回 `DRAFT`/`PUBLISHED` 才能被提交。
- 短事务更新 `problem.active_testdata_id`，写 `audit_log`（`TESTDATA_ACTIVATE`，`detail_json` 记录 `oldTestdataId`、`newTestdataId`）。
- **不影响历史已提交记录**：已存在的 `submission.testdata_id` 保持原值；只有新提交或显式重判（按当前生效版本重判策略见 [submissions.md](submissions.md) 第 5 节）才使用新版本。
- 响应 `data`：`{"problemId": 1, "activeTestdataId": 5, "activeTestdataVersion": 3}`。

## 存储接口抽象（`TestDataStorage`）

在 `oj-server` 的 `storage` 包定义接口（代码实现时签名保持一致）：

| 方法 | 参数与返回值 | 说明 |
|---|---|---|
| `put` | `void put(String objectKey, InputStream in, long sizeBytes, String contentType)` | 使用内网 `OSSClient`（生产 `useInternalEndpoint(true)`）PutObject |
| `presignGet` | `String presignGet(String objectKey, Duration ttl)` | 根据配置 `app.oss.worker-download-via-internal`（生产 ECS `true`，本地开发 `false`）选择内网客户端或自定义域名客户端（`useCName(true)`）签发 GET URL |

> 接口刻意不提供 `delete` 方法：业务运行 RAM 策略不含 `oss:DeleteObject`，测试数据版本只增不删，保证最小权限与不可变审计性。

## 联调示例

```http
### 上传并立即生效测试包
POST {{baseUrl}}/api/problems/1/testdata?activate=true
Authorization: Bearer {{accessToken}}
Content-Type: multipart/form-data; boundary=WebAppBoundary

--WebAppBoundary
Content-Disposition: form-data; name="file"; filename="testdata.zip"
Content-Type: application/zip

< ./testdata.zip
--WebAppBoundary--
```
