# 第一次优化：预构建 Fragment 签名集合

原理：把与 APK、上下文均无关的 Android/AndroidX/support FragmentTransaction 完整签名集合移到类初始化。匹配范围、Activity 调度、抽象域和预算不变。独立 Sol 审查见 CONTRACT_CACHE_REVIEW.md。

验证：2592 个差分签名、完整 capabilitySelfTest/compactReportTest、35 个 Python 测试通过。十 App 按相同资源/预算全新并行运行。单轮结果仅供开发比较，不是隔离性能验收。

| App | 秒 | Bridge 命中/总数 | 设置 | 回调 |
|---|---:|---:|---:|---:|
| com.cctv.yangshipin.app.androidp | 47.4 | 17/17 | 189/229 | 566/624 |
| com.dragon.read | 171.8 | 0/12 | 5/21 | 5/16 |
| com.freereels.app | 172.0 | 87/106 | 209/390 | 265/595 |
| com.hunantv.imgo.activity | 170.7 | 1161/1259 | 533/608 | 698/825 |
| com.news.app.global | 171.2 | 70/70 | 16/16 | 94/94 |
| com.sohu.sohuvideo | 169.5 | 484/703 | 463/501 | 1482/1724 |
| com.ss.android.article.video | 169.7 | 新哈希待核验 | 新哈希待核验 | 新哈希待核验 |
| com.tencent.news | 153.3 | 1264/1698 | 244/384 | 248/313 |
| com.tencent.weishi | 77.0 | 8/8 | 175/188 | 158/190 |
| ctrip.android.view | 168.9 | 1604/3970 | 208/391 | 268/444 |

全部结论沿用基线评分边界：含候选的开发事实召回，不代表 metadata 验收或误报率。番茄已留下少量设置和回调，但索引占据大部分预算、Bridge 仍未命中，后续需要解决注册容器子类型查询的笛卡尔积开销；不能通过删除注册容器分析规避。

复现：沿用 README 命令，将输出目录设为新的空目录。本次固定 JAR、生产文件哈希见 contract-cache-build.json；原报告在 test/runs/metadata180-contract-cache。
