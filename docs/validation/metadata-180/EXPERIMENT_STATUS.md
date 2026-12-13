# 当前实验状态

本记录描述未提交的实验改动，不能作为 180 秒或召回率达标证明。

- CapabilityIndex 的四个发现阶段复用一个 DexFlow 实例，避免重复构造方法摘要缓存。尚未测量独立加速幅度和峰值内存变化。
- ParallelActivityScheduler 在每个工作线程内采用两个 Activity 队列。已有事实或优先上下文的队列最多连续获得三次调度机会，然后推进另一个非空队列。比例按调度次数计算，未保证实际时间比例或全局公平性。最初的全 Activity 初扫仍保留。
- ParallelActivityFixture 的超时测试改用 lane.offer 加入任务，修复旧字段引用导致的编译失败。
- Main 的输出元数据注明加权轮转及比例单位。

完整 capabilitySelfTest、compactReportTest 和 shadowJar 在缓存与队列改动后通过，日志保存在 /tmp/webview-cache-validation-2.log。并行测试覆盖串行与 1、2、8 个工作线程的结果一致性、宿主隔离、初扫、快照和超时。它没有单独证明两个队列长期持续非空时的公平性，也没有验证真实应用召回增益。随后仅修改调度元数据并重新构建 JAR，通过。

current-fanqie-300b 使用上述改动之前的 JAR，外部计时 292.75 秒，正常退出且报告为 partial。该运行不能用于评价新缓存或新调度。此前通过进程列表推断另一个运行已停止的结论缺少充分证据，后续应优先使用对应命令会话的终态。

专项 70 条全覆盖、十个 App 各类别 80% 召回以及新版本 180 秒运行均未完成验证。未创建 Git commit。工作区中其他已有修改与删除保持原状。

## 2026-12-13 继续验证

已启动独立番茄小说复测 `test/runs/current-fanqie-180-cache`：target=165s、hard=173s、外部 timeout=178s（kill grace=2s），Java 堆 16 GiB、ActiveProcessorCount=8，未设置 CPU affinity。输入 APK 和 JAR 哈希记录在该目录 inputs.sha256。命令会话为 19803；本次记录时仍在运行，resources.txt 尚为空，输出快照不作为最终结果。下一步应先轮询该会话终态，再对照 generic-v21-reviewed-facts/fanqiexiaoshuo.jsonl 评分。

源码检查：test/decompiled/fanqiexiaoshuo-1-origin/sources 未找到目标 com.dragon.read.hybrid.webview.WebViewActivity 或 JSB3Impl 的 Java 文件；存在同名第三方授权 Activity，不可替代目标宿主。需从 APK DEX 或其他完整源码定位注册链。

复测已结束，会话 19803 退出码 0，外部墙钟 168.06 秒，报告 partial（167.74 秒）。最终评分已覆盖初始化快照的临时评分：Bridge 6/12=50%，Callback 5/16=31.25%，Settings 13/21=61.90%。索引耗时 107.02 秒，其中四个发现阶段分别 0.019、1.159、2.888、6.355 秒。性能排查应关注发现阶段之外的索引成本，而非仅增加注册搜索预算。

已找到完整源码根目录 `/HDD/d3008/WebViewBench/WebViewBench-predecompiled/fanqiexiaoshuo-1`。JSB3Impl.java:54–56 明确 onSetUp(view) 将 this 注册到 view。alertdialog/a.java:112–114 的 showAlert 注解入口签名为 call(IBridgeContext, JSONObject)。独立 DexSymbols 对本次 APK 的符号核对也确认此签名（target-dex-symbols.jsonl），不存在 Metadata 所写的 call(IBridgeContext, String, ShowAlertDialogParams) 重载；getshelfbooksid/c 的 call(IBridgeContext) 则一致。保留原基准不修改，此差异需在最终覆盖结论中单独解释，不能靠生成不存在的方法满足签名匹配。

新增 index_stage_seconds 分阶段耗时指标，覆盖平台层级、DEX 符号、载体类型、指令引用、继承调用、发现流程、抽象派发、种子邻域及相关性闭包。该改动只提供性能证据，不声称召回提升。capabilitySelfTest、compactReportTest、shadowJar 全部通过（/tmp/webview-index-stage-validation.log，BUILD SUCCESSFUL in 28s）；git diff --check 通过。已启动同配置 test/runs/current-fanqie-180-stages 复测，需取得命令终态后读取 index_stage_seconds 和重新评分。

当前番茄 180 秒 cache 报告中，目标 Activity 下已存在 JSB3Impl 的 _invokeMethod(String) 与 call(String,String)，即 Metadata 番茄专项至少 2/4 已命中（仅按 Activity 与成员，未证明精确实例）。路径证据是 WebViewActivity.D2 → SwipeRefreshWebView 构造/Q → l34.a.m → n64.b.a → WebBDXBridge.setup → WebBridgeProtocol.setup → JSB3Impl.onSetUp。完整源码 WebBridgeProtocol.java:298–303 与 JSB3Impl.java:54–56 支持后两步。

评分缺失中的 SwipeRefreshWebView$c 四条回调实际已在目标 Activity 的 members 中；其接收者仍为 base/a 的 WebView 字段抽象，类型 android.webkit.WebView，不满足审核集 ReadingWebView/e/d 的约束。源码 ReadingWebViewPlaceHolder.java:54–89 显示该字段来自预加载或工厂分支，应追查返回值和字段赋值，不应放宽评分器。JSB3 的一条接收者另为 SoftReference.get() 返回抽象，这与上述字段抽象是两个待核对问题，尚未证明同因。

分阶段复测会话 86574 尚在运行；77 秒处线程采样落在 discoverKeyedRegistries → DexFlow.decode/merge/union，单次采样不等于热点统计。样本位于 current-fanqie-180-stages/index-thread-sample.txt。

