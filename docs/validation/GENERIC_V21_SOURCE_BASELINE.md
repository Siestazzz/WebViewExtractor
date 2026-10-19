# v21 source oracle and unchanged-v20 baseline

The v21 development oracle contains 16,735 evidence rows across ten exact APKs. This is not a sealed holdout or proof of whole-APK coverage. No new production run is represented by these results.

Starting from the frozen v20 oracle, independently reviewed, hash-bound corrections were applied to Mango (284 rows), Ctrip (4 dispatch annotations), and Sohu (296 rows). Original rows and complete correction ledgers remain under `generic-v21-receiver-corrections/`. Source-positive additions are Mango 163, Sohu 132, and FreeReels 106. No original evidence row was deleted to improve a metric. FreeReels retains its prior corrected history; its older full snapshots were not appended again. Global configuration and incomplete later Taurus expansion remain separate.

`generic-v21-reviewed-input-manifest.json` records corrected inputs; `generic-v21-reviewed-facts/manifest.json` records the immutable union and input hashes. Receiver review establishes the concrete installed/delegated receiver and declaring body within its documented scope; it does not establish every host lifecycle path. Explicit-super implementations and early installations remain positive.

The following scores use the **unchanged frozen v20 reports** with scoring version 7 and the new v21 development oracle. Changes from previously published v20 scores are source-evidence/schema changes, not analyzer improvements.

| App | Bridge | Settings | Callbacks |
|---|---:|---:|---:|
| Mango | 1185/1259 (94.12%) | 565/608 (92.93%) | 739/825 (89.58%) |
| Sohu | 504/703 (71.69%) | 491/501 (98.00%) | 1572/1724 (91.18%) |
| FreeReels | 87/106 (82.08%) | 209/390 (53.59%) | 265/595 (44.54%) |

Raw scores are in `generic-v21-source-baseline/`. Candidate-inclusive recall is shown; explicit-only counts remain in the JSON. FreeReels has 80 settings facts whose runtime-expression equivalence the scorer cannot establish; those remain in the denominator. Host and capability precision, deep-audit coverage, sealed holdouts, and repeated isolated performance measurements are separate acceptance requirements. These scores do not pass those gates.

Reproduce each row from the repository root, substituting the package and oracle basename:

```sh
python3 scripts/evaluate.py --report test/runs/generic-v20/com.freereels.app/capabilities.json --oracle docs/validation/generic-v21-reviewed-facts/freereels.jsonl --out /tmp/freereels-v20-on-v21-source.json
python3 -m unittest discover -s scripts -p 'test_*oracle*.py'
```

All 13 oracle infrastructure tests passed after the freeze. Production v21 implementation validation and ten-App measurements remain pending; they must compare v20 and v21 against this same oracle.
