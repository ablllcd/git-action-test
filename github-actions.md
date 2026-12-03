## GitHub Actions 简介

GitHub Actions 是 GitHub 自带的持续集成 / 持续交付（CI/CD）服务：在仓库里放一个 YAML 文件，声明"什么时候、在什么环境、执行哪些步骤"，GitHub 就会在代码推送、发 PR 等时机自动跑起来。

官方文档：https://docs.github.com/zh/actions
入门教程（中文）：https://docs.github.com/zh/actions/get-started/quickstart

## 最小示例

```yaml
name: Hello CI

# 触发条件：推送到 main、或向 main 发 PR
on:
  push:
    branches: [main]
  pull_request:
    branches: [main]

jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - name: 拉取代码
        uses: actions/checkout@v4

      - name: 打印信息
        run: |
          echo "分支: ${{ github.ref_name }}"
          echo "提交: ${{ github.sha }}"
```

`${{ }}` 里是表达式，`github` 是上下文对象，常用的有 `github.ref_name`（分支名）、`github.sha`、`github.event_name`（事件名）、`github.repository`。

## 核心概念

### 基本元素

| 概念 | 含义 |
| --- | --- |
| workflow（工作流） | 一次自动化流程，对应一个 YAML 文件 |
| event（事件） | 触发条件，如 `push`、`pull_request`、`schedule`、手动触发 |
| job（任务） | workflow 里的一个任务，默认不同 job 并行、跑在不同的机器上 |
| step（步骤） | job 里的一步，按顺序执行，失败即中止该 job |
| action（动作） | 可复用的步骤，用 `uses:` 引用，如 `actions/checkout@v4` |
| runner（运行器） | 执行 job 的机器，`runs-on` 指定，如 `ubuntu-latest` |

几个要点：

* 一个 step 只能是 `run`（跑命令）或 `uses`（用现成 action）之一。
* job 之间默认并行，用 `needs` 声明依赖顺序。
* action 可以被别人引用，引用格式是 `owner/repo@版本`，例如 `actions/setup-node@v4`。

#### action 的 post 步骤

action 可以在 `action.yml` 里再声明一段收尾脚本（post）。被 `uses:` 使用时 runner 会把它登记下来，**job 结束时倒序执行**（先登记的收尾后跑），日志里显示为 `Post <step 名>`。

* 默认无条件执行，前面 step 失败也照样跑，适合擦凭证、存缓存这类"必须做"的收尾。
* 例子：`actions/checkout` 的 post 会擦掉 git 配置里的 `GITHUB_TOKEN`；`actions/setup-java` 的 post 负责**保存 Maven 缓存**（所以 `cache: maven` 的缓存在运行末尾才生成）。
* 主步骤可用 `::save-state` 存值，post 阶段通过 `state.xxx` 读回，用来传递"这次要不要保存、存什么"。

### 权限：主体 / 资源 / 动作

任何权限系统都在回答三个问题：**谁**（主体）对**什么**（资源）能**做什么**（动作）。GitHub Actions 里的对应关系：

| 要素 | 问的是 | Actions 里的体现 |
| --- | --- | --- |
| 主体 | 谁在操作 | `GITHUB_TOKEN`：每次运行临时发放，job 结束即失效 |
| 资源 | 对什么操作 | scope 名：`contents`、`packages`、`pull-requests`… |
| 动作 | 允许到哪一级 | `read` / `write` / `none` |

声明位置可以在 workflow 顶层（所有 job 生效），也可以只写在某个 job 上：

```yaml
permissions:
  contents: read          # 只能读代码

jobs:
  push-image:
    permissions:
      contents: read
      packages: write     # 只有这个 job 能推镜像
```

两条容易搞错的语义：

* **默认拒绝**：显式写了 `permissions` 之后，没列出来的 scope 自动是 `none`。
* **不写 ≠ 没权限**：不写就用仓库设置里的默认值（老仓库常是 read/write），所以值得显式钉死。

常见 scope 对照：

