# WebViewExtractor 当前技术设计与实现说明

版本：2026-12-12 三分钟性能迭代；基础传播设计沿用 2026-10-19 的 v21 开发快照。

本文描述当前通用分析器及其已知边界。最新十 App 三分钟测量与旧事实集回放见 [metadata-180](validation/metadata-180/README.md)。新 metadata 专项覆盖尚未核验，不能宣布质量达标。正文历史 v20 数字不作为新版本成绩。

## 1. 目标、输入与结论边界

输入是一个 APK；输出以 Activity 为宿主，关联 WebView 符号对象，再关联三类能力：

- Bridge：注册名称、实现类型、暴露方法及完整签名。
- Settings：配置方法及观察到的参数值。
- Client/回调：实际绑定对象类型、回调声明/实现及完整签名。

分析不解释 Bridge 或回调内部的业务行为，不执行 APK，也不要求预先用 JADX 反编译。反编译资料仅用于独立人工核验。原生 DEX、Manifest 和布局是分析器输入。

“包含能力”表示静态分析发现了一条可能关联，不代表运行时必定执行。`explicit` 不是安全性或运行可达性的保证；`candidate` 是存在条件或歧义的候选。未知、预算终止和没有能力是三种不同情况。

WebView 条目代表抽象对象，不等于界面上真实控件的数量。同一分配点多次执行可能合并，同一真实对象也可能产生多个抽象别名。工具尚不是具有全程序健全性/完备性保证的指针分析器。

## 2. 模块与整体流程

```mermaid
flowchart TD
  APK[APK] --> SUP[Main 监督进程与分析 worker]
  SUP --> INV[ApkInventory / LayoutResources]
  SUP --> IDX[CapabilityIndex 全 DEX 索引]
  IDX --> BOOT[ApplicationBootstrap 启动状态]
  INV --> SCH[ParallelActivityScheduler]
  BOOT --> SCH
  SCH --> HOST[每 Activity 独立 Host / ActivityState]
  HOST --> FLOW[DexFlow 按需方法摘要]
  FLOW --> EVAL[实参代入、字段与返回值传播]
  EVAL --> FACT[按 WebView 对象记录能力事实]
  FACT --> FULL[capabilities.json]
  FULL --> COMPACT[compact / counts 精简投影]
```

| 文件 | 主要职责 |
|---|---|
| `Main.java` | 参数、独立 worker、超时监督、报告原子更新 |
| `ApkInventory.java`、`LayoutResources.java` | Manifest、资源与布局入口 |
| `CapabilityIndex.java` | 类型继承、方法/调用/字段索引、能力识别及相关性 |
| `DexFlow.java` | 寄存器抽象解释、基础摘要、有限上下文细化 |
| `CapabilityEngine.java` | 宿主现场、任务执行、对象求值、能力绑定 |
| `FieldHeap.java` | 每宿主字段堆及按字段的惰性查询索引 |
| `ContextQueue.java` | 有界优先队列与方法轮转 |
| `ParallelActivityScheduler.java` | 初扫/深扫、线程分区、停稳后快照 |
| `ApplicationBootstrap.java` | Manifest Application 启动与可达静态状态复制 |
| `SdkClientContracts.java` 等协议模块 | SDK 回调、反射、Fragment、异步注册等模型 |
| `CompactReport.java` | 完整事实到两种精简输出的展示投影 |

默认入口直接使用 dexlib2。仓库仍保留 Soot 和旧分析类，但默认能力分析流程没有初始化全 APK Soot，也没有实现“按需 Soot 兜底”；`--legacy` 是另一条历史路径，不参与当前能力验收。

## 3. 索引与入口选择

先扫描全部 DEX，建立类型、父类/接口、完整方法签名、调用点、字段读写及相关 API 索引。扫描索引并不意味着解释了所有方法体。能力相关性帮助控制后续扩展成本；实际接收对象、参数、字段和协议关系也会影响任务是否入队。

Manifest Activity 是宿主初扫集合，并非先证明它含 WebView 才创建 Host。主方向是从 Activity 入口向下传播，在调用现场发现并绑定能力。索引中的能力入口也用于检查哪些注册点没有进入任何宿主，但这不等于对每个入口执行了一次完整反向可达性分析。

Activity 父类入口可在实际子类接收对象上执行。Fragment、View、Dialog、异步对象通过受支持的安装/生命周期/注册关系进入；普通 helper 依赖实际调用。不能因为 APK 中存在一个 Fragment 类就把它挂到任意 Activity 上。未知接口或字段的候选扩展仍可能造成误报或漏报。

