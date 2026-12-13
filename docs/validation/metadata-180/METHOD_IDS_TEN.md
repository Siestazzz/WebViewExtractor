# 十包三分钟验证

本轮专项 48/70，三类候选召回同时达到 80% 的样本有 5/10。十包都正常退出，报告均为 partial。计时包括子进程和报告写入。未验证精确实例归属和准确率，未达到最终验收条件。

|样本|秒|Bridge|Callback|Settings|专项|峰值 RSS MiB|
|---|---:|---:|---:|---:|---:|---:|
|yangshipin|37.26|17/17 (100.0%)|566/624 (90.7%)|189/229 (82.5%)|11/11|7006|
|fanqiexiaoshuo|168.15|12/12 (100.0%)|16/16 (100.0%)|21/21 (100.0%)|2/4|16919|
|freereels|167.50|92/106 (86.8%)|281/595 (47.2%)|222/390 (56.9%)|1/4|10484|
|mango|160.44|1185/1259 (94.1%)|739/825 (89.6%)|565/608 (92.9%)|3/3|13096|
|breaking-news|168.00|70/70 (100.0%)|94/94 (100.0%)|16/16 (100.0%)|0/2|8284|
|sohuvideo|168.19|425/703 (60.5%)|1123/1724 (65.1%)|337/501 (67.3%)|3/4|12056|
|xigua|167.36|30/65 (46.2%)|0/420 (0.0%)|192/278 (69.1%)|5/11|17106|
|news|93.88|1264/1698 (74.4%)|248/313 (79.2%)|244/384 (63.5%)|12/12|11608|
|txws|62.92|8/8 (100.0%)|158/190 (83.2%)|175/188 (93.1%)|1/3|8704|
|ctrip|166.86|2893/3970 (72.9%)|326/444 (73.4%)|275/391 (70.3%)|10/16|8681|

上轮和本轮十包中的最高 RSS 分别为 16854 和 17106 MiB。内存受调度和已处理工作量影响，单轮差值不能归因到某项缓存。

专项与[上轮](OVERRIDES_TEN.md)逐项相同，详见[22 项未命中的原因和源码定位](BATCHED_TEN.md)。其中五项签名或声明类与当前 APK 冲突，另有一个未定义成员范围的集合标签。没有跨宿主补分或将普通辅助方法当作直接导出。

## 未达标样本

缺口为达到每类 80% 还需要的命中条数。后几列汇总三类全部未命中项，先单列评分器无法判定的项目，其他按宿主状态分类。宿主状态不能单独确定遗漏原因。

|样本|Bridge 缺口|Callback 缺口|Settings 缺口|不可评分|已结束|待深入|预算耗尽|其他|
|---|---:|---:|---:|---:|---:|---:|---:|---:|
|freereels|0|195|90|80|298|118|0|0|
|sohuvideo|138|257|64|0|18|1025|0|0|
|xigua|22|336|31|5|0|536|0|0|
|news|95|3|64|282|357|0|0|0|
|ctrip|283|30|38|0|0|1311|0|0|

## 复测环境

批次目录为 `test/runs/current-ten-180-methodids`，冻结 JAR SHA-256 为 `933a76525db13d5fe9acb1870e3bc2c55fd1d8c8000cb8a58f8a7e52f46b797a`。每包独立 8 个逻辑 CPU，16 GiB Java 堆，十包并发。输入清单改为相对路径，可从项目根目录复测。审核集按报告 APK 哈希选取。

```sh
./gradlew capabilitySelfTest compactReportTest shadowJar
python3 scripts/run_parallel.py --samples docs/validation/metadata-180/reviewed-ten-inputs.json --jar build/libs/webview_extractor-1.0-SNAPSHOT-all.jar --out test/runs/replay-ten --target-seconds 165 --hard-seconds 173 --watchdog-seconds 178
python3 scripts/score_batch.py test/runs/replay-ten
```

## 表达式复核

FreeReels 的 Settings 固定排除 79 条运行时表达式与 1 条未知绑定，理论最高 310/390，低于 80% 需要的 312/390。此轮新增 symbolic_this_call_chain，记录以当前实例为起点的零参取值调用链，不改变 values。使用下列命令复核得 3 条语法对应，位于审核集第 151、837、838 行。分别是两个缓存路径设置和一个数据库路径设置。脚本核验源码哈希、行文本、宿主、调用类、API、已有视图类型约束和调用顺序。语法一致无法证明运行时值相同，这三条仍未加分。

```sh
python3 scripts/audit_setting_chains.py --report test/runs/current-ten-180-methodids/com.freereels.app/capabilities.json --oracle docs/validation/generic-v21-reviewed-facts/freereels.jsonl --source /HDD/d3008/WebViewBench/WebViewBench-predecompiled/FreeReels_2.3.11 --out test/runs/current-ten-180-methodids/chains.json
```

腾讯新闻的 282 条 Bridge 因缺少原生注册标识被原评分器固定排除。该类仍有达到 80% 的数学可能。另见[广告组件的工厂核对](../news/adcore-wrapper-factory.md)，系统包装类通过带 Context 和 boolean 参数的反射构造器创建。当前 ReflectiveFactories 对 getConstructor 的精确支持限于空参数数组。不能将全部腾讯新闻遗漏归因于这一个限制。

[原始 70 项前后对照表](METHOD_IDS_METADATA.csv)列出同 APK、同专项文件下相对 current-ten-180-frozen 的变化。本轮 Bridge 35/51，Callback 5/11，Settings 8/8。48 项全部只有 candidate 证据。每条按宿主、类别、签名计一次，多事实不重复加分。
