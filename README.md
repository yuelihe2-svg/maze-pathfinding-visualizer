# Maze Pathfinding Visualizer

CS6103 Section I, Fall 2026. A Java desktop project for comparing BFS, DFS,
Dijkstra, and A* on editable weighted mazes.

## Current status

E1 and E2 now have an implemented model/search core: validated weighted grids,
immutable snapshots, seeded maze generation, BFS/DFS/Dijkstra/A*, deterministic
replay data, cancellation, and independent route validation. The 120 automated
tests cover F1-F6 and randomized maps. Team review of the shared contracts is
still pending; E3-E6 application integration remains to be implemented.

Start with the [E1/E2 integration guide](docs/e1-e2-handoff.md) and
[validation evidence](docs/e1-e2-validation.md).

The source of requirements is the [revised proposal](docs/proposal/Maze_Pathfinding_Visualizer_Proposal.pdf).
The supplied PDF is preserved unchanged and is labelled "Revised December 8, 2026".

## Required functionality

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
git clone https://github.com/yuelihe2-svg/maze-pathfinding-visualizer.git
cd maze-pathfinding-visualizer
./mvnw clean verify
java -jar target/maze-visualizer.jar --demo
```

Windows PowerShell:

```powershell
.\mvnw.cmd clean verify
java -jar target\maze-visualizer.jar --demo
```

The headless demo compares all four algorithms on three sample maps and checks
each successful route independently. On the weighted sample, BFS reports 4
moves/cost 16 while Dijkstra and A* report 6 moves/cost 6. Without `--demo`, the
JAR prints usage. GUI startup and database initialization await E3-E5 integration.
Xerial SQLite JDBC is pinned to **3.54.1.0**, as specified in the proposal.
Import `pom.xml` into IntelliJ IDEA or Eclipse as a Maven project.

## Project layout

```text
src/main/java/edu/nyu/cs6103/maze/
  app/          Application entry point and composition
  model/        Weighted grid, immutable snapshots, seeded generation
  search/       Algorithms, results, steps, and route validation
  ui/           Swing editor, panels, playback, and history view
  execution/    Workers, cancellation, sessions, and preset batches
  persistence/  SQLite schema, repositories, and transactions
src/test/       Automated tests and versioned fixtures
docs/proposal/  Original revised proposal
docs/backlog.md Workstreams and initial integration order
docs/e1-e2-*    Integration contracts, algorithm explanations, validation evidence
```

## Team and workflow

| Member | GitHub | Proposal ownership |
| --- | --- | --- |
| Yueli He | [yuelihe2-svg](https://github.com/yuelihe2-svg) | E1 model/generation; E2 algorithms and correctness |
| Huixi Cao | [April-48](https://github.com/April-48) | E3 editor and synchronized playback |
| Boqing Xin | [jay-den-21](https://github.com/jay-den-21) | E4 execution; E5 persistence; E6 release coordination |

E6 integration and release are shared. Use a feature branch such as
`feat/e1-grid-model`, make focused commits, and open a pull request into `main`.
Include the affected EPIC, validation performed, and remaining limitations.
Request the rotating reviewer identified in the proposal. This is a working
agreement; branch protection is not configured by this initial setup.

Agree on `GridSnapshot`, `SearchResult`, `SearchStep`, and the run/cancel and
save/load APIs before implementing dependent modules. Changes to shared
contracts should be reviewed by all affected owners.

Do not commit local databases, build outputs, credentials, or IDE-specific
settings. Record actual contributions and test results as work is completed.

## References

- [Java 21 SwingWorker documentation](https://docs.oracle.com/en/java/javase/21/docs/api/java.desktop/javax/swing/SwingWorker.html)
- [Red Blob Games introduction to A*](https://www.redblobgames.com/pathfinding/a-star/introduction.html)
- [Xerial SQLite JDBC](https://github.com/xerial/sqlite-jdbc)
- [Apache Maven Wrapper](https://maven.apache.org/tools/wrapper/)

The model, generator, searches, and validator are project code using the Java
standard library. JUnit Jupiter is used for tests; SQLite JDBC is reserved for
E5. No external pathfinding library is used.
