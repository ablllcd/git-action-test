## 学习思路

不要从 YAML 语法入手，从"它替你消除了什么痛苦"入手。这样面试时讲出来是有逻辑的，而不是背配置项。

> 配套阅读：[GitHub Actions 笔记](github-actions.md)（那份讲具体语法，这份讲流程设计）

## 一、CI/CD 到底在解决什么问题

先看没有 CI/CD 的世界，一家小公司、3 个后端：

1. 张三写完了功能，本地 `mvn test` 通过，push 到 `dev` 分支。
2. 李四也在改同一个模块，两人各自"本地能跑"。
3. 周三要发版，谁来合并？合并后谁跑一遍全量测试？——谁都怕，于是拖到周四。
4. 周四合并，冲突一堆，手动解决，谁也不知道解决对没对。
5. 打包：某人本地 `mvn package`，把 jar 用微信 / SFTP 传给运维。
6. 运维部署到测试环境，启动，报错——"我本地是好的啊"（JDK 版本、配置、依赖差异）。
7. 发版当天通宵，回滚靠"把上一个 jar 再传回去"。

CI/CD 就是把这 7 步全部变成**机器在每次提交时自动执行、结果可复现、失败立刻通知**。

所以它的本质不是"自动化脚本"，而是三件事：

| 它消灭的东西 | 靠什么机制 |
| --- | --- |
| "我本地能跑" | 每次提交在**干净、统一的机器**上重跑一遍 |
| "不知道什么时候坏的" | 每次提交都验证，问题定位到**单个 commit** |
| "发版靠人肉、靠通宵" | 把打包、部署也写成流水线，**可重复执行** |

一句话定义（面试可以直接说）：

> **CI/CD 是把"从提交代码到交付给用户"的全过程自动化、标准化，让每次变更都以小步、可验证、可回滚的方式进入生产。**

## 二、先把 CI 和 CD 拆开

这是最容易含糊的地方。CI 和 CD 不是一个东西。

### CI（Continuous Integration，持续集成）

开发者频繁（每天多次）把代码合回主干，每次合并都自动触发：编译 → 静态检查 → 单元测试 → 打包。目的是**尽早发现集成问题**。

### CD 有两个含义

这是高频面试点：

* **Continuous Delivery（持续交付）**：每次通过流水线的代码都**自动构建出可发布版本**，但"发到生产"需要人点一下确认。生产发布是**一键**的，但不自动。
* **Continuous Deployment（持续部署）**：连最后那一下也不用点，通过所有测试就**自动上生产**。

关系可以这样记：

```
CI ──────────────► 持续交付 ──► 持续部署
(每次提交都验证)   (随时可发布，    (自动发布，
                    发布需人确认)    不需人确认)
```

大多数公司停在前两档：**CI 做得很扎实，持续交付做到"一键发布"，但生产发布永远留一个人为闸门**。这不是技术不行，是风险控制——所以面试时你说"我们做到持续交付，生产发布保留人工审批"，比吹"我们全自动"更可信。

### CI 与 CD 的衔接点

一个常见的困惑：合到 main 触发"编译 → 测试 → 打包"，这整段属于 CI 还是 CD？

答案：**整段都是 CI**，打包只是 CI 的产出，不是交付动作。

**为什么打包属于 CI**：CI 的经典定义（Martin Fowler）是"每次集成都由一次自动化构建（包含测试）来验证"。构建本身就是验证手段——能编译、测试过、打得出包，证明集成后依赖和配置是自洽的。所以打包在 CI 里是**证据**，不是**成果**。

**为什么打包不是交付**，用三问判断：

| 提问 | 打完包之后 |
| --- | --- |
| 产物进入运行环境了吗？ | 否，只是躺在 artifact 存储 / 镜像仓库里 |
| 有人或服务能观察到行为变化吗？ | 否 |
| 能回滚到上一个运行版本吗？ | 否，根本还没有运行版本 |

三个都回答"否"→ 还在 CI。类比：打包是**把菜做好、装盒封口**，部署是**送到客人桌上**。

