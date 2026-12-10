# Maze Pathfinding Visualizer

CS6103 Section I, Fall 2026. A Java desktop project comparing BFS, DFS,
Dijkstra, and A* on editable weighted mazes.

## Start here

- [Latest proposal](docs/proposal/Maze_Pathfinding_Visualizer_Proposal.pdf): scope, ownership, milestones, and acceptance criteria.
- [E1/E2 API guide](docs/e1-e2-handoff.md): model, generation, search, replay, and integration contracts.
- [E1/E2 中文接入指南](docs/e1-e2-quickstart.md): runnable example and E3/E4/E5 integration checklist.
- [E4/E5 integration guide](docs/e4-e5-handoff.md): bounded workers, cancellation, preset batches, and transactional SQLite history.
- [E3 interface and acceptance](docs/e3-handoff.md): complete desktop workflow, playback, history, and UI test evidence.
- [Configurable experiments](docs/batch-experiments.md): random seeds, size/terrain sweeps, grouped statistics and CSV export.
- [Waypoint planning](docs/ordered-waypoints.md): manual and exact optimal visit order, cost comparison, recorded search playback, bounded background planning, segment inspection and API examples. Route persistence remains a future stage.
- [Validation evidence](docs/e1-e2-validation.md): fixtures F1-F6, independent correctness checks, and measured optimization results.
- [Backlog](docs/backlog.md): workstreams and integration order.
- [Candidate packaging and release checklist](docs/release-checklist.md): one-command distribution, evidence, and remaining D1-D7 gates.
- [Contribution evidence](docs/contributions.md): module ownership, implementation links, and outstanding reviews.
- [Presentation and demo script](docs/presentation.md): slide outline, walkthrough, expected results, and technical questions.

## Build and run

Use JDK 21 or later and point `JAVA_HOME` to it. The compiler targets Java 21;
Maven Wrapper downloads pinned Maven 3.10.2. The first build needs internet access.

