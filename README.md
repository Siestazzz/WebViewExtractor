# WebViewExtractor

当前进行十 App 的 **180 秒性能优化**：优先使用 metadata 指定补丁样本，保留全 APK 分析范围。已记录[三分钟基线与回退](docs/validation/metadata-180/BASELINE_RESULTS.md)、[第一轮等价优化结果](docs/validation/metadata-180/CONTRACT_CACHE_RESULTS.md)和[最新层次图优化结果](docs/validation/metadata-180/HIERARCHY_RESULTS.md)。metadata 专项覆盖仍待核验，尚未达标；旧 v20 的 300/600 秒成绩作为历史对照。


从 Android APK 提取 Activity → WebView → Bridge、Settings、Client/回调能力画像。默认实现使用 DEX 索引、按需方法摘要和对象绑定；先给全部 Activity 初扫机会，再恢复现场轮流深入分析。

## 开始使用

已验证环境为 JDK 21、Android SDK 和 Python 3（批处理/核验脚本）。APK 不需要预先反编译。

```sh
export ANDROID_HOME="/你的路径/Android/Sdk"
./gradlew check shadowJar
java -Xmx16g -XX:ActiveProcessorCount=8 \
  -jar build/libs/webview_extractor-1.0-SNAPSHOT-all.jar \
  --apkpath "/你的路径/app.apk" --out output/app \
  --target-seconds 300 --hard-seconds 600
```

查看 `output/app/capabilities.compact.json`：格式化的三层列表，保留 Settings 参数和统计。只看数量可打开同目录 `capabilities.counts.json`。两份精简报告按 Bridge/回调/设置数量依次降序排列。完整证据、注册名、候选状态、覆盖与诊断在同目录的 `capabilities.json`。

首次构建需要获取 Gradle/依赖；缓存齐全时可加 `--offline`。`ActiveProcessorCount` 不等于 CPU 绑定；固定 CPU 测量需使用 Linux `taskset` 或项目测试脚本。

私有 QNRouter 签名适配已移除；标准 Client 回调按公开 SDK 家族及完整签名识别，见 [通用规则调整](docs/validation/GENERIC_RULES_V1.md)。

## 使用 Soot 和 Jimple

分析器只使用 Jimple 求解方法摘要。原有 `WEBVIEW_FLOW` 环境变量已移除，直接运行上面的命令即可。每个 APK 使用独立 JVM，建索引时并行加载 Soot 类信息。使用 Gradle 测试时也需先设置 Android SDK 路径。

DEX 提供声明、结构索引、原始调用位置和分派类型。Soot 4.6 按文件名索引 DEX，遇到不同目录的同名 DEX 时建立临时输入以保留全部条目。分析器不会生成第二份 DEX 摘要。未能解析或超出求解预算的方法标为截断，无法完成上下文细化时沿用同一方法的 Jimple 基础摘要。缺失原始位置的合成调用点使用负偏移。

`JimpleSolver` 求解分支、循环和异常路径，异常边传递语句执行前的状态。`JimpleCalls` 处理虚调用、实参绑定、返回值和字段写入。索引发现和 Activity 分析共享方法摘要，宿主各自维护堆和容器。每个方法最多缓存 16 组条件值，控制流图缓存每个 APK 最多保留 150000 条 Jimple 语句。

`capabilities.json` 的 `metrics.jimple` 记录分析统计。

运行 `./gradlew jimpleFlowTest` 可独立验证摘要缓存。测试使用合成 DEX，检查热缓存命中时求解计数保持不变，随后重建 Soot 场景并逆序计算，逐项比较基础摘要与上下文细化结果。测试也检查超时和声明缺失时的截断标记。

测试类 `SelectiveJimpleBenchmark` 的 `summary_s` 和 `warm_s` 分别测量首次求解和缓存读取时间。它检查重复求解、遗漏和截断。缓存命中只说明复用了对象，真实应用的准确性和耗时仍需单独验收。

- `accepted` 和 `solved` 分别为已生成的基础摘要数和其中使用控制流图的数量。
- `plans`、`reusedPlans`、`refined` 和 `incompleteContexts` 记录模板数、复用次数、细化成功和未完成次数。
- `virtualTargets` 和 `virtualFallback` 区分 Soot 层级解析和声明索引解析，后者只查找调用目标。`returnFlows` 统计跨方法返回传播。
- `syntheticSites`、`unresolved`、`unsupported` 和 `errors` 分别统计合成位置、声明缺失、不支持或超出预算、转换异常。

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
