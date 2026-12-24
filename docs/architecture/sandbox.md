# 评测沙箱与多语言判题口径

- 适用范围：`judge-worker` 模块（只在原生 Linux x86_64 上运行沙箱评测）
- 关联文档：[overview.md](overview.md)、[../api/submissions.md](../api/submissions.md)

## 1. 宿主机与运行时要求

| 项目 | 要求 |
|---|---|
| 操作系统 | 原生 Linux x86_64（推荐 Ubuntu 24.04 LTS）；macOS Docker Desktop 只用于开发非沙箱代码，不作为判题耗时/内存与隔离验收环境 |
| 容器运行时 | **rootless Docker**（首选）或 rootless Podman；Worker 进程以普通用户运行，配置项 `judge.container-cli=docker`（可切 `podman`） |
| 专用隔离 | 评测机专机专用，不部署 MySQL/Redis，不放业务密钥，不开放公网入站端口 |
| 源码落盘 | Worker 在宿主机本次任务专属目录（如 `/var/lib/oj-worker/jobs/{submissionId}-{rejudgeSeq}-{uuid}/`）准备源码文件，文件名固定（`Main.cpp`、`Main.java`、`main.py`），禁止用用户上传文件名做路径 |

## 2. 统一评测基础镜像

| 项 | 决定 |
|---|---|
| 基础镜像 | `ubuntu:24.04`（Dockerfile 中锁定 digest；构建后记录到发布配置） |
| 镜像内工具链 | 统一安装 Ubuntu 24.04 官方源软件包：`g++-13`（GCC 13）、`openjdk-21-jdk-headless`（OpenJDK 21）、`python3.12`（Python 3.12）及基础 `coreutils` |
| 镜像标签 | `oj-judge-runtime:1.0.0`（Worker 配置 `judge.image`，代码与文档同步改版本号） |
| Dockerfile 位置（代码阶段创建） | `docker/judge-runtime/Dockerfile`，构建命令 `docker build -t oj-judge-runtime:1.0.0 docker/judge-runtime`（rootless 环境用同一普通用户构建，使 rootless daemon 可见该镜像） |

> 三个语言共用一个镜像，避免跨镜像工具链版本漂移；镜像内无需启动常驻服务，`ENTRYPOINT` 留空。

## 3. 容器安全参数模板（每个容器都带）

编译容器与运行容器共同参数（均以参数列表传给 `ProcessBuilder`，例如 `["docker","run","--rm", ...]`，不使用 `/bin/sh -c`）：

| 参数 | 值 | 作用 |
|---|---|---|
| `--network` | `none` | 编译与运行全程断网 |
| `--user` | 非 root UID:GID（rootless 映射下如 `1000:1000` 或镜像内建 `judge` 用户 `10001:10001`） | 容器内非特权执行 |
| `--cap-drop` | `ALL` | 丢弃全部 Linux capabilities |
| `--security-opt` | `no-new-privileges` | 禁止提权（保留默认 seccomp profile，不加 `privileged`） |
| `--pids-limit` | `64` | 防 fork 炸弹（注意 Java 编译期线程较多，编译容器 `--pids-limit` 放宽到 `256`） |
| `--memory` / `--memory-swap` | 见下方各阶段限额（两者相等） | 禁 swap，硬内存封顶 |
| `--cpus` | `1` | 限制 CPU 核数 |
| `--read-only` | 开启 | 根文件系统只读 |
| `--tmpfs` | `/tmp:rw,noexec,nosuid,size=64m` | 临时目录限额 64MB（C++ 编译若需要可写临时目录给编译容器单独挂 `tmpfs` 允许 `exec` 视编译器需要实测，运行容器一律 `noexec`） |
| `--ulimit` | `fsize=67108864`（单文件最大 64MB） | 防写满磁盘/无限写文件 |
| 标准输出/错误 | 重定向到宿主机受限文件并监控字节数（stdout 超过 `max(期望输出长度 + 1MB, 4MB)` 立即判 `WA` 并杀容器；stderr 仅保留前 64KB 供诊断） | 防无限输出撑爆内存/磁盘 |

## 4. 编译阶段与运行阶段规则

### 4.1 流程

1. 宿主机创建本次提交目录结构：`src/`（放固定文件名源码，权限只读给容器）、`build/`（编译产物）、`work/`（临时工作区）。
2. **编译容器**：挂载 `src/` 到 `/src:ro`、`build/` 到 `/build:rw`，内存上限固定 `512MB`（Java 编译容器给 `1024MB`），墙钟超时：C++ `10s`、Java `20s`、Python `5s`。编译容器 `--pids-limit=256`。编译退出码非 0 或超时 → 判 `CE`，截取 stderr（及必要 stdout）前 8KB 写入 `error_message`，`cases` 为空列表。
3. 编译成功后销毁编译容器，检查产物存在（C++ `/build/main`，Java `/build/Main.class` 或主类指定名，Python 复制源码到 `build/`）。
4. **运行容器（每个测试点一个全新容器）**：只把 `build/` 只读挂载到 `/app:ro`；不把测试点目录挂载进容器。Worker 在宿主机打开对应测试点 `.in` 文件，通过容器标准输入管道写入并关闭 stdin（`docker run -i` 保持交互 stdin，不分配 TTY）。
5. 运行结束（或墙钟超时强杀）后立即销毁容器并清理临时工作目录；`--rm` 加 Worker 显式兜底 `docker rm -f <containerName>`（每次生成唯一容器名 `oj-run-{submissionId}-{caseIndex}-{uuid前8位}`，便于超时精确强杀）。