| 想做的事 | 需要的 scope |
| --- | --- |
| 读代码、跑测试、打 jar | `contents: read` |
| 推镜像到 ghcr.io | `packages: write` |
| 在 PR 上评论、打标签 | `pull-requests: write`、`issues: write` |
| 打 tag、发 Release | `contents: write` |

其他平台是同一个模型，只是换了词：

| 平台 | 主体 | 动作的表达 |
| --- | --- | --- |
| GitLab CI | `CI_JOB_TOKEN` | 范围固定，比 GitHub 更窄 |
| AWS IAM | IAM Role | `s3:GetObject` / `s3:PutObject` |
| Kubernetes RBAC | ServiceAccount | `get` / `list` / `create` / `delete` |
| OAuth 2.0 | 第三方应用 | scope 字符串（`repo`、`read:user`） |

记住三条原则：**最小权限、默认拒绝、凭证短命**——换个平台照样成立。`GITHUB_TOKEN` 的具体用法见下文《权限与 GITHUB_TOKEN》。

### 并发组（concurrency）

`concurrency` 声明一个**具名的互斥组**：group 名字相同的运行互斥——新的进来时，旧的要么被取消、要么排队。它不改变构建逻辑，只决定"同时允许跑几份"。

```yaml
concurrency:
  group: ${{ github.workflow }}-${{ github.ref }}
  cancel-in-progress: true
```

| 配置 | 同一组里来了新运行 | 适合场景 |
| --- | --- | --- |
| `cancel-in-progress: true` | 杀掉正在跑的旧的 | CI、lint、构建（旧结果已无意义） |
| `cancel-in-progress: false` | 排队，依次执行 | 部署（不能把正在上线的流程半路杀死） |
| 不写 `concurrency` | 全部并行 | 会白烧时长，多个运行可能同时改同一环境 |

**group 怎么命名**决定了"互斥的范围"。上面的写法带上了 `github.workflow`，所以粒度是"某个 workflow 的某个分支"：

* 同一分支连推三次：只有最后一次跑完，前两次被取消（显示为 cancelled，不是 failure）。
* 不同分支、不同 workflow 互不影响。
* 如果只写 `${{ github.ref }}`，`ci.yml` 和 `deploy.yml` 会被归进同一组，**CI 一重跑就会把正在进行的部署取消**。

`concurrency` 也能写在 job 上，适合"同一环境不许并发部署"：

```yaml
jobs:
  deploy:
    concurrency:
      group: deploy-production
      cancel-in-progress: false    # 排队，不杀正在跑的
```

对应不同平台的概念：GitLab CI 的 `resource_group`、Jenkins 的 `disableConcurrentBuilds()`、Argo CD 的同步锁，思路都是"给资源起个名字，同名就排队（或抢占）"。



### 条件执行（if）

`if` 决定"跑不跑"，可以写在 **job** 上（整个 job 跳过），也可以写在 **step** 上（只跳这一步）——它本身不是 step。

| 位置 | 作用范围 | 为假时 |
| --- | --- | --- |
| job 的 `if` | 整个 job | job 显示 skipped，**runner 都不分配** |
| step 的 `if` | 单个 step | 那一步 skipped，job 继续 |

```yaml
jobs:
  deploy:
    if: github.ref == 'refs/heads/main'     # job 级
    steps:
      - run: ./deploy.sh
        if: github.event_name == 'workflow_dispatch'   # step 级
      - name: 上传报告
        if: always()                        # 前面失败了也上传
```

表达式可以省略 `${{ }}`，直接写裸表达式；常用的有 `==`、`!=`、`&&`、`||`、`!`，以及 `contains()`、`startsWith()`、`endsWith()`。

#### 隐式 success()

step 的 `if` 里**不写状态函数时**，GitHub 会自动加上 `success()` 前缀——等价于"前面步骤都成功才跑"。所以这两个写法一样：

```yaml
        if: github.ref == 'refs/heads/main'
        # 等价于
        if: success() && github.ref == 'refs/heads/main'
```

一旦用了状态函数，隐式条件就被**替换**，前提要自己补全：

```yaml
        if: always() && github.ref == 'refs/heads/main'
```

