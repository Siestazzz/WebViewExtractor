# WebViewExtractor 使用说明

## 构建与环境

已验证使用 JDK 21。配置安装了平台包的 Android SDK，以便读取平台继承关系。本地平台 android.jar 仅读取类型关系；APK 自带的 AndroidX 或第三方 SDK 方法体仍可能参与调用追踪。APK 无须预先反编译。

```sh
./gradlew capabilitySelfTest compactReportTest shadowJar
export ANDROID_HOME="/你的路径/Android/Sdk"
```

首次构建可能需要下载 Gradle 和依赖。缓存齐全时可加 `--offline`。
产物：`build/libs/webview_extractor-1.0-SNAPSHOT-all.jar`。

## 分析单个 APK

```sh
java -Xmx16g -XX:ActiveProcessorCount=8 \
  -jar build/libs/webview_extractor-1.0-SNAPSHOT-all.jar \
  --apkpath "/你的路径/app.apk" \
  --out "output/app" \
  --target-seconds 300 \
  --hard-seconds 600
```

| 参数 | 含义 |
|---|---|
| `--analysis-workers` | 分析线程数 1～8，默认不超过可用处理器数和 8；各 Activity 的状态独立 |
| `--apkpath` | 必填，一次一个 APK |
| `--out` | 输出目录；省略时使用 `output/` 下按 APK 文件名生成的目录 |
| `--target-seconds` | 目标时间，默认 300；用于初扫预算分配，不保证届时分析完整 |
| `--hard-seconds` | 总硬时限，默认 600；内部会预留监督和收尾时间 |

目标时间必须不大于硬时限。每个 APK 使用独立输出目录；重复使用会覆盖旧报告。
`-Xmx16g` 限制 JVM 堆；`ActiveProcessorCount=8` 设置 JVM 处理器计数，不绑定 CPU。
在 Linux 上需要固定八个逻辑 CPU 时，可在 `java` 前加 `taskset -c 0-7`，并按环境实际允许的 CPU 编号调整。

默认先让各 Activity 获得初扫，再轮流深入；现场保存在同一进程的内存中。报告文件不支持进程退出后的续跑。

## 输出与统计

- `capabilities.counts.json`：Activity → WebView 数量版，仅保留类签名、各层统计及覆盖元数据，不含具体函数。
- `capabilities.compact.json` 使用 v7。每个 Activity 内按 WebView 完整类名合并，`unknown` 单独成组。`bridges` 列出类名，`methods` 仅保存全报告的 Bridge 方法并集。具体绑定请查 `capabilities.json`。
- `callbacks` 的键为实际实现类，值为该组引用的回调集合编号。例如 `"Ldemo/Client;":[0,2]` 表示只读取 `callback_methods["Ldemo/Client;"]` 的第 0 和第 2 项。每项是完整签名数组，继承方法保留声明类。空数组表示仅识别到实现类。编号只在本报告和该实现类内有效。统计仍按组内去重后的签名和未解析类计数。
- `capabilities.json`：完整事实、注册名、实现、成员、对象来源、证据、候选状态、未归属入口、覆盖和诊断。

能力版和数量版的 Activity、WebView 列表均按 Bridge 数降序、回调数降序、Settings 数降序排序；三项相同按签名升序。同签名同数量的对象保持输入顺序。

每层 `counts` 按合并后的组统计。Bridge 与回调按组内完整签名去重，缺少方法时以类名回退。Settings 按签名与参数去重。上层汇总各组，候选也计入。`original_counts` 保留合并前统计，`merged_count` 是该类合并的原始条目数。全局索引的长度不能用来推算某一组的方法数。

Settings 每项为一行字符串，例如 `"Lexample/Settings;->setFlag(Z)V = [true]"`。按第一个 ` = ` 拆开，右边是 JSON 参数数组。布尔值保留布尔类型，其他常量保留字符串表示，`null` 表示未解析，分支候选值保留为 `alternatives`。