分阶段复测会话 86574 已正常退出，外部 167.28 秒，评分保持 B 6/12、C 5/16、S 13/21。索引 112.70 秒：指令引用 56.85 秒、相关性闭包 18.38 秒、发现 10.08 秒、DEX 符号 7.96 秒、抽象派发 6.18 秒、继承调用 6.12 秒、载体类型 5.07 秒。最后约 6 秒与构建测试发生重叠，不能视为完全独占性能实验。

新增仅在指令扫描阶段使用的调用目标分类缓存：复用完整 DEX 签名对应的 capability/component 分类与 client contract 判断；调用 opcode 的 static/super/direct 排除仍在每个调用点独立判断。缓存不跨越发现阶段，避免 customCallbacks 更新导致陈旧结果。完整 capabilitySelfTest、compactReportTest、shadowJar 通过（/tmp/webview-reference-cache-validation.log，25 秒），diff --check 通过。正在 test/runs/current-fanqie-180-refcache 做同参数复测；尚不能声称加速或召回收益。

调用分类缓存复测（会话 5009）已完成索引，运行仍未终止：index_seconds=81.17，instruction_references=31.52，对照分阶段版本 112.70/56.85 秒；seed_methods=448、relevant_methods=298622、instructions=21924822、methods=1515784 均保持一致。这是单轮性能证据，不能仅凭计数证明集合完全一致或最终召回提升。

上一轮 25 条未命中按宿主划分：ExternalWebActivity 19 条、WebViewActivity 6 条。ExternalWebActivity 在 coverage 中仅处理 41 个上下文，剩余 44 个，analysis_seconds=0.110；报告 activities 中未输出该宿主事实。源码 ExternalWebActivity.java:235–245 明确 onCreate 创建 WebFragment，setArguments 后用宿主 FragmentManager add/commit 安装。这提供后续 Fragment 安装链的定位依据，不可把别的 Activity 上同名能力计入其召回。

分类缓存独立番茄复测会话 5009 正常结束，报告 partial、wall_seconds=167.204。最终评分 B 12/12=100%、S 21/21=100%、C 10/16=62.5%，仍未达三类 80%。ExternalWebActivity 已处理 1524 个上下文，待处理 736，其原 19 个未命中项均匹配；剩余六项来自 WebViewActivity。评分含候选绑定，不能证明精确运行时实例。

已启动 current-ten-180-refcache 十 App 批量复测，参数 165/173/178 秒、每包八个独立逻辑 CPU、16GiB 堆。与独立番茄测试的资源条件不同，不能直接归因比较耗时。样本列表 /tmp/webview-refcache-ten-samples.json。西瓜使用 test/apks/com.ss.android.article.video.apk，其 SHA-256=6f95637b1730e39d493f67d398ab8b81d2ebe9ec41e66eccbee6d0a816fc532e，与审核集一致；不再使用此前不匹配的 metadata-patched 版本。尚待批次终态及逐包评分。

已阅读 GPT-6.1 Sol 的 webviewactivity-wrapper-install-vs-cleanup-source-proof.json，并核对其引用源码的 SHA-256：{"sources/com/dragon/read/hybrid/webview/WebViewActivity.java": true, "sources/com/dragon/read/hybrid/webview/SwipeRefreshWebViewLazyLayout.java": true, "sources/com/dragon/read/hybrid/webview/SwipeRefreshWebView.java": true, "sources/com/dragon/read/hybrid/webview/ReadingWebView.java": true, "sources/com/dragon/read/hybrid/webview/base/ReadingWebViewPlaceHolder.java": true, "sources/com/dragon/read/component/NsCommonDependImpl.java": true, "sources/com/dragon/read/hybrid/webview/t.java": true}。非空安装链与当前源码相符：SwipeRefreshWebView 构造取 holder.getWebView 存入 M，Q 中 M.setWebViewClient(new c)，ReadingWebView.setWebViewClient 创建 m 并保存 delegate 后调用 super。剩余六个回调可能共同受接收者类型传播影响，但仍待实际 heap/队列证明。

运行现有 InheritedWebViewWrapperProbe（/tmp/webview-holder-current.log）：direct 与 holder 均输出 wrapper/delegate；cleanup 两者均不输出。说明简单继承字段/getter/包装路径在当前实现可工作；不能据真实 App 漏报直接增加无约束的字段合并。十 App 批次会话 60493 仍运行，已有央视频和微视完成，其余需继续等待同一会话终态。

十包会话 60493 已退出 0，各子进程均退出 0 且小于 169 秒，全部 partial。最终评分见 CURRENT_REFCACHE_TEN.md，仅四包三类均 ≥80%，未达总体目标。已启动单宿主字段诊断会话 96576，输出 current-fanqie-host-fields，硬看门狗 298+2 秒，内部 290 秒。临时通用探针 /tmp/HostFieldProbe.java，每约 500 个上下文记录指定字段值和待处理队列，最终导出宿主报告；这不是全 App 性能或召回验证。

新增 scripts/evaluate_metadata.py，按 package + 完整 Activity 匹配 Metadata，严格保留显式参数和返回类型，支持未写返回类型的 DEX、Java 简写类名、设置值和省略值，保留集合描述为未命中。输出报告/APK/基准哈希和候选绑定信息，不声称实例精确性。三个单元测试覆盖重载、返回类型、类别隔离、数组/原始类型、类名边界、布尔值，均通过。当前十包专项 30/70：央视频3/11、番茄2/4、FreeReels1/4、芒果3/3、Breaking News0/2、搜狐3/4、西瓜5/11、腾讯新闻12/12、微视1/3、携程0/16。结果 test/runs/current-ten-180-refcache/metadata-score.json。与历史比较须考虑西瓜 APK 不同及运行资源/遍历进度；不将变化简单归因于单个代码改动。

