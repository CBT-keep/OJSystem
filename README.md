# OJ 在线评测平台

校内/班级使用的在线判题系统，计划采用前后端分离架构。当前处于首期后端开发阶段，先实现后端接口和评测服务，前端后续再做。

## 目录说明

```text
.
├── AGENTS.md / CLAUDE.md              # 智能体阅读入口（CLAUDE.md 引用 AGENTS.md）
├── .qoder/skills/manage-oj-docs/      # 文档维护 Skill（随 Git 管理）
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

## 使用智能体辅助开发

文档维护规则放在 `manage-oj-docs` Skill 中（`SKILL.md`、Python 脚本和 Markdown 模板）。仓库把它放在 `.qoder/skills/` 下供 Qoder 自动加载，其他工具也可以按下面的方式使用。

### 克隆仓库后使用

- 智能体阅读根目录 [AGENTS.md](AGENTS.md)，按其中的顺序查阅 `docs/` 即可了解项目结构与接口、表设计；Claude Code 会通过 [CLAUDE.md](CLAUDE.md) 引入该文件。
- 在 Qoder 中会自动加载 `.qoder/skills/manage-oj-docs/`，也可输入 `/manage-oj-docs` 显式触发。
- 其他支持 Agent Skills 的工具如需自动识别，可以把 `.qoder/skills/manage-oj-docs/` 文件夹复制到对应工具的项目级目录。仓库内只保留这一份源码，不要维护多份拷贝：

| 智能体工具 | 项目级 skills 目录 |
|---|---|
| Codex / Cursor / Gemini CLI / GitHub Copilot | `.agents/skills/` |
| Claude Code | `.claude/skills/` |
| Qoder | `.qoder/skills/`（仓库已内置，无需复制） |

### 导入安装包（GitHub Releases）

1. 从 Releases 下载 `manage-oj-docs-<version>.skill`（ZIP 格式）、`.zip` 副本和 `SHA256SUMS.txt`，运行 `shasum -a 256 -c SHA256SUMS.txt`（Linux 用 `sha256sum -c`）校验文件完整性。
2. 在 Qoder 桌面端的“设置 → Skills（技能）”面板点击「上传 Skill」（或拖入面板）选择 `.skill` 文件。同名 Skill 已存在时安装器会拒绝覆盖，确认升级后再覆盖安装。
3. 安装到用户级目录（如 `~/.qoder-cn/skills/manage-oj-docs/`）后，新开会话即可使用。
4. 非 Qoder 工具可将 `.skill` 或 `.zip` 解压，把里面的文件放进 `manage-oj-docs/` 文件夹并复制到上表目录，或者直接让智能体阅读解压后的 `SKILL.md`。
5. 在只有 Skill、没有项目 `docs/` 的目录下：
   - 只查看设计文档时，直接阅读 Skill 内的 `assets/baseline/` 快照，不写入当前目录。
   - 需要补齐缺失的 `docs/` 和 `TECH_STACK.md` 时，运行下面的脚本（默认跳过已有文件）：

```bash
# 补齐缺失文件（加 --overwrite 会覆盖同名文件，需先备份）
python3 <Skill目录>/scripts/bootstrap_docs.py --root /path/to/OJ

# 检查文档相对链接、状态枚举和 INDEX 登记
python3 <Skill目录>/scripts/check_docs.py --root /path/to/OJ
```

## 更新 Skill 与发布安装包

`dist/` 是本地构建目录，已被 `.gitignore` 忽略，不提交到 `main`；Git 中只保存 `.qoder/skills/manage-oj-docs/` 这一份源码。发新版步骤：

1. 修改 `.qoder/skills/manage-oj-docs/` 下的文件，并递增 `SKILL.md` frontmatter 中的 `version`。
2. 如有文档规则或范围变更，同步更新 `docs/` 与 `docs/CHANGELOG.md`。
3. 在项目根目录运行打包脚本。脚本会先检查文档链接与状态，生成压缩包后在临时目录解包，验证目录结构、bootstrap 初始化及非覆盖逻辑：

```bash
python3 .qoder/skills/manage-oj-docs/scripts/package.py
```

4. 提交并推送 Skill 源码改动；在 GitHub Releases 新建以 `manage-oj-docs-v<version>` 命名的标签发布 Release，上传 `dist/manage-oj-docs-<version>.skill`、`.zip` 和 `dist/SHA256SUMS.txt` 三个文件。
