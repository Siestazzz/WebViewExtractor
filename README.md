# WebViewExtractor

最新实测为 [generic v20](docs/validation/GENERIC_V20.md)，严格验收 **0/10**。芒果 TV 空指针已修复，命中恢复到异常前水平；其余九 App 在同一事实集上没有提升。十 App 约 52～592 秒，均为 partial，六个超过 300 秒目标。完整链路、源审、精度、新样本及隔离重复性能仍待验证。以下旧版本说明保留作为历史记录。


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

## 当前状态

当前提交是 v20 基线上的 v21 开发快照，包含启动 Map 证明信息传递和实验性的返回字段写入传播；后者的前向分支合流正确性尚未验证完，尚无本快照的十 App 整轮实测。最新完成实测仍为 v20，严格验收 0/10。完整实现和风险见 [当前技术文档](docs/TECHNICAL_DESIGN_CURRENT.md)，重新构建记录见 [快照验证](docs/validation/CURRENT_SNAPSHOT_VALIDATION.md)。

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