单宿主诊断 96576 已退出 0，128.64 秒结束，两阶段各处理 12001 个上下文并触及预算，丢弃 10906 个上下文，不能称为完成遍历。目标字段包含真实 ReadingWebView/d 与未知预加载分支；最终报告已输出 SwipeRefreshWebView$c 和 ReadingWebView$m 在真实类型上的回调。说明全 App 时间预算中的调度进度是瓶颈之一，不能仅据缺失认定字段传播完全不支持。

新增调度偏好：已到达的方法直接写 WebView 类型字段且写入接收者为 object/view/host 时优先执行，不主动推断字段值，不扩展新的调用边。原 3:1 队列公平调度保持。第一次完整自测/报告测试/构建已通过；增加 FieldWriterPriorityFixture 验证具体接收者要求及无 heap/fact/queue 副作用后正在第二次验证，日志 /tmp/webview-field-priority-validation-2.log。尚未做该版本真实 App 复测，未声称召回收益。

字段写优先级含新增回归测试的验证全部通过，日志 /tmp/webview-field-priority-validation-2.log（24 秒）。已启动独立番茄 180 秒复测会话 63143，目录 current-fanqie-180-fieldpriority，输入哈希留档，尚未结束。

核对完整源码和独立 DEX 符号：FreeReels JsBridge.java:176 execute(String,String,String)，195 openBrowser(String)，252 openWebview(String)，均有 JavascriptInterface；基准将三者写成零参。搜狐 WebViewFragment.java:676/708 的 onShowFileChooser 声明在 ProgressVideoEnabledWebChromeClient，2742 创建该类，DEX 亦一致，未找到基准所写 BaseWebChromeClient 类。符号和 APK 哈希保存在 metadata-api-index/CURRENT_DEX_SIGNATURE_REVIEW.json。与先前番茄 showAlert 差异合计至少五项原签名无法在当前 APK 精确匹配；保持基准不修改，不虚构输出。

央视频源码专项：H5InteractView.java:67–76 提供 BusinessCommonJSApi；JsCallJava.java:33–65 枚举 getMethods，公共修饰符 + genJavaMethodSign 成功 + 三种业务注解后存入 mMethodsMap；226 查表，250/260 在同一 jsApi 对象上调用（void 方法经 Runnable）。MttInjectedChromeClient.JavaScriptInterface.invoke 在154行起向 mJsCallJava.call 传入绑定 WebView。当前 ReflectionProtocols.Plan 仅识别 getMethod/getDeclaredMethod 返回表达式直接供 Method.invoke 的结构；CapabilityIndex 的 reflectionFields 也只从 getMethod 路径提取字段，因此枚举式 Method 缓存是明确的建模缺口。源码哈希及链条见 metadata-api-index/YANGSHIPIN_ENUMERATED_METHOD_CHAIN.json。未把所有公共方法直接当成导出，也未将该源码证据声称为当前输出的实例绑定证明。

字段写优先级独立番茄运行 63143 已正常退出，168.108 秒、partial；评分 B12/12、C16/16、S21/21 均100%，仅5条Callback为explicit，其他含candidate，不证明精确实例。WebViewActivity处理8552个上下文、ExternalWebActivity3732，均仍第一阶段。

央视频摘要探针 39452 已退出0，/tmp/webview-ysp-dispatch-summary.json 显示 genInjectJS 和主call方法均truncated。DexFlow工作队列对同一指令位置可重复排队，未消费前已合并的新状态会导致重复解码占用24次访问上限。新增pending布尔数组合并重复待处理位置，保留所有状态merge和处理后重入；正在运行完整自测、报告测试和构建（/tmp/webview-worklist-validation.log）。此改动收益与摘要完整性尚待验证；枚举式注册本身仍未实现。

工作队列去重版本完整 capabilitySelfTest/compactReportTest/shadowJar 已通过（27秒，/tmp/webview-worklist-validation.log）。央视频 MethodSummaryProbe 54549 正常结束：genInjectJS 从 truncated=true 变为false，主call仍true；两者调用点数量分别保持42和103。只证明摘要完整性变化，未实现枚举式注册输出。新摘要 /tmp/webview-ysp-dispatch-summary-dedup.json。

已启动 current-ten-180-worklist 十包验证，沿用 /tmp/webview-refcache-ten-samples.json 和165/173/178秒限制，包含字段写优先级及工作队列去重改动。需读取运行终态后再评分，不把探针或单包表现替代十包验收。

新增尚未接入能力输出的 EnumeratedMethodRegistrations：从完整摘要识别 getMethods 数组元素经相同 Method 的注解检查写入 Map 的注册描述，保留map/key/枚举target/annotation。Graph新增按迭代检查入口，原反射gates语义保持不变；跨迭代安全性及真实App命中仍待验证。测试覆盖相同元素正例、不同数组下标负例和截断摘要负例，完整测试正在 /tmp/webview-enumeration-validation.log 运行，会话73786。该辅助类当前不产生新能力，后续还需连接安装传输入口、实际目标对象、同一Method Map读写及反射参数兼容性。十包批次28218仍应按原会话继续收取。

注册识别完整测试73786已通过（29秒）。十包worklist批次28218已结束，但其运行期间shadowJar重建覆盖了共享JAR，番茄/腾讯新闻等出现NoClassDefFoundError，故整批不能作为可靠算法对照。此为实验流程错误。已修改run_parallel.py：启动前复制独立只读analyzer.jar，核对复制前后哈希，子进程全部使用快照；新增源JAR被重建后快照不变测试，三项测试通过。新批次 current-ten-180-frozen 会话50478已启动，原失败日志保留。

