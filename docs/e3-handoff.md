# E3: integrated editor, playback and history

The complete required interface is implemented in `VisualizerPanel`. `MazeFrame`
hosts that same panel in the native window; component tests exercise it headlessly
on the Swing EDT. The proposal's E3 ownership remains a team planning assignment;
this integration increment was completed at Boqing's request.

## Run and use

```sh
./mvnw -B -ntp clean verify
java -jar target/maze-visualizer.jar --database data/maze-history.db
```

`--database` is optional; `data/maze-history.db` is the default, relative to the
working directory. The directory/schema are created on first use by the history
worker. The history tab shows the absolute path. Saves are explicit, one per
computed comparison; rerunning permits a new save and retains earlier history.
Do not launch a second copy of the app against the same database during a demo.

Choose two distinct algorithms and Compare. Both workers receive the same
immutable snapshot. Playback is enabled only when both outcomes are ready.
Play/Pause, Step, speed, Reset replay and Show result act on both panels. One
finished panel retains its route and counters while the other continues.

The **Replay** slider seeks both algorithms on the shared step clock and shows
the current step out of the longer trace. Seeking pauses playback; Play resumes
from that point. Moving backwards reconstructs visited cells, frontier membership,
distance updates and the current cell. A final path is shown only once that side
has completed. Stored historical comparisons have no trace, so the slider stays
disabled until a rerun.

Both grids edit the same model. Wall, terrain and endpoint brushes apply on
either side. Editing invalidates queued/running searches, cancels generation or
pending view loads, stops playback, and clears overlays. Rows/columns accept
1–51; generation uses a signed 64-bit seed, extra-passage probability 0–1 and an
optional weighted-terrain setting. Repeating these settings reproduces the map.

**Eraser · 1** removes walls and weighted terrain, restoring cost 1 without moving
the start or goal. **Undo/Redo** retains up to 100 map changes: each mouse drag is
one change, and endpoint moves, generated maps, empty grids and loaded maps are
also reversible. Snapshots preserve hidden terrain and generation metadata.
Making a new change after undo discards redo; no-op or rejected edits do not.
Ctrl/Cmd+Z and Ctrl/Cmd+Shift+Z operate on map edits while focus is outside text
inputs (Ctrl+Y is also available on Windows/Linux). Undo/redo stops replay and
invalidates work just like painting. These controls are disabled during a batch.

History is paginated (25 entries), sortable, and shows map IDs, names, timestamps,
algorithm versions, outcomes, moves, costs, explored counts and computation time.
Load selected restores the original map, algorithms, final paths and metrics.
Saved results have no replay trace: playback and re-saving the old results are
disabled until a rerun computes fresh results. Rerun selected performs load and
compare in sequence; Save comparison then appends a new record.

Preset batch runs all four algorithms on all three fixed inputs. Its tab shows
12 rows and no replay data. During a batch, interactive edits/searches/generation
and history loading are disabled. Cancel retains completed rows and marks the
unfinished ones cancelled. Small presets can finish before Cancel is pressed;
the controlled-worker tests prove cancellation independently of this timing.

## State and thread ownership

| Component | Responsibility |
| --- | --- |
| `VisualizerPanel` | EDT editor, controls, tab state, async view revision and status messages. |
| `ComparisonPlayback` | One Swing Timer, two cursors, pause/step/reset/speed and immutable overlay views. |
| `GridPanel` | Shared model plus independent visited/frontier/path/current-cell overlays; route-distance tooltips. |
| `ExperimentService` | At most two search workers, bounded queue, authoritative search-session IDs and stale callback rejection. |
| `HistoryService` | Serial bounded database worker; no JDBC or blocking waits on the EDT. |
| Generator `SwingWorker` | Background generation with cancellation and revision checks before changing the editor. |

One timer tick consumes one search step per unfinished side. Frontier membership
and distance updates follow the E2 event contract; a final path appears only when
that cursor finishes. Metrics distinguish absent paths from a valid zero-cost
start-equals-goal result. History uses recorded explored counts while showing no
invented visited/frontier trace. Small cells omit text labels to keep 51×51 grids
legible; hover still identifies a cell and its cost.

E4's session ID governs search delivery. `viewRevision` separately guards database
loads, save notifications and generation results across navigation/editing.
An accepted save captures an immutable comparison and finishes even if the view
changes or closes. It may refresh history, but cannot replace the newer map or
its status. Closing the window stops playback/search/generation, discards late UI
callbacks, and lets accepted database operations drain.

## Automated acceptance evidence

The complete suite passes **254 tests**: the original 210 integrated checks plus
26 configurable-batch, random-seed, statistics and export checks, and 18 editor
undo/redo, eraser and replay-seeking checks. Evidence is
regenerated per candidate. See [the experiment guide](batch-experiments.md) for
the expanded batch tab and editor Random seed button.

| Acceptance area | Actual automated evidence |
| --- | --- |
| E3.1 editor and distinct pairs | Right-grid mouse event edits the shared model; duplicate algorithms disable Compare; all 12 ordered pairs finish with independent overlays/counters. |
| E3.2 synchronized controls | Deterministic clock tests verify shared pause, single-step, speed, reset, unequal completion and fixed finished-side state. No path, one-cell and ERROR results terminate correctly. |
| E3.3 invalidation and history | Actual controls cover edit/cancel after submission, delayed load after editing, generation cancellation, save/edit races, close with an accepted save, reopen/load/rerun and unchanged old records. |
| Generator and presentation | Repeated 51×51 seeded generation matches exactly; invalid inputs preserve the map; minimum-window controls fit. |
| History and errors | Numeric sorting over two-digit IDs, pagination, unavailable-database recovery, injected SQL failure and successful retry without partial records. |
| Batch integration | Conflicting controls and painting are blocked, all 12 rows reach an outcome, batch history remains session-only. Deliberate delayed cancellation is covered in E4 tests. |

`target/test-artifacts/` contains rendered comparison, history, batch and 51×51
views, copied into the package's `validation/ui-rendered/`. These are screenshots
rendered from the actual Swing components in headless tests, not native desktop
input recordings. Layout inspection found and fixed a clipped probability field
and missing table headers in headless rendering. The macOS app process launched
successfully, but the available desktop automation tool could not attach to the
Java window by name or bundle ID. Native clicking and team reviews are therefore
still recorded as pending in [the release checklist](release-checklist.md).

No required core feature remains intentionally deferred. Configured generated
batches and CSV export are now implemented as extensions. Networking remains
outside the agreed weighted-desktop core. See the
[presentation script](presentation.md) for a complete demonstration sequence.
