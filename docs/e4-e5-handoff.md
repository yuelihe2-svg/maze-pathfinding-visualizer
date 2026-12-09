# E4/E5: execution and experiment history

Implementation owner: Boqing Xin (`bx2229`). E4/E5 services and automated checks
are implemented and connected to E3's dual playback and history controls.
Yueli is the planned reviewer of execution/persistence evidence. Full GUI acceptance
and E6 release sign-off are separate from the checks below.

## Run the working example

Build with JDK 21+ and the checked-in Maven Wrapper:

```sh
./mvnw -B -ntp clean verify
java -Djava.awt.headless=true -jar target/maze-visualizer.jar --experiments-demo data/experiments.db
```

On Windows use `.\mvnw.cmd` for the build. The Java command is the same. The
example computes BFS/A* on the weighted preset (costs 16 and 6), saves both
results, closes its services, opens fresh services against the same file, loads
the saved comparison, reruns the restored map as a new history entry, and runs
all four algorithms over all three presets. It checks that old history is
unchanged, map versions are reused, and batch rows do not become saved history.
The final line is `All E4/E5 experiment checks passed.` followed by the database
path. Failure produces a nonzero exit code. CI runs the packaged example on
Java 21 and 25; the schema and JDBC driver are included in the JAR.

The Swing app has a **Batch experiments** tab with preset/configured run controls,
individual results, condition summaries and CSV export.
While a batch is active, interactive run/edit/reset controls are disabled.
Cancel retains completed rows and labels every unfinished row `CANCELLED`.
Closing the application cancels the active session. Results remain in memory
until exported; [the experiment guide](batch-experiments.md) defines parameters
and statistics. Batches are not saved as SQLite comparison history.

## E4 API and lifecycle

`ExperimentService` owns exactly two search threads and a queue with 16 pending
slots. Rejection never runs computation on the caller. One service is shared
by interactive searches, comparisons, and batches for a window. At most two
consumer tasks drain a validated plan of up to 200 maps / 800 runs; there is no
one-task-per-row submission that would overflow the queue for large batches.

| API | Behavior |
| --- | --- |
| `startSearch(snapshot, algorithm, listener)` | Single-algorithm API for CLI or alternate views; the integrated UI uses comparisons. |
| `startComparison(snapshot, left, right, listener)` | Two distinct algorithms use the same immutable snapshot; captures traces. |
| `startPresetBatch(listener)` | Twelve rows: all four algorithms for each `SampleMaps` preset; omits traces. |
| `startBatch(samples, listener)` | Four metrics-only runs per supplied snapshot; requires 1–200 unique map IDs. Generation is separate background work via `BatchPlan`. |
| `cancel()` | Cancels pending/running jobs; retains completed rows; publishes a final cancellation snapshot. |
| `invalidate()` | Edit/load/reset: cancels work and rejects all old callbacks, including results already computed but waiting on the EDT. |
| `current()` / `isBusy()` | Immutable current state for UI decisions. |
| `close()` | Invalidates callbacks, interrupts searches, and shuts down the pool. |

Interactive work may replace interactive work. A running batch cannot overlap
an interactive session, and starting a batch while another session is busy
throws `IllegalStateException` with a message for the UI. Cancel or finish the
existing session first. Invalid inputs are checked before replacing a session.

Each `SessionUpdate` has the service's session ID, mode, start timestamp,
immutable run rows, and cancellation flag. An empty `Run.result()` means pending
or running. `finished()` means every row has an outcome; it does **not** mean
every outcome is successful. A finished comparison's `comparison()` returns the
`ComparisonResult` accepted by persistence. Single runs and batches are rejected
by that conversion. Runtime search failures become `ERROR`, never `NO_PATH`.

The default constructor dispatches callbacks to the Swing EDT. For a CLI,
`new ExperimentService(Runnable::run)` is sufficient when callbacks only collect
data. Keep callbacks short. Progress is coalesced: consumers receive the latest
immutable state, not necessarily every intermediate worker completion.

Before delivering a callback, the service rechecks session identity and update
revision. This rejects old success **and error** callbacks. `invalidate()` also
covers the case where workers finished before an edit but their callbacks have
not yet run. Replacing a session invalidates it before interrupting its Futures.
Cancelled queued tasks are removed so repeated resets do not fill the queue.

E3 integration sequence:

1. On the EDT, capture `editor.snapshot()` once and call `startComparison`.
   Submission is nonblocking; the service runs both searches on its workers.
2. In the EDT callback, wait for `finished()`, then inspect both outcomes. Feed
   the traced results to the shared playback controller; handle cancelled/error
   results explicitly instead of waiting for more traces.
3. On edit, load, or reset, stop the playback timer and call `invalidate()`
   before showing new state. Use `cancel()` when retaining cancelled batch rows.
4. Close the service when the window closes. Search/session ownership is here;
   the UI does not need a second search-session counter.

## E5 API and storage