布局链维护 inflate 的根、资源 ID 与 findViewById/getView 的关系。不同布局分支或实例无法区分时保留候选。仅靠字段类型为 WebView 不足以证明运行时对象已构造和挂载。

## 4. 方法内传播：寄存器、控制流和摘要

`DexFlow.V` 是符号值，携带 kind、type、id、literal 和子表达式 args。常见值包括参数、字面量、new 分配、字段读取、方法返回、union 和 unknown。

摘要结构为：

```text
Call(method, offset, args, isStatic, isSuper, isDirect)
Write(field, receiver, value)
Summary(calls, writes, returns, branched, truncated)
```

每条指令位置保存寄存器状态，工作队列沿控制流传播。move 复制值，赋值覆盖寄存器，new-instance 记录分配位置，字段读取产生表达式，调用记录当时参数。分支汇合逐寄存器合并；异常处理入口也参与传播。已解析条件可剪枝，未知条件保留备选。

例如 `v=W1; v=W2; configure(v)` 在直线寄存器流上使用 W2；若两分支分别赋值 W1、W2，则得到 union。不同参数独立合并会丢失它们之间的配对关系：原本仅 `(W1,B1)` 或 `(W2,B2)` 可能变成交叉候选。当前没有通用 SMT 路径条件求解。

基础摘要按完整方法签名共享缓存。特定分支可按实际探测值细化：普通有条件方法最多 500 条指令；受约束的 Class/switch 工厂可扩至 4096；每方法最多 16 个细化变体。达到预算回退基础摘要并记录诊断，不会无限为每条路径生成新摘要。

## 5. 上下文敏感性：准确的分类

当前实现是**参数化摘要 + 实参敏感任务 + 有限堆上下文 + 有界分支细化**，不能笼统说成完全上下文无关，也不能宣称是标准的 k-CFA 或严格 2-object-sensitive 算法。

| 层面 | 实际策略及限制 |
|---|---|
| 方法摘要 | 基础摘要按方法共享；有限条件允许变体 |
| 调用任务 | 去重键为方法签名加实际符号参数，包含实例 receiver |
| 证据路径 | 用于解释，不属于任务上下文键；不同路径可能合并 |
| 普通对象 | 分配点加有限 allocationContext；上下文取首实参对象身份并截断，不是完整调用栈 |
| 字段 | receiver 身份加字段签名，区分不同对象的同名字段 |
| 宿主 | 每 Activity 独立堆、队列、事实和集合状态 |
| 控制流 | 寄存器流敏感；堆更新和跨方法事件并非完整时序敏感 |

实例方法参数 0 是 this；静态方法参数 0 是首个显式参数。静态无参工厂及同接收者重复调用的同分配点可能合并。XML、反射及其他协议对象各有身份规则，不能假设所有对象都具有同一种精度。

## 6. 从调用点到 WebView 的绑定

教学示例：

```java
WebView a = new WebView(this);
WebView b = new WebView(this);
configure(a, new Bridge());
b.setWebViewClient(new Client());

static void configure(WebView w, Object bridge) {
    w.addJavascriptInterface(bridge, "app");
    w.getSettings().setJavaScriptEnabled(true);
}
```

configure 的摘要保存 `param0`、`param1`。在 `configure(Wa,B)` 的 Job 中求值后，Bridge 和 Settings 关联 Wa；Client 注册 receiver 是 Wb，所以回调关联 Wb。绑定依据是实际符号 receiver，不是“同一 Activity 内所有能力的笛卡尔积”。

调用返回通过被调用方法摘要，在实际实参下求值。虚调用利用 receiver 类型解析实现；super/direct 调用保留其分派语义。未知多态工厂只做有限候选扩展，不能穷尽任意接口实现和动态加载。

字段键近似为 `receiver.id + "::" + fieldSignature`。普通字段写入采用合并的弱更新；`x.f=A; x.f=B` 可能保留 A、B。更重要的是，普通任务先处理摘要写入，再处理调用，因此后写可能影响前读。引擎没有保证所有字段依赖都迭代至全局不动点；内部第二阶段及延迟重放只能补充部分情况。

Map 区分容器身份与已解析键；数组支持部分固定槽位；集合遍历常返回成员集合。未知键、别名、循环及位置关系会损失精度。不要把“支持集合注册”理解为任意插件集合都能完整还原。

## 7. 三类能力如何形成

### 7.1 Bridge

识别受支持 WebView 家族上的 addJavascriptInterface 调用，求值 receiver、对象和名称，保存注册事实及来源。名称未知仍保留注册，不能直接丢弃。

