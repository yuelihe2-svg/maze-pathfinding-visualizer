# E1/E2 integration guide

Implementation owner: Yueli He. These contracts are implemented and tested;
Huixi's review and agreement from the dependent owners are still pending.
The unchanged [proposal](proposal/Maze_Pathfinding_Visualizer_Proposal.pdf)
remains the source of requirements.

Start with the [Chinese integration quickstart](e1-e2-quickstart.md) and
[runnable example](../examples/E1E2Quickstart.java) for generation/editing, a shared
comparison snapshot, synchronized replay cursors, cancellation, metrics-only
searches, and lossless map restoration. The example runs in CI on Java 21/25;
it demonstrates contracts without implementing the team's UI/service/database.

## Grid and generation

All coordinates are zero-based `Cell(row, column)`. Dimensions are 1-51 in each
direction. Walls and terrain are stored separately; every cell retains a cost
of 1, 3, or 5 even while blocked. Start and goal must be open and may coincide.
Invalid values throw `IllegalArgumentException` with a validation message;
null required API inputs are programming errors. The editor should display the
validation message instead of applying a rejected edit.

`GridModel` is mutable and should be owned by the Swing EDT. `snapshot()` copies
all map state into a deeply immutable `GridSnapshot`. Construct
`new GridModel(snapshot)` to edit a loaded/generated map. Snapshot constructors
and array getters make defensive copies. Workers can safely share a snapshot;
later edits cannot change it. Replacing grid dimensions means creating a new
model. Endpoint changes validate both endpoints before mutating either.

The integrated starter also supports `costAt`/`setCost` (0 means wall), boolean
change results from `setStart`/`setGoal`, and `GridSnapshot(int[][], start, goal)`.
The encoded constructor assigns hidden cost 1 to imported walls because that
format contains no underlying terrain value. Save separate wall and cost arrays
for lossless persistence. Painting a wall preserves its existing terrain;
painting cost 1/3/5 opens it. No-op starter edits retain generation metadata.

```java
import edu.nyu.cs6103.maze.model.*;

GridSnapshot generated = new MazeGenerator().generate(
        new GenerationSettings(25, 25, 2026L, 0.15, true));
GridModel editor = new GridModel(generated);
editor.setTerrainCost(new Cell(0, 0), 5);
GridSnapshot input = editor.snapshot();
```

Generation uses seeded iterative randomized DFS, then opens extra passages,
then assigns terrain. The extra-passage probability is finite and between 0
and 1; it is an opening probability, not an exact wall density. Extra openings
join at least two open neighbors. All open cells remain connected, including
even-sized and one-cell-wide maps. Endpoints default to opposite corners.
`weightedTerrain=false` gives cost 1 everywhere.

Persist the complete wall/cost grids and endpoints. For reproducible generation,
also retain all `GenerationSettings` fields and
`GenerationSettings.IMPLEMENTATION_VERSION` (currently `"1"`). A seed alone is
insufficient. Successful editor mutations clear generation metadata because the
edited map can no longer be recreated solely from those settings; earlier
snapshots retain it.

## Search API and metrics

```java
import edu.nyu.cs6103.maze.model.*;
import edu.nyu.cs6103.maze.search.*;
import java.util.concurrent.atomic.AtomicBoolean;

GridSnapshot input = SampleMaps.weightedDetour();
AtomicBoolean cancelled = new AtomicBoolean();
SearchResult left = Algorithm.BFS.search(input,
        new SearchOptions(true, cancelled::get));
SearchResult right = Algorithm.ASTAR.search(input,
        new SearchOptions(true, cancelled::get));
// In E4, run these calls on workers; the sequential calls here are a small example.
```

`Algorithm` implements `SearchAlgorithm`. Each invocation owns all search state;
enum instances are stateless. Calls are synchronous and perform no UI, database,
executor, or session management. E4 must invoke them off the EDT.

The starter's three-argument `search(snapshot, captureTrace, cancellationSupplier)`
remains as an adapter. `BfsSearch` and `DijkstraSearch` delegate to the same E2
engine. The integrated Swing starter lists all four algorithms and reads the
current result/step types. The interface now uses E4's bounded execution service,
synchronized dual playback and E5 history controls. See the [E3 guide](e3-handoff.md) and
[E4/E5 integration guide](e4-e5-handoff.md) for execution and persistence APIs.

| Field / method | Meaning |
| --- | --- |
| `algorithm()` | BFS, DFS, DIJKSTRA, or ASTAR |
| `outcome()` | FOUND, NO_PATH, CANCELLED, or ERROR |
| `path()` | Immutable start-through-goal list on success; empty otherwise |
| `pathLength()` | Optional number of moves, `path.size() - 1` |
| `pathCost()` | Optional sum of entered cell costs; excludes start |
| `exploredCells()` | Distinct processed cells, including start and goal when processed |
| `steps()` | Immutable replay steps, or empty in metrics-only mode |
| `elapsedNanos()` | Search computation/trace construction measured with `nanoTime`; excludes UI and persistence |
| `implementationVersion()` | Current algorithm implementation version, `"1"` |
| `errorMessage()` | Nonblank only for ERROR; otherwise null |

