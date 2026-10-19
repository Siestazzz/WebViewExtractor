# Mango TV callback receiver review, v21

Independent GPT-6.1 Sol source review of all 645 callback rows in the 2,601-row generic-v19-reviewed-facts/mango.jsonl. No capability output, tool evaluation, score, or holdout was read. Production code, original facts and old freezes are unchanged. Source evidence is read-only under /HDD/d3008/WebViewBench/WebViewBench-predecompiled/CNVD-2026-23052.

The original APK identity remains MangoTV 9.3.0, SHA-256 65533b5fb593db4179791fd028865e53342c729b7228f73d820b0b65afe397f5. samples.json names 芒果TV_9.3.0_vuln.apk and the predecompiled build.json matches its hash. No patched sample was substituted or claimed.

The source audit establishes concrete installed or actually delegated receiver identity at the available source installation/delegation sites for 645 original rows. It does not independently close every original Activity-to-fragment/factory lifecycle chain, prove execution of every client member, or cover the entire APK. Original host evidence is retained. Receiver-type unknowns within this narrowly defined audit scope are zero; the separate unknown file is present and empty. Missing runtime patches, reflection, host lifecycles and dynamic modules are not inferred from these counts.

There are 284 hash-bound corrections, 163 independent source deltas, and no rejected or removed original rows. The original full declaring descriptors remain unchanged. Dispatch classifications for original rows are 607 virtual entries, 15 real explicit-super body calls, six concrete client delegates, and 17 lifecycle delegates. Parent body execution remains positive and separate from concrete virtual entry. No superclass declaration was mechanically substituted for an actual receiver.

The main distinctions are:

- The three Imgo/XWeb RootWebView constructor families really allocate and install baseline RootWebViewClient/RootWebChromeClient objects. Later subclass initialization replaces them with anonymous clients. The 159 original baseline facts remain positive with an explicit constructor installation phase; 159 new independent delta facts identify the anonymous receiver inheriting the same parent declaration. Baseline installation is not evidence that a baseline parent object survives completed subclass initialization or receives later page callbacks.
- Four Pangle host groups install anonymous concrete clients rather than z/zx objects. The 80 parent-declared facts identify actual TTWebPageActivity$1/$6, TTVideoWebPageActivity$1/$9 or playable bp$c$2/$3 receivers as appropriate. Fifteen parent bodies are called with explicit super by an override; these remain positive and tagged explicit_super. The inherited members retain their actual parent declaration descriptors. The TTVideoScroll host uses its source-visible parent construction path.
- BridgeWebView really installs nested a/b clients extending the MGAdPlus parent clients. LandWebActivity installs its concrete a extending tb.b. LoadingWebActivity CommonWebFragment returns an anonymous JsBridgeWebChromeClient subclass. Diana AppService installs its concrete a inheriting the MoWebViewClient request overload. These implementations are corrected independently from the declaring method owner.
- Money ProgressWebView installs its inner WebClientImpl clients and retains fragment b/c clients as actual delegates. The fragment callbacks are classified delegated. CustomWebActivity and am.a$w register lifecycle callback objects forwarded by ImgoAdWebView; their receiver identity is preserved and classified delegated_lifecycle rather than direct framework installation.
- WebViewContainer initializes concrete c and conditionally replaces it with f when the URL isVFullScreen=1. Both genuine installed receivers are retained: the four original c entries gain an installation-phase annotation and four independent f delta facts preserve their inherited c declaration. Existing f-specific custom-view callbacks remain unchanged.
- BaseWebView initially installs its own a Chrome client before Page/Service replacements. Those two existing baseline facts are retained with phase annotations. Toyger setters accept only their own concrete clients and forward the same checked parameter; those existing receivers are retained.

Every audit/correction/delta row includes source file SHA-256, exact line ranges and source excerpts. Every original callback has its original canonical JSON hash, calculated with ensure_ascii=False, sort_keys=True and separators=(',',':'). The correction ledger contains complete old/new rows and both hashes, APK identity, reviewer, reason, counterevidence and based_on_report=false. The delta file is separate and has explicit positive verdicts. No branch is inferred from analyzer results.

scripts/apply_oracle_corrections.py accepted all 284 corrections. freeze_oracle.union_sources with require_append_verdicts=True accepted all 163 new delta rows. All source hashes were checked again, and the original Mango input plus earlier Ctrip154 snapshot hashes remained unchanged.

Stable artifacts:

- Input SHA-256: 5e0c780e0cc4b2be451cd7f402b4d06f1cc8af9660f3cb6c9f9c235fd3485bc7.
- Corrections SHA-256: 74e77e123fa31d0a3e4ebb94bd14fb71bf194d1eb5888c2c9f5f447ea196d508.
- Audit SHA-256: 8bfea14669c5261ba51aba5e6c9de86835d67a5cb575ba0d3b68e21d27b02bec.
- Independent delta SHA-256: b6dd4fa44f96f1bc1fead4d6c09f486ea307c5be51cb57eabdf622cb44e371e7.
- Corrected original view SHA-256: 60a442bf5e9a94058c74df45e0f473a1c03bd4b2bdb3b8394c653514e0b82e9e, 2,601 rows.
- With-delta candidate SHA-256: 09888a889d999d3763730cdc8524b351d4d271f23777ea2182d13e4a7ee364e4, 2,764 rows.

The reviewed-view directory preserves the full original input and ledger. Its with-delta.jsonl and with-delta-manifest.json are a candidate view, not an altered old freeze. These stable hashes are ready to freeze only under the explicit source-visible receiver/declaration/dispatch scope described above.
