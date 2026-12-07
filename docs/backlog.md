# Development backlog

The [supplied proposal](proposal/Maze_Pathfinding_Visualizer_Proposal.pdf) defines
the full scope and acceptance criteria. E1/E2 are implemented and locally tested;
their shared contracts await team review. E3-E6 remain pending.
This summary does not replace the PDF's E1.1-E6.3 and D1-D7 criteria.

| EPIC | Lead | Reviewer | First deliverables |
| --- | --- | --- | --- |
| E1 Weighted model and generation | Yueli | Huixi | Grid validation, immutable snapshot, deterministic seeds and terrain |
| E2 Search and metrics | Yueli | Huixi | BFS/DFS/Dijkstra/A*, result/step contract, independent validator, F1-F6 |
| E3 Editor and synchronized playback | Huixi | Boqing | Weighted editor, two panels, shared controls, live metrics/history |
| E4 Execution and preset batch | Boqing | Yueli | Two-worker bounded queue, session IDs, cancellation, preset batch |
| E5 Persistence and history | Boqing | Yueli | Weighted map versions, sessions/runs, atomic save, restart/rollback checks |
| E6 Integrated release | Shared; Boqing coordinates | Cross-workstream review | Clean build, complete demo, evidence, contribution record, final package |

## First integration gate

- [ ] Agree on `GridSnapshot`, cost semantics, `SearchResult`, and `SearchStep`.
- [ ] Define run/cancel and save/load/history interfaces across workstreams.
- [x] Supply sample snapshots, traces, and independently checked expected answers.
- [ ] Agree on authoritative session-ID ownership and stale-callback handling.
- [ ] Keep UI development possible using sample traces while services are built.

## E1/E2 handoff — December 7, 2026

- E1.1-E1.3: implemented; grid validation, immutable snapshots, seed/settings
  reproduction, uniform/weighted samples, boundary cells, and coincident endpoints
  have automated coverage.
- E2.1-E2.3: implemented; four algorithms, independent path and minimum-cost
  checks, F1-F6 fixtures, replay determinism, metrics-only mode, and cancellation
  have automated coverage. The F6 GUI responsiveness check belongs to E3/E4.
- [Integration contracts and samples](e1-e2-handoff.md) are ready for Huixi and
  Boqing to review. Huixi's rotating review has not yet occurred.
- [Validation evidence](e1-e2-validation.md): 120 tests passed locally. E4 worker
  scheduling/session cancellation, E5 persistence, and E6 release evidence still
  require their own implementations and tests.

## Planned checkpoints from the proposal

| Dates in 2026 | Integration gate |
| --- | --- |
| December 8-9 | Contracts, E1/E2 foundation, sample traces and service interfaces |
| December 10-12 | Weighted comparison, synchronized playback, cancellation |
| December 13-15 | Persistence, restart/rollback, history, preset batches |
| December 16-18 | Release checks, demo rehearsal, packaging and submission |

These are plans, not evidence of completion. Update progress with actual tests,
reviews, and remaining defects. CSV export and arbitrary batch selection remain
optional until the required core is complete.
