# Bootstrap Map certificate transfer

Frozen v20 copies a reachable startup Map's entries into each Activity Host but does not copy its `constantMapSnapshots` provenance. A subsequent static-field read returns the existing heap object immediately, so it neither re-runs the certified initializer nor restores that provenance. Integer-selector refinement consequently remains unknown despite the copied entries.

`BootstrapMapCertificateFixture` proves this boundary using an actual generic static initializer and a 200-arm factory. Compiled only against frozen `test/runs/generic-v20.jar`, it fails with an empty installed certificate set (`test/runs/generic-v21-bootstrap-certificate/before.log`). This is a snapshot transfer reproduction; it does not prove that a particular application's startup reaches that initializer.

The v21 change snapshots only certificates already valid on the startup Host whose exact object IDs occur in the successfully copied reachable Map snapshots. Installation copies that immutable set into each Host's own mutable set. It does not infer a certificate from entries, certify arbitrary pre-existing Maps, or restore certificates invalidated before snapshot. An unreachable certificate is excluded. Mutation and escape in one Host cannot invalidate another Host's independent copied state.

Regression coverage includes actual certified selection before and after transfer, two Hosts, put/clear/remove/putAll, alias writes, escaping arguments, unreachable Maps, and a populated but uncertified startup Map. Existing branched/overwritten initializer tests remain in the full suite. The model still tracks only locally observed mutation/escape: an unprocessed public static callee can access and mutate a static Map without receiving it as an argument. This change does not prove whole-program immutability or model that unresolved behavior.

`capabilitySelfTest compactReportTest shadowJar` passed in 26 seconds (`test/runs/generic-v21-bootstrap-certificate/full.log`). Production changes are limited to `ApplicationBootstrap.State`, snapshot certificate intersection, and installation. `CapabilitySelfTest` registers the new fixture. No global relevance expansion, budget increase, or unknown receiver fanout is introduced.

Actual Xigua first-break verification remains a separate required diagnostic. `test/diagnostics/XiguaBrowserV20ServiceTrace.java` is prepared against frozen v20 and observes actual ServiceManager/Factory/Scene jobs, static service fields, Map certificates, pending stages, and cached summaries. It will run only after the ten-application batch ends, under the existing 115-second cooperative/120-second external window and eight CPU/16 GiB limits. Synthetic restoration is not reported as application recall improvement.

A separate small-index actual-body diagnostic also reproduces the transfer boundary. `SelectedFactorySnapshotProbe` indexes only the three actual packaged service-manager/factory classes, invokes the source-confirmed constant input, snapshots the resulting static Map, then invokes the same method on an installed Host. Frozen v20 initially creates the exact factory but returns unknown after installation with no certificate. The current v21 jar preserves the original Map object's certificate and returns the actual factory allocation at offset 572 after installation. Each run takes approximately 2.5 seconds. This deliberately invoked entry does not establish that real Manifest startup or the actual Browser Activity reaches the same state.

Artifacts:

- `test/runs/xigua-v21-selected-snapshot/before.json`, SHA256 `b188afe7e4e1afc758c961c10407e9adffcab0d4cd5163c25a56ea00196cb35e`.
- `test/runs/xigua-v21-selected-snapshot/after.json`, SHA256 `fac476eaec1b312c44633ce9a0991372ff2178d3f7fc45bdf57a45344418a9dd`.

Compile `test/diagnostics/SelectedFactorySnapshotProbe.java` against frozen v20, then use the same selected APK classes, exact method descriptor and constant input documented in `xigua/v19-selected-service-factory-replay.md`. Replace the diagnostic class with `SelectedFactorySnapshotProbe`; use frozen v20 for the baseline and the current built jar for the patched run. No production class directory overlays either jar.
