# Sohu Video v21 callback receiver source review

Independent GPT-6.1 Sol review of 1,415 callback rows in the 2,804-row generic-v20-reviewed-facts/sohuvideo.jsonl. No capability output, evaluation report, score or holdout was read. No production code, original facts or old freeze was changed. Sources under /HDD/d3008/WebViewBench/WebViewBench-predecompiled/sohuvideo-1 were read-only.

The original sample is sohuvideo-1 10.2.55, sohuvideo_10.2.55_contains_patched.apk. generic-ten-samples.json and build.json agree on APK SHA-256 07780de1d6d08e62da19fc2a98eaa4f53796cf7d3f02d8c0bebb02f3b3aa07a2. No APK substitution was made.

All 1,415 original callback rows have complete original row identities, original canonical JSON hashes, declaring descriptors and concrete source installation/delegation evidence. Source-visible receiver types are confirmed for 1,415 rows; receiver-type unknowns in this scope are zero. The review does not close all original host-to-fragment lifecycle paths or establish whole-APK coverage. Existing host evidence is retained and source/runtime instrumentation conditions remain material.

There are 296 corrections and 132 independently added branch/stage delta facts. Every original row remains in the view. No positive was made negative, and every original complete declaring signature is unchanged. Corrections comprise 242 actual receiver/dispatch fixes plus 54 download-listener dispatch annotations. Original row dispatch classifications are 1,310 virtual entries, 51 real explicit-super bodies and 54 download listeners.

Concrete distinctions were verified as follows:

- WebViewFragment initView calls virtual initWebViewClient/initChromeWebViewClient, then reads the client fields into actual setters. Exercise and Pgc override those factories, so their actual receiver types are ExerciseWebViewFragment$c/$b and WebViewPgcFragment$c. Generic BaseWebViewClient and Progress declarations are preserved for inherited bodies; overridden onPageFinished calls retain explicit_super bodies separately from child entries.
- ng declares video Chrome methods but is not the constructed client at these host sites. Actual ProgressVideoEnabledWebChromeClient or ExerciseWebViewFragment$b receivers retain ng declarations. Exercise b invokes the real ng onReceivedTitle body with super. VideoEnabledWebView retains and forwards the same setter argument rather than allocating another client.
- SohuWebView initializes its concrete anonymous $1 extending abstract SohuWebViewClient. Close wrappers later replace it with a separate concrete SohuCloseWebView$1. Both true source-installed receivers are retained. Parent SSL facts identify early anonymous $1 and 24 independent delta rows represent the later Close client inheriting that SSL declaration.
- The 108 NBSWebViewClient facts use actual receiver identities rather than their declaring parent. Initial SohuWebView$1 real super calls are marked explicit_super for onPageStarted/legacy onReceivedError; unoverridden request-error bodies remain inherited. Another 96 delta rows represent later Close-client inheritance. Facebook WebDialog installs f; QFWebViewDialog allocates its concrete webapp.a and passes that same object through the NBS setter.
- SohuProgressWebView creates anonymous $1 in mChromeClient and passes it through initData to the actual Chrome setter. Its parent SohuWebChromeClient callback facts identify that concrete receiver. SohuWebView$2 and SohuCloseWebView$2 are actual DownloadListener objects, not Chrome clients; they and the core/QF download callbacks remain positive with explicit download_listener dispatch.
- Sina web_type 1/2/3 allocates ya2/va2/xa2 and forwards the selected field unchanged. Abstract wa2 callback facts use actually installed xa2 as the primary inherited branch. Real share/login parent onPageFinished/onPageStarted super bodies and inherited modern-error callbacks appear in independent delta rows. The parent request-URL body is inherited by xa2; overriding ya2/va2 bodies were not mechanically treated as parent calls. The three NBS parent callbacks likewise retain all three actual receiver branches. The Sina branch additions total 12 delta rows.
- All 891 instrumentation Chrome-wrapper facts retain actual concrete receiver e. NBSWebLoadInstrument really constructs new e(defaultWebChromeClient), retains the preceding client as a delegate and installs e under its network/WebView/instrumentation conditions. e is not replaced in the oracle by the class of its delegate or method superclass. Its early original clients also remain represented.

Every correction has full old/new rows, both canonical JSON SHA-256 values, APK hash, reviewer, reason, source_counterevidence and based_on_report=false. Canonical JSON uses ensure_ascii=False, sort_keys=True, separators=(',',':'). Each source excerpt has file SHA-256 and exact lines. The original audit includes unchanged rows, not only corrected cases. Separate delta and unknown files are present; unknown.jsonl is empty.

Validation: scripts/apply_oracle_corrections.py accepted all 296 corrections; freeze_oracle.union_sources(require_append_verdicts=True) accepted all 132 delta rows with no identical-row collapse. All 1,415 audit rows were checked for retained installation/listener setter evidence and source hashes were checked again. The final reviewed view preserves the complete input byte-for-byte. This is source receiver/dispatch verification, not an analyzer improvement or full runtime binding proof.

During commentary, the reviewer mistakenly carried Mango's com.sina.weibo.sdk.web.WebActivity$4 identifier into the Sohu discussion. The first Sohu enumeration already contained h.c and did not contain $4. The suggestion that the Sohu input changed was incorrect and withdrawn. Current generic-v20, committed generic-v20 and generic-v19 inputs have matching SHA-256 bcfe16d0d816395accc31d34ac7845964350d38e6a7126ebdd452d1117bee914. Unknown=0 follows the source declaration/installation audit, not the absence or disappearance of an identifier.

Final stable artifacts:

- Corrections SHA-256: c8d28addbf678ed8a28850756832fc0f6cf807c47dbe05748e28f57bcc09990a.
- Audit SHA-256: 562560a16d57db876216e601f464b10232d0267e2e09a44e4a584b9983f56ffb.
- Delta SHA-256: 6aaf09e5add6b2ea1d296ae6e29b252e50b8b0de1338cada51f4e15482f1be22.
- Corrected original view SHA-256: 356b192e6ef2515ef2e1998263484fcb31ec46e0f281e036b2e7f576e82c2c1c, 2,804 rows.
- With-delta candidate SHA-256: 6ec65eb5b1db126a46fe6e0951363f06e9597944b1b528a864958c58084a68c4, 2,936 rows.

Use v21-callback-receiver-reviewed-view-final for the final candidate. The earlier v21-callback-receiver-reviewed-view directory is retained as a preliminary materialization before expanding explicit Sina branch excerpts; it is not the final candidate. No prior freeze is overwritten. Final hashes are ready for freezing under the source-visible receiver/declaring-body/dispatch scope above.