| 状态函数 | 含义 |
| --- | --- |
| `success()` | 前面都成功（默认行为） |
| `failure()` | 前面有失败 |
| `cancelled()` | 运行被取消 |
| `always()` | 无条件（常用于上传日志、发通知、回滚） |

job 这边对应的是 `needs`：上游 job 失败时，下游 job 默认被跳过，除非 `if` 里带 `always()` 或 `failure()`。

#### 常用判断

```yaml
    if: github.ref == 'refs/heads/main'          # 只在 main 上
    if: github.event_name == 'pull_request'      # 只在 PR 上
    if: needs.build.result == 'success'          # 上游 job 成功
    if: contains(github.event.pull_request.labels.*.name, 'deploy')   # 打了标签才部署
```

#### 几个坑

* **`if` 为假不是失败**。job 会显示 skipped，不会让流水线变红。但如果是"整个 workflow 都没触发"，那个 required check 根本不会出现，PR 会卡在 `Expected` 上。
* **`secrets` 不能直接在 `if` 里比较**。要先把 secret 塞进 `env`，再判断 `env.XXX != ''`。
* **`inputs` 是字符串**。手动触发的布尔参数写成字符串时，`if: inputs.enabled` 永远为真（非空字符串），要写成 `if: inputs.enabled == 'true'`。
* 表达式区分类型：空字符串、`0`、`false`、`null` 为假，**字符串 `'false'` 为真**。

### 环境（environment）

一句话：`environment` 是 GitHub 侧的 **"发布目标"对象**。它有三层身份：发布目标的名字、一套发布规则、一本部署记录。

**环境本身在 GitHub 上创建和配置，YAML 里只是引用。**

| 在哪 | 做什么 |
| --- | --- |
| GitHub 网页：**Settings → Environments** | 创建环境、配审批人 / 等待时间 / 分支限制 / 环境级 secrets |
| workflow 的 YAML | 只写 `environment: 名字` 去引用，不写任何规则 |
| Actions 运行页 / Deployments | 看每次发布的记录和结果 |

YAML 里能写的只有两个字段：

```yaml
    environment:
      name: staging
      url: http://localhost:18080    # 只是页面上的链接，GitHub 不会去探测
```

也可以简写 `environment: staging`，但那样不能带 url。

引用它之后，这个 job 会获得：

* **部署记录**：每次运行都会在 Environments / Deployments 页面留一条（谁、什么时候、哪个 commit、成败）
* **发布规则**：审批、等待、分支限制（见下）
* **环境级密钥**：只对引用了这个 environment 的 job 可见的 secrets / variables
* **展示链接**：运行页面和仓库首页上那个 "View deployment"

#### 环境上能配什么（Settings → Environments）

| 配置 | 作用 |
| --- | --- |
| Required reviewers | 部署前必须有人点 Approve，job 停在 `Waiting for approval` |
| Prevent self-review | 触发者不能自己批（演示时容易把自己挡住） |
| Wait timer | 延迟执行，给反悔留时间 |
| Deployment branches and tags | 限制只有 main / `v*` 标签能部署到这个环境 |
| Environment secrets / variables | 只给这个环境的 job 用，比如生产库密码 |

#### 三个容易混的概念

| 概念 | 管什么 | 我们仓库里的实例 |
| --- | --- | --- |
| `runs-on` | 在**哪台机器**上跑 | WSL 上的 self-hosted runner |
| `environment` | 这次发布**发到哪个环境**、受什么规则约束 | `staging` |
| ruleset（分支保护） | 代码**能不能进 main** | required check `build` |

一句话：**runs-on 是机器，environment 是发布目标，ruleset 保护主干。**

#### 几个坑

* **环境不存在时自动创建，且没有任何保护**。名字拼错（`producton`）不会报错，你会得到一个裸奔的"生产环境"。本项目第一次部署就是这样自动建出 `staging` 的：`protection_rules` 为空、`can_admins_bypass: true`。
* **部署记录是 job 开跑时创建的，不是配环境时**。job 被 `if` 拦掉就不留记录；`in_progress` 那条的 `environment_url` 是空的，`success` 才把 `url` 写进去。
* **一个 job 只能引用一个 environment**。要 staging → production 逐级推进，就得拆成两个 job（`needs` 串起来）或两个 workflow。
* **同名环境是仓库级共享的**：不分分支，任何 workflow 引用它都落进同一套规则和同一本记录。
* **`url` 不会被验证**，填错只是链接打不开，不影响部署。