**衔接契约**：artifact 是 CI 交给 CD 的不可变产物，"构建一次、部署多次"就是靠这个契约保证"你测的就是你发的"。具体分工：

| 动作 | 属于 |
| --- | --- |
| 编译、单测、静态检查 | CI |
| 打 jar / 构建镜像 | CI（产出可交付单元） |
| 推镜像到 registry | CI 的尾部（入库，不是上线） |
| 部署到 dev / 预发 | **CD 的起点** |
| 一键发生产（带审批） | 持续交付 |
| 自动发生产 | 持续部署 |

**一个例外**：如果产品本身是被发布的库（npm / PyPI / Maven 中央仓库），`publish` 到 registry 的那一刻消费者就在用了，**这一步就是交付**。所以边界不看"有没有产出文件"，而看"谁是用户、哪里是运行环境"：交付应用要部署到环境，交付库发布即完成。

一个实践补充：CI 不该只在 merge 之后跑。PR 阶段就该跑，提前拦住"会不会弄坏 main"；merge 后那次是兜底。实现上建议把 `ci.yml`（编译 / 测试 / 打包）和 `deploy.yml`（按环境部署）分成两个 workflow，比塞在一个文件里更清晰。

## 三、一条流水线的骨架（心智模型）

不管 GitHub Actions、GitLab CI 还是 Jenkins，抽象出来都是这五段。**记住这张图，任何平台的配置你都能对上号**：

```
① 触发 Trigger      push / PR / tag / 定时 / 手动
        │
② 准备 Prepare      拉代码 → 装运行时 → 恢复缓存（依赖）
        │
③ 验证 Verify       静态检查(lint) → 编译 → 单元测试 →（可选）集成测试
        │
④ 产出 Package      打包 jar / 镜像 image / 前端 dist，上传为 artifact
        │
⑤ 交付 Deploy       dev 环境 → 预发 → 生产（逐级，带审批）
```

配套的三个横切关注点，**面试官很爱问**：

* **缓存（cache）**：依赖（`~/.m2`、`node_modules`）不必每次重下。key 要跟着依赖文件哈希走（实现细节见下）。
* **制品（artifact）**：一次构建、多处部署。**同一个 jar / 镜像从测试环境一路走到生产，不要每个环境重新构建**——这是"构建一次，部署多次"原则，能保证你测的就是你发的。
* **密钥（secret）**：密码、token 绝不能进代码仓库，放平台的 Secrets 里，运行时注入。

### 缓存（cache）在 GitHub 里怎么实现

一句话：**把目录打包、传到 GitHub 的缓存服务，下次按 key 找回来**，本质是一个带前缀匹配、按分支隔离的键值存储。

手写用 `actions/cache@v4`：

```yaml
      - uses: actions/cache@v4
        with:
          path: ~/.m2/repository
          key: m2-${{ hashFiles('**/pom.xml') }}
          restore-keys: |
            m2-
```

* `key` 精确匹配：命中就把归档解压回 `path`。
* `restore-keys` 前缀匹配：精确没中时，退而取最近的一份前缀命中，算"部分命中"。
* **保存看 Post**：解压发生在 job 开头，保存发生在 job 结束时的 post 步骤——所以这轮到底存了什么，要到运行末尾才看得出来。
* **按 ref 隔离**：当前分支、PR 的 base 分支、默认分支的缓存可以恢复；PR 里新建的缓存只归这个 PR 用。所以同一份依赖在 PR 和 main 上会各存一份（实测见第五章）。
* **有寿命**：仓库总量上限 10GB，7 天没被访问会自动清除，超量按 LRU 淘汰；归档格式的版本一变，也会整体不命中。

`setup-java` 的 `cache: maven` 就是这套机制的预设封装：key 用 `setup-java-<平台>-maven-<pom.xml 哈希>`，path 是 `~/.m2/repository`，保存同样走 post。

### 制品（artifact）在 GitHub 里怎么实现

一句话：runner 用完即弃，artifact 是把产物**上传到 GitHub、按某一次 run 保存**，运行结束后仍然能下载。

```yaml
      - uses: actions/upload-artifact@v4
        with:
          name: app-jar
          path: target/*.jar
          retention-days: 7
```

