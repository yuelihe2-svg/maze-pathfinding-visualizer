# Configurable batch experiments and random seeds

This extension adds configurable generated maps and CSV analysis to the original
three-preset batch. It does not change the proposal PDF or the saved-comparison
database format. Batch results remain in memory until exported.

## Run a reproducible experiment

In **Batch experiments**, enter comma-separated values:

- **Sizes:** `11,31,51` means three square sizes. `31x21` means 31 rows and 21
  columns. Each dimension must be 1–51.
- **Seeds:** `2026,2027,2028`. Every seed is reused for every size, passage
  probability and terrain mode. Duplicate seeds/settings are rejected.
- **Extra passages:** `0,0.25`. A higher probability opens additional walls;
  it is not a requested wall-density percentage.
- **Terrain:** Uniform (cost 1), Weighted (costs 1/3/5), or Both.

**Run configured batch** expands the Cartesian product, generates maps off the
EDT, and runs BFS, DFS, Dijkstra and A* on each immutable snapshot without traces.
The defaults produce **36 maps, 144 searches and 48 condition/algorithm summary
rows**, with three seeds contributing to each summary. A plan is limited to
200 maps / 800 searches. Two background consumers claim rows from this bounded
plan, so a large batch does not fill the executor queue with one task per row.

**Run preset batch** still runs the original uniform, weighted-detour and
unreachable fixtures: 12 rows. **Cancel work** stops generation or execution.
Cancelling generation retains the previous batch, if one exists. Cancelling
search retains completed outcomes and explicitly marks uncompleted rows cancelled.
Late worker results cannot replace those outcomes or a newer session.

## Random seeds and replay

The editor's **Random seed** button fills a new seed; **Generate** then applies
it. For batches, set **Random count** (1–50) and click **Randomize seeds** to
fill a distinct seed list before running. Randomization does not silently occur
when Run/Generate is clicked. Leaving the inputs unchanged reproduces the same
maps and deterministic search results within the same implementation version.

Automatically chosen seeds are nonnegative 31-bit integers. They fit comfortably
in the editor and remain exact as spreadsheet numbers. Manually entered seeds
may use the entire signed 64-bit range; when opening such CSVs in a spreadsheet,
import the seed field as text to avoid numeric precision loss. CSV text itself
preserves every digit. Grid dimensions, seed, passage probability and terrain
mode are visible in Run details and exported with the generator version.

Saving a generated **interactive comparison** also retains its exact snapshot
and generation metadata through the existing SQLite history workflow. Configured
batches do not create hundreds of comparison-history records.

## Statistics and export

The summary groups rows by scenario, dimensions, terrain, passage probability and
algorithm. It aggregates across seeds within each condition; it does not average
different sizes or terrain modes together. Presets remain separate scenarios.

| Measure | Denominator / interpretation |
| --- | --- |
| Found % | `FOUND / (FOUND + NO_PATH) × 100`; cancelled, error and pending rows are excluded. |
| Mean moves / cost | FOUND rows only. Missing paths are not treated as zero-cost paths. |
| Mean explored / search time | FOUND and NO_PATH rows only. |
| Cancel / error / pending | Separate counts, shown even when no valid search has completed. |
| Empty average | No eligible rows; displayed blank/dash rather than zero. |

Generated mazes are connected by construction, so their found rate is expected
to be 100% for correct complete searches. Use the unreachable preset to demonstrate
NO_PATH. Cost and explored-cell differences are the useful algorithm comparisons
on generated maps. Timings exclude generation, animation and storage but are
single observations under concurrent scheduling, without benchmark warm-up;
they do not establish a reliable speed ranking.

Select **Run details** or **Summary by condition**, then **Export CSV**. Export
writes that table in UTF-8 with quoted/escaped values. Run CSV includes exact
seeds/settings, algorithm/generator versions, outcomes, raw metrics and errors.
Summary CSV includes planned seeds and named averaging denominators. Cancelled
batches can be exported, with their cancellation/error counts intact.

File writing runs off the EDT using a captured immutable result. Starting a new
batch cannot change an already accepted export. Existing files require a GUI
overwrite confirmation; failed exports retain the results for retry. Closing
the window lets an accepted export finish. No path metrics are fabricated for
pending, cancelled, error or unreachable rows.

## Headless example and evidence

After building, run the same default experiment without a desktop:

```sh
java -cp target/maze-visualizer.jar examples/BatchExperiment.java target/batch-example
```

This writes/replaces `batch-runs.csv` and `batch-summary.csv` in the chosen output
directory. It checks all 144 outcomes, independently validates every route and
checks Dijkstra/A* cost agreement. The release packager runs this example and
includes its CSVs under `validation/batch/` with `validation/batch.log`.

For example, the default **51×51 / weighted / 0.25 extra passages** condition
produced the following means over seeds 2026, 2027 and 2028:

| Algorithm | Moves | Cost | Explored cells |
| --- | ---: | ---: | ---: |
| BFS | 102.667 | 298.667 | 1650.000 |
| DFS | 291.333 | 881.333 | 366.333 |
| Dijkstra | 104.667 | 260.000 | 1645.333 |
| A* | 105.333 | 260.000 | 1622.000 |

Here BFS finds fewer moves but pays more. Dijkstra and A* attain equal minimum
cost; equally cheap routes can have different move counts under their tie rules.
DFS explores fewer cells in this small sample but returns much more expensive
routes. These three seeds illustrate tradeoffs, not a universal ranking. The
raw CSV and condition summary permit independent recomputation of these means.

`BatchPlanTest`, `BatchReportTest`, expanded `ExperimentServiceTest` and
`VisualizerPanelTest` cover generation/reproduction, invalid/duplicate inputs,
large batches, cancellation, aggregation, seed-preserving CSVs and file failures.
Configured-batch and summary component renders are included with each candidate.
Native file chooser interaction and teammate acceptance remain manual checks.