成员从实际实现及其继承关系提取，保留完整声明签名。原生 JS 接口模型通常要求 public 实例方法和 JavascriptInterface 注解；已知 targetSdk 低于 17 的兼容模型允许 public 实例方法。该兼容推断不是所有系统版本上的运行时证明。

消息桥通过已实现的传输/反射协议关联安装对象、分派目标与成员。普通 prompt 字符串、JSON method 字段或任意 getMethod 并不自动构成完整 Bridge 证明。未带原生注册名的消息桥、无注解公共反射、运行时路由仍存在系统性缺口。

### 7.2 Settings

getSettings 返回值携带来源 WebView；后续 setter 据此回绑。记录 API 完整签名和观察到的参数，不推断最终状态。常量、分支备选与未知必须区分；精简 JSON 的 null 表示未解析，不证明 Java null。

全局配置不等于某个 WebView 的实例设置，独立核验需要另列范围。替换、重置、执行顺序及条件配置不被统一求解成最终配置表。

### 7.3 Client 与回调

从实际 setWebViewClient/setWebChromeClient 等注册参数获得 Client 对象。标准回调按 SDK 家族和完整签名识别，而不是看到 onPageFinished 这个名称就计入。继承方法保留声明类，安装对象类型另行记录；匿名类保持真实身份。

实际 override、继承实现、显式 super 调用和包装器 delegate 是不同证据。真实父类调用不能为了提高召回率而从核验集删除。包装器安装后，其字段委托需要继续沿实际保存/调用对象传播；工具已有通用委托处理，但不保证所有代理、插件或跨接口链均被解析。

SDK listener 和异步回调也必须有支持的注册/调用契约。只声明一个默认 listener 类，不能证明它已安装。

## 8. 通用机制、SDK 模型与实验特定代码

生产分析规则分为两类：

1. 字节码通用机制：参数、返回、字段、继承、集合、构造捕获、受限反射及条件细化。
2. 平台/公开框架语义：Android WebView 与已支持第三方 WebView 家族、Client 契约、Manifest 元数据、Fragment 事务、异步注册等。

第二类确实包含类名和 API 签名，但应描述一个框架协议，而不是某个样本 Activity 的答案。私有 QNRouter 适配已在此前通用化过程中移除。

`test/diagnostics/` 中有样本指定类/方法的诊断探针，`docs/validation/` 有样本事实与绑定链。这些用于复现和审计，不是生产引擎的 App 名称白名单。新增规则必须以对象/调用证据为条件，并用正反例验证；不能把 oracle、Activity 列表或样本注册名直接灌进输出。

有限反射目前覆盖特定已解析 Class、构造器、静态工厂和受识别的转发路径，不是反射全解。常量 Map 证明只接受实际新建 HashMap/LinkedHashMap、完整字面量项、无已发现分支/逃逸/冲突写入等约束；最多 256 项、4096 条初始化指令。外部未处理方法可能修改静态对象，局部证明不能上升为全程序不可变性。

## 9. 初扫、深扫与现场保存

每个 Activity 的 `ActivityState` 保存 Host、阶段、累计工作、历史事实及队列状态。Host 保存参数化任务、pending/visited、对象字段堆、Map/数组/集合、组件/构造捕获、能力事实和诊断。

调度器把宿主固定分配到最多八个 lane：各 lane 的 Host 不共享可变状态，方法摘要共享。先给所有 Manifest Activity 初扫机会，再恢复尚未结束的宿主轮流深入。ContextQueue 对具体能力任务有限优先，最多连续三个优先任务后给普通任务机会，队列内部按方法轮转。

“恢复现场”是同一 worker 内继续使用这些内存对象，不是从 capabilities.json 重新构造分析状态。进程退出后不支持持久化续跑。

内部第二阶段会保留堆信息、重新播种入口与事实；此前事实若未重新推导，作为 provisional 保留并产生诊断，不能静默删去。外层初扫/深扫时间调度与这个内部阶段不是同一概念。

报告快照在 lane 停稳后读取，避免边更新边导出。ApplicationBootstrap 的静态可达对象图复制到独立 Host，不把某个 Activity 的后续变更直接传给另一个宿主；因此它也不是完整进程级共享状态模拟。

## 10. 本次 v21 开发改动及未完成项

### 10.1 启动 Map 证明信息传递

旧版复制 Map 项，却遗漏 `constantMapSnapshots`，导致后续已知键查询失去常量证明。当前 State 加入不可变 certificate 集合，仅保留已验证且成功复制的可达 Map 身份；安装时复制到各 Host 自己的可变集合。

