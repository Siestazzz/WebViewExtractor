# Metadata 22 项核对

当前 APK 的声明与注解已重新提取；下面逐项列出源码核对结论。原始 Metadata、70 项分母和评分器均未修改，争议项不自动加分或剔除。

| 序号 | 分类 | 结论 |
|---|---|---|
| 14 | benchmark_signature_error | 实际为 call(IBridgeContext,JSONObject)，不是 Metadata 中的三个参数；修正签名仍须证明指定宿主绑定。 |
| 15 | endpoint_exists_binding_unresolved | BridgeMethod 注解与方法存在；尚不能证明 WebViewActivity 上实际注册该业务处理器。 |
| 17 | benchmark_signature_error | execute 的参数为三个 String，() 不能作为无参精确签名计分。 |
| 18 | benchmark_signature_error | openBrowser 的参数为一个 String。 |
| 19 | benchmark_signature_error | openWebview 的参数为一个 String。 |
| 23 | endpoint_exists_binding_unresolved | 当前 APK 有带 JavascriptInterface 的 getClientInfo；其他宿主命中不能证明 NewsMainActivity 归属。 |
| 24 | endpoint_exists_binding_unresolved | 当前 APK 有带 JavascriptInterface 的 getBasicInfo；指定宿主的组件安装与对象绑定仍未闭合。 |
| 26 | benchmark_owner_error | 当前 APK 没有 Metadata 指定的 BaseWebChromeClient 类；实际声明是 ProgressVideoEnabledWebChromeClient。 |
| 33 | direction_scope_mismatch | JsBridgeModule.a(String) 调用 evaluateJavascript，是 native 到 JS 的发送端；不能计为 JS 可调用导出方法。 |
| 34 | direction_scope_mismatch | JsCallParser.d 构造响应并调用 JsBridgeModule.a；属于返回结果链。 |
| 35 | dispatcher_scoring_scope | a(JsCallParser) 是实际消息分派器，通过 AndroidJsInterface.callMethodParams 进入；不是独立 JavascriptInterface。需要分派能力模型和宿主绑定证据。 |
| 36 | dispatcher_scoring_scope | bytedcert.getSdkInfo 分支调用 d(JsCallParser)，当前方法体为空；可以描述注册候选，不能伪称为有行为的直接 JS 导出。 |
| 37 | dispatcher_scoring_scope | bytedcert.network.request 分支调用私有 g；命名消息处理器与直接 JS 导出应使用不同评分契约。 |
| 38 | direction_scope_mismatch | 静态 o 解析响应字符串并调用 JsCallParser.d；不是独立入站端点。 |
| 52 | framework_ownership_unresolved | CommonModule.getDeviceInfo 属于 HippyMethod/Promise；尚无指定 WebView 宿主的跨框架绑定证明。 |
| 53 | framework_ownership_unresolved | 同名引擎存在两个不同包；实际 handleJsbridge 是 mobileqq 引擎的私有 helper，参数为腾讯 WebView。不能按简单类名归属到另一引擎。 |
| 55 | undefined_capability_set | H5 plugin bridge set 未枚举成员、签名或集合边界，无法据此验收；仍保留原分母并明确未解决。 |
| 62 | callback_contract_mismatch | d() 是私有辅助方法，未实现平台回调签名。 |
| 63 | callback_contract_mismatch | f() 是私有初始化辅助方法，未实现平台回调签名。 |
| 64 | callback_contract_mismatch | n(WebView,String) 是 shouldInterceptRequest 调用的辅助函数，不能当作另一个平台回调。 |
| 65 | callback_contract_mismatch | o(String,Map,String) 是请求处理辅助函数，不能当作独立平台回调。 |
| 66 | callback_contract_mismatch | p(WebResourceResponse) 是私有响应转换辅助函数，未实现平台回调签名。 |

详细签名、APK SHA、源码行号与文件 SHA 见 [METADATA_22_REVIEW.json](METADATA_22_REVIEW.json) 和 [review-22-dex](review-22-dex)。

已对 GPT-6.1 Sol 的 Turing 记录复核 11 个源码文件，哈希一致 11 个。这份记录证明源码来源，不自动证明 Metadata 的指定宿主归属。