* `name` 是下载时的文件名；**同一次运行内必须唯一**（重复会直接报错），不同运行之间互不覆盖。
* `path` 支持通配符，上传时打包成一个 zip，下载拿到的也是 zip。
* 默认保留 90 天，`retention-days` 可以缩短；过期后不可下载。
* 归属单次 run：页面手点、`actions/download-artifact@v4`（同一 workflow 的后续 job）、REST API 加 token（跨 workflow 只能用这条）。
* 命中不到文件时默认只警告，run 仍是绿的；产物流水线建议加 `if-no-files-found: error`。

它的作用是**把"这一次构建的字节"固定下来**：部署 job 下载它，而不是重新 `mvn package`。"构建一次、部署多次"就靠它——测试过的 jar 和发出去的 jar 是同一个文件，而不是"重新构建、理论上一样"的另一个。

### cache 与 artifact 的区别

| | cache | artifact |
| --- | --- | --- |
| 存什么 | 下载来的**依赖**（`~/.m2`、`node_modules`） | 构建出来的**产物**（jar、dist、镜像 tar） |
| 何时写入 | job 末尾的 post 步骤 | 你写的 upload step 当场执行 |
| 作用域 | 按 ref 隔离，跨运行复用 | 绑定单次 run，不跨运行 |
| 目的 | 加速 | 交付 / 留证 |
| 丢了会怎样 | 慢一点，结果不变 | 这次运行就没有可交付物 |

一句话：**cache 加速下一次，artifact 记住这一次。** 所以实践中缓存只放依赖，产物一律走 artifact——缓存可以丢，制品不能错。

## 四、PR 与 merge：合并流程中的 CI

### 一句话区分

**merge 是一个 git 动作**（把 B 分支的内容写进 A 分支），**PR 是一个平台流程**（"我请求把 B 合进 A"的申请单，附带评审区和自动检查闸门）。PR 的结尾通常就是一次 merge——但 merge 不一定需要 PR。

`git` 里没有 "pull request" 这个命令，`git merge` 一样能合并，只是没人评审、没人拦你、没有记录。GitLab 叫它 **Merge Request（MR）**，其实更准确：你是在请求对方 merge。GitHub 叫 Pull Request 是历史包袱（早期维护者用 `git pull` 来取你的分支），两者是同一个东西。

### 代码是怎么流动的

```
commit   本地存档              git 命令
push     推到远程分支           git push
PR       申请把分支合进 main    平台（GitHub/GitLab）的概念
merge    真正写进 main          git merge 或平台按钮
```

PR 只是夹在"推上去"和"合进去"之间的一段有闸门的流程。

### merge 与 PR 对照

| | merge | PR |
| --- | --- | --- |
| 本质 | git 的合并操作 | 平台上的合并申请流程 |
| 存在哪里 | git 仓库（提交历史里） | 平台的数据库里 |
| 谁执行 | 任何人本地都能做 | CI 通过 + 评审通过后，由平台按钮执行 |
| 能带评审 | 不能 | 能（评论、按行评论、approve） |
| 能带自动检查 | 不能 | 能（PR 上跑 CI，失败就禁止合并） |
| 能留讨论记录 | 不能 | 能（为什么这么改、谁批的） |
| 能否阻止合并 | 不能 | 能（分支保护规则） |

一句话：**merge 是结果，PR 是过程。**

平台执行合并时还有三种落法：**merge commit**（保留分支结构）、**squash**（整个 PR 压成一个提交）、**rebase**（逐个提交重放到 main 上）。squash 让 main 历史干净、按 PR 粒度回滚，但丢失提交粒度。


### PR 上的 CI 和 merge 后的 CI 是两次

不是二选一，是分工：

| | PR 上的 CI | merge 后的 CI |
| --- | --- | --- |
| 时机 | 合并**之前** | 合并**之后** |
| 目的 | 提前拦住"会不会弄坏 main" | 兜底 + 产出可发布 artifact |
| 跑在什么上 | GitHub 的 `pull_request` 事件在**模拟合并后的结果**（`refs/pull/N/merge`）上跑，不是你分支的原始状态 | main 的最新提交 |