它不会因为一个 Map 已有数据就重新认证它，也不恢复已失效证明。测试覆盖不可达对象排除、无证明 Map 不提升、两 Host 隔离及 put/clear/remove/putAll/别名/逃逸失效。详见 [专项记录](validation/GENERIC_V21_BOOTSTRAP_MAP_CERTIFICATES.md)。

### 10.2 返回值依赖字段写入：实验实现

`ReturnedFieldWrites.capture` 在求值返回值前检查摘要。若返回表达式依赖方法中新分配对象的字段，尝试应用该字段的相关写入，使普通 Object 返回 helper 不再只读取空堆。它限制表达式扫描、深度、指令数量与截止时间，不执行所有未知 helper 的任意副作用。

当前实现用线性指令扫描识别 new/move、末次字段写入、末端 iget/return；拒绝回边和超过 500 条指令的情况，但**尚未完成前向分支合流的 CFG 证明**。摘要中的末次写入和寄存器线性身份不一定对应同一可行路径。这个已知风险仍存在于本快照，不能声称分支敏感且精确；相关类的注释也不是正确性证明。

已有直线、双对象、先读后写、后写覆盖、未知/别名/递归测试，以及选定实际方法的局部复现。完整 Browser 链、分支菱形正反例和十 App 影响尚未验证完。本次按用户要求保存当前开发版本，不把该改动标记为验收完成。

## 11. 时间、资源与诊断

默认 target=300 秒、hard=600 秒。target 用于调度预算，不保证质量在 300 秒内收敛。Main 启动独立 worker，预留收尾时间；不合作或失败的 worker 由监督进程终止并尽量保留最后有效报告。外部实验还使用 timeout。

`-Xmx16g` 限堆，不限总 RSS；`ActiveProcessorCount=8` 不等于绑定八个 CPU。固定资源测量使用 taskset。内部还有上下文、队列、解析步骤、候选数和表达式深度限制；它们会造成遗漏，必须读取 diagnostics/limitations。

`processed_activities` 包含本轮已结束但可能受限的宿主；`initial_pass_activities` 是获得初扫机会的数量；它们都不是“含 WebView 的 Activity 数”。`pending_activities` 和 `not_started_activities` 分别表示未结束与未开始。遍历结束也不保证所有动态行为被建模。

退出码 0 可以对应 partial。三个输出分别原子更新，不是跨文件事务。解析失败、限额和动态未知不能解释为阴性结果。

## 12. 输出格式与计数

| 文件 | 用途 |
|---|---|
| `capabilities.json` | 完整证据、注册名、实现、对象身份、候选/覆盖/诊断，供审计 |
| `capabilities.compact.json` | 格式化三层列表，保留签名、Settings 参数、统计与元数据 |
| `capabilities.counts.json` | 数量浏览，只保留宿主/WebView 签名和统计 |

精简投影按 WebView 身份分组，不将同类对象直接合并。Bridge 暴露成员、回调签名各在对象内去重，Settings 按签名和参数去重，上层求和。Bridge 计数是展示成员条目数（未知时类签名回退），不是注册次数。候选和 provisional 也可能计入。

Activity 与 WebView 均按 Bridge 数、回调数、设置数依次降序，相同再按签名排序。精简版会丢失注册名、绑定路径等审计信息，不能用来替代完整事实计分。

## 13. 测试、核验与当前效果

合成测试用于验证一个机制的正反例与隔离性。独立源码核验建立预期事实，随后才与工具对照；事实修订必须保留原行、SHA256、原因和证据。样本清单固定 APK 身份，不能混用版本。最初三个样本仍是用户给定的漏洞版本，其余具体变体以清单为准，不能统称“十个补丁版”。

当前 v21 核验集为 16,735 行，包含历史非正例；这不是 16,735 个已命中能力。v20 报告按最新核验集重算的三个 App 与其余 v20 原口径如下。跨口径变化不是工具性能提升。

| App | Bridge 召回 | 设置召回 | 回调召回 | v20 秒数 |
|---|---:|---:|---:|---:|
| 腾讯新闻 | 74.4% | 63.5% | 79.2% | 177.6 |
| 芒果 TV（新事实集） | 94.1% | 92.9% | 89.6% | 267.0 |
| 携程 | 92.7% | 94.4% | 92.8% | 589.0 |
| 西瓜 | 46.2% | 69.4% | 0.2% | 589.2 |
| FreeReels（新事实集） | 82.1% | 53.6% | 44.5% | 591.5 |
| 央视频 | 100% | 82.5% | 90.7% | 52.1 |
| 腾讯微视 | 100% | 93.1% | 83.2% | 99.9 |
| 搜狐（新事实集） | 71.7% | 98.0% | 91.2% | 590.0 |
| 番茄小说 | 100% | 100% | 62.5% | 591.8 |
| Breaking News | 100% | 100% | 100% | 589.8 |

