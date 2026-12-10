# Contribution and review evidence

This register maps the agreed workstream owners to implementation evidence.
It does not assert that a member has performed a review or presentation.
Each member should confirm their actual contribution and add review/demo evidence
before E6 sign-off. Git history and linked PRs provide the detailed change record.
The complete E3 integration was subsequently implemented in Boqing's workstream
at his request. Planned ownership is not evidence that another member authored
those changes; confirm individual contributions against the actual commits.

| Owner | Workstream and implementation evidence | Validation and remaining personal evidence |
| --- | --- | --- |
| Yueli He (`yh6415`) | E1/E2: weighted model/generation, four algorithms and result/trace contracts. [PR #2](https://github.com/yuelihe2-svg/maze-pathfinding-visualizer/pull/2), [PR #5](https://github.com/yuelihe2-svg/maze-pathfinding-visualizer/pull/5), [PR #6](https://github.com/yuelihe2-svg/maze-pathfinding-visualizer/pull/6); `model`, `search`, fixtures and E1/E2 guides. | 158 original model/search/UI adapter tests; independent oracle and validation notes. Algorithm explanation/demo and review of E4/E5 remain to be recorded. |
| Huixi Cao (`hc4839`) | Planned E3 owner. Weighted editor, seeded generation, synchronized playback and consuming history views are now implemented in the integration increment. | 27 E3 playback/component tests are available. Confirm individual contributions and perform native GUI/presentation checks; review of E1/E2 remains to be recorded. |
| Boqing Xin (`bx2229`) | E4/E5 via [PR #7](https://github.com/yuelihe2-svg/maze-pathfinding-visualizer/pull/7); E6 packaging via [PR #8](https://github.com/yuelihe2-svg/maze-pathfinding-visualizer/pull/8); subsequent complete E3 integration (`VisualizerPanel`, `ComparisonPlayback`, history model), UI tests and presentation materials. | 25 E4/E5 and 27 E3 tests plus packaged checks; candidate logs identify the tested revision. Native GUI checks, peer review, personal rehearsal and final team acceptance remain to be recorded. |

Shared contracts and final integration require all three members. A planned
reviewer is not a recorded approval. The release checklist tracks the outstanding
reviews and presentation work.

The subsequent configurable-experiment extension is in Boqing's workstream:
random seed controls, `BatchPlan`, bounded consumers, grouped `BatchReport`
statistics, CSV export and 26 additional automated checks. The original planned
ownership and pending teammate reviews are unchanged.

Yueli's E1/E2 extension adds the fixed-order waypoint planning API (`planning`),
20 automated tests including an independent whole-route oracle, and the
[ordered-waypoint handoff](ordered-waypoints.md) with an executable example.
This records implementation scope, not a teammate review. The follow-up in the
same workstream adds `WaypointPanel`, route overlays, shared-pool route execution
and 15 integration tests at Yueli's request. The next increment adds exact
automatic target ordering, original/optimized route comparison and 13 additional
algorithm/execution/UI tests. Scoped native interaction checks are recorded in
the handoff. The follow-up adds recorded segment-search playback with Comparison's
controls, shared trace cursor/colors, lifecycle handling and 11 additional tests.
Route history remains future work; no teammate review
or personal acceptance is implied by these implementation records.