另用冻结JAR启动枚举注册识别探针，输出 /tmp/webview-ysp-enumeration-plans.json，尚待终态；该探针与批次并行运行会带来额外资源竞争，最终性能结论应注明这一条件。

央视频枚举探针49775退出0，实际genInjectJS识别三条注册分支，offset93/123/153，分别对应JsApiMethod/OldVersionJsApiMethod/UnicomJsApiMethod，均写mMethodsMap且target为参数2。新增运行时capture将注册描述关联到当前Host的实际Map对象及实际业务对象，未知接收者不建立绑定；当前仍不产生能力输出，尚需连接同表读取、安装入口与调用参数条件。capture测试正在 /tmp/webview-enumeration-capture-validation.log，会话37745；随后修改了超时处理与使用基础摘要缓存，需重新编译验证这些后续改动。冻结批次50478仍继续运行，已完成样本保留原冻结JAR，后续构建不会覆盖其输入。

冻结十包50478结束、逐包正常退出，全部小于171秒；完整评分 CURRENT_FROZEN_TEN.md，仍4/10达三类80%。注册capture最新超时/缓存修改后的完整测试83273通过（27秒）。已启动冻结JAR央视频单宿主capture探针，目录current-ysp-enumeration-capture，输出bindings.json；用于确认实际注册对象，尚未接入能力输出。

央视频capture单宿主32955退出0，5294上下文后traversal_finished，但plan_methods和registrations均空，证明注册方法未被执行路径纳入。已新增遍历线索：getMethods调用方法视为注册写候选；ReflectionProtocols识别Method.invoke的Method值来自Map.get时的可达线索；已安装Java Bridge仅对实际公开成员启动带WebView/bridge对象上下文的反射路径遍历。仍不直接输出新业务能力。完整测试会话78194，日志 /tmp/webview-enumeration-transport-validation.log，需收取终态；下一步复测实际绑定，并为新增入口追踪补隔离负例。

央视频实际transport探针61174退出0，5444上下文后traversal_finished，识别genInjectJS并捕获1个Map，绑定BusinessCommonJSApi。新增调用端候选输出：要求installed context、invoke的Method来自同一个实际Map、invoke目标与注册对象id/type相同，仅输出公共且带对应运行时注解的成员；明确registered_candidate、argument_compatibility=not_proven、registration_key_collisions=not_proven_absent，不声称调用一定成功或无覆盖。新增安装/目标/Map隔离及注解可见性测试。初次编译因record accessor错误失败，已改job.path()；正在 /tmp/webview-enumeration-emission-validation-2.log 重新验证，尚未用实际App验证新增输出。

## 带参数反射构造器

用户继续目标后，核对当前 ReflectiveFactories 仍仅支持空参数构造器，以及 GPT-6.1 Sol 的 news/adcore-wrapper-factory.md 所述 Context/boolean 构造路径。新增完整 Class[] 签名查找、实际 Object[] 元素传递、引用类型检查以及 Integer/Boolean 拆箱。Boolean.TYPE 与 Integer.TYPE 解析为精确 primitive Class。只接受公开、具体类的精确声明构造器，数组未知写入或不支持的参数转换保留未知。

新增 ParameterizedConstructorFixture 验证不同宿主实际 WebView 参数捕获、错误引用类型、未装箱参数和数组未知写入。原有测试发现 Object[] 曾误作 Class[]，已修复。完整 capabilitySelfTest、compactReportTest、shadowJar 通过，日志 /tmp/webview-ctorargs-tests2.log。

已启动 test/runs/current-ten-180-ctorargs，命令会话 58315，日志 /tmp/webview-ctorargs-ten.log，165/173/178 秒，冻结 JAR。当前尚未读取终态与评分。不得将构建通过当作召回达标。后续先收取该会话，再执行 scripts/score_batch.py。目标保持 active，未提交 commit。

ctorargs 批次 58315 已退出0，完整评分完成（77106已收取）。专项48/70，最长168.55秒。腾讯新闻 Settings 从239到249/384，B1264/1698、C248/313不变。FreeReels S316/390，C281/595。其他指标见 test/runs/current-ten-180-ctorargs/batch-score.json，未达标。

追加修正反射分配点身份。DexFlow 对 Class.newInstance 与 Constructor.newInstance 的返回表达式保存 DEX offset，ReflectiveFactories 已有的分配标识会携带该位置。新增同宿主两个不同 WebView 构造参数测试，确认两个反射创建点不合并。完整 Java 回归/报告/构建通过 /tmp/webview-reflect-sites-build.log。已启动 current-ten-180-reflectsites 冻结批次，须收取终态评分。

腾讯新闻评分器固定排除的记录实为 message_handler，278条属于 H5JsApiScriptInterface，另5条属于小说子类（去重后共282条）。已读 docs/validation/news/novel-generic-prompt-reflection-certificate-source-v1.md，其 registration_name=null 明确是不适用，通道为已安装 Chrome 的 onJsPrompt。现有 reflectInstalledTransport 要求注解和同一 Map 的 provenance，不能覆盖这个动态 getMethod 分派。下一步应按该证据核对实际客户端→router→target→同一 Method 和参数数组的链条、监控转发包装和支持的参数类型，再实现通用识别及评分。不能仅因注册名为空就直接放行，不能将任意公共方法当成已绑定成员。

reflectsites 批次56041已结束并完整评分（60712收取），48/70，最长169.79s，腾讯新闻B1264/1698 C248/313 S249/384，FreeReels S316/390 C281/595。源码证据表明 prompt 分派限制参数为 String/int/boolean/JSONObject，当前已有 novel.d 的343公共候选来自注入接口字段路径，不能据此宣称 prompt 通道有效。评分尚未放宽。

