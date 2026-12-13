# 冻结 JAR 十包验证

全部子进程退出0，报告均为partial；target/hard/watchdog=165/173/178秒，每包8逻辑CPU和16GiB堆，十包并行。冻结JAR避免构建覆盖，但本轮另有探针与构建测试运行，存在资源竞争。

|App|秒|Bridge|Callback|Settings|
|---|---:|---:|---:|---:|
|yangshipin|41.69|100.0%|90.7%|82.5%|
|fanqiexiaoshuo|169.85|50.0%|68.8%|61.9%|
|freereels|170.13|86.8%|47.2%|56.9%|
|mango|167.60|93.3%|84.6%|87.7%|
|breaking-news|166.99|100.0%|100.0%|100.0%|
|sohuvideo|167.46|53.1%|55.5%|61.7%|
|xigua|168.74|46.2%|0.0%|69.1%|
|news|112.13|74.4%|79.2%|63.5%|
|txws|74.87|100.0%|83.2%|93.1%|
|ctrip|166.98|72.9%|73.4%|70.3%|

Metadata专项 40/70，保持原分母与签名约束。四包三类均≥80%，其余未达标；候选命中不证明精确实例绑定。所有原始分项、哈希和运行命令位于 test/runs/current-ten-180-frozen。

## 验收差距

已核对十份报告与对应评分文件中的报告、审核集 SHA-256，均一致。Metadata 文件的 SHA-256 也与专项评分记录一致。按每一类向上取整计算 80% 所需命中数，在原有命中不丢失的前提下，以下六包还需补齐这些条数。0 表示该类已达标。

|App|Bridge|Callback|Settings|
|---|---:|---:|---:|
|fanqiexiaoshuo|4|2|4|
|freereels|0|195|90|
|sohuvideo|190|424|92|
|xigua|22|336|31|
|news|95|3|64|
|ctrip|283|30|38|

## 后续央视频单包复测

`test/runs/current-ysp-180-enumerated` 在 40.93 秒后退出，退出码 0，报告为 partial。与本批次央视频 APK 哈希相同，JAR 哈希不同。两份 JAR 均与各自 environment.json 中的 SHA-256 一致。

|指标|十包批次中的央视频|单包复测|
|---|---:|---:|
|Metadata Bridge|1/9|9/9|
|Metadata Callback|2/2|2/2|
|审核集 Bridge|17/17|17/17|
|审核集 Callback|566/624|566/624|
|审核集 Settings|189/229|189/229|

专项没有央视频 Settings 条目。审核集的 40 条不可评分 Settings 仍计入分母。单包三类 explicit_matched 均为 0，以上召回含候选匹配，未证明调用参数兼容性或运行时可达性。单包结果不回填十包批次。
