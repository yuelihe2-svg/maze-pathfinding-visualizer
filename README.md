# Maze Pathfinding Visualizer

CS6103 Section I, Fall 2026. A Java desktop project for comparing BFS, DFS,
Dijkstra, and A* on editable weighted mazes.

## Proposal

The [project proposal](docs/proposal/Maze_Pathfinding_Visualizer_Proposal.pdf)
outlines the planned scope, architecture, team responsibilities, milestones,
and acceptance criteria.

### Planned scope

- Weighted editor and seeded generation on grids up to 51 x 51. Terrain costs
  are 1, 3, and 5; movement is north/east/south/west and charges the cell entered,
  excluding the starting cell.
- BFS minimizes moves; DFS finds a valid route; Dijkstra and A* minimize travel
  cost. All successful results report both moves and cost.
- Two distinct algorithms use one immutable snapshot and share play, pause,
  single-step, speed, and reset controls. Each tick advances one processing step
  in each unfinished panel; a finished panel retains its result.
- Save a weighted map version, comparison session, and both results atomically.
  Restore history without overwriting earlier runs. Traces remain in memory.
- Run all four algorithms on preset maps with at most two concurrent searches,
  a bounded queue, cancellation, and stale-session rejection. Preset batch
  results are session-only.

CSV export and arbitrary user-selected batch sets are optional. See the PDF
for the exact metric definitions, fixtures F1-F6, and acceptance criteria.

## Build and development

Prerequisite: JDK 21 or later, with `JAVA_HOME` pointing to the JDK directory.
The compiler targets Java 21. The Maven Wrapper downloads pinned Maven 3.10.2
on first use; initial builds need internet access for dependencies.

```bash
git clone --branch dev https://github.com/yuelihe2-svg/maze-pathfinding-visualizer.git
cd maze-pathfinding-visualizer
./mvnw clean verify
java -jar target/maze-visualizer.jar
```

Windows PowerShell:

```powershell
.\mvnw.cmd clean verify
java -jar target\maze-visualizer.jar
```

For a one-command build, test, and launch on macOS / Linux:

```sh
./run.sh
```

When `JAVA_HOME` is unset, the script looks for a registered JDK 21 on macOS,
then checks Homebrew's `openjdk@21` installation. It does not change system Java
settings. For the separate commands above, make sure `java` on `PATH` is also
version 21 or later. Import `pom.xml` into IntelliJ IDEA or Eclipse as a Maven
project. Tests run headlessly; the app needs a desktop display.

SQLite JDBC remains pinned to **3.54.1.0** and bundled in the JAR by the existing
build. Database initialization, persistence, and history are not implemented yet.

## Try the starter

1. Run **BFS** on the initial weighted map: **12 moves, total cost 56**.
2. Select **Dijkstra** and run again: **14 moves, total cost 14**.
3. Choose a brush to paint walls or terrain costs **1 / 3 / 5**, or move S and G.
4. Run again to inspect the final route and explored cells. **Reset demo**
   restores the example; **Clear grid** creates an empty map.

The editor is currently 9 x 15; the model and algorithms support up to 51 x 51.
BFS minimizes moves, while Dijkstra minimizes entered-cell cost. The starting
cell is free and entering the goal is charged. Editing the map cancels the current
search and clears old results. A session ID rejects callbacks from older runs.

The current view shows a completed search in a single panel and now offers all
four algorithms. E1/E2 add seeded generation (Java API), an independent path
validator, F1-F6 fixtures, deterministic traces, cancellation, and search timing.
The integrated suite has 145 automated tests. See the
[handoff guide](docs/e1-e2-handoff.md) and [validation evidence](docs/e1-e2-validation.md).

For a headless comparison of three smaller presets, run:

```sh
java -jar target/maze-visualizer.jar --demo
```

**Still to build:** grid-size/generator controls, animated and synchronized
side-by-side playback, a bounded execution service and preset batches, SQLite
save/reload, and final release checks. CSV export remains optional.

## Project layout

```text
src/main/java/edu/nyu/cs6103/maze/
  app/          Application entry point and composition
  model/        Weighted grid, immutable snapshots, seeded generation
  search/       Algorithms, results, steps, and route validation
  demo/         Fixed weighted example (not a seeded maze generator)
  ui/           Swing editor, panels, playback, and history view
  execution/    Workers, cancellation, sessions, and preset batches
  persistence/  SQLite schema, repositories, and transactions
src/test/       Automated tests and versioned fixtures
docs/proposal/  Project proposal
docs/backlog.md Workstreams and initial integration order
```

## Shared contracts

