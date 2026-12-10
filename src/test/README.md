# Automated tests

Run `./mvnw clean verify` (PowerShell: `.\mvnw.cmd clean verify`) from the repo
root. JUnit Jupiter tests are under `java/edu/nyu/cs6103/maze/`; versioned fixtures
are under `resources/fixtures/v1/`.

- `GridModelTest`: dimensions, costs, walls/endpoints, deep copies, neighbor order.
- `MazeGeneratorTest`: seeded reproduction, connectivity, odd/even/single-cell
  dimensions, extra passages, and generation metadata after edits.
- `SearchAlgorithmsTest`: all four algorithms on F1-F6, repeatability, replay
  reconstruction, stale entries, weighted relaxation, metrics-only equivalence,
  cancellation/interruption, and 40 seeded randomized maps.
- `PathValidatorTest`: independently checked adjacency, bounds, walls, endpoints,
  cost excluding start, and intentionally invalid or misreported routes.
- `RoutePlannerTest`: 20 ordered-waypoint API checks covering weighted joins,
  revisits, zero-length legs, failed segments, cancellation, immutable requests,
  maximum grids and concurrent callers. An independent whole-route state oracle
  validates 80 seeded random maps for both Dijkstra and A*.
- `RouteOptimizerTest`: 8 checks for exact ordering against independent
  Floyd-Warshall and exhaustive-permutation oracles, directed entry costs,
  duplicate targets, stable ties, maximum grids and cancellation checkpoints.
- `RouteExecutionTest`: 10 shared-pool checks for off-thread work, cancellation,
  queued/late callbacks, retry, close, bounded workers, route/batch conflicts
  and optional trace delivery for manual and optimized routes.
- `RoutePlaybackTest`: 7 checks for recorded search frames, fresh per-leg state,
  bidirectional seeking, pause/reset/invalidation, failed legs and maximum maps.
- `WaypointPanelTest`: 14 EDT integration checks for map/coordinate input,
  ordering, moving/removing points, full and selected paths, unreachable legs,
  map replacement, errors, cancellation, batch guards, minimum-size renders,
  original/optimized result switching and route playback controls.
- `StarterGridModelTest`: wall/terrain adapters, encoded imports, and no-op edits.
- `SearchAlgorithmTest`: table-driven starter cases, both compatibility adapters
  on F1-F6, legacy cancellation, and shared replay/correctness assertions.
- `GridPanelIntegrationTest`: headless EDT smoke test for all four algorithms'
  overlays, editor painting, tooltips, and maximum-size map replacement.
- `ExperimentServiceTest`: bounded search concurrency, cancellation, queued and
  late callback rejection, comparison outcomes, preset batches and plans larger
  than the executor queue, with no lost rows or post-cancellation claims.
- `BatchPlanTest`: dimensions/seed/probability parsing, Cartesian products,
  exact regeneration, distinct random seeds, limits and cancellation.
- `BatchReportTest`: per-condition statistics, explicit denominators, absent
  metrics, exact 64-bit seeds, CSV quoting/UTF-8 and failed-export cleanup.
- `ComparisonRepositoryTest`: exact file-backed reload, append-only history,
  map versions, all outcomes, foreign keys, and transaction rollback.
- `HistoryServiceTest`: database work off the EDT, bounded queue rejection,
  graceful close, and exceptional completions.
- `BatchTableModelTest`: zero-valued successful metrics versus absent metrics
  for pending, cancelled, and unreachable rows.
- `ComparisonPlaybackTest`: all 12 ordered algorithm pairs, unequal completion,
  one shared clock, pause/step/speed/reset, bidirectional seeking with exact
  overlays and resumption, no path, errors and historical views.
- `VisualizerPanelTest`: real Swing components on the EDT exercise generation,
  editing, comparison, playback, save/reopen/load/rerun, pagination/sorting,
  batch conflicts, stale callbacks, database recovery/retry and shutdown;
  random-seed generation, configured batches, CSV export/retry/close and layout;
  stroke-based undo/redo, erasing, hidden terrain/endpoints, replacement maps,
  redo branching, cancellation and the shared replay slider.

`Fixtures.oracle` uses Bellman-Ford-style repeated edge relaxation, without the
production search engine, neighbor helper, queue, or heuristic. It independently
checks known minimum answers and random maps. `PathValidator` separately checks
every successful route. Algorithm agreement alone is not the correctness oracle.

See [E1/E2 expected answers and local results](../../docs/e1-e2-validation.md)
and [E4/E5 validation evidence](../../docs/e4-e5-handoff.md#validation-evidence-and-remaining-integration).
The suite has 313 tests. `target/test-artifacts/` contains headless rendered
comparison/history/batch/maximum-grid/configured-batch/summary views, plus
ordered/optimized routes, search replay and terrain-cost labels, bundled as
`validation/ui-rendered/`.
These tests do not replace native desktop input checks or the team's release
sign-off. See [E3 evidence](../../docs/e3-handoff.md).
