# ADR-0002: MQ 只传轻量任务 ID，Worker 通过服务端内部接口拉取源码与预签名下载 URL

- 日期：2026-12-24
- 状态：已接受

## 背景

需要让 `judge-worker` 获取三样东西：用户源码、题目时间/内存限制、测试包下载地址。约束如下：

1. 测试数据属于保密数据，Worker 不持有长期 OSS AK/SK；从 OSS 拉包只能用短 TTL（5～10 分钟）预签名 URL。
2. RabbitMQ 消息可能经历重试队列 TTL（10 秒）或多次重投、DLQ 后人工重投，若把预签名 URL 直接塞进 MQ 消息体，延迟投递后 URL 会过期。
3. `TECH_STACK.md` 约定 MQ 消息轻量、不传源码与测试文件内容；同时希望过期/已重判的旧任务不要浪费评测机资源白跑一遍。

## 决策

1. `judge.request` 消息只携带 `submissionId`、`rejudgeSeq`、`testdataId`、`language`、`traceId`、`publishedAt`。
2. Worker 消费到消息后，携带 `X-Worker-Token`（独立环境变量 `WORKER_INTERNAL_TOKEN`，非 JWT、不与用户体系共用密钥）调用 `oj-server` 内部接口 `POST /internal/api/worker/context`。
3. `oj-server` 校验 `X-Worker-Token` 后检查提交记录：`submission.rejudge_seq != 请求 rejudgeSeq` 或 `status` 已是终态且非本轮 `JUDGING` 场景时返回 HTTP 409，Worker 收到 409 直接 Ack 丢弃该旧消息；否则返回源码、语言限制与用 `TestDataStorage.presignGet` 现签的短 TTL 下载 URL、SHA-256、大小。
4. `/internal/**` 路径在 Nginx 层配置不反代（生产仅允许内网网段或评测机来源 IP 直连 `oj-server` 内网端口访问），Worker 只存在于非 Web 进程内部调用，普通用户 JWT 访问一律返回 403。
5. 评测结果首选 Worker 发回 `judge.result` MQ（Publisher Confirm 后才 Ack 请求消息），保证结果与 Ack 的一致性由 RabbitMQ 事务边界外的 Confirm 机制保证；不依赖 HTTP 回传避免 Worker 重试逻辑分裂。

## 备选方案与放弃原因

| 备选方案 | 放弃原因 |
|---|---|
| MQ 消息直接带源码和预签名 URL | 消息体过大，且重试或人工重投后预签名 URL 已过期，导致任务无故失败 |
| Worker 配只读 OSS 长期 AK/SK 自行下载 | 评测机上需长期保管云凭证，泄露面大且轮换麻烦 |
| Worker 也做 Spring MVC 暴露回调接口给服务端推任务 | 评测机需要开放端口，扩大攻击面与运维复杂度 |

## 影响

- `oj-server` 多一组 `/internal/api/worker/**` 端点和 `WorkerTokenFilter` 配置，部署时需配置 `WORKER_INTERNAL_TOKEN` 并保证 Nginx/防火墙隔离。
- Worker 每次领取任务多一次内网 HTTP 调用（毫秒级，可忽略），避免预签名 URL 过期、自动跳过已重判或已结束的任务，且 Worker 无需保存长期 OSS 密钥。
