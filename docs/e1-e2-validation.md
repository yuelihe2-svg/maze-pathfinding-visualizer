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
| SearchAlgorithmTest (starter regression tests) | 17 | Passed |
| GridPanelIntegrationTest | 1 | Passed |
| **Total** | **145** | **0 failures, 0 errors, 0 skipped** |

`clean verify` compiles the code, runs the tests, and packages the executable
shaded JAR. `--demo` exercises all four algorithms on all three presets and
independently validates each successful route. Exact elapsed timings are
intentionally not asserted. Detailed local reports are in
`target/surefire-reports/` and are regenerated rather than committed.

The `dev` starter has been integrated while retaining both original test suites.
Its model tests explicitly place endpoints where the starter expects them; the
new model defaults to opposite corners. Determinism tests compare path, outcome,
metrics, and steps while excluding the newly recorded elapsed time. Added
regressions check starter wall/terrain adapters and no-op edits. A headless EDT
test paints all four algorithms' results in the existing GridPanel, exercises
its brush callback/tooltip, and replaces its map with a 51 x 51 grid. This is not
a claim of completed manual GUI acceptance testing.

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
