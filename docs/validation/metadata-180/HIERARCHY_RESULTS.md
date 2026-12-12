# 第二次优化：注册容器层次图多源遍历

原理及等价边界见 HIERARCHY_REVIEW.md 和当前技术文档。用一次反向可达性计算替换 classes × carriers 查询，所有注册容器、SDK 中间节点和继承路径保留。没有更改入口、传播、候选或时间预算。

验证：完整 capabilitySelfTest、compactReportTest、shadowJar 通过（29秒），新增继承图差分测试；独立 GPT-6.1 Sol 源码审查通过。十 App 使用同一清单、8 CPU/16 GiB、170/175/178 秒预算并行全新运行。以下不是隔离三次性能验收。

| App | 秒 | 初扫/Manifest | Bridge | 设置 | 回调 |
|---|---:|---:|---:|---:|---:|
| com.cctv.yangshipin.app.androidp | 46.2 | 229/229 | 17/17 | 189/229 | 566/624 |
| com.dragon.read | 169.3 | 733/733 | 0/12 | 5/21 | 5/16 |
| com.freereels.app | 169.7 | 164/164 | 87/106 | 209/390 | 265/595 |
| com.hunantv.imgo.activity | 169.5 | 657/657 | 1161/1259 | 533/608 | 698/825 |
| com.news.app.global | 169.5 | 71/71 | 70/70 | 16/16 | 94/94 |
| com.sohu.sohuvideo | 169.4 | 407/407 | 484/703 | 463/501 | 1482/1724 |
| com.ss.android.article.video | 169.8 | 628/628 | 新哈希待核验 | 新哈希待核验 | 新哈希待核验 |
| com.tencent.news | 151.4 | 2329/2329 | 1264/1698 | 244/384 | 248/313 |
| com.tencent.weishi | 76.2 | 237/237 | 8/8 | 175/188 | 158/190 |
| ctrip.android.view | 169.3 | 410/410 | 1604/3970 | 208/391 | 268/444 |

## 解释与未完成项

全部按 180 秒实际墙钟检查；partial 不代表全 APK 完成。候选计入召回，类型约束不等于精确对象实例证明。metadata 专项覆盖尚未核验；误报率与未决宿主也未重新审计。西瓜旧事实 APK 哈希不同，不能给出新样本已核验召回率。

相对上一轮的回退：本轮同哈希开发事实集三类命中数无下降。并行调度与有限预算可能产生波动，未做三次隔离复测，不把单轮数字当稳定增益。

所有失败与缺口保存在 hierarchy-replay/*.json 的 missing 中，没有删失败事实。下一步仍需处理索引与摘要重复计算，并由独立证据完成 metadata 分类、设置值、实际暴露成员和宿主绑定核验；不得通过将 metadata 当白名单提升分数。

复现采用 README 中同样命令，输出目录换成新的空目录。固定 JAR/源码哈希见 hierarchy-build.json，原始本地结果位于 test/runs/metadata180-hierarchy。
