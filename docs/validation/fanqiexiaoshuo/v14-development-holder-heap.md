# Fanqie actual holder heap: development diagnostic

This run puts the parent's three-root-class writer-prefilter development build and its inner classes ahead of frozen v13. It is not a v13 baseline or acceptance run. All class-file hashes and unchanged-during-run verification are in the sibling JSON.

| Stage | Elapsed | Actual progress |
| --- | --- | --- |
| index | 127.026s | completed |
| Application bootstrap | 1.011s | 19 contexts, zero exported static heap |
| selected host | 59.978s | 66 contexts,116 pending, unfinished |

The host scheduling target was15 seconds, with a separate60-second global analysis budget. An atomic operation consumed the latter; separate stage budgets prevent bootstrap from silently eliminating the host stage as in prior invalid diagnostics.

Actual heap establishes the first available identity boundary: Swipe allocation `lazy.c@14|Activity/view:2131832912` has field M containing a generic WebView `field_object`, keyed by Placeholder allocation `Swipe.<init>@19|same Swipe receiver` and inherited base.a.a. No concrete inherited Placeholder field write was observed. Q registration was not reached/emitted in this local run, so its callback recognition cannot be tested here. The full v13 report independently proves its four callback signatures are recognized on the unknown type.

This first valid heap trace does not yet distinguish a queued/unexecuted field writer from a visited writer losing identity. A separate edge/stack diagnostic is being captured to classify that boundary; raw unresolved-map and deadline diagnostics are retained. The proved generic Class-key factory gap remains a candidate contribution, not a claimed sole actual cause. Previous two zero-job attempts remain invalid and preserved. Production code and oracle are unchanged.
