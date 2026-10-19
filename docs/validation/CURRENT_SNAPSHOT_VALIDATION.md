# 当前开发快照验证（2026-10-19）

本次按用户要求保存并发布当前代码与技术文档，不是十 App 指标验收完成版本。

- 基线：`2b4d20b`（v20）。包含尚在验证的 v21 启动 Map 证明传递及返回字段写入传播。
- 重新执行 `./gradlew capabilitySelfTest compactReportTest shadowJar --offline --console=plain`：PASS，28 秒，6 tasks（2 executed、4 up-to-date）。依赖构建任务复用 Gradle 缓存；这不是一次无缓存构建。
- `python3 -m unittest discover -s scripts -p 'test_*oracle*.py'`：13 项通过。
- v21 冻结事实集十个文件 SHA256 与 manifest 一致，合计 16,735 行。
- 本次没有重跑十 APK，也没有产生新的召回、误报率或性能成绩；最新整轮仍见 `GENERIC_V20.md`。
- 前向分支合流下的返回字段接收对象/写入顺序证明尚未完成；合成测试通过不能解除这一已知风险。
- 本地构建日志位于 `/tmp/webview-current-validation.log`；可复核源码/JAR/日志摘要见 `current-snapshot-build.json`。JAR 和完整 APK 产物不入 Git。

本次提交同时保存此前独立源审产物及其历史修订，包括尚为 partial 的 checkpoint。保留文件不代表将其升级为已完成深审或正式 oracle；具体范围以各文件 verdict、冻结 manifest 和专项说明为准。
