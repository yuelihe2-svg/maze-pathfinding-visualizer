# E6 candidate packaging and release acceptance

Boqing coordinates packaging and evidence. All required E1-E5 functionality is
implemented, including E3's synchronized playback and history controls. The
313-test suite covers the integrated component workflow, configurable batches,
ordered-waypoint planning, optimal waypoint ordering and route search replay. A package passing
automated checks is a candidate; D1-D7 still require the native desktop evidence
and actual member reviews listed below.

## Build a candidate

From a **clean, committed Git checkout** with JDK 21+ and Git on PATH:

```sh
java tools/PackageRelease.java
```

The command works from the repository root and uses the current Java runtime
for Maven and child JVMs. It runs `clean verify`, the algorithm demos, a real
two-process persistence check, and a second build and headless launch from the
extracted source ZIP. It rejects dirty source, a changed HEAD, a mismatched JAR
revision, missing test reports, failed/skipped tests, and failed smoke checks.
Maven's normal cache/settings apply; the first build needs network access.

Output is `target/release/maze-visualizer-COMMIT.zip` plus `.zip.sha256`.
The bundle contains source, runnable JAR, setup instructions, logs, test reports,
per-file SHA-256 values, rendered UI evidence and `release.properties`. It includes no user database.
Checksums establish file integrity; they are not a signing or approval mechanism.
The source/build revision is consistent, but byte-for-byte reproducible ZIPs are
not claimed: logs, timings and build timestamps vary.

CI runs this same command on Java 21 and 25 and uploads an artifact for each.
Choose artifacts from the intended **dev commit** when rehearsing a candidate
or the promoted **prod commit** when distributing a release;
a pull-request artifact can identify GitHub's temporary merge commit. Check the
full revision in `release.properties` against the workflow run. CI artifact
retention is 14 days, so download the agreed candidate for submission.

## Acceptance register

Fill in the observed outcome, reviewer and evidence on the agreed candidate.
Do not turn an unperformed manual step into a pass based on automated tests.

| Criterion | Available evidence | Remaining release gate |
| --- | --- | --- |
| D1 build and launch | Packager rebuilds extracted source and launches its headless demo; setup and DB paths documented. | A member other than Boqing builds and opens the desktop window from a clean extracted copy, recording OS/JDK/revision. |
| D2 weighted search | E1/E2 fixtures F1-F6, independent validator/oracle, JUnit reports and packaged demos. | Huixi reviews Yueli's correctness evidence on the selected candidate. |
| D3 synchronized interaction | Implemented and component-tested: 12 ordered pairs, one clock, shared controls, unequal completion and view invalidation; rendered layouts inspected. | Native desktop mouse/keyboard pass and teammate interaction review. |
| D4 execution and batches | Bounded-worker, delayed cancellation and stale-callback tests; 12-row batch and process-demo logs. | Huixi verifies conflicting controls, cancel and result presentation in the integrated GUI. |
| D5 atomic persistence | JDBC rollback/foreign-key tests, real process restarts and UI save/reopen/load/rerun checks preserve historical values. | Yueli reviews restored inputs/results and the team rehearses the desktop workflow. |
| D6 handoff and contributions | Setup, module guides, sample inputs, test evidence, contribution register and prepared slide/demo script. | Each member confirms actual contributions and rehearses their part. |
| D7 release consistency | JAR manifest, source ZIP comment, logs and checksum manifest identify one commit. | All E1-E6 items reviewed, no core blockers, all three members sign the same final candidate. |

## GUI and demo checklist

Record expected and observed outcomes, candidate revision, reviewer, platform,
and an evidence file/link for every performed step.

| Case | Expected outcome | Observed / reviewer / evidence |
| --- | --- | --- |
| Edit and generate | Size/seed controls and costs 1/3/5 work; both panels share one immutable map. | PASS: model/component checks, 51×51 render; native review pending. |
| Algorithm pairs | Every distinct pair works; on the weighted preset BFS has 4 moves/cost 16 and Dijkstra/A* have 6 moves/cost 6. | PASS: all 12 ordered pairs; native review pending. |
| Shared controls | Pause freezes both; Step advances each unfinished panel once; speed changes both. | PASS: controlled clock and real component buttons; native review pending. |
| Unequal completion | Finished panel retains its path/counters while the other continues. | PASS: per-tick fixed-side assertions; native review pending. |
| No path and error | Clear outcomes and absent path metrics; comparison never waits indefinitely. | PASS: service/playback outcomes and no-path component view; native review pending. |
| Edit/load/reset during work | Old playback stops and late success/error callbacks cannot alter the new view. | PASS: delayed worker, late load, save/edit and generation cancellation checks; native review pending. |
| Save/restart/load/rerun | Exact terrain, paths and metrics reload; rerun appends history without changing the original. | PASS: component reopen plus separate JVM restarts; native review pending. |
| Preset batch and cancellation | Twelve rows; completed rows retained, unfinished rows cancelled; interactive editing blocked while active. | PASS: controlled E4 delays and integrated UI control guards; native review pending. |
| Clean extracted launch | Another member follows only the packaged instructions and opens the desktop app. | PASS: automated source rebuild/headless launch. Second-member desktop check pending. |

Evidence: `ComparisonPlaybackTest`, `VisualizerPanelTest`, E1/E2/E4/E5 suites,
`validation/restart.log`, `validation/source-build.log` and `validation/ui-rendered/`
in each package. The macOS desktop process was launched during implementation;
the automation tool could enumerate Java but could not attach to its window.
No native click sequence or teammate approval is claimed from that attempt.

The prepared [presentation outline and demo script](presentation.md) supplies
expected answers, timing and technical questions. Demo order: Yueli explains the weighted answers and Dijkstra/A*; Huixi demonstrates
editing, shared controls and unequal completion; Boqing demonstrates cancellation,
save/restart/load/rerun and preset batches. Rehearse the sequence on one candidate
before recording presentation material.

The configurable-batch extension adds 36-map/144-search CSV evidence at
`validation/batch/`, and two further component renders. Manual acceptance should
also exercise Random seed, Randomize seeds, configured runs, summary denominators
and the CSV file chooser/overwrite prompt. Automated exports and statistics have
passed; native chooser interaction remains pending. See [experiment details](batch-experiments.md).

Final sign-off: **pending** for Yueli, Huixi and Boqing. Record names, date, full
commit, package SHA-256, review evidence and any non-blocking limitations here
when those checks have actually been performed.

Waypoint extension: component tests exercise click/coordinate entry, reordering,
per-segment inspection, exact order optimization, original/optimized result
switching, search replay/seek, map invalidation, errors and cancellation.
Independent Floyd-Warshall and exhaustive-permutation oracles check the optimizer;
shared bounded-worker tests reject late route callbacks and batch conflicts.
Candidate renders include ordered/optimized routes, search replay and terrain-cost
labels at normal and minimum window sizes. The package also runs both waypoint
examples. Native mouse/keyboard acceptance of optimization, replay and the shared
cost-label toggle remains pending; routes are session-only and are not saved to
the comparison history database.
