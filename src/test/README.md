# Tests and remaining coverage

Put JUnit tests under `src/test/java/edu/nyu/cs6103/maze/` and versioned fixtures
under `src/test/resources/fixtures/`. JUnit Jupiter is configured in `pom.xml`.

Follow F1-F6 and E1-E6 in the revised proposal. Expected route/cost answers
must be independently checked; agreement between algorithms is not sufficient.
Separate automated algorithm/concurrency/persistence evidence from manual GUI
checklists.

Current headless tests cover snapshot isolation, invalid grids/endpoints,
neighbor order, independently known BFS/Dijkstra routes and costs, no-path and
start-equals-goal cases, deterministic traces, metrics-only mode, cancellation,
and 51 x 51 maps. Run them with `./mvnw clean verify` using JDK 21 or later.

The full F1-F6 suite, DFS/A*, generation, concurrent session integration,
synchronized playback, database rollback/restart, and release acceptance checks
remain to be implemented. Desktop startup alone is not evidence that all GUI
interactions have been verified.