用冻结 reflectsites JAR 编译并执行现有 XiguaBrowserV20ServiceTrace（仅诊断），会话27701退出0，83.76秒、8229上下文、3604待处理，仅3条 webview_operation。BrowserScene 构造器已访问，Scene.dispatchCreateView 和 SceneLifecycleDispatcher.onActivityCreated 已访问，但 BrowserScene.onCreateView/onActivityCreated 和 WebXWebView 构造均未访问且阶段待处理样本无该方法。初步应追查 Scene 虚分派的实际接收者，不再仅依赖全包提速。test/decompiled/xigua-1/sources/com/bytedance/scene/Scene.java:764-766 的 dispatchCreateView 直接调用抽象 onCreateView。

诊断原文件 /tmp/webview-current-xigua-trace.json，日志 /tmp/webview-current-xigua-trace.log。已将带正确冻结版本标记和JAR哈希的副本保存到 test/runs/current-ten-180-reflectsites/xigua-single-host-trace.json。旧探针内部冻结版本字段为 v20，仅是历史标签，副本已更正。该诊断只给单宿主35秒，不是全包召回证据。当前无运行进程，无commit。

西瓜进一步核对：单宿主trace中Scene.dispatchCreateView的三个接收者中，一个是实际NavigationScene，另两个是unresolved_collection经Record.mScene所得field_object。RecordStack.java:28-29返回new ArrayList(this.a)，SyncAllSceneStateOperation也复制集合。DexFlow此前仅处理add/addAll，不处理Collection复制构造器，eval(new)的原生构造器也未传播元素。

新增标准ArrayList/LinkedList/HashSet/LinkedHashSet/Vector的精确(Collection)V复制语义。DexFlow记录$contentsAll，eval实际new时从其构造器参数复制当前已知元素。限定标准类精确签名，容量构造器及App自定义类不推断。新增CollectionCopyFixture验证返回对象、两个不同输入集合及其WebView隔离、容量和自定义类负例。完整capabilitySelfTest/compactReportTest/shadowJar通过（/tmp/webview-collection-build.log）。

已启动 current-ten-180-collection 冻结批次，session66274，日志/tmp/webview-collection-ten.log。165/173/178秒。尚待收取终态并评分，不能预先声称真实召回改善。下一步复测西瓜单宿主，检查Collection复制后BrowserScene具体接收者是否进入dispatchCreateView/onCreateView。无commit，目标active。

collection十包66274正常结束且已评分93969收取。专项47/70，最长168.76秒，西瓜仍B30/65 C0/420 S192/278。未证明集合复制带来真实召回提升。单宿主对照78112退出0，80.87秒、7786上下文，仍只有3个webview_operation，BrowserScene.onCreateView和WebXWebView尚未到达，Scene.dispatchCreateView接收者仍包括从未解析集合所得field_object。原始/tmp/webview-collection-xigua-trace.json及.log。

为区分单宿主35秒预算不足和持续语义缺口，新增临时/tmp/XiguaExtendedTrace.java（基于现有诊断，增加navigation与Scene方法跟踪，内部285秒、宿主230秒，外部295+2秒）。冻结使用current-ten-180-collection/analyzer.jar。运行会话33380，输出/tmp/webview-extended-xigua-trace.json和.log，正在运行。此为中间诊断，不能作为全App3分钟验证。后续应先收取现有会话终态。无commit，目标active。

长预算诊断33380退出0，总276.40秒，20316上下文，第一阶段丢弃5089，仍仅3条webview_operation。NavigationScene.onCreateView已执行，BrowserScene.onCreateView和WebXWebView未执行。NavigationSceneManager.o执行1个上下文，构造PushOptionOperation，但NavigationSceneManager.r、PushOptionOperation.execute、Record.newInstance、RecordStack.g均未执行，也不在阶段待处理列表。r摘要已解码但没有入队。该证据比单纯加时更支持参数转发相关性缺口。原始/tmp/webview-extended-xigua-trace.json及.log。

源码NavigationScene.createRootSceneIfNeeded将实际Scene传给manager.o，o构造PushOptionOperation并调用r，r直接/延迟调用Operation.execute。现有callbackCarrier要求捕获idx.component或Activity字段，会排除捕获自定义Scene而实现相关接口的对象。移除此先验字段门槛，仍要求具体对象类型、实现相关方法及接口契约，并由relevantOnArguments检查实际调用转发路径。不是分配对象即执行。完整Java回归/报告/构建通过（/tmp/webview-callback-carrier-build.log）。尚需补一项不捕获系统组件字段的独立端到端回归，并核对实际App收益，不能仅凭推断确认其为唯一根因。

已启动 current-ten-180-carrier 冻结批次，会话85123，日志/tmp/webview-carrier-ten.log，165/173/178秒。待收取并评分，无commit。

carrier十包85123已结束并完整评分58548收取，专项47/70，西瓜三类未改善。新增CustomStateCallbackFixture，回调仅捕获普通业务对象，业务对象持有WebView，验证实际转发的回调产生能力、另一个被ignore的回调不产生能力、两个WebView不混淆。完整Java回归/报告/构建62606通过，/tmp/webview-custom-state-build.log。

新XiguaCarrierTrace基于冻结current-ten-180-carrier/analyzer.jar运行94672，退出0，85.13秒、7603上下文。直接检查证明PushOptionOperation.execute索引相关=true、callbackCarrier=true、manager.r相关=false但在这次诊断已执行1个上下文。事实从旧诊断3条增加到110条，含56 setting、18 callback、3 bridge（另有操作/移除）。说明前一步确实推进路径，全包尚缺足够进度。不要以stage_visited字符串包含方法名判断已执行方法，因为参数和对象id也带方法名，后续必须按前缀/竖线前键匹配。

