# Existing development prefilter result: real holder write versus Q binding

This document independently reviews the parent's already completed `fanqie-after.txt`; it starts no new analysis and does not relabel the output frozenv13. Index119.353s, bootstrap1.010s, host15.170s/2368 contexts,5524 pending.

Unlike the earlier66-context run, the actual Placeholder inherited WebView heap cell now contains concrete alternatives: fresh ReadingWebView allocated by NsCommonDependImpl.createReadingWebView and preloaded d, alongside null/unknown pool alternatives. The exact holder heap key equals the field_object ID retained in Swipe's M and used by its emitted Q registration. Thus this checkpoint has a real writer result and a stale/generic consumer binding; no different-holder-ID explanation is supported.

M is still recorded as platform-WebView field_object. Q lists the real Swipe Client members but still binds that generic field_object instead of the concrete alternatives already in the source cell. This advances the diagnostic boundary to dependency/refresh across a stored getter result, while the5524 pending contexts leave eventual rederivation unresolved. It does not establish a terminal propagation failure.

The independent Class-key factory semantic gap remains real, but cannot be described as preventing every actual ReadingWebView creation in this run: the concrete fresh allocation is already present in the heap. No source facts were deleted, no cleanup null-wrapper path was reintroduced and no production code was edited. Raw observations, exact key comparisons and development artifact hashes are in the sibling JSON.
