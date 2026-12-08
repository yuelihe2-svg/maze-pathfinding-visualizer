# E1/E2 automated tests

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
- `StarterGridModelTest`: wall/terrain adapters, encoded imports, and no-op edits.
- `SearchAlgorithmTest`: table-driven starter cases, both compatibility adapters
  on F1-F6, legacy cancellation, and shared replay/correctness assertions.
- `GridPanelIntegrationTest`: headless EDT smoke test for all four algorithms'
  overlays, editor painting, tooltips, and maximum-size map replacement.

`Fixtures.oracle` uses Bellman-Ford-style repeated edge relaxation, without the
production search engine, neighbor helper, queue, or heuristic. It independently
checks known minimum answers and random maps. `PathValidator` separately checks
every successful route. Algorithm agreement alone is not the correctness oracle.

See [expected answers and local results](../../docs/e1-e2-validation.md).
Concurrency, persistence, GUI controls, and full release tests belong to E3-E6
and are not covered by this test suite.