The [E1/E2 integration guide](docs/e1-e2-handoff.md) documents the complete API.
Coordinates and neighbor order remain zero-based and NESW. Walls and costs are
stored separately; `costAt`/`setCost` and the matrix snapshot constructor preserve
the starter's `0 = wall` input/view convention. Use separate wall/cost arrays to
persist terrain underneath walls. A new empty model defaults to opposite-corner
endpoints; `DemoMaps` explicitly positions the starter example's endpoints.

Workers consume immutable snapshots. The original three-argument `search` call
remains supported through `SearchOptions`; `BfsSearch`/`DijkstraSearch` delegate
to the E2 engine. Results use `SearchOutcome`, `SearchStep.processed()`,
`frontierAdded()`, and `distanceUpdates()`. `elapsedNanos()` measures search time;
exclude it when comparing deterministic results. The UI consumes this unified
contract, while playback/service/persistence integration still requires team review.

## Team and workflow

| Member | GitHub | Proposal ownership |
| --- | --- | --- |
| Yueli He | [yuelihe2-svg](https://github.com/yuelihe2-svg) | E1 model/generation; E2 algorithms and correctness |
| Huixi Cao | [April-48](https://github.com/April-48) | E3 editor and synchronized playback |
| Boqing Xin | [jay-den-21](https://github.com/jay-den-21) | E4 execution; E5 persistence; E6 release coordination |

E6 integration and release are shared. The two long-lived branches are:

- `dev`: integration branch for ongoing development. Create feature branches
  from `dev` (for example, `feat/e1-grid-model`) and open pull requests into `dev`.
- `prod`: release branch. Promote verified changes through a pull request
  from `dev` into `prod`.

Make focused commits. In each pull request, include the affected EPIC,
validation performed, and remaining limitations. Request the rotating reviewer
identified in the proposal.

`dev` and `prod` have saved protection configurations requiring a PR, one
approval, dismissal of stale approvals, resolved review conversations, and no
administrator bypass, force pushes, or deletions. **GitHub currently marks both
rules Not enforced because of this private repository's plan.** Until an
eligible plan is enabled, these requirements are a team convention rather than
a server-enforced restriction. The settings were verified on December 7, 2026.
There are no required CI checks configured yet. Use `main` only as the retained
legacy branch; new feature PRs target `dev`, and release PRs go from `dev` to `prod`.

Agree on `GridSnapshot`, `SearchResult`, `SearchStep`, and the run/cancel and
save/load APIs before implementing dependent modules. Changes to shared
contracts should be reviewed by all affected owners.

Do not commit local databases, build outputs, credentials, or IDE-specific
settings. Record actual contributions and test results as work is completed.

## Next increments and acceptance checks

| Owner | Next increment | Acceptance check |
| --- | --- | --- |
| Yueli He (`yh6415`), E1/E2 | Implemented and tested; review contracts and integrate with E3-E5. | 145 integrated tests cover F1-F6, independent weighted optima, generation, snapshot isolation, starter adapters, traces, and cancellation. |
| Huixi Cao (`hc4839`), E3 | Add size controls and two panels sharing one snapshot and Swing timer, with Play/Pause/Step/Speed/Reset. | Each tick advances one processing step per active panel; a finished panel stays fixed; pause/step/reset stay synchronized; edits invalidate both sessions. |
| Boqing Xin (`bx2229`), E4/E5 | Extract the initial worker lifecycle into the bounded service, then add preset batches and transactional history. | Rapid edit/reset cannot display stale results; batches stay off the UI thread; reload restores the exact saved map/settings/results; a failed save leaves no partial comparison. |
| All three; Boqing coordinates, E6 | Integrate increments with tests, demo evidence, and setup instructions. | A clean checkout builds and tests; demonstrate all four algorithms, weighted maps, dual playback, cancellation, restart/history, and preset batches against D1-D7. |

Suggested order: review the contracts; develop algorithms and single-panel replay
in parallel; connect dual playback to the execution service; then add persistence
and preset batches. Keep the demo runnable after each increment.

## References

- [Java 21 SwingWorker documentation](https://docs.oracle.com/en/java/javase/21/docs/api/java.desktop/javax/swing/SwingWorker.html)
- [Red Blob Games introduction to A*](https://www.redblobgames.com/pathfinding/a-star/introduction.html)
- [Xerial SQLite JDBC](https://github.com/xerial/sqlite-jdbc)
- [Apache Maven Wrapper](https://maven.apache.org/tools/wrapper/)

Application and algorithm implementations will be developed for this project.
Document outside library use and reference material as the implementation grows.