Use `HistoryService(Path database)` from Swing. Its constructor does no disk I/O;
`initialize()` or the first request creates the directory/schema on one database
worker with eight pending queue slots. The service serializes accepted requests.

| API | Result |
| --- | --- |
| `initialize()` | `CompletableFuture<Void>`; create/validate the schema. |
| `save(name, comparison)` | `CompletableFuture<StoredComparison>`; a new immutable comparison entry. |
| `load(id)` | `CompletableFuture<Optional<StoredComparison>>`; missing IDs return empty. |
| `history(limit, offset)` | `CompletableFuture<List<HistoryEntry>>`; newest first, limit 1-200. |
| `close()` | Stop new submissions; accepted database operations finish without blocking the caller. |

Do not call `get()` or `join()` on the EDT. Deliver completion handlers using
`whenCompleteAsync(handler, SwingUtilities::invokeLater)`. A full/closed queue
or database failure completes the future exceptionally. Cancelling a returned
future does not undo an accepted transaction. UI edit/load navigation must guard
its own asynchronous display updates; a saved comparison still refers to the
immutable snapshot captured when Save was requested.

The integrated UI captures the immutable comparison and its view revision when
Save is requested, then rechecks that revision before updating the current view.
E4 still owns search-session validity; the view revision guards database and
generation callbacks across navigation. Loading a historical map stops playback
and invalidates searches first. Each load is guarded so an older response cannot
replace a later choice or an edited map.

`ComparisonRepository` is the synchronous JDBC implementation for workers/tests
and CLI callers. Every connection enables foreign keys and a five-second busy
timeout. Resources are closed after each operation. The application has no
global shared JDBC connection and does no database work on the EDT.

Schema version 1 is in [schema.sql](../src/main/resources/db/schema.sql):

- `map_versions`: immutable complete snapshots, canonical SHA-256 fingerprint,
  encoding version, and creation time. Identical encoded snapshots reuse a row.
- `comparison_sessions`: map reference, source session ID, name, and start/save
  timestamps. A rerun or repeated save creates a new history entry.
- `runs`: left/right position, algorithm and saved implementation version,
  outcome, path, optional moves/cost, explored count, elapsed nanoseconds, and
  error message. The `(comparison_id, side)` pair is unique.

`SnapshotCodec` stores dimensions, endpoints, separate wall/terrain values for
every cell, and optional full generation settings plus generator version in a
versioned binary payload. Hidden terrain under walls is preserved. Paths use a
bounded coordinate encoding. This is not Java object serialization. Decode
validates dimensions, costs, endpoints, path shape, and recorded metrics.
Unknown schema/encoding versions fail explicitly rather than rewriting data.

One transaction inserts/reuses the map and inserts the session and both runs.
Any SQL or runtime failure rolls back all new records. Prepared statements bind
names and values. Found paths are independently validated before saving.
`NO_PATH`, `CANCELLED`, and `ERROR` store SQL NULL for moves/cost; a successful
start-equals-goal run correctly stores zero.

Loaded results have empty replay steps. Display their recorded path/metrics;
explicitly rerun the restored snapshot to obtain new traces and a new comparison.
Historical algorithm versions are `StoredComparison.leftAlgorithmVersion()` and
`rightAlgorithmVersion()` (also in history summaries), not the current E2 code's
`SearchResult.implementationVersion()`. The stored generator version is exposed
separately. Batch results have no automatic persistence path.

## Validation evidence and remaining integration

The integrated Java 21 build passes **254 tests**, including the original 25
E4/E5 checks below and added large-batch, plan, report and UI/export checks:

| Coverage | Evidence |
| --- | --- |
| E4.1 bounded execution / EDT | Controlled workers reach a maximum of two; database delay leaves EDT responsive; a full history queue rejects promptly. |
| E4.2 cancellation / stale results | Fifty replacements remove old queued work; cancellation retains completed rows; completed-but-undelivered and old error callbacks are discarded. |
| E4.3 preset batches | Exactly 12 unique algorithm/map rows with no traces; late worker success cannot replace a cancelled row. |
| E5.1 restore / rerun | File-backed repository reopen restores snapshots, hidden terrain, generation metadata, paths, outcomes, nanosecond metrics and versions; reruns append and retain original entries. |
| E5.2 transactions / foreign keys | Failures after map insertion, after the left run, and before commit leave no partial records; a real SQLite trigger abort tests SQL rollback and foreign-key enforcement. |
| E5.3 history | All outcomes round-trip; unsuccessful metrics remain NULL; history is paginated and includes both algorithms, map version and timestamps; batch conversion cannot masquerade as a comparison. |
| Batch presentation | A zero-cost success differs from pending, cancelled, and unreachable rows in the table. |

The packaged E4/E5 example and the E1/E2 demos pass locally. E3 now integrates
these APIs and has 27 additional playback/component tests; see its
[handoff](e3-handoff.md). Native desktop checks and the E6 team sign-off remain
separate from automated evidence.