#### 和"持续交付 / 持续部署"的关系

同一条流水线，区别只在 environment 上**有没有配 required reviewers**：

```
CI 成功 → deploy（environment: staging，无审批）     → 持续部署
CI 成功 → deploy（environment: production，需审批）  → 持续交付（人点一下）
```

这也是 ci-cd.md 里那份"大多数公司停在持续交付"的现实落点。

### runs-on：在哪台机器上跑

`runs-on` 是 job 的字段，决定这个 job 交给哪台 runner。它本质是一次**标签查询**：GitHub 找一台"标签全部命中"的 runner 派过去。

```yaml
    runs-on: ubuntu-latest                 # 单个标签：字符串
    runs-on: [self-hosted, staging]        # 多个标签：数组，AND 关系
```

| 写法 | 含义 |
| --- | --- |
| `ubuntu-latest` | GitHub 托管的 Ubuntu 机器 |
| `self-hosted` | 任何自建 runner |
| `[self-hosted, staging]` | 自建 **且** 打了 `staging` 标签的那台 |

**数组是 AND，不是 OR**：`[self-hosted, staging]` 要求两个标签都具备；写成 `[self-hosted, linux]` 也一样，必须同时有。

#### 自建 runner 的标签从哪来

注册时自动带上一组，`--labels` 再加自定义的：

| 标签 | 来源 |
| --- | --- |
| `self-hosted` | 自动，标识"不是 GitHub 托管" |
| `linux` / `windows` / `macos` | 自动，按操作系统 |
| `x64` / `arm64` | 自动，按架构 |
| `staging` | 注册时 `--labels staging` 手动加的 |

所以我们的 `./config.sh --name wsl-staging --labels staging` 跑完，标签是 `self-hosted, Linux, X64, staging`。

**`--name` 和 `--labels` 别混**：

| | 作用 | 我们填的 |
| --- | --- | --- |
| `--name` | 显示名，只出现在 Runners 列表和日志 | `wsl-staging` |
| `--labels` | **参与匹配**，`runs-on` 认它 | `staging` |

#### 匹配规则

* **多台机器命中时会派给先空闲的那台**，不保证固定。要钉死机器就加唯一标签（如 `wsl-17022`）并写进 `runs-on`。
* **没有机器命中时，job 会一直排队**（`Waiting for a runner to pick up this job`），直到超时失败。**标签拼错就是这样**，不会报配置错误。
* GitHub 托管的 runner **不能加自定义标签**，所以 `staging` 天然只属于你自己那台。
* `runs-on` 支持矩阵和表达式：

```yaml
    runs-on: ${{ matrix.os }}          # 配合 strategy.matrix 跑多平台
```

#### 几个坑

* **`self-hosted` 一定要写**。只写 `staging` 也能匹配，但语义上少了一层"必须是自建机器"的保证。
* **`runs-on` 和 `environment` 无关**。前者选机器，后者选发布目标；一个 job 两者都可以有。
* **runner group 会再收一层**。组织级可以限制哪些仓库能用某个 group 的 runner，`runs-on` 匹配不到就可能一直排队。

### 触发方式

```yaml
on:
  push:                     # 推送触发
    branches: [main]
    tags: ["v*"]            # 打 v1.0.0 这类标签也触发
  pull_request:             # PR 触发
    branches: [main]
  schedule:                 # 定时触发，cron 用 UTC 时间
    - cron: "0 18 * * *"    # 北京时间每天 02:00
  workflow_dispatch:        # 允许在网页上手动点按钮运行
```

注意：

* `schedule` 的 cron 是 UTC，北京时间要减 8 小时换算。
* `workflow_dispatch` 带上参数后，可以在 Actions 页面手动触发并填值，见下。
* `pull_request` 默认只对"目标分支是本仓库分支"的 PR 生效，来自 fork 的 PR 拿不到 secrets，这是安全设计。

