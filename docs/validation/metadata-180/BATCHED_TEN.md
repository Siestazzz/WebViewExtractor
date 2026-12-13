# 三分钟十包复核

本批次 `test/runs/current-ten-180-batched`，冻结 JAR SHA-256 为 `dc5ce52390c3f9984ce7577d1f7be5b3665de3b7fc0e9755079df5329e7914a4`。每包 8 个逻辑 CPU、16 GiB 堆，目标、硬限、外部看门狗分别为 165、173、178 秒。十包退出码均为 0，报告均为 partial。审核集按 APK 哈希匹配，复核命令为 `python3 scripts/score_batch.py test/runs/current-ten-180-batched`。后续基础解码并发改动未计入该批次。

|样本|秒|Bridge|Callback|Settings|专项|专项宿主状态|待处理 / 丢弃|
|---|---:|---:|---:|---:|---:|---|---:|
|yangshipin|41.32|17/17 (100.0%)|566/624 (90.7%)|189/229 (82.5%)|11/11|traversal_finished|0 / 0|
|fanqiexiaoshuo|167.65|6/12 (50.0%)|11/16 (68.8%)|13/21 (61.9%)|2/4|pending_deep_analysis|5989 / 0|
|freereels|167.00|92/106 (86.8%)|281/595 (47.2%)|222/390 (56.9%)|1/4|pending_deep_analysis|2307 / 0|
|mango|168.13|1185/1259 (94.1%)|739/825 (89.6%)|565/608 (92.9%)|3/3|traversal_finished|0 / 0|
|breaking-news|168.95|70/70 (100.0%)|94/94 (100.0%)|16/16 (100.0%)|0/2|budget_exhausted|0 / 8784|
|sohuvideo|169.53|403/703 (57.3%)|1008/1724 (58.5%)|295/501 (58.9%)|3/4|budget_exhausted|0 / 5514|
|xigua|167.39|30/65 (46.2%)|0/420 (0.0%)|192/278 (69.1%)|5/11|pending_deep_analysis|1465 / 0|
|news|105.86|1264/1698 (74.4%)|248/313 (79.2%)|244/384 (63.5%)|12/12|traversal_finished|0 / 0|
|txws|69.64|8/8 (100.0%)|158/190 (83.2%)|175/188 (93.1%)|1/3|traversal_finished|0 / 0|
|ctrip|167.22|2893/3970 (72.9%)|326/444 (73.4%)|275/391 (70.3%)|10/16|pending_deep_analysis|2078 / 0|

三类均达到 80% 的有 4 包。专项 48/70，比上一冻结批次多央视频的 8 项。匹配包括候选结果，未证明精确实例、实时可达性或准确率。单独复测与本表不混算。

## 专项未命中的 22 项

序号从 1 开始，按 metadata-score.json 的 rows 顺序排列，完整签名见[基准](../metadata-api-index/METADATA_ACTIVITY_CAPABILITIES.json)。

|序号|样本与条目|核对结果|
|---|---|---|
|14|番茄 showAlert|alertdialog/a.java 112–114 和 APK 都是两个参数，基准指定三个。|
|15|番茄 getShelfBooksIdAndType|getshelfbooksid/c.java 38–39 有业务注解与对应单参方法。报告命中两个 JSB3 传输入口，尚未证明该业务方法与目标实例的注册关系。宿主仍有 5989 个上下文待处理。|
|17–19|FreeReels execute、openBrowser、openWebview|JsBridge.java 176、195、252 和 APK 一致。目标宿主已有实际成员，依次接受 3、1、1 个 String，三个基准条目均明确写成零参。|
|23–24|Breaking News 两个成员|WebViewCardViewHolder.java 172–173 有两个注册点。报告仅在 ShakeWinMainActivity 找到这两个实现。NewsMainActivity 丢弃 8784 个上下文，还不能确认该卡片在目标宿主的实际安装路径。|
|26|搜狐文件选择回调|WebViewFragment.java 676、708、2742 声明并创建 ProgressVideoEnabledWebChromeClient。APK 缺少指定的 BaseWebChromeClient 声明类。另一个回调已命中。|
|33–34|西瓜 JsBridgeModule.a、JsCallParser.d|JsCallParser.java 34–40 将结果交回 JsBridgeModule.java 128 的响应方法，属于返回方向。|
|35–38|西瓜 VerifyDialogHandler.a、d、g、o|JsBridgeModule.java 82 转交解析结果，VerifyDialogHandler.java 98、297、349 分派至内部处理，391–401 为响应辅助方法。直接接口及三个成员已命中，内部处理与返回方法未作为直接导出计入。|
|52|微视 CommonModule 方法|CommonModule.java 292–293 标注 HippyMethod。未证实 Hippy 模块也注册到了该 Activity 的 WebView。|
|53|微视 WebViewPluginEngine.handleJsbridge|mobileqq/webviewplugin/WebViewPluginEngine.java 127、178 显示为私有处理方法。存在同名引擎，未证明该类与已安装客户端的绑定。|
|55|携程 H5 plugin bridge set|集合描述缺少可比较的成员或集合定义。三个具体插件类与三个成员都已命中。|
|62–66|携程 e.d、f、n、o、p|e.java 325、356、602 为私有辅助方法。654、761 定义的 n、o 由标准回调在 1028、1039 调用，n 又调用 p。标准回调自身已命中。|

至少五条与当前 APK 声明冲突。详见[符号核验](../metadata-api-index/CURRENT_DEX_SIGNATURE_REVIEW.json)以及[番茄源码和 Sol 核对记录](EXPERIMENT_STATUS.md)。内部方法不能直接充当已安装接口或标准回调。未更改基准或扩大可计分成员。

## 审核集上限与缺口

原评分器对运行时表达式和未知绑定固定判为未命中。FreeReels Settings 的 390 条中分别有 79 条与 1 条，去重后最多 310 条可命中，80% 需要 312 条。该上限假定其余全部正确。本批次命中 222 条，尚有 88 条未被固定排除的缺口。当前评分不支持通过改变分析输出单独解决上限。

FreeReels 的 Unity 播放器有 140 条客户端成员未匹配。AdUnitActivity.java 45 进入控制器，AdUnitActivityController.java 192 调用工厂，AdUnitViewHandlerFactory.java 21 从配置映射取类再构造，AdsModuleConfiguration.java 37 提供处理器类，WebPlayerHandler.java 40 创建播放视图。AdUnitActivity 的 223 个上下文已经处理完毕，报告包含反射接收者未解析、映射键未知和处理器 create 接口分派未解析，同时触及构造器捕获预算。仅延长运行时间不能保证补齐。仅凭宿主级诊断无法确定哪一个分支先丢失类型。

源码核对使用 /HDD/d3008/WebViewBench/WebViewBench-predecompiled 下对应样本和 test/decompiled/xigua-1。反编译行号用于定位，未逐个验证所有源码与 APK 的版本一致性。

## 与 Sol 的交叉核验

[Unity 工厂证据](../freereels/unity-reflective-source-chain.json)中 12 处引用逐条核对了文件 SHA-256 和对应行文本，全部相符。[西瓜浏览器安装路径](../xigua/browser-webx-assigned-container-wrapper-route-source-proof.md)的配套 JSON 所列 15 个文件与本地反编译源码哈希相符。其 BrowserScene 构造的 WebXWebView 将 this 交给配置，管理器读取同一个视图并安装包装客户端，随后页面通过设置方法更新已安装客户端的委托字段。只跟随工厂返回值会遗漏这条跨对象路径。该路径解释审核集的期待，尚未确定本次缺失最先发生在哪一步。
