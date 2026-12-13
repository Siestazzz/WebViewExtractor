# 十个目标 Activity 的能力核验

以同目录 METADATA_ACTIVITY_CAPABILITIES.json 的 70 条去重记录为分母。[逐项表](HIERARCHY_COVERAGE.csv)按基准顺序排列，目标匹配事实数大于 0 即命中，每条至多计一次。行号指向当前基准快照。以下 B、C、S 依次为 Bridge、Callback、Setting。

|包|B|C|S|未命中行号|阶段 / 待处理上下文|
|---|---:|---:|---:|---|---:|
|com.cctv.yangshipin.app.androidp|1/9|2/2|—|5–12|2 / 0|
|com.dragon.read|0/4|—|—|25–28|1 / 87|
|com.freereels.app|0/4|—|—|37–40|1 / 1971|
|com.hunantv.imgo.activity|3/3|—|—|无|2 / 0|
|com.news.app.global|0/2|—|—|60–61|2 / 4256|
|com.sohu.sohuvideo|1/1|0/2|1/1|73–74|1 / 664|
|com.ss.android.article.video|4/10|—|1/1|88–93|1 / 193|
|com.tencent.news|9/9|—|3/3|无|2 / 0|
|com.tencent.weishi|0/2|1/1|—|125–126|2 / 0|
|ctrip.android.view|6/7|1/6|3/3|137、146–150|1 / 827|
|合计|24/51|4/11|8/8|34 条|6 个目标仍待深挖|

## 统计边界

- test/runs/metadata180-v7-check.NHWPmy 与 metadata180-hierarchy 十份 capabilities.json 逐字节一致。十包均为 partial。逐包校验 apk_sha256 后，baseline 命中 26 条，contract-cache 和 hierarchy 均为 36 条，后两者集合一致。最早一轮少携程 10 条。基准本身没有 APK 哈希，无法单凭该文件验证版本。
- 按包及完整 Activity 名筛选 activities[].facts。Bridge 包含 bridge 和 message_bridge，类查 implementation，方法查 members.signature，回调查 callback 成员。DEX 保留已给出的返回类型与参数，方括号业务标签不另计。Java 简写按提供的类名、方法和参数短名匹配，空括号按零参，省略参数则只比已给字段。类和成员按基准分别计数。第 137 行是集合描述，保留为未匹配，排除后为 36/69。
- 设置按 API 和观测值比对，117–118 行允许 WebSettings 简写，第 118 行省略值，只检查方法。腾讯新闻同时出现不同配置，命中不说明运行时最终值。所有命中均为 candidate。按事实主 webview.id 分组，搜狐两条分别落在不同 ID，其余有命中的目标均存在单个 ID 覆盖该页所有命中。按每页最佳单 ID 合计 35/70，未展开备选接收者。静态同 ID 也不能证明运行时同时生效。
- 跨页核对仅查同包其他 activities 的同类事实。unattributed、诊断、调用证据和全局方法表均不作为命中。主 ID 数不等于实际实例数。

## 缺口定位

1. **央视频**　BusinessCommonJSApi 类和七个成员均缺失。目标已有 7 条 bridge 事实，命中注入接口和两个回调。全包能在其他事实的 evidence、site 看到业务类，但未见匹配的 Bridge 实现或成员。遍历已结束，现有证据指向业务层与注册层之间的归属缺口，无法证明八项均为直接导出。
2. **番茄小说**　两个 JSB3Impl 方法和两个带 BridgeMethod 标签的业务方法均缺。目标只处理 3 个上下文，只有 4 条设置和 1 条回调。unattributed 标记同类 onSetUp 为 not_expanded，两条入口均有 transport_discovery_budget。入口扫描和宿主遍历各有限制，无法单独归因给其中一个。
3. **FreeReels**　JsBridge 的 close、execute、openBrowser、openWebview 均缺。目标只有两条 webview_operation。同类辅助方法未展开，索引诊断中的 execute 有三个 String 参数，基准写作 execute()。即使放宽参数，目标也没有 Bridge 事实。需区分业务动作名、方法简写与真正的零参签名。
4. **Breaking News**　两条完整方法都在同包另一个 Activity 的成员表中，NewsMainActivity 无 Bridge。目标还有 4256 个上下文待处理，丢弃 4508 个。可确认宿主不同，尚无法判定基准宿主是否正确或是否遗漏共享页面。
5. **搜狐视频**　两个目标回调均有同名方法，但文件选择来自监控包装类，另一个来自广告 SDK 客户端。未见基准指定的两个嵌套声明类对应成员。同包未归属列表含 BaseWebViewClient 的其他方法。需要分开核验包装委托和目标客户端的绑定，按方法名会虚增两条。
6. **西瓜视频**　接口类与三个成员均已命中。余下六条分属 JsBridgeModule、JsCallParser、VerifyDialogHandler，描述分发、解析及处理逻辑。目标只有一条直接 Bridge 事实。把内部处理方法和入口放在同一分母会掩盖这一差异。当前报告无法证明每个下游方法直接暴露。
7. **微视**　CommonModule.getDeviceInfo 与 WebViewPluginEngine.handleJsbridge 未命中。目标已有 23 条回调，插件引擎出现在证据和参数里，未产生 Bridge 事实。遍历结束，且有 Map 键未解析记录，尚不能把这两项缺失直接归因于 Map。
8. **携程**　三组插件类与方法均命中。集合标签缺少可比较的签名。目标客户端 e 已绑定并列出 11 个成员，命中 shouldInterceptRequest，另外 d、f、n、o、p 未列为回调。应先核对五个方法的回调契约。仅凭短名无法确认其语义。
9. **芒果 TV、腾讯新闻**　分别命中 3/3 和 12/12，包含候选绑定。未评估额外输出的准确率。

## 代码依据与验证顺序

- CapabilityEngine.java 第 1704–1734 行中，直接 Java Bridge 依照公开方法、注解和旧 SDK 例外筛选。标准回调从契约方法出发，追踪同签名 super 调用。自定义回调另按契约形状匹配。普通内部调用不会自动变成导出成员。
- CapabilityIndex.java 第 311–338 行对每个传输入口有 150 个方法的局部搜索预算。队列未清空会记录 transport_discovery_budget。该诊断不能证明某个具体成员因此遗漏。单纯增加全局秒数也不会改变这个常量。
- 优先复核两条跨宿主记录、集合标签和简写签名。将直接注册、业务处理、标准回调和辅助方法分开计分。对六个未完成目标做同哈希、同资源的预算对照，记录阶段、排队量和新增匹配。对已完成目标先复核基准定义与成员归属。未做新 APK 重跑或动态验证。
