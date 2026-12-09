# E6 candidate packaging and release acceptance

Boqing coordinates packaging and evidence. E1/E2 and E4/E5 have implementations
and automated evidence. The main unfinished product work is E3's synchronized
playback and history controls. A package passing automated checks is a candidate;
D1-D7 still require the member reviews and GUI evidence listed below.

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
per-file SHA-256 values and `release.properties`. It includes no user database.
Checksums establish file integrity; they are not a signing or approval mechanism.
The source/build revision is consistent, but byte-for-byte reproducible ZIPs are
not claimed: logs, timings and build timestamps vary.

CI runs this same command on Java 21 and 25 and uploads an artifact for each.
Choose artifacts from the intended **dev commit** when rehearsing a candidate;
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
| D3 synchronized interaction | E1/E2 sample traces and E4/E5 APIs are available. | E3 implementation and all GUI cases below; currently pending. |
| D4 execution and batches | Bounded-worker, delayed cancellation and stale-callback tests; 12-row batch and process-demo logs. | Huixi verifies conflicting controls, cancel and result presentation in the integrated GUI. |
| D5 atomic persistence | JDBC rollback/foreign-key tests; two separate JVM launches retain old values and append history. | Yueli verifies restored inputs/results, and the team performs desktop save/restart/load/rerun after E3 integration. |
| D6 handoff and contributions | Setup, module guides, sample inputs, test evidence and contribution register. | Each member confirms actual contributions and supplies their demo/presentation material. |
| D7 release consistency | JAR manifest, source ZIP comment, logs and checksum manifest identify one commit. | All E1-E6 items reviewed, no core blockers, all three members sign the same final candidate. |

## GUI and demo checklist — pending E3

Record expected and observed outcomes, candidate revision, reviewer, platform,
and an evidence file/link for every performed step.

| Case | Expected outcome | Observed / reviewer / evidence |
| --- | --- | --- |
| Edit and generate | Size/seed controls and costs 1/3/5 work; both panels share one immutable map. | Pending |
| Algorithm pairs | Every distinct pair works; on the weighted preset BFS has 4 moves/cost 16 and Dijkstra/A* have 6 moves/cost 6. | Pending |
| Shared controls | Pause freezes both; Step advances each unfinished panel once; speed changes both. | Pending |
| Unequal completion | Finished panel retains its path/counters while the other continues. | Pending |
| No path and error | Clear outcomes and absent path metrics; comparison never waits indefinitely. | Pending |
| Edit/load/reset during work | Old playback stops and late success/error callbacks cannot alter the new view. | Pending |
| Save/restart/load/rerun | Exact terrain, paths and metrics reload; rerun appends history without changing the original. | Pending |
| Preset batch and cancellation | Twelve rows; completed rows retained, unfinished rows cancelled; interactive editing blocked while active. | Pending |
| Clean extracted launch | Another member follows only the packaged instructions and opens the desktop app. | Pending |

Demo order: Yueli explains the weighted answers and Dijkstra/A*; Huixi demonstrates
editing, shared controls and unequal completion; Boqing demonstrates cancellation,
save/restart/load/rerun and preset batches. Rehearse the sequence on one candidate
before recording presentation material.

Final sign-off: **pending** for Yueli, Huixi and Boqing. Record names, date, full
commit, package SHA-256, review evidence and any non-blocking limitations here
when those checks have actually been performed.