#### workflow_dispatch：手动触发，可带参数

```yaml
on:
  workflow_dispatch:
    inputs:
      tag:
        description: "要部署的镜像 tag（留空用 main 最新提交）"
        required: false
        default: ""
```

* 页面上 Actions → 选中 workflow → Run workflow，填参数后运行。
* 参数用 `${{ inputs.tag }}` 读（老写法 `${{ github.event.inputs.tag }}` 也行）。
* `inputs` 只在 `workflow_dispatch` / `workflow_call` 里有值；换成 push / PR 触发它就是空的，写回退逻辑时要考虑。
* 典型用途：重跑、**回滚**（填一个旧镜像的 sha）、跳过等待直接发布。

#### workflow_run：等另一个 workflow 跑完再触发

```yaml
on:
  workflow_run:
    workflows: [CI]        # 上游 workflow 的 name，不是文件名
    types: [completed]     # 运行结束就触发（成功、失败、取消都算）
    branches: [main]       # 只认 head 分支是 main 的上游运行
```

| 参数 | 含义 |
| --- | --- |
| `workflows` | 监听哪个 workflow，写它的 `name:` 值 |
| `types` | `completed` 表示"结束即触发"，**不区分成功还是失败** |
| `branches` | 过滤上游运行的 head 分支；PR 上的 CI（head 是 feature 分支）不会触发 |

要点：

* **结束 ≠ 成功**，要自己过滤：
  ```yaml
  if: github.event.workflow_run.conclusion == 'success'
  ```
* 上游信息从 `github.event.workflow_run` 取：`head_sha`、`head_branch`、`conclusion`、`event`。最常用的交接物是 `head_sha`——上下游约定用它打镜像 tag。
* **跨 workflow 不能传 outputs**（那是同一 workflow 内 `needs` 的能力）。要传东西只能靠：commit sha、registry / artifact、或 REST API。
* 它读的是**默认分支**上的 workflow 文件，并且**有 secrets 权限**，所以不要在这类 workflow 里 checkout 并执行上游带来的不可信代码。
* 常见用途：CI 绿了再部署。比用 `push` 触发更安全——`push` 会和 CI 同时开始，可能拉到还没构建好的镜像。
* 坑：上游压根没跑（比如被 `paths` 过滤掉），下游就永远不触发，表现为"代码合了却没上线"，很难查。

## 项目架构

### 本地文件位置

workflow 文件放在仓库根目录的 `.github/workflows/` 下，后缀 `.yml` 或 `.yaml`，文件名随意。一个仓库可以有多个 workflow 文件，GitHub 发现就会按各自的事件触发。

```
项目根目录
└── .github
    └── workflows
        ├── ci.yml
        └── deploy.yml
```

### GitHub 查看位置

可在 GitHub 仓库的 Actions 页面查看 workflow 运行情况，点进某次运行可以看到每个 job 的日志。



## 机密信息

密码、Token 一律放仓库的 Settings → Secrets and variables → Actions 里，然后这样用：

```yaml
      - name: 登录镜像仓库
        run: echo "${{ secrets.REGISTRY_PASSWORD }}" | docker login ghcr.io -u ${{ github.actor }} --password-stdin
```

注意：

* secrets 在日志里会被自动打码，但**不要**把 secret 拼进命令行参数再 echo 出来，容易绕过打码泄露。
* PR 来自 fork 时拿不到 secrets，这是为了防止别人偷你的密钥。
* 环境变量（非机密）放在仓库 Variables 里，用 `vars.XXX` 引用。

## 本地 runner

托管 runner 跑在 GitHub 的机器上，访问不到你的内网、本机 Docker、NAS。需要这些时，就把自己的机器注册成 **self-hosted runner**：一个你启动的进程，主动向 GitHub 轮询"有没有活"。它不需要公网 IP，也不需要开入站端口。

### 注册流程

1. 仓库 **Settings → Actions → Runners → New self-hosted runner**，选 Linux / x64
2. 页面给的命令里，真正只需要 `--token` 那一串（1 小时有效）
3. 下载、解压、配置：

