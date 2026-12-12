# 180 秒评估：样本身份基线

本目录单独保存新评估样本，不覆盖历史 `generic-ten-samples.json` 或旧版本成绩。

## 选择规则

优先采用各 metadata.json 的 `patch_info.patched_apks_sha256` 所指定的基准补丁样本；没有该变体时采用 metadata 指定的原样本。这里的 benchmark patch 与修复漏洞的新版 APK 不是同一概念，不能仅凭目录名 fix/vuln 或文件名判断。携程目录中的 8.92.2 修复版本不替换 metadata 指定的 8.78.0 样本。

`samples.json` 保存来源、本地路径、实际大小、源 APK 与本地副本核对后的 SHA256、metadata SHA256、原样本 SHA256 和变体类型。上游目录仅只读访问。

西瓜改用 metadata 对应的补丁 APK，本地另存 `test/apks/xigua-metadata-patched.apk`；原版不覆盖。旧西瓜事实不能直接按原哈希作为新版已核验事实。其余九个样本身份保持不变。FreeReels 和 Breaking News 仍限定基包范围，不声称覆盖未输入的动态模块。

## 测量约束

180 秒指启动到有效报告落盘的墙钟时间。单纯超时写出报告不等于覆盖达标。样本变更、评分口径变更和算法优化必须分别报告。

性能优化应先定位重复计算、缓存与调度开销；不得通过将 metadata 当作入口白名单或大量跳过宿主来制造提速。历史核验集保留为回归资料，但只有 APK 身份一致或重新验证的事实才能用于直接比较。

样本来源核验与副本准备已完成。首轮性能基线已完成，见 [实测结果](BASELINE_RESULTS.md)。尚未达到新的质量要求。

## 首轮基线复现

```sh
./gradlew capabilitySelfTest compactReportTest shadowJar --offline --console=plain
python3 -m unittest discover -s scripts -p test_run_parallel.py
python3 scripts/run_parallel.py \
  --samples docs/validation/metadata-180/samples.json \
  --jar build/libs/webview_extractor-1.0-SNAPSHOT-all.jar \
  --out test/runs/metadata180-fresh \
  --target-seconds 170 --hard-seconds 175 --watchdog-seconds 178
```

内部目标 170 秒、监督时限 175 秒、外部 watchdog 178 秒加 2 秒 kill 宽限，为总墙钟 180 秒目标预留收尾空间。`within_target` 针对内部目标 170 秒；外部验收必须另按实测 `seconds <= 180` 判断，不能混淆。操作系统调度与 I/O 仍可能导致超时，必须如实计失败。

每个 APK 独占分配八个逻辑 CPU、16 GiB 最大堆，十 APK 并行需要 80 个可用逻辑 CPU 和足够内存。批次环境保存时限和样本清单/JAR 哈希。此次构建能力测试及精简输出测试通过（29 秒），运行脚本两个回归测试通过。生产 Java 代码未修改，未通过限缩 Activity 或能力类别制造速度提升。

固定构建信息见 `baseline-build.json`；本地原始结果位于 `test/runs/metadata180-baseline/`。脚本拒绝非空输出目录，保证本轮不会误读上轮残留报告。并行开发基线不能替代隔离性能复测。

## Metadata 专项核验进度

`metadata-references.jsonl` 从十份已校验 SHA256 的 metadata 提取 134 条方法提及（重复提及保留原 JSON 指针）。它是核验工作清单，不是生产分析器输入，也不是 134 条已确认能力事实。路由、辅助检查、配置初始化、注册入口、桥接成员和回调混在原清单中；没有原始证据不能自动补设置值、注册名或 Activity/WebView 绑定。

生成方式：

```sh
python3 scripts/inventory_metadata.py \
  --samples docs/validation/metadata-180/samples.json \
  --out docs/validation/metadata-180/metadata-references.jsonl
python3 -m unittest discover -s scripts -p test_inventory_metadata.py
```

当前专项覆盖率仍**未核验**。旧源码事实回放作为广度回归检查单独报告，不能代替这项验收。清单不复制漏洞复现过程及业务行为说明，且不把 metadata 的 affected_activity 列表当成已经证明的能力归属。


## 优化迭代导航

- [初始三分钟基线](BASELINE_RESULTS.md)：仅缩短预算导致的召回回退。
- [Fragment 契约预计算](CONTRACT_CACHE_RESULTS.md)：实现、十 App 回放；[独立审查](CONTRACT_CACHE_REVIEW.md)。
- [继承图多源遍历结果](HIERARCHY_RESULTS.md)：`HierarchyReachability` 替换注册容器识别后的逐类逐容器查询；[独立审查](HIERARCHY_REVIEW.md)，结果单独存档，不覆盖前两轮。

三轮均使用同一新样本清单和 170/175/178 秒运行参数。默认单 APK CLI 的 300/600 秒保持兼容；三分钟目标通过上述显式参数测量。框架契约和层次闭包均不读取 metadata，所有未命中事实保留。

## 已有三轮记录的 80% 门槛复核

在保留本地原始报告的工作区运行 `python3 scripts/audit_recorded_metrics.py`。脚本按 APK 哈希关联回放，校验本地原报告、评分器、事实文件的 SHA256，使用整数比较逐项判断含候选命中数是否达到分母的 80%。每轮均有九个可比样本，西瓜缺少同哈希评分。十个样本均保留在批次中。时间列要求进程成功退出、报告包含 Activity 且实测不超过 180 秒，允许 partial。

| 轮次 | 按时产出 | Bridge 达标 | 回调达标 | 设置达标 | 同时满足时间和三类召回 |
|---|---:|---:|---:|---:|---:|
| 初始基线 | 9/10 | 4/9 | 3/9 | 4/9 | 3 |
| Fragment 签名预计算 | 10/10 | 5/9 | 5/9 | 5/9 | 4 |
| 继承图遍历 | 10/10 | 5/9 | 5/9 | 5/9 | 4 |

末轮符合上述四项的有央视频、芒果 TV、Breaking News 和微视。全部报告均为 partial。5,865 个 Activity 完成初扫，4,466 个完成遍历，1,395 个待深入，4 个预算耗尽。该复核只检验历史记录间的一致性和计数门槛，未重跑分析器、复核能力归属、测量误报或验证 metadata 专项覆盖。

三轮共 30 组原始导出已通过一致性复核。脚本将归档结果与批次 summary.json 比对，检查完整报告的样本身份、状态和 Activity 数量，再从精简版的每个 WebView 列表重算各层数量，核对数量版的签名、顺序、元信息和总数。基线的空超时报告也参与一致性检查，仍判为未按时有效产出。该检查不能证明原分析未漏报。