以上均为独立开发核验集的候选包含召回，不是全 APK 召回。十 App 都是 partial，四个达到 300 秒，十个在该轮 600 秒内结束。并行批次不替代最终每 App 三次独立隔离测量。

完整验收要求逐 App 三类各 ≥95%、错误加未决宿主 ≤10%、独立深审/结构分组、新样本及重复性能测量。全输出的错误归属上界尚未证实，不应公布一个凭工具自计数得到的误报率。Breaking News 的小集合 100% 也不等于完整通过。

源码正确但评分器无法表达的事实仍进入分母。例如 FreeReels 当前有 80 条设置事实无法证明运行时表达式等价；原生注册名缺失的消息桥评分也有局限。工具缺陷、源码事实修订、评分器限制必须分开记录。

原始计数见 [v20 实测](validation/GENERIC_V20.md) 和 [v21 事实重算](validation/GENERIC_V21_SOURCE_BASELINE.md)。本次重新构建和检查记录见 [开发快照验证](validation/CURRENT_SNAPSHOT_VALIDATION.md)。

## 14. 构建、运行与复现

```sh
./gradlew capabilitySelfTest compactReportTest shadowJar --console=plain
export ANDROID_HOME="/你的路径/Android/Sdk"
java -Xmx16g -XX:ActiveProcessorCount=8 \
  -jar build/libs/webview_extractor-1.0-SNAPSHOT-all.jar \
  --apkpath /你的路径/app.apk --out output/app \
  --target-seconds 300 --hard-seconds 600
python3 -m unittest discover -s scripts -p 'test_*oracle*.py'
```

缓存齐全可加 --offline。JAR 一次一个 APK；多 APK 使用 `scripts/run_parallel.py` 和独立样本清单、输出目录，详见 [USAGE](../USAGE.md)。CPU、内存、输出与 APK 哈希应一起记录。

APK、完整反编译目录、构建产物及完整运行报告不提交 Git。克隆后需提供 APK 并重新构建。开发文档中的本地 test/runs 路径是可复现产物位置，不代表远端包含这些文件。

后续优先补完返回字段传播的分支证明与实际链路验证，再按同一冻结事实集测量新版。针对泛化不足应改对象传播与协议条件，而不是增加样本 Activity 特判。任何未完成项都不因本次提交或推送而自动变成已验证能力。


## 2026-12：不缩小分析范围的索引优化

新增目标是总墙钟 180 秒，同时尽可能保留召回。metadata 仅作为外部验收资料；其方法提及不直接当能力，不作为入口白名单。补丁样本按 metadata 哈希确定，西瓜新补丁与旧源码事实集身份不一致，必须另核验。

第一项优化预构建 `FragmentTransactions` 的完整签名集合。此前每个 invoke 扫描都会拼接三套 SDK 家族签名并构造临时集合；现在在类初始化时构造只读集合，之后按完整字符串查找。既不放宽方法名匹配，也不删除旧匹配。差分测试比较 2,592 个签名的旧/新谓词，独立 Sol 审查验证集合、异常行为及不可变性。

第二项优化将 `discoverKeyedRegistries` 的“所有类 × 注册容器”子类型查询换成 `HierarchyReachability` 多源遍历。先将父类和接口关系反向建图，再从所有容器出发寻找后代。APK 内存在的类采用 APK 定义，缺失定义才用平台关系；保留外部平台节点作为路径中间节点，最后将结果与 APK 类集合取交集。visited 保证有环时终止，起点自身也保留。其语义是旧 subtype 查询真值的并集，不是有限深度近似。成本由反复的成对查询降为一次 O(V+E) 图遍历；额外空间 O(V+E)，图在本阶段结束后释放。

等价前提是类型图已完整装载且查询期间不变，符合正常 `CapabilityIndex.read` 顺序。旧 subtypeCache 若被人工污染或改图后不清空，本身就可能过期；不将此类缓存错误作为要保持的语义。回归覆盖 SDK 桥接、APK 同名覆盖、多接口菱形、环、缺失类型、起点自反与空输入。

两项变更均不改变方法摘要、对象身份、上下文、Activity 调度、候选规则、注册容器识别或预算。它们减少重复计算，为同一时间预算保留更多深度分析机会；真实命中仍需逐样本实测。新核验结果、未命中事实及复现命令保存在 metadata-180 目录。