```bash
mkdir -p ~/actions-runner && cd ~/actions-runner
curl -fsSL -o runner.tar.gz https://github.com/actions/runner/releases/download/v2.338.2/actions-runner-linux-x64-2.338.2.tar.gz
tar xzf runner.tar.gz && rm runner.tar.gz

./config.sh \
  --url https://github.com/<owner>/<repo> \
  --token <注册令牌> \
  --name wsl-staging \
  --labels staging \
  --work _work \
  --unattended
```

* `--labels`：给 runner 贴标签，workflow 里用 `runs-on: [self-hosted, staging]` 选中它
* `--unattended`：不交互，直接保存配置
* `--replace`：同名 runner 已存在时替换

### 启动方式

| 方式 | 命令 | 特点 |
| --- | --- | --- |
| 前台 | `./run.sh` | 关掉终端就停，适合先验证 |
| 后台 | `setsid nohup ./run.sh > runner.log 2>&1 < /dev/null &` | 能常驻，但机器重启后不自启 |
| systemd 服务（推荐） | `sudo ./svc.sh install && sudo ./svc.sh start` | 随系统启动，需要 sudo 密码 |

验证是否连上：看 `_diag/Runner_*.log`，出现 `Listening for Jobs` 就说明在等任务了。

### 在 workflow 里用它

```yaml
jobs:
  deploy:
    runs-on: [self-hosted, staging]   # 两个标签都要匹配
    steps:
      - run: ./scripts/deploy.sh
```

`self-hosted` 是隐式标签，`staging` 是你自己加的显式标签；两个一起写，避免误派到别的机器。

### 安全红线

* **绝不要用它跑不可信代码**。self-hosted runner 的 job 直接在你的机器上执行，一旦 workflow 被执行了 PR 里的脚本，对方就拿到了你机器上的一切（Docker、SSH key、环境变量）。
* 只把 `self-hosted` 留给"只在 main 上、由可信提交触发"的 job（比如 deploy），PR 验证继续用托管 runner。
* 需要更严时，用 **runner group** + 环境审批限制哪些 workflow 能用它。


### 和托管 runner 的取舍

| | 托管 runner（ubuntu-latest） | self-hosted |
| --- | --- | --- |
| 网络位置 | GitHub 机房，进不了你内网 | 和部署目标同一网络 |
| 维护 | 零 | 系统、Docker、安全补丁都要自己管 |
| 缓存 | 每次干净，靠 Actions 缓存加速 | 本地 Docker 层可复用，天然快 |
| 安全 | 隔离好 | **跑什么代码就等于信任什么代码** |
| 成本 | 公开仓库免费 | 自己的机器 |

一句话：**托管 runner 负责"验证代码"，self-hosted 负责"接触你的内网和机器"**，分工清楚才安全。

## 其它

### workflow 的目标分支

一个 workflow 在哪些分支上生效，由**两层机制**共同决定，缺一不可：

1. **加载**：事件发生 → 得到那个 ref → 解析成 commit → 只读**这个 commit** 里的 `.github/workflows/*.yml`。其它分支上的文件完全不参与。
2. **过滤**：再用 `on.<事件>` 下的 `branches` / `tags` / `paths` 判定，全部满足才跑（是 AND 关系）。

```yaml
on:
  push:
    branches: [main]                 # 维度一：分支
    paths: ["src/**", "pom.xml"]     # 维度二：变动文件，二者都满足才触发
```

不同事件里"自己的分支"指的不是同一个东西：

| 事件 | 读哪个 ref 的 workflow 文件 | `branches` 判的是谁 |
| --- | --- | --- |
| `push` | 被 push 的那个 ref | 这个 ref 自己 |
| `pull_request` | `refs/pull/N/merge`（合并预演） | **目标（base）分支** |
| `schedule` / `workflow_dispatch` / `repository_dispatch` | **只认默认分支** | — |

> 不过不用很在意这件事，因为通常只会在主分支上维护 workflow 文件，其它分支CI到主分支并走主分支的workflow。