### 4.2 三种语言命令与限额

| 语言 | 源码固定名 | 编译命令数组 | 运行命令数组 | 编译超时/内存 | 默认时间系数 `timeFactor` | 默认容器内存附加 `memoryExtraMb` |
|---|---|---|---|---|---|---|
| C++ (`CPP`) | `Main.cpp` | `["g++", "-O2", "-std=c++17", "-pipe", "-static", "-o", "/build/main", "/src/Main.cpp"]`（若镜像实测 `-static` 不可用则去掉 `-static` 并更新本行） | `["/app/main"]` | 10s / 512MB | 1.0 | 16 MB |
| Java (`JAVA`) | `Main.java`（要求选手公共类名为 `Main`，题面统一说明） | `["javac", "-encoding", "UTF-8", "-d", "/build", "/src/Main.java"]` | `["java", "-Xmx{memoryLimitMb}m", "-Dfile.encoding=UTF-8", "-cp", "/app", "Main"]` | 20s / 1024MB | 1.5 | 256 MB（`-Xmx` 取题目 `memoryLimitMb`，容器 `--memory` 取 `memoryLimitMb + 256`） |
| Python (`PYTHON`) | `main.py` | `["python3", "-c", "compile(open('/src/main.py').read(), 'main.py', 'exec')"]`（直接内存语法预检，不写 `__pycache__`） | `["python3", "-B", "-u", "/app/main.py"]`（将 `main.py` 复制到 `build/` 后挂载） | 5s / 512MB | 3.0 | 64 MB（容器 `--memory` 取 `memoryLimitMb + 64`） |

> 上表 `timeFactor` 与 `memoryExtraMb` 全部放入 Worker `application.yml`（如 `judge.languages.java.time-factor`）可配置，首次在原生 Linux 实测后若调整须同步改本表。

## 5. 时间与内存统计口径

| 指标 | 采集方式 | 判定规则 |
|---|---|---|
| CPU 时间 | 优先读 cgroup v2 `cpu.stat` 的 `usage_usec`（按容器退出后统计读取或周期采样峰值差值校准），兜底用子进程 `wait4`/`rusage` 的 user+sys CPU 时间 | `cpuTimeMs > timeLimitMs * timeFactor` → `TLE` |
| 墙钟时间 | Worker 侧 `System.nanoTime()` 监控容器从启动到退出，超时阈值 `wallLimitMs = (long)(timeLimitMs * timeFactor * 2) + 2000` | 墙钟超 `wallLimitMs` 立即 `docker kill` 并判 `TLE`（防 `sleep`/阻塞 IO 永久挂起） |
| 峰值内存 | cgroup v2 `memory.peak`（或周期采样 `memory.current` 取最大值），单位换算成 KB（向下取整） | 若内核 OOM Killer 触发（cgroup `memory.events` 的 `oom_kill > 0`）→ `MLE`；或测量峰值超过题目 `memoryLimitMb * 1024`（对 Java/Python 加上各自运行时基础余量口径，验收时在 Linux 实测校准后固定公式，此处默认公式：`effectiveMemLimitKb = (memoryLimitMb + memoryExtraMb) * 1024`）→ `MLE` |
| Java OOM 特殊处理 | 进程退出码非 0 且 stderr 包含 `OutOfMemoryError` | 判 `MLE`（区别于普通 `RE`） |

## 6. 输出比较与测试点推进

| 项 | 规则 |
|---|---|
| 比较方式 | 流式逐行读取选手输出与期望 `.out` 比较，不把超大输出一次性读进内存 |
| 默认容错 | 忽略每一行末尾的空格/Tab（`[ \t]+` 行尾）以及文件末尾的多余空白行；中间空行不忽略（做成 Worker 常量配置 `ignoreTrailingSpaces=true`、`ignoreTrailingBlankLines=true`） |
| 输出超限 | 读取字节数超过 `max(期望输出字节数 * 2 + 1024, 4MB)` 即终止该容器并判 `WA` |
| 提前停止 | `stopOnFirstError=true`（首期固定）：首个非 `AC` 测试点出现后不再运行后续测试点 |
| `submission_case` 记录 | 只记录实际运行的测试点，`case_index` 从 1 开始；未运行测试点不落库、不伪造状态 |
| 提交总状态汇总 | 全部已运行测试点均 `AC`（且测试点数与测试包 `case_count` 一致）→ `AC`；否则取首个非 `AC` 测试点的状态作为提交总状态；`time_ms`/`memory_kb` 取所有已运行测试点中的最大值 |