第二行是很多人忽略的点：GitHub 跑 PR 的 CI 时，会先造一个"base 分支 + 你的分支"的合成提交再跑，等于**预演了合并后的 main**。所以两个分支各自绿、合起来语义冲突，也能被发现。

> 安全提示：`pull_request_target` 跑在 base 分支上下文，能拿到 secrets，但**不要在它里面 checkout 并执行 PR 的代码**，否则等于把 secrets 交给外部 PR。

### 多团队实践上的建议

* 反对"每个团队拉一条长期 feature 分支"。正确姿势是**主干开发 + 短分支 + 强制 PR + 必需状态检查**（required status checks），让 main 永远处于绿的状态。
* **分支保护规则比 PR 本身更重要**：main 一红，所有团队都停摆。
* 高流量的仓库可以上 **merge queue**（GitHub Merge Queue / GitLab Merge Trains）：多个 PR 排队，逐个在最新 main 上验证后依次合并，避免"各自绿、合起来红"的连环失败。

## 五、ci-demo：一个能跑的最小 CI（本项目实测）

把第三节的骨架落成真东西：一个 Maven + JUnit 5 的小工程，配一条 `ci.yml`。下面的代码都已在 `ablllcd/git-action-test` 上跑绿。

### 工程结构

```text
git-action-test/
├── .github/workflows/ci.yml      # 流水线本体
├── pom.xml                       # JDK 21 + JUnit 5，插件版本全部钉死
├── .gitattributes                # * text=auto eol=lf，统一 LF
└── src/
    ├── main/java/com/example/Calculator.java
    └── test/java/com/example/CalculatorTest.java
```

### 流水线

`ci.yml` 的五个 step 对应骨架的 ① 触发 → ② 准备 → ③ 验证 → ④ 产出（⑤ 部署属于后文 CD 的部分，还没写）：

```yaml
name: CI

on:
  push:
    branches: [main]
  pull_request:
    branches: [main]

permissions:
  contents: read

concurrency:
  group: ${{ github.workflow }}-${{ github.ref }}
  cancel-in-progress: true

jobs:
  build:
    runs-on: ubuntu-latest
    timeout-minutes: 10

    steps:
      - name: 拉取代码
        uses: actions/checkout@v4

      - name: 安装 JDK 21 并缓存 Maven 依赖
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: "21"
          cache: maven

      - name: 编译 + 单元测试 + 打包
        run: mvn -B -ntp verify

      - name: 上传 jar
        uses: actions/upload-artifact@v4
        with:
          name: calculator-jar
          path: target/*.jar
          retention-days: 7
```

每行配置的用意：

| 配置 | 为什么这么写 |
| --- | --- |
| `push` + `pull_request` 都监听 main | PR 上提前拦，merge 后兜底并出包 |
| `permissions: contents: read` | 最小权限：CI 只读代码，不需要写仓库 |
| `concurrency` + `cancel-in-progress` | 同一分支连着推，只保留最后一次运行 |
| `cache: maven` | key 跟 `pom.xml` 哈希走；缓存在 job 末尾的 post 步骤保存 |
| `upload-artifact` | 产物是 CI 的证据，也是 CD 的输入 |

### 被测工程

`pom.xml`：JDK 21、JUnit 5，**生命周期插件版本全部写死**（不依赖浮动版本，构建可复现）：

```xml
<properties>
  <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
  <maven.compiler.release>21</maven.compiler.release>
  <junit.version>6.0.1</junit.version>
</properties>

<dependencies>
  <dependency>
    <groupId>org.junit.jupiter</groupId>
    <artifactId>junit-jupiter</artifactId>
    <version>${junit.version}</version>
    <scope>test</scope>
  </dependency>
</dependencies>
```

`Calculator.java` 提供 4 个方法，给"编译 + 测试 + 打包"当载体：

