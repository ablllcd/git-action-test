## GitHub Actions 简介

GitHub Actions 是 GitHub 自带的持续集成 / 持续交付（CI/CD）服务：在仓库里放一个 YAML 文件，声明"什么时候、在什么环境、执行哪些步骤"，GitHub 就会在代码推送、发 PR 等时机自动跑起来。

官方文档：https://docs.github.com/zh/actions
入门教程（中文）：https://docs.github.com/zh/actions/get-started/quickstart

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

### 最小示例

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
* 用 `workflow_dispatch` 可以在 Actions 页面手动触发并填参数。
* `pull_request` 默认只对"目标分支是本仓库分支"的 PR 生效，来自 fork 的 PR 拿不到 secrets，这是安全设计。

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

## 权限与 GITHUB_TOKEN

每次 workflow 运行都会自动注入一个 `GITHUB_TOKEN`，用来操作仓库（推代码、发 release、评论 PR 等）。默认权限通常只有读，要写就显式声明：

```yaml
permissions:
  contents: write
  pull-requests: write
```

原则是最小权限：哪个 job 需要什么就给什么，不要图省事写 `write-all`。

## 节省时间的小技巧

```yaml
# 同一分支连续推送时，取消上一次还在跑的运行
concurrency:
  group: ${{ github.workflow }}-${{ github.ref }}
  cancel-in-progress: true
```

* 用 `actions/cache@v4` 缓存构建目录，但缓存 key 要带上依赖文件哈希，例如 `${{ hashFiles('**/pom.xml') }}`。
* 慢的步骤拆到后面的 job，先用 `needs` 串起来，让"编译 + 快测"先给出结果。
* 只想在特定路径变更时触发，可以用 `paths` 过滤。

## 常见坑

* 引用的 action 用 `@master` 这种浮动版本，上游一改你的流水线就可能挂，**固定到 `@v4` 或 commit SHA**。
* 默认分支现在叫 `main`，网上很多老教程写的 `master` 直接抄会不触发。
* `run` 默认在仓库根目录执行，子目录项目要写 `working-directory: backend`。
* 一个 job 内的 step 之间文件是保留的（同一台机器），但 job 之间不保留，跨 job 传文件要用 artifact。
* `runs-on` 的 runner 是干净环境，每次都要重新 checkout 和装依赖，别指望状态残留。
* 免费额度：公开仓库一般免费，私有仓库按账户计划给一定分钟数，超出按分钟计费，具体以 GitHub 官网当前价格为准。

## 参考

* GitHub Actions 中文文档：https://docs.github.com/zh/actions
* 持续集成（官方）：https://docs.github.com/zh/actions/get-started/continuous-integration
* Action 市场：https://github.com/marketplace?type=actions
* 阮一峰《GitHub Actions 入门教程》：https://www.ruanyifeng.com/blog/2019/09/getting-started-with-github-actions.html （概念讲得清楚，但示例是 2019 年的，`@master` 和 `master` 分支要按现在的写法改）
