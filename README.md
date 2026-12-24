# OJ 在线评测平台

校内/班级使用的在线判题系统，计划采用前后端分离架构。当前处于首期后端开发阶段，先实现后端接口和评测服务，前端后续再做。

## 目录说明

```text
.
├── TECH_STACK.md                      # 整体技术选型（JDK 21、Spring Boot 3、阿里云 OSS 等）
├── docs/                              # 项目文档
│   ├── INDEX.md                       # 文档索引，先看这里
│   ├── CHANGELOG.md                   # 需求与契约变更记录
│   ├── research/                      # 早期调研资料（仅作背景参考）
│   ├── requirements/phase-1.md        # 首期做与不做哪些功能的最终依据
│   ├── architecture/                  # 模块划分、调用流程与沙箱参数
│   ├── database/schema.md             # 表结构、字段说明与 Flyway 脚本规划
│   ├── api/                           # 接口通用约定与各模块接口说明
│   ├── testing/acceptance.md          # 测试用例与执行记录
│   ├── progress/roadmap.md            # 开发任务拆解和进度
│   └── decisions/                     # 重要技术决策记录（ADR）
```

## 常用文档

- 了解项目结构和接口位置：[docs/INDEX.md](docs/INDEX.md)
- 确认首期功能边界：[docs/requirements/phase-1.md](docs/requirements/phase-1.md)
- 查看当前开发进度和下一步：[docs/progress/roadmap.md](docs/progress/roadmap.md)