```java
package com.example;

public class Calculator {

    public int add(int a, int b) {
        return a + b;
    }

    public int subtract(int a, int b) {
        return a - b;
    }

    public int multiply(int a, int b) {
        return a * b;
    }

    public int divide(int a, int b) {
        if (b == 0) {
            throw new IllegalArgumentException("division by zero");
        }
        return a / b;
    }
}
```

`CalculatorTest.java` 有 4 个用例，其中一个专门测异常分支：

```java
package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CalculatorTest {

    private final Calculator calculator = new Calculator();

    @Test
    @DisplayName("1 + 2 = 3")
    void addsTwoNumbers() {
        assertEquals(3, calculator.add(1, 2));
    }

    @Test
    @DisplayName("7 - 10 = -3，允许负数结果")
    void subtractsTwoNumbers() {
        assertEquals(-3, calculator.subtract(7, 10));
    }

    @Test
    @DisplayName("6 * 7 = 42")
    void multipliesTwoNumbers() {
        assertEquals(42, calculator.multiply(6, 7));
    }

    @Test
    @DisplayName("除以零抛 IllegalArgumentException")
    void divisionByZeroThrows() {
        assertThrows(IllegalArgumentException.class, () -> calculator.divide(1, 0));
    }
}
```

### 实测：一次改动，两次运行

| | PR 上的 CI | merge 后的 CI |
| --- | --- | --- |
| 事件 | `pull_request` | `push` |
| 实际跑在 | `refs/pull/3/merge`（合并预演） | `refs/heads/main`（`b3d2cd3`，merge commit） |
| 耗时 | 19s | 24s |
| 结果 | success | success |
| 产物 | `calculator-jar` 2.2KB | 同左 |

时间线：PR 在 `09:36:57` 创建，CI 在 `09:37:02` 触发，`09:37:51` 合并——**机器在合并前 49 秒就验过了**。

### 四个结论

1. **PR 上的 CI 跑在合并预演上**。`ci.yml` 是这个 PR 里才新增的文件，却立刻跑起来了：`pull_request` 加载的是 `refs/pull/N/merge`，那份提交里已经有它。而 `push` 到 `feature/ci-pipeline` 不会触发，因为 `push` 只监听 main。
2. **打包仍然是 CI**。jar 上传成 artifact，没进任何运行环境；按第二节的"三问"（产物进环境了吗 / 有人观察到行为变化吗 / 能回滚吗）三问三否，还在 CI。
3. **缓存按 ref 隔离**。缓存列表里有两份 key 完全相同（`setup-java-Linux-x64-maven-<pom.xml 哈希>`），ref 分别是 `refs/pull/3/merge` 和 `refs/heads/main`：PR 那份只归这个 PR 用，merge 后那轮没复用它，自己重新下载又存了一份。反向也验证了：后来的修复 PR 跑绿后，缓存总数仍是 2 份、没有新增 `refs/pull/5/merge`，说明它命中了 main 的缓存——**PR 可以复用 base 分支的缓存**。
4. **收尾在 Post 步骤**。运行日志末尾的 `Post 安装 JDK 21 并缓存 Maven 依赖` 就是存缓存，`Post 拉取代码` 是擦掉 `GITHUB_TOKEN`。所以判断缓存是否命中，要在 setup-java 主步骤里找 `Cache restored`，保存发生在最后。

### 红灯是怎么判定的：只看退出码

CI 不认识"测试"这个概念，它只认一条命令的**退出码**：0 算成功，非 0 算失败。整条链是这样：

```text
JUnit 断言失败 → Surefire 记录失败 → Maven BUILD FAILURE，退出码 1
→ runner 把该 step 标成 failure → job 结论 failure
→ check run「build」= failure → ruleset 挡住合并
```

日志里能逐行对上：

```text
[INFO] Compiling 1 source file with javac ...              ← 编译是成功的
[ERROR] CalculatorTest.subtractsTwoNumbers:23 expected: <3> but was: <-3>
[ERROR] Tests run: 4, Failures: 1, Errors: 0, Skipped: 0
[INFO] BUILD FAILURE
[ERROR] Failed to execute goal ...:maven-surefire-plugin:3.5.4:test ... There are test failures.
```