单宿主事实对全西瓜审核集评分命中B4/65 C18/420 S15/278，仅是单宿主诊断，不能回填全包指标。结果 test/runs/current-ten-180-carrier/xigua-single-host/{trace,capabilities,score}.json。下一步应核对该宿主自己的预期成员及缺少的包装委托，考虑组件摘要或优先推进已经绑定到实际自定义组件的宿主，避免扩散无关根。当前无运行会话。目标active，无commit。

carrierpriority试验43770已退出0、评分61685收取。优先具体callbackCarrier参数导致番茄B6/12 C9/16、携程B2644/3970等回落，西瓜无提升，故已撤回该调度提示及对应优先级断言。保留已验证的接口转发相关性修正和CustomStateCallbackFixture。

西瓜单宿主缺口中包含WebChromeContainerClient 27条、WebViewContainerClient23条。事实的接收者类型为android.webkit.WebView。源码BrowserScene.onCreateView通过固定布局inflate再p1查询findViewById(2131169353)，ArticleBrowserScene.o1返回2131558789。/tmp/LayoutIdentityProbe.java实读APK该布局r/dwt.xml，NestedScrollWebView已读出但所有节点id=null。/tmp/XmlAttributeProbe.java证实属性名字符串被清空，android:id的resource仍为0x010100d0，type1引用值正确。

修复ApkInventory布局解析：优先用Android id属性资源0x010100d0识别节点id，resource缺失时保留文本id回退。自定义资源即使命名id也不误当android:id。新增三个回归，完整Java自测/报告/构建77264通过（/tmp/webview-xml-ids-build.log）。实际APK探针复核NestedScrollWebView.id=2131169353，其他节点id也恢复。未涉及App硬编码。

已启动current-ten-180-xmlids冻结十包40319，日志/tmp/webview-xmlids-ten.log，165/173/178秒。待收取评分，再做西瓜单宿主对照。当前实际召回提升未验证。目标active，无commit。

xmlids十包40319已结束、评分5738已收取。专项48/70，最长169.51秒，搜狐B605/703 C1636/1724 S421/501已过三项80%，西瓜仍B30/65 C0/420 S192/278。单宿主46917完成85.46秒、6695上下文，18callback，首次访问WebXWebView构造和d方法各2上下文，但IWebviewManager.createContainer接收者未解析。原始/tmp/webview-xmlids-xigua-trace.json和.log。源码WebXImpl.a通过WebXEnv.get→getManagerClazz→反射构造，仍需核对字段和Class值传递。

新增共享纯类型模板缓存。callbackCarrierTypes移至每APK索引，receiverRelevance缓存类型/方法的结构结果与诊断（含负结果），实例字段相关性每次仍按宿主heap检查。截断摘要和过期结果不缓存。FragmentActivationFixture验证负缓存后字段变化仍生效、同类型两个实例/两个宿主隔离及截断负例；CustomStateCallbackFixture验证冷/热缓存完整facts相等。完整Java自测/报告/构建57175通过，日志/tmp/webview-relevance-cache-build.log。

正在运行current-ten-180-relevancecache冻结十包61670，165/173/178秒，日志/tmp/webview-relevancecache-ten.log，尚待收取评分。另发现FreeReels四个Unity宿主全包遍历已结束但未构造WebPlayerHandler，源码AdUnitViewHandlerFactory从ModuleConfiguration的类表反射工厂创建，应追查实际Class来源，不应增加无绑定全局接口枚举。临时通用单宿主探针/tmp/SingleHostProbe.java已编译，可传APK、宿主、输出、摘要过滤字符串；尚未执行。无commit，目标active。

relevancecache十包61670与评分30240已收取。专项48/70，最长169.56秒，搜狐B538/703较xmlids605回落，主要缺口未改善，不能宣称真实提速/召回收益。共享模板的独立语义隔离回归通过。

补充反射null接收者正常返回语义：Class/Constructor实例API中的显式null分支抛异常，不再吞掉同一union内已解析构造器的正常结果；真实unknown分支仍保留不确定性（目前仍整体UNKNOWN）。完整回归20329通过。随后新增纯构造捕获摘要，限定无分支/截断、this字段直接参数/常量赋值及同样纯的父构造器，已同步materialize的构造器不再重复入队；其余构造器正常执行。回归95872通过，purecapture十包54277结束，评分71700运行中。

通用单宿主探针/tmp/SingleHostProbe.java两次Unity诊断89660/76662均退出0，约36秒、223上下文、遍历结束。后一次保留完成前host引用，可读visited/heap。WebViewApp._currentApp和Configuration来源未解析，工厂createViewHandler已访问3次，但Class.newInstance接收者未知，不能凭全局同接口实现枚举归属。GPT-6.1 Sol unity-reflective-source-chain.json全部12条源码SHA/文本复核一致。输出/tmp/webview-unity-probe.json。

西瓜单宿主97675退出0，158.98秒，68callback但仍为Scene实际Client，无Container包装Client；WebXEnv构造mManagerClazz已是实际WebviewManager Class，WebXImpl.a字段因无关HashMap构造器导致blanket bodyEffects规则变unknown。进一步限定构造捕获：无分支完整摘要、字段仅一次IPUT且在最后invoke之后、直接参数/常量/cast，允许捕获已知末尾赋值；保留之后有调用/字段读取/多次写入等保守未知。新增tail/early时序正负例，完整回归38642通过。冻结诊断JAR test/runs/current-terminalcapture-diagnostic/analyzer.jar已保存，未执行后续探针。原始长诊断/tmp/webview-webx-probe.json。

当前另试启动共享状态预算，Manifest Application预算由固定1秒改为剩余预算1/12且最多8秒，保留100ms复制时间。此前西瓜启动仅2上下文即超时、共享18项，FreeReels也启动超时。目标是以一次共享初始化减少各宿主重复工作，仍需真实对照验证。完整回归80747通过。current-ten-180-bootstrap8十包刚启动，165/173/178秒，日志/tmp/webview-bootstrap8-ten.log。无commit，目标active。

