# OJ 在线评测平台

校内/班级使用的在线判题系统，计划采用前后端分离架构。当前处于首期后端开发阶段，先实现后端接口和评测服务，前端后续再做。

## 目录说明

```text
.
├── AGENTS.md / CLAUDE.md              # 跨智能体通用入口（任何 AI 打开仓库先看这里）
├── .qoder/skills/manage-oj-docs/      # 文档维护与导览 Skill（厂商中立，Git 跟踪）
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

## 用智能体理解项目与参与开发（跨工具）

本项目的文档规则与导览封装在标准 **Agent Skills** 目录 `manage-oj-docs/`（`SKILL.md` + 纯 Python 脚本 + Markdown 模板，不依赖特定厂商 API）。存放路径 `.qoder/skills/` 只是为了让 Qoder 自动加载，**Claude Code、Codex、Cursor、GitHub Copilot、Gemini CLI 等同样可用**。

### 方式 1：直接 clone 仓库（推荐，零配置跨工具）

- 任何智能体打开仓库后读取根目录 [AGENTS.md](AGENTS.md)（Claude Code 会通过 [CLAUDE.md](CLAUDE.md) 自动导入它），按其中的导览顺序读取 `docs/` 即可准确理解项目结构与接口/表设计。
- 在 Qoder 中：`.qoder/skills/manage-oj-docs/` 会被自动加载为项目级 Skill，可显式输入 `/manage-oj-docs` 或说“介绍一下项目架构 / 改一下提交接口并同步文档”。
- 在其他支持 Agent Skills 的工具中，若希望它出现在 Skill 列表里，把整个 `.qoder/skills/manage-oj-docs/` 文件夹复制到对应工具的项目级目录即可（**不要**在仓库里维护多份拷贝）：

| 智能体工具 | 项目级 skills 目录（把 `manage-oj-docs` 文件夹拷到其下） |
|---|---|
| Codex / Cursor / Gemini CLI / GitHub Copilot | `.agents/skills/` |
| Claude Code | `.claude/skills/` |
| Qoder | `.qoder/skills/`（本仓库已内置，无需复制） |

### 方式 2：只拿 Skill 安装包（GitHub Releases 下载 `.skill`，适合 Qoder）

1. 从 Releases 下载 `manage-oj-docs-<version>.skill`（本质是 ZIP），可用同页的 `SHA256SUMS.txt` 校验完整性：`shasum -a 256 -c SHA256SUMS.txt`（Linux 用 `sha256sum -c`）。
2. 在 Qoder 桌面端 **设置 → Skills（技能）** 面板点击「上传 Skill」（或拖入面板）选择该 `.skill`；也可让 Qoder Agent 调用 `qoder-settings` 的 `install_extension`（参数 `{"source":"local","kind":"skill","filePath":"/绝对路径/manage-oj-docs-x.y.z.skill"}`）。同名已存在时安装器默认拒绝覆盖，确认升级后再显式指定 `"overwrite": true`。
3. 安装到本机用户目录（如 `~/.qoder-cn/skills/manage-oj-docs/`）后，**新开一个会话**生效。
4. 非 Qoder 工具拿到 `.skill` 后，把它当普通 ZIP 解压出 `manage-oj-docs/` 内容，放进上表对应目录（或直接让 Agent 阅读解压后的 `SKILL.md`）即可使用。
5. 单独使用 Skill 时：
   - **只想了解设计**：让 Agent 直接读 Skill 内 `assets/baseline/` 快照（只读，不污染当前目录）。
   - **要补齐当前工作区缺失的 `docs/` 和 `TECH_STACK.md`**：显式运行 `python3 <Skill目录>/scripts/check_docs.py --root <项目根>` 或初始化脚本：
     ```bash
     # 默认只补齐缺失文件，绝不覆盖已有文件
     python3 <Skill目录>/scripts/bootstrap_docs.py --root /path/to/OJ
     # 自检文档链接、状态枚举、INDEX 登记
     python3 <Skill目录>/scripts/check_docs.py --root /path/to/OJ
     ```
     `--overwrite` 会覆盖同名已有文档，属危险操作，需先备份或提交后再显式使用。

## 维护者：修改 Skill 后如何发新版

`dist/` 是本地构建产物，已被 `.gitignore` 忽略，**不提交进 main 分支**；Git 中只保存唯一的 Skill 源码 `.qoder/skills/manage-oj-docs/`。发新版分发包步骤：

1. 修改 `.qoder/skills/manage-oj-docs/` 下的规则/模板/脚本，并递增 `SKILL.md` frontmatter 中的 `version`。
2. 同步更新 `docs/` 相关文档与 `docs/CHANGELOG.md`。
3. 在项目根目录运行打包脚本（会先跑仓库自检，生成压缩包并在临时目录解包验证：非软链、无 `.DS_Store`、根含 `SKILL.md`、解包后自检通过、bootstrap 非覆盖初始化正常）：

```bash
python3 .qoder/skills/manage-oj-docs/scripts/package.py
```

4. 把生成的 `dist/manage-oj-docs-<version>.skill`（不必传 `.zip` 副本）和 `dist/SHA256SUMS.txt` 上传到 GitHub Releases，同时提交推送 Skill 源码与文档改动。