## 怎样判断是否分析完整

初扫对象是 Manifest 声明的全部 Activity，不只是输出的 WebView 宿主。输出宿主列表与覆盖列表的含义不同。

| 字段/状态 | 含义 |
|---|---|
| `initial_pass_activities` | 已获得初扫机会的 Activity 数 |
| `processed_activities` | 已结束本轮宿主分析的数量，包含内部上限终止 |
| `traversal_finished_activities` | 工作队列完成且没有宿主上下文上限终止的数量 |
| `budget_exhausted_activities` | 因内部宿主上限终止的数量 |
| `pending_activities` | 尚未结束、仍待深入的数量 |
| `not_started_activities` | 尚未开始的数量 |
| `activity_coverage` | 完整报告中的逐 Activity 状态、阶段、上下文计数和耗时 |

`deadline_interrupted` 表示截止时未完成；`finished_with_limits` 表示调度队列结束但有宿主限额或待复核事实。遍历结束仍可能存在其他解析限制。

**退出码 0 不代表质量通过，也不保证全部 Activity 分析完。** 内部预算耗尽可以正常返回，并留下 `partial` 报告。监督进程强制超时或 worker 失败返回 2，尽量保留最后一个有效快照；输入错误可能直接报错，不能保证产生报告。三个报告文件分别原子更新，不是跨文件事务。

检查 `status`、覆盖字段、`diagnostics`、`index_diagnostics`、`manifest_diagnostics`、`unattributed` 和宿主 `limitations`。空结果不证明没有 WebView 或能力。

## 多 APK 并行

JAR 本身一次接受一个 APK；`scripts/run_parallel.py` 启动多个独立进程。脚本需要 Linux、Python 3、`taskset`、GNU `time` 和 `timeout`，每个 APK 分配不重叠的八个逻辑 CPU、16 GiB 最大堆。六个 APK 要求至少 48 个可用逻辑 CPU，并需足够内存。

创建样本清单，例如 `samples.local.json`（`package` 填实际包名，`local` 为绝对路径或相对项目根目录的路径）：

```json
[
  {"package": "com.example.one", "local": "/路径/one.apk"},
  {"package": "com.example.two", "local": "/路径/two.apk"}
]
```

```sh
python3 scripts/run_parallel.py \
  --samples samples.local.json \
  --jar build/libs/webview_extractor-1.0-SNAPSHOT-all.jar \
  --out test/runs/my-batch
```

每个包名单独输出三个报告、运行日志和资源记录；批次目录保存 `summary.json` 和 `environment.json`。脚本默认目标 300 秒、内部监督时限 595 秒、外部 600 秒；可通过 `--target-seconds`、`--hard-seconds`、`--watchdog-seconds` 分别调整，要求目标不大于内部时限，内部时限小于外部时限。外部 watchdog 另有 2 秒强制结束宽限，因此必须以实际墙钟时间判断是否达标。输出目录必须为空，避免混用历史报告。资源不足时可在 shell 循环中串行调用单 APK 命令。

仓库已有十个样本的来源清单 `docs/validation/generic-ten-samples.json`，但不附带 APK。克隆仓库后需自行准备文件并调整清单路径。并行测量不等同于隔离的串行性能验收。

## 旧版入口

```sh
java -jar build/libs/webview_extractor-1.0-SNAPSHOT-all.jar \
  --legacy --apkpath app.apk --pathcount 20
```

旧版输出在 `output/` 下，包括 `*_webview_container_classes.json`、`*_webview_outer_paths.json`、`*_webview_outermost_classes.json` 和 `*_webview_activity_risk_scores.json`。`--pathcount` 仅用于旧版路径枚举，默认 20。新入口的 `--out` 和时间监督机制不适用于旧版入口；测试旧版需要额外的外部 timeout。

当前设计见 [CORE_IDEA.md](CORE_IDEA.md)，最新效果和限制见 [验证索引](docs/validation/README.md)。
