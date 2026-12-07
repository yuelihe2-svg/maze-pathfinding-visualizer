# Initial development backlog

The [supplied proposal](proposal/Maze_Pathfinding_Visualizer_Proposal.pdf) defines
the full scope and acceptance criteria. All work below starts as **not started**.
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
- [ ] Supply sample snapshots, traces, and independently checked expected answers.
- [ ] Agree on authoritative session-ID ownership and stale-callback handling.
- [ ] Keep UI development possible using sample traces while services are built.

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