`BUILD FAILURE` 后面点名的是 surefire，不是 compiler —— 说明红在测试，不是编译。两种失败都返回 1，但日志特征不同：

| | 编译失败 | 测试失败 |
| --- | --- | --- |
| 关键词 | `COMPILATION ERROR`、`cannot find symbol` | `Tests run: ..., Failures: ...` |
| 测试跑了吗 | 没跑 | 跑了 |
| 报错的 goal | `maven-compiler-plugin` | `maven-surefire-plugin` |

失败之后，后面的 step 一律 skipped：step 默认带隐式条件 `if: success()`，所以那次运行里 `上传 jar` 是灰的，jar 根本没生成。

三个延伸：

* **退出码会被"洗白"**：`continue-on-error: true`，或命令后面加 `|| true`，这一步红了 job 也不会红。慎用，只适合不阻塞的检查。
* **check 绑定在 commit 上**：红记录在具体某个 commit 上，推新提交会重新跑一次 `build` 并覆盖结论，红灯随之翻绿。
* **step 粒度的取舍**：编译、测试、打包合成一个 `mvn verify`，只会得到一个红步骤；拆成三个 step 才能一眼看出红在哪一环。

### 两个坑

* **删 workflow 要在 PR 里删**：删掉旧的 `demo.yml` 后，这个 PR 和之后的运行都不再出现 "GitHub Actions Demo"——`pull_request` 读的是合并预演，那里已经没有它了。
* **`.gitattributes` 写 `* text=auto eol=lf`**：Windows 上 checkout 出来是 CRLF，带进 Ubuntu runner 跑脚本会报 `bad interpreter: /usr/bin/env: 'bash\r'`。

## 补充知识：`mvn -B -ntp verify` 到底跑了什么

### `mvn` 后面是阶段，不是命令

Maven 的构建是一条固定顺序的生命周期，`verify` 是其中一个阶段。`mvn verify` 的含义是"从第一个阶段一路跑到 verify 为止"，**不是只执行 verify**。顺序（省略少数中间阶段）：

```text
validate → compile → test-compile → test → package → verify → install → deploy
```

`verify` 夹在 `package`（出 jar）和 `install`（装进本地仓库）之间，定位是**验收已经打出来的包**：集成测试（failsafe）、代码质量检查这类"需要拿产物跑"的验证，默认挂在这一阶段。

### 同一个工程，换命令的差别

| 命令 | 做到哪一步 | 结果 |
| --- | --- | --- |
| `mvn test` | test | 编译 + 单元测试，**不出 jar** |
| `mvn package` | package | 编译 + 单测 + 打 jar |
| `mvn verify` | verify | 再加集成测试 / 质量检查 |
| `mvn install` | install | 再把 jar 装进本地 `~/.m2` |
| `mvn deploy` | deploy | 再推到远程仓库（发布给别人用） |

CI 的 build job 选 `verify`：单测跑了、包打了、验收也过了，但不会写本地仓库，更不会误发布。`install` / `deploy` 属于仓库/发布动作，不属于 build。

### 在本项目里它实际执行了什么

这个工程没配集成测试，所以 `verify` 阶段本身是空的，真正执行的是 package 及之前的插件绑定，构建日志能逐行对上：

```text
resources:resources  → compiler:compile → resources:testResources
→ compiler:testCompile → surefire:test（4 个用例）→ jar:jar（出 jar）
→ verify（无插件绑定，直接跳过）
```

所以当前配置下它和 `mvn package` 的结果几乎一样。写 `verify` 是为将来留钩子：以后加了 failsafe 集成测试或 checkstyle，它们默认绑在 verify 上，CI 文件不用改一行。

### 两个参数

* `-B`（batch mode）：关掉彩色和进度条，日志变成纯文本。
* `-ntp`（no-transfer-progress）：关掉依赖下载的进度行。

两个都不影响构建结果，只是让日志适合机器读。

### 一个坑：本地复现要用 clean

CI 的 runner 每次都是新机器，没有 `target/`，所以不需要 clean；本地反复跑会有残留（删掉的类还留在 `target/classes` 里），想复现 CI 就用 `mvn clean verify`。
