# Project backlog and acceptance

The [supplied proposal](proposal/Maze_Pathfinding_Visualizer_Proposal.pdf) defines
the full scope and acceptance criteria. E1/E2 are implemented and tested and
integrated with the starter; shared-contract review is pending. E4/E5 services
and their automated checks are implemented. E3 now integrates the editor,
synchronized dual playback, generation and history with E4/E5. This summary does not replace the PDF's
E1.1-E6.3 and D1-D7 criteria.

| EPIC | Lead | Reviewer | First deliverables |
| --- | --- | --- | --- |
| E1 Weighted model and generation | Yueli | Huixi | Grid validation, immutable snapshot, deterministic seeds and terrain |
| E2 Search and metrics | Yueli | Huixi | BFS/DFS/Dijkstra/A*, result/step contract, independent validator, F1-F6 |
| E3 Editor and synchronized playback | Huixi | Boqing | Weighted editor, two panels, shared controls, live metrics/history |
| E4 Execution and preset batch | Boqing | Yueli | Two-worker bounded queue, session IDs, cancellation, preset batch |
| E5 Persistence and history | Boqing | Yueli | Weighted map versions, sessions/runs, atomic save, restart/rollback checks |
| E6 Integrated release | Shared; Boqing coordinates | Cross-workstream review | Clean build, complete demo, evidence, contribution record, final package |

## Foundation delivered

- E1: validated weighted model, immutable snapshots, reproducible seeded
  generation, and sample maps; E1.1-E1.3 have automated coverage.
- E2: all four algorithms, result/trace contracts, independent validation,
  F1-F6, timing, metrics-only mode, and cancellation; E2.1-E2.3 have automated
  coverage. See [handoff](e1-e2-handoff.md) and [evidence](e1-e2-validation.md).
- E3: two editable views, seeded size/terrain controls, one playback clock,
  independent overlays/counters, shared controls, and saved-history workflows.
  All 12 ordered algorithm pairs and UI lifecycle/error paths have automated
  coverage; native desktop review remains. See [E3 evidence](e3-handoff.md).
- E4: two search workers, a bounded pending queue, authoritative session IDs,
  cancellation, stale-callback rejection, and a 12-row metrics-only preset batch.
  The integrated interface uses the service for both comparisons and batches.
  An extension adds generated size/seed/terrain/passage sweeps, grouped statistics
  and CSV export with a bounded 200-map plan; see [batch experiments](batch-experiments.md).
- E5: bounded asynchronous database access, versioned lossless snapshots, atomic
  comparison saves, history pages, and reload APIs. Automated checks cover
  reopening, reruns, hidden terrain, NULL metrics, SQL/runtime rollback, and
  stored versions. E3 owns the consuming save/load/history controls.
- E6: candidate packaging binds source/JAR/evidence to one commit, verifies
  persistence across JVM processes and rebuilds extracted source. CI uploads
  candidate ZIPs, rendered UI evidence and checksums. Another member's desktop
  launch, reviews, demo rehearsal and final sign-off remain; see the
  [release checklist](release-checklist.md) and [contribution record](contributions.md).

See the README for current contracts and the next increment for each owner.

## First integration gate

- [ ] Agree on `GridSnapshot`, cost semantics, `SearchResult`, and `SearchStep`.
- [x] Define run/cancel and save/load/history interfaces across workstreams.
- [x] Supply sample snapshots, traces, and independently checked expected answers.
- [ ] Agree on authoritative session-ID ownership and stale-callback handling.
- [x] Supply sample-trace UI examples and integrate real execution/history services.

## Planned checkpoints from the proposal

| Dates in 2026 | Integration gate |
| --- | --- |
| December 8-9 | Contracts, E1/E2 foundation, sample traces and service interfaces |
| December 10-12 | Weighted comparison, synchronized playback, cancellation |
| December 13-15 | Persistence, restart/rollback, history, preset batches |
| December 16-18 | Release checks, demo rehearsal, packaging and submission |

These are plans, not evidence of completion. Update progress with actual tests,
reviews, and remaining defects. The proposal's optional CSV/configurable-batch
extension is now implemented for generated map sets; the proposal PDF remains
the original scope document. Importing arbitrary external map collections is not
part of this extension.

## Waypoint extension, stages one through three

The E1/E2 planning API now solves a fixed sequence of up to eight waypoints using
Dijkstra or A*, retaining per-segment traces and cancellation/failure diagnostics.
See [handoff and executable example](ordered-waypoints.md). Stage two now adds the
Route planning tab, ordered waypoint editing, segment inspection and execution
on the existing bounded worker pool. Stage three adds exact optimal visit order
through directed shortest-path costs and subset dynamic programming, preserving
manual order and comparing both routes/costs in the same tab. Sequential search
replay now shares Comparison's controls, trace cursor and color meanings; both
original and optimized routes support seeking and step-by-step exploration.
Route persistence remains a later stage. Scoped native interaction evidence is
recorded in the handoff; full-project acceptance and team review remain separate.