purecapture评分71700已收取，专项47/70，最长170.83秒，番茄C13/16，搜狐B540/703，西瓜仍C0/420。bootstrap8评分26618已收取，专项47/70，最长168.80秒，番茄C恢复16/16，搜狐B554/703，其他主要缺口不变。启动共享状态西瓜从18项增至13922项，但每宿主复制成本增加；FreeReels启动约0.90秒自行结束，仅共享2项，Unity全局App对象仍未知。

共享static reflection结构查询缓存已移至每APK索引，宿主deadline仍先检查，固定图预算不确定性原样复用并在各宿主重现诊断。新增跨engine预算缓存/未缓存超时回归。另修复Class、Constructor、Method语义值的check-cast：它们的type字段代表目标类/声明类，不能被运行时包装类型覆盖；不兼容强转保留unknown诊断。增加Class表Map.get→cast Class→Class.newInstance回归，以及Constructor强转、错误String强转负例。完整回归10899通过。reflectioncasts十包51295/评分66587均已收取，专项47/70，最长169.11秒，主要缺口未改善，不能宣称现实召回收益。

新增FieldHeap不可变启动Snapshot及各宿主独立写入/删除overlay，Snapshot共享字段索引，枚举采用只读合并视图不复制全堆。ApplicationBootstrap安装该快照，Map/Array/Collection对象内容仍独立复制。FieldHeapFixture补充覆盖/删除/恢复/compute/clear/双宿主隔离/共享索引只建一次/预算中断不发布半成品；完整Java回归55864通过（首次编译缺Snapshot.keySet，已修复后全量通过）。sharedheap十包98161已结束，评分正在运行，日志/tmp/webview-sharedheap-score.log。