NO_PATH, CANCELLED, and ERROR have no successful path metrics: use the outcome
and optional values, not a sentinel such as cost 0. Start equal to goal returns
one path cell, zero moves/cost, and one explored cell (unless cancelled first).
Elapsed timing varies between runs and should not be compared for determinism;
the record's generated `equals` includes timing, so compare deterministic fields
explicitly. For E5, store the version alongside each result at save time.

`SearchOptions.metricsOnly()` skips allocation/retention of replay steps and
distance updates while preserving the path and deterministic metrics.
For a cancellable batch use `new SearchOptions(false, cancelled::get)`.

Cancellation checks occur before each frontier removal, including stale entries.
Either the supplier or a thread interrupt produces CANCELLED with the completed
processing count and any captured partial trace. Interrupt status is not cleared.
The supplier must be fast, thread-safe, and nonthrowing. A cancellation arriving
after the final check may race with completion; E4 must still reject callbacks
from obsolete session IDs. Errors in caller inputs are thrown. E4 can map an
operational exception into `SearchResult.error(algorithm, message)`; do not
mislabel failures as NO_PATH.

## Replay contract for E3

Before playback initialize the frontier to `{snapshot.start()}`, visited to
empty, start distance/moves to zero, and predecessor data to empty. Each
`SearchStep` has a zero-based `sequence` and represents exactly one processed
cell. Apply it in this order:

1. Remove `processed()` from the frontier, add it to visited, and increment the
   panel's explored counter once.
2. Add `frontierAdded()` cells to the frontier.
3. Apply each `DistanceUpdate`: replace the cell's predecessor, path length,
   and actual terrain cost. A cost improvement can update an existing frontier
   cell without adding it again. BFS/DFS costs describe their discovered routes;
   they are not the frontier priority.

No step is emitted for discarded stale queue entries. A traced result has one
step per explored cell, even for NO_PATH or partial cancellation. Successful
traces end with processing the goal; the goal is not expanded. Remaining frontier
cells may still be visible. The final highlighted route is `result.path()`.

`SampleMaps.presets()` supplies versioned uniform, weighted-detour, and unreachable
snapshots. Obtain fixed sample traces directly without E4 services:

```java
GridSnapshot sample = SampleMaps.weightedDetour();
SearchResult bfsSample = Algorithm.BFS.search(sample); // captures steps by default
SearchResult astarSample = Algorithm.ASTAR.search(sample);
// Feed bfsSample.steps() and astarSample.steps() to independent playback cursors.
```

The weighted sample has unequal trace lengths for playback development. Its BFS
route is 4 moves/cost 16; Dijkstra/A* choose a 6-move/cost 6 detour. The unreachable
sample produces NO_PATH after three processing steps. Do not interpret a
metrics-only result's empty steps as a completed zero-step animation. Shared
playback controls, session IDs, worker limits, and saving/loading remain the
responsibilities of E3-E5.

## Algorithm explanations for the demonstration

All algorithms use cardinal movement, exclude walls, and charge the destination
cell's terrain cost. Neighbor order is north, east, south, west. Queue priorities
and iteration order are deterministic.

| Algorithm | Frontier and correctness | Tie handling |
| --- | --- | --- |
| BFS | FIFO and discovery-on-enqueue visit layers by move count, so the first goal route has the fewest moves. It ignores weights when ordering work. | Discovery in NESW order |
| DFS | LIFO with discovery marking reaches every reachable cell if necessary and returns a valid predecessor route; it promises no optimality. | Push neighbors in reverse NESW order so north is popped first |
| Dijkstra | Minimum accumulated cost `g`; positive edge costs make a processed cell's distance final. Relax a cell when a cheaper route is found. | Earlier insertion first |
| A* | Minimum `f=g+h`, where `h=minimumTraversableCost * ManhattanDistance`. This lower bound is consistent because one move changes Manhattan distance by at most one and costs at least that minimum. | Lower `h`, then earlier insertion |

Weighted searches update both predecessor and cost on relaxation, skip stale
priority-queue entries, and stop only when a current goal entry is popped. The
consistent heuristic permits finalizing processed cells without reopening them.
F5 proves that A* replaces an initially more expensive route. `PathValidator`
independently checks endpoints, bounds, walls, adjacency, moves, and entered-cell
cost; it does not decide optimality. Tests use separate fixed answers and an
independent repeated-relaxation oracle for that.

For V cells and E cardinal edges, BFS/DFS take O(V+E) time; priority-queue searches
take O((V+E) log(V+E)) in the worst case with lazy stale entries. Search state uses
O(V+E) memory. Traces add O(V+E) records/updates; metrics-only avoids that storage.
