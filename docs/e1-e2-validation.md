# E1/E2 validation evidence

Local validation on December 7, 2026, for Yueli He's model/search implementation.
This is implementation evidence, not a record of teammate review or full-system
acceptance. Huixi's rotating review is pending.

## Commands and environment

```powershell
.\mvnw.cmd -B -ntp clean verify
java -jar target\maze-visualizer.jar --demo
git diff --check
```

Environment: Windows, Java 24.0.1, Maven Wrapper / Maven 3.10.2. The compiler uses
`--release 21`; this run uses the installed Java 24 runtime, not a Java 21 runtime.
JUnit Jupiter 5.11.4 runs through Surefire 3.5.4. No GUI or database is needed.
The final E6 release must also be validated in the team's target environment.

| Test class | Executed tests | Result |
| --- | ---: | --- |
| GridModelTest | 16 | Passed |
| MazeGeneratorTest | 11 | Passed |
| PathValidatorTest | 3 | Passed |
| SearchAlgorithmsTest | 90 | Passed |
| StarterGridModelTest | 7 | Passed |
| SearchAlgorithmTest (starter and adapter regression tests) | 30 | Passed |
| GridPanelIntegrationTest | 1 | Passed |
| **Total** | **158** | **0 failures, 0 errors, 0 skipped** |

`clean verify` compiles the code, runs the tests, and packages the executable
shaded JAR. `--demo` exercises all four algorithms on all three presets and
independently validates each successful route. Exact elapsed timings are
intentionally not asserted. Detailed local reports are in
`target/surefire-reports/` and are regenerated rather than committed.

The original 145 tests passed against the optimized engine before consolidation.
Table-driven starter regressions now share the stronger replay assertions and
add both compatibility adapters on F1-F6 (158 tests total). Exact starter answers,
ties, cancellation, immutable results, and metrics-only behavior remain checked.
A headless EDT test paints all four algorithms' overlays, exercises brush input
and tooltips, and replaces the map with a 51 x 51 grid. This does not constitute
completed manual GUI acceptance testing.

## Versioned fixtures and independently checked answers

Inputs are in `src/test/resources/fixtures/v1/`. Coordinates are zero-based;
`#` means a wall. Minimum moves and minimum cost are separate objectives and
need not belong to the same route. DFS is checked for reachability and validity.

| Fixture | Expected answer | Independent justification |
| --- | --- | --- |
| F1-open | Minimum moves 4, minimum cost 4 | Open cost-1 grid attains Manhattan distance 4 |
| F1-obstacles | Minimum moves 8, minimum cost 8 | Blocking column 1 at rows 0/1 forces a descent to row 2 and return; route `(0,0),(1,0),(2,0),(2,1),(2,2),(1,2),(0,2),(0,3),(0,4)` attains 8 |
| F2-weighted | BFS 4 moves/cost 16; weighted optimum 6 moves/cost 6 | Straight route enters `5+5+5+1`; an outer-row detour enters six cost-1 cells. Fewer than six moves must use the straight route |
| F3-unreachable | NO_PATH, no path metrics, explored 3 | Full wall row disconnects the endpoints |
| F4-same-endpoint | FOUND, 0 moves/cost, explored 1 | No entered cell; starting terrain cost 5 is excluded |
| F5-improvement | Minimum moves 7, minimum cost 15 | Independent repeated relaxation establishes 15; route `(3,0),(2,0),(2,1),(2,2),(2,3),(1,3),(1,4),(0,4)` costs `1+3+1+1+3+1+5=15` |
| F6-boundary | 4 moves/cost 10 | Only row, traversed right to left, enters `1+5+3+1` |
| F6-maximum | 100 moves/cost 100 on 51 x 51 | Open cost-1 grid attains Manhattan distance 100 |

Every fixture runs against all four algorithms. BFS is checked against minimum
moves; Dijkstra/A* against minimum cost; every successful route passes the
independent validator. Fixed expected values are also checked with an independent
Bellman-Ford-style oracle that does not call production search/neighbor code.
Forty seeded random weighted maps exercise reachable and unreachable inputs
against that oracle.

## Evidence mapped to acceptance items