```sh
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

On macOS/Linux, `./run.sh` builds, tests, and launches. If `JAVA_HOME` is unset,
it checks registered macOS JDK 21 installations and Homebrew `openjdk@21` without
changing system settings. Import `pom.xml` into IntelliJ IDEA or Eclipse.
Tests run headlessly; the desktop app needs a display. For a headless preset demo:

```sh
java -jar target/maze-visualizer.jar --demo
```

For the packaged comparison/save/reopen/rerun/batch demonstration, choose a local
database path (the directory and schema are created on first use):

```sh
java -jar target/maze-visualizer.jar --experiments-demo data/experiments.db
```

This appends two comparison records and runs a 12-row session-only batch. Reusing
the database retains previous history. The desktop app opens `data/maze-history.db`
relative to the terminal's working directory, creating its directory/schema on
first launch. Save is explicit. Use `--database PATH` to select another file;
the Saved comparisons tab shows its absolute location.

The CI workflow builds and tests on Java 21 and 25, checks persistence across
separate JVM launches, and rebuilds the extracted source. It uploads candidate
ZIPs with source, JAR, logs, test reports, commit identity and SHA-256 values.
From a clean committed checkout, create the same package locally with
`java tools/PackageRelease.java`; output is under `target/release/`.
See the release checklist for the remaining GUI and team acceptance gates.

## Try the current app

1. Choose two distinct algorithms, then **Compare**. The initial 9 × 15 demo
   gives BFS **12 moves / cost 56**, versus Dijkstra/A* **14 moves / cost 14**.
2. Both results become ready together. Use shared **Play/Pause**, **Step**,
   speed, **Reset replay**, or **Show result**. A completed side stays fixed.
   Drag **Replay** to move backwards or forwards through both traces. Seeking
   pauses playback; **Play** resumes from the chosen step.
3. Click or drag on either grid with wall, terrain **1/3/5**, start or goal
   brushes. Edits stop replay, cancel work, and clear both old results.
   **Eraser · 1** removes walls and weighted terrain, restoring plain cells
   without moving endpoints. **Undo/Redo** keeps up to 100 map changes; a whole
   drag is one change. Use **Ctrl/Cmd+Z** and **Ctrl/Cmd+Shift+Z** while working
   on the map (Windows/Linux also support **Ctrl+Y**). Generating, clearing and
   loading maps can also be undone; restored maps need a new comparison.
4. Set rows/columns (1–51), seed, passage probability and terrain, then
   **Generate**; **Random seed** fills a new seed that can be copied and reused.
   **Empty grid** uses the selected size. **Load preset** provides
   fixed examples, including a weighted detour and an unreachable map.
5. Give a computed comparison a name and **Save comparison**. In **Saved
   comparisons**, inspect metrics/versions, page or sort results, and **Load
   selected**. Loaded paths/metrics are historical; **Rerun selected** computes
   new replay data. Saving the rerun appends history and keeps the original.
6. In **Batch experiments**, enter sizes, seeds, passage probabilities and
   terrain modes, then **Run configured batch**. Defaults produce 36 maps and
   144 searches. **Randomize seeds** fills a reusable list; **Run preset batch**
   retains the original 12-row example. Inspect **Summary by condition** and
   **Export CSV** for either table. **Cancel work** retains completed outcomes;
   interactive controls are disabled during a batch. Export before closing.
7. Open **Route planning**. Click open cells to add up to eight numbered waypoints,
   or enter zero-based row/column coordinates. Reorder with **Move up/down**;
   **Move selected** changes a point's coordinates. Choose A* or Dijkstra and
   **Manual order** or **Optimize order**, then **Plan route**. Optimization finds
   the exact minimum-cost order with fixed S/G and retains the original list.
   Compare original/optimized costs and switch **Show** to inspect either route.
   Use **Play/Pause**, **Step**, **Reset replay**, **Show result**, speed and the
   **Replay** slider just as in Comparison. Replay shows recorded searches one
   leg at a time, with the same frontier/explored/path colors. Select a segment
   row to pause and isolate its final path; **Show all segments** displays the
   whole route. Switching original/optimized routes resets playback.
   **Cancel route** stops planning. Route results are session-only;
   visit **Comparison** to edit walls, terrain or endpoints. Replacing a map,
   including map undo/redo, clears waypoints; painting a wall removes points there.

Both grids share one editor model and consume immutable snapshots. Generation,
search and storage run off the EDT. Moves are NESW and charge the entered cell, excluding start.
Terrain uses a neutral background: only costs 3/5 are labeled by default; unmarked
ordinary cells cost 1. **Show all costs** also labels 1, across Comparison and Route
planning. Costs are centered in cells; S/G and waypoint markers take priority,
with their costs available on hover. Tiny cells also use hover details. Search-state colors are
yellow frontier, light-blue explored and blue final path; completed route legs
use thin gray lines during replay. Toggling labels does not change results or playback.
BFS minimizes moves; Dijkstra/A* minimize cost; DFS promises a valid route.
All algorithms support deterministic replay steps, metrics-only execution, and
cancellation. The suite has **313 tests**, including independent path and optimum
checks; see the linked validation evidence for limits.

| Owner | GitHub | Completed / remaining work |
| --- | --- | --- |
| Yueli He (`yh6415`) | [yuelihe2-svg](https://github.com/yuelihe2-svg) | E1/E2 implemented and tested; shared-contract review and integration remain. |
| Huixi Cao (`hc4839`) | [April-48](https://github.com/April-48) | Planned E3 owner: editor, generator controls, dual playback and history are now integrated and component-tested; native interaction review and presentation remain. |
| Boqing Xin (`bx2229`) | [jay-den-21](https://github.com/jay-den-21) | E4/E5 implemented and tested; E3 completion/integration and E6 packaging coordinated in this workstream. Peer review remains. |
| All; Boqing coordinates | — | E6: complete core workflow, packaged evidence, extracted-source/restart checks and demo script available; native GUI checks and member sign-off remain. |

SQLite JDBC **3.54.1.0** is bundled. `HistoryService` initializes and accesses the
database on a bounded background worker. Each save atomically records an immutable
map version, a comparison session, and both results. Reload restores exact maps,
paths, metrics, timestamps, and stored versions; traces stay in memory. Configured
batches and CSV export are available; batch results remain separate from SQLite
comparison history.

## Layout and contracts

`src/main/java/edu/nyu/cs6103/maze/` contains `app`, `model`, `search`, `demo`,
`ui`, `execution`, and `persistence`. Automated tests and versioned inputs are
under `src/test`; the proposal and integration documents are under `docs`.

Workers consume immutable `GridSnapshot`s; the editor owns `GridModel` on the EDT.
Walls and terrain are separate. Starter adapters (`costAt`/`setCost`, encoded
matrix imports, `BfsSearch`, `DijkstraSearch`, and the three-argument search call)
remain supported. Persist separate wall/cost arrays to retain terrain under walls.
Results use `SearchOutcome`; replay uses `processed`, `frontierAdded`, and
`distanceUpdates`. Exclude elapsed time from deterministic comparisons. Read the
[API guide](docs/e1-e2-handoff.md) before integrating dependent modules.

## Collaboration

Create feature branches from `dev` and open feature PRs into **dev**. Promote
verified releases through **dev → prod**. `main` is retained as a legacy branch.
Keep commits focused, identify the EPIC and validation in each PR, and request
the proposal's rotating reviewer. Shared-contract changes need affected owners'
review; keep the demo runnable throughout integration.

`dev` and `prod` have saved rules requiring PRs, one approval, dismissal of stale
approvals, resolved conversations, no administrator bypass, and no force pushes
or deletions. **GitHub marks these rules Not enforced on the current private
repository plan** (verified December 7, 2026). They remain team conventions until
enforcement is available; no CI check has been made a required branch rule.

Do not commit databases, build outputs, credentials, or IDE settings. Record actual
contributions and test results. References: [SwingWorker](https://docs.oracle.com/en/java/javase/21/docs/api/java.desktop/javax/swing/SwingWorker.html),
[A*](https://www.redblobgames.com/pathfinding/a-star/introduction.html),
[SQLite JDBC](https://github.com/xerial/sqlite-jdbc), [Maven Wrapper](https://maven.apache.org/tools/wrapper/).
