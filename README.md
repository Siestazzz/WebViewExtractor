# WebViewExtractor

当前进行十 App 的 **180 秒性能优化**：优先使用 metadata 指定补丁样本，保留全 APK 分析范围。已记录[三分钟基线与回退](docs/validation/metadata-180/BASELINE_RESULTS.md)、[第一轮等价优化结果](docs/validation/metadata-180/CONTRACT_CACHE_RESULTS.md)和[最新层次图优化结果](docs/validation/metadata-180/HIERARCHY_RESULTS.md)。metadata 专项覆盖仍待核验，尚未达标；旧 v20 的 300/600 秒成绩作为历史对照。


从 Android APK 提取 Activity → WebView → Bridge、Settings、Client/回调能力画像。默认实现使用 DEX 索引、按需方法摘要和对象绑定；先给全部 Activity 初扫机会，再恢复现场轮流深入分析。

## 开始使用

已验证环境为 JDK 21、Android SDK 和 Python 3（批处理/核验脚本）。APK 不需要预先反编译。

```sh
./gradlew capabilitySelfTest compactReportTest shadowJar
export ANDROID_HOME="/你的路径/Android/Sdk"
java -Xmx16g -XX:ActiveProcessorCount=8 \
  -jar build/libs/webview_extractor-1.0-SNAPSHOT-all.jar \
  --apkpath "/你的路径/app.apk" --out output/app \
  --target-seconds 300 --hard-seconds 600
```

查看 `output/app/capabilities.compact.json`：格式化的三层列表，保留 Settings 参数和统计。只看数量可打开同目录 `capabilities.counts.json`。两份精简报告按 Bridge/回调/设置数量依次降序排列。完整证据、注册名、候选状态、覆盖与诊断在同目录的 `capabilities.json`。

首次构建需要获取 Gradle/依赖；缓存齐全时可加 `--offline`。`ActiveProcessorCount` 不等于 CPU 绑定；固定 CPU 测量需使用 Linux `taskset` 或项目测试脚本。

私有 QNRouter 签名适配已移除；标准 Client 回调按公开 SDK 家族及完整签名识别，见 [通用规则调整](docs/validation/GENERIC_RULES_V1.md)。

## 使用 Soot 和 Jimple

在上面的 Java 命令前加 `WEBVIEW_FLOW=jimple`。每个 APK 使用独立 JVM，建索引时并行加载 Soot 类信息。Android SDK 路径沿用项目配置。使用 `./gradlew jimpleFlowTest` 可执行带真实 DEX 的回归测试，未配置 SDK 时 Gradle 会跳过该任务。

| WEBVIEW_FLOW | 方法分析 |
|---|---|
| `dex`（默认） | 使用 DEX 分析，作为兼容基线 |
| `jimple` | 按需构造 Jimple 方法体，直线方法可直接使用，复杂基础摘要与 DEX 对照 |
| `jimple-verify` | 直线方法和上下文细化也执行 DEX 对照 |
| `jimple-fast` | 转换前跳过需要双算的复杂方法，仍使用 Soot 解析跨方法调用 |

`JimpleSolver` 用 Soot 的前向数据流分析求解条件边、switch、循环和异常处理路径。异常边传递语句执行前的状态。摘要保留 DEX 调用点偏移和分派方式。基础摘要与分支探针均通过对照后，按 Soot 方法缓存控制流图和调用点映射。每个 APK 最多保留 150000 条 Jimple 语句，单个可复用方法最多 500 条。纯参数或常量条件允许直接细化。出现新条件、字段依赖或不支持的转换时使用 DEX 校验或回退。

`JimpleCalls` 解析具体接收者的虚调用、形参与实参绑定、返回值和字段写入。符号值用 Soot 流集合合并，继续沿用原有的对象标识和 12 个候选值上限。方法模板由同一 APK 的各个 Activity 共享，每次求解独立维护局部变量。堆、数组、容器和组件状态按宿主隔离。DEX 仍负责索引、调用点映射、部分框架语义和兼容回退。

`capabilities.json` 的 `metrics.jimple` 记录以下指标。

- `accepted` 为采用的基础摘要数，`direct` 为其中免 DEX 对照的数量。`solved` 包含求解后未通过对照的复杂方法。
- `plans` 为保留的模板数，`refined` 为采用的细化摘要数，`directContexts` 为其中直接实例化的数量。`contextFallback` 记录细化回退。
- `virtualTargets` 和 `virtualFallback` 统计首次解析的虚调用目标和回退次数。`returnFlows` 统计跨方法返回传播次数。
- `skipped`、`unresolved`、`unsupported`、`different` 和 `errors` 分别统计快速模式跳过、声明缺失、不支持或超预算、对照不一致和转换异常。

调度器保留每个宿主的上下文上限。深度分析默认每轮最多 100 个上下文或 50 毫秒，首阶段已产生事实或有优先任务时放宽到 150 个上下文或 75 毫秒。单个上下文执行期间不会被时间片打断。中间报告根据已观察到的导出耗时每隔约 10 到 30 秒保存一次，临近最终导出时跳过重复快照。

这些指标不能证明召回率或对象绑定准确性。限时报告需结合 `status`、各类能力的命中数和逐条差异解读。

## 当前状态

当前实现基于 v21 开发快照，新增通用索引性能优化；规则不读取 metadata，不硬编码样本 Activity。旧核验集继续用于召回回归。启动 Map 证明信息传递和实验性返回字段写入仍沿用；后者的前向分支合流正确性尚待验证。完整原理及新增优化见[技术文档](docs/TECHNICAL_DESIGN_CURRENT.md)。

APK、完整反编译文件、构建 JAR 和完整运行报告不在 Git 中。文档里的 `test/runs/...` 是本地实验产物；克隆后需自行构建并提供 APK。

## 文档导航

- [当前版本详细技术文档](docs/TECHNICAL_DESIGN_CURRENT.md)：本次快照的架构、传播、上下文、绑定、规则、调度、输出及验证边界。

- [使用说明](USAGE.md)：单 APK、多个 APK、参数、输出和退出状态。
- [核心设计](CORE_IDEA.md)：当前流程与初版区别。
- [分析原理教程](docs/ANALYSIS_TUTORIAL.md)：对象传播、能力绑定、上下文敏感性、通用规则与私有适配。
- [能力与报告语义](docs/CAPABILITY_ANALYSIS.md)：绑定、覆盖、候选和评估边界。
- [验证资料索引](docs/validation/README.md)：当前结果、历史记录和已知问题。
- [通用规则第四轮结果](docs/validation/GENERIC_V4.md)：十 App 实测、同集事实重放、确认误报修复及回退。
- [通用规则第三轮结果](docs/validation/GENERIC_V3.md)：组件入口收紧及其真实 App 回退。
- [历史两轮调度记录](docs/validation/SCHEDULER_V3.md)：scheduler v3 的六 App 结果和限制。

旧版类关系图入口保留为 `--legacy`，不用于当前能力质量验收。
