# 最新验证结果：未通过全部验收

生成时间：2026-12-13T04:34:07.324552+00:00。所有指标来自同一冻结批次 `current-ten-180-retained-final`，不拼接各轮最佳值。
JAR SHA-256：`59a43c24a7b67ad99383e5e34b1e29da76850d51e7da5f4366544dd813fc568b`。每包独立 8 CPU、16 GiB 堆，target/hard/watchdog=165/173/178 秒。

十包三类别均达到 80% 的 App：6/10；最长外部墙钟 168.63 秒。所有报告状态仍为 partial，召回通过不等同于整体准确性验收通过。

| App | Bridge | Callback | Settings | 秒 | 三项≥80% |
|---|---:|---:|---:|---:|---|
| yangshipin | 17/17 (100.0%) | 566/624 (90.7%) | 189/229 (82.5%) | 32.58 | 是 |
| fanqiexiaoshuo | 12/12 (100.0%) | 16/16 (100.0%) | 21/21 (100.0%) | 167.21 | 是 |
| freereels | 92/106 (86.8%) | 281/595 (47.2%) | 316/390 (81.0%) | 167.31 | 否 |
| mango | 1185/1259 (94.1%) | 739/825 (89.6%) | 565/608 (92.9%) | 139.47 | 是 |
| breaking-news | 70/70 (100.0%) | 94/94 (100.0%) | 16/16 (100.0%) | 168.63 | 是 |
| sohuvideo | 540/703 (76.8%) | 1615/1724 (93.7%) | 433/501 (86.4%) | 168.13 | 否 |
| xigua | 30/65 (46.2%) | 53/420 (12.6%) | 192/278 (69.1%) | 167.09 | 否 |
| news | 1264/1698 (74.4%) | 248/313 (79.2%) | 249/384 (64.8%) | 76.47 | 否 |
| txws | 8/8 (100.0%) | 158/190 (83.2%) | 164/188 (87.2%) | 44.69 | 是 |
| ctrip | 3682/3970 (92.7%) | 404/444 (91.0%) | 345/391 (88.2%) | 166.83 | 是 |

原始 Metadata 专项命中 48/70。当前 22 项遗漏与复核表逐条对应，已核对源码、APK 声明及相关 Sol 证据，见 [复核表](../metadata-api-index/METADATA_22_REVIEW.md)。原始分母和争议条目没有被静默改为通过；经源码核实有效能力的全覆盖仍未证明。

验证情况：完整 Java check（含 capabilitySelfTest、compactReportTest）与 shadowJar 构建通过；Python 45 项测试通过。回归覆盖动态值来源与具体值严格匹配、未知绑定负例、冷/热摘要、串行与 1/2/8 线程结果一致性、Activity/WebView 隔离、反射多分支、字段与构造时序、期限与缓存中断。

限制：这些回归不能替代真实十包的完整准确性和绑定归属独立复核。单宿主诊断从未合并进整包分数。未创建最终 commit；工作区改动保留，原有无关改动未回滚。

[冻结整批评分](../../../test/runs/current-ten-180-retained-final/batch-score.json) · [完整实验记录](EXPERIMENT_STATUS.md)

[Java 回归与构建日志](../../../test/runs/current-ten-180-retained-final/java-validation.log) · [Python 45 项测试日志](../../../test/runs/current-ten-180-retained-final/python-validation.log) · [Metadata 证据指纹复核](../../../test/runs/current-ten-180-retained-final/metadata-evidence-verification.json)