Metadata遗漏22项完成逐条声明与方向复核，新增docs/validation/metadata-api-index/METADATA_22_REVIEW.{json,md}及review-22-dex/*.json。使用当前7个APK重新提取类、签名、flags、annotations及APK SHA。5项签名/声明类错误，3项响应方向，5项平台Callback辅助方法范围问题，3项分派器评分语义，3项存在端点但指定宿主绑定未证，2项跨框架归属未证及1项未定义集合。Turing GPT-6.1 Sol记录11个源码SHA全部匹配。没有改原始Metadata、分母或评分器，也没有将争议项当作通过。临时提取器/tmp/MetadataMembersProbe.java，生成脚本/tmp/write-metadata-review.py。

当前正在补静态反射负向索引：在APK固定callers图上反向求潜在Lookup/Invoke可达集，仅用于排除必不可达方法；在集合内仍执行原128节点有界查询，不新增反射猜测。新增无反射路径不再做前向搜索的回归。构建67873运行中，尚不能宣称验证通过。无commit，目标active。

sharedheap与reflectionnegative批次及评分已完成，均47/70，最长分别168.36s和170.36s；主要缺口没有改善。private Activity helper不再独立作为根，实际private调用仍保留；PrivateActivityRootFixture及完整回归通过。privateroots十包47/70，最长169.39s，携程B3419/3970、C368/444超过80%，S303/391未达标，其余主要缺口仍在。

西瓜实际worker JFR保存在/tmp/webview-xigua-worker-profile.jfr，live采样发现mutationOverrides同签名扫描的大量subtype查询。改为每APK反向继承图+每owner后代集，保留原byShape顺序、private/static/final排除；候选逐方法对照原算法，完整check/shadowJar通过95595（28s）。进一步缓存不可变hierarchyMethods/contractMethods模板，完整check/shadowJar通过21972（26s），host参数/字段未进入共享缓存。

current-ten-180-overrideindex因新样本列表四个patched APK路径写错，4包启动失败，整批不得用于验收；其余6包结果保留为诊断。/tmp/webview-overrideindex-xigua-probe.json用了旧BrowserActivity包名，0上下文，不是有效诊断。已从上一轮command恢复全部精确APK路径，新current-ten-180-hierarchytemplates批次正在运行，相同165/173/178秒与每包8CPU；正确宿主com.ixigua.browser.specific.BrowserActivity单宿主诊断7777运行中，输出/tmp/webview-overrideindex-xigua-correct-probe.json。无commit，目标仍未达标。

hierarchytemplates十包35354与评分2621已收取：48/70，最长168.81s。携程仍B3419/3970 C368/444 S303/391；西瓜B30/65 C0/420 S192/278；搜狐B540/703 C1626/1724 S433/501。不能宣称全部达标。有效西瓜单宿主7777为135.81s、两轮24002上下文、72callback，仍没有Container包装回调。

祖先集合缓存替换(type,base)布尔缓存，避免按基类反复遍历同一继承链；HierarchyReachabilityFixture新增原BFS与冷/热缓存逐项对照，完整check/shadowJar51998通过28s。ancestor诊断70985完成125.82s，72callback，直接传入已知WebviewManager Class的反射工厂可返回对象，但从实际WebXImpl getter链求值仍unknown；仅诊断，不回填全包。

修正实例字段读取的显式null分支：null抛异常不产生正常字段值，未知接收者仍保留；check-cast保留数值0的null标记，避免与字符串"0"混同。ParameterizedConstructorFixture包含nullable/unknown/null-only与强转负例，完整check/shadowJar56250通过。根据JFR evalInner原1199行567个采样，新增每方法分配表达式到构造调用列表的共享模板，维持原顺序和精确receiver相等条件，CollectionCopyFixture对照全扫描且验证不同分配点不混合；完整29587通过。current-ten-180-allocationtemplates十包57126和WebXExpressionProbe诊断18442正在运行，均冻结相同JAR，探针单独8CPU。

allocationtemplates十包57126与评分92103已完成47/70，最长167.64s；西瓜索引33.46s（privateroots48.10s），新闻整包78.79s。携程B3419/3970 C383/444 S329/391已过三项80%，耗时167.01s；搜狐B556/703距80%差7项，其他主要缺口仍未解决。

有效WebXExpressionProbe18442完成114.34s，实际getManagerClazz返回两个unknown field_object与一个实际Class的union，反射工厂将整个结果变UNKNOWN。改为保留实际Class/Constructor分支及显式unknown分支；只有未知时仍返回UNKNOWN，arrayElement同样保留未知接收者分支。ParameterizedConstructorFixture验证混合/纯未知/两个宿主和数组来源。完整56631通过28s。reflectionunion十包5744及评分79798完成47/70、最长169.30s，全包缺口尚未改善。

reflectionunion单宿主35785完成111.73s、24002上下文，首次出现WebChromeContainerClient与WebViewContainerClient各3条注册事实；原型返回known manager+null+unknown，未抹掉未知。对全西瓜审核集单宿主仅命中B4/65 C70/420 S16/278；报告及独立评分保存在current-ten-180-reflectionunion/xigua-single-host，明确diagnostic_only，不能合并入全包验收。

新增调度试验：已实际绑定具体WebView接收者的相关实例方法获得有界优先级，未解析field_object和非相关方法不获优先、不新增分析根。FieldWriterPriorityFixture及完整16037通过29s；viewpriority十包43331运行中，须根据整批结果决定保留。另新增已知非空分配/宿主/Class与null比较的精确分支，未知字段/lookup view/含null union不折叠。首次22424被ClassIdentityFactoryFixture拦截无效unionClass特化，已将额外触发限制于确有IF_EQZ/IF_NEZ方法，完整25974通过29s。尚未真实十包验收。无commit。

viewpriority十包43331与评分72459完成：47/70，最长168.95s，西瓜C由0/420升至53/420（B30/65 S192/278），主要五个Browser宿主仍没有目标callback；携程B3419/3970 C368/444 S321/391仍过三项80%。因此保留具体WebView实例方法有界优先级。Python全部45项测试通过29115（3.21s）。

nullguards冻结批次38589正在运行。另试Activity根排序：共享不可变模板先构造器再onCreate/onStart/onResume，保留全部原来合格的方法；并未按App名改变根。完整70133通过30s，ShortHostProbe94771运行中（单宿主10秒，仅诊断）。随后将非空guard的重复resolver调用收敛为每probe一次，并修正新测试DEX方法返回描述为String，lifecycle-final构建运行中。最新Java源码还未完成真实十包验证，需继续收取结果。

nullguards十包38589与评分46322完成48/70、最长169.18s。西瓜仍C53/420，携程S303/391跌回80%以下，未证实性能/召回收益，因此撤回整个非空guard特化及其新增测试，保留此前null字段正常返回语义修正。ShortHostProbe94771完成53.72s、宿主10秒4513上下文，尚无能力事实，只用于说明UI初始化链仍慢。

最终调度试验扩为已实例化、存在零参WebView getter的对象的相关实例方法优先，缓存类型性质而不缓存宿主状态；纯调度提示，不创造实例/绑定、不删除其他入口。FieldWriterPriorityFixture包含具体/未知provider负例，完整94463通过27s。current-ten-180-providerpriority十包70917运行中，冻结JAR及119个源码/评分文件SHA保存在该目录。当前保留Activity入口排序、具体WebView/provider有界优先和guard探针单次求值。

单宿主Container事实同时包含实际分配来源、unresolved collection和unknown候选，均未声称全量独立绑定验证通过；score.binding_identity_verified仍为false，真正准确性验收待完成。未创建最终commit。

providerpriority十包70917/评分80914完成47/70，最长169.97s；携程升至B3682/3970 C404/444 S345/391，但番茄C10/16、搜狐B505/703发生退步，西瓜仍C53/420。因此撤回该组provider优先及Activity入口排序，保留此前实际WebView接收者优先。完整9879 check/shadowJar通过26s，diff --check通过，最终保留版本current-ten-180-retained-final十包开始运行，相同165/173/178秒。最终源码/评分脚本119项SHA及Java/Python验证日志保存到该目录。此前各试验最佳数值不得拼接成最终结果。

最终保留版本 current-ten-180-retained-final：93417十包与13434完整评分均退出0，48/70，最长168.63秒，6/10 App三类别均≥80%。携程B3682/3970 C404/444 S345/391；西瓜B30/65 C53/420 S192/278；FreeReels B92/106 C281/595 S316/390；腾讯新闻B1264/1698 C248/313 S249/384；搜狐B540/703 C1615/1724 S433/501。此为同一最终保留源码/JAR批次，不拼接历史最佳。完整表和限制见LATEST_VERIFICATION.md。

最后复核：当前119个源码/评分脚本SHA与冻结记录一致，工作区构建JAR与验收JAR一致；Java全量check/shadowJar通过26s、Python45项通过、diff --check通过。22项Metadata复核的21个源码锚点、7个APK与DEX证据文件指纹/源码行文本全部复核一致（只证明证据身份）。报告仍为partial；绑定准确性全量独立复核未完成，有效Metadata全覆盖未获证，任务未达到最终commit条件。所有分析/评分进程已收取终态，无最终commit；按用户总工作4小时限制结束本次执行，保留可继续的代码与验证材料。

最终Metadata差集复核：当前未命中22项全部在METADATA_22_REVIEW的原22项中，无新增未复核项；对照结果metadata-review-coverage.json已保存。源码/声明复核与宿主绑定证明的边界仍保留。