| Item | Automated evidence |
| --- | --- |
| E1.1 | Reject invalid sizes/costs/blocked endpoints; preserve weighted wall state; validate imported grids |
| E1.2 | Repeat all generator settings over nine sizes, three passage probabilities, and both terrain modes; verify connectivity and deep snapshot/array isolation |
| E1.3 | Uniform and weighted multiple-route presets; boundary and coincident endpoint tests |
| E2.1 | F1-F6, independent route validator, known minima, independent relaxation oracle, and 40 random maps |
| E2.2 | Exact repeated trace equality; replay reconstruction; deterministic ties; A* F5 cost/predecessor improvement; unreachable weighted search exhausts stale entries without duplicate steps |
| E2.3 | Trace and metrics-only deterministic fields agree for every fixture/algorithm; cancel before and during searches; preserve thread interruption |

F5 explicitly checks that A* improves cell `(3,2)` from cost 6 via `(2,2)` to
cost 4 via `(3,1)`, with the predecessor and move count updated together. That
cell enters the visible frontier once and is processed once. A separate
unreachable variant forces the queue to exhaust its obsolete entries. A grid
whose minimum terrain cost is 3 checks the scaled A* heuristic case.

F6 here covers model/search correctness at boundaries and maximum size. GUI
responsiveness, all algorithm-pair playback controls, two-worker limits,
session replacement, persistence/restart/rollback, and release packaging checks
belong to E3-E6 and still require integration testing.

## Refactoring and measurement (December 7, 2026)

Baseline: merged PR #2, commit `78a221f`. Public APIs, generator output, search
tie order, cancellation checks, and UI behavior are unchanged. The engine avoids
temporary neighbor lists, boxed BFS/DFS frontiers, redundant frontier flags,
unused frontier objects, and move-count arrays in metrics-only mode. Weighted
queue entries compare priority, heuristic, and insertion directly.

Java files under `src/main` and `src/test`, including comments/blank lines:

| Scope | Before | After |
| --- | ---: | ---: |
| Production Java | 1,187 | 1,194 |
| Test Java | 939 | 841 |
| Combined Java | 2,126 | 2,035 |
| Starter search test file (included above) | 188 | 87 |

Combined Java is **4.3% smaller**, while the duplicate-heavy starter test file is
**53.7% smaller**. This is not a 50% whole-repository reduction. Production code
grows slightly to make the allocation improvements explicit and readable; no
tests, library dependencies, wrappers, or public adapters were discarded to hit
a line-count target. The starter test scenarios were consolidated, not removed.

A separate before/after probe compared 200 maps (100 generated and 100 random
weighted/walled grids, dimensions 1-51), all four algorithms, traced/metrics-only
modes, and cancellation after five checks. All **3,200 result cases** produced
the same SHA-256 after setting elapsed time to zero, including map state, full
paths, outcomes, explored counts, frontier changes, and distance updates:
`9a60231e8a683937d6b755fa0dffcbd315e37e703af5eb764dc000a7cbec8c8d`.

Local microbenchmark: Java 24.0.1, `-Xms256m -Xmx256m`, immutable snapshots made
before measurement; 600 warm-up searches per case, seven batches of 300 searches,
three JVM processes per version. The following are medians of the three batch
medians, in microseconds/search. The weighted map uses 51×51, seed 2026, extra
passage probability 0.25, weighted terrain. Allocation uses ThreadMXBean's
per-thread allocated bytes. These are local observations, not JMH results or
cross-machine performance guarantees; timing is deliberately not a CI assertion.

| Metrics-only case | Before µs | After µs | Speedup | Allocated bytes saved |
| --- | ---: | ---: | ---: | ---: |
| Open BFS | 166.16 | 54.79 | 3.03× | 95.8% |
| Open DFS | 66.61 | 17.57 | 3.79× | 41.6% |
| Open Dijkstra | 473.96 | 194.71 | 2.43× | 74.3% |
| Open A* | 41.69 | 19.57 | 2.13× | 48.1% |
| Weighted BFS | 161.53 | 73.01 | 2.21× | 73.5% |
| Weighted DFS | 38.69 | 18.79 | 2.06× | 53.1% |
| Weighted Dijkstra | 288.64 | 205.35 | 1.41× | 63.6% |
| Weighted A* | 466.37 | 253.80 | 1.84× | 63.1% |

With traces enabled, the eight cases measured 1.20–1.80× faster with 16.0–41.8%
less allocation. This does not demonstrate a 100× improvement or measure GUI
responsiveness. The local probe source, baseline JAR, and raw CSVs are retained
in the ignored `.local/optimization/` directory of the development checkout.

The new GitHub workflow runs `clean verify` and the packaged `--demo` on Java 21
and 25. Its actual run status is recorded on the refactoring PR; branch protection
has not been changed or made dependent on these checks.
