package edu.nyu.cs6103.maze.planning;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

/** Whole-route metrics exist only on success; attempted segments retain their own traces. */
public final class RouteResult {
    public static final String IMPLEMENTATION_VERSION = "1";
    private final RouteRequest request;
    private final List<SearchResult> segments;
    private final List<Cell> path;
    private final OptionalInt pathCost;

    // Only the planner creates results, stopping at the first unsuccessful segment.
    RouteResult(RouteRequest request, List<SearchResult> segments) {
        this.request = request;
        this.segments = List.copyOf(segments);
        if (segments.isEmpty() || segments.size() > request.segmentCount()) {
            throw new IllegalArgumentException("Invalid number of attempted segments");
        }
        for (int i = 0; i < segments.size(); i++) {
            SearchResult segment = segments.get(i);
            if (segment.algorithm() != request.algorithm()
                    || (i < segments.size() - 1 && segment.outcome() != SearchOutcome.FOUND)) {
                throw new IllegalArgumentException("Invalid segment sequence");
            }
        }
        if (outcome() == SearchOutcome.FOUND) {
            if (segments.size() != request.segmentCount()) {
                throw new IllegalArgumentException("Success requires every segment");
            }
            var joined = new ArrayList<Cell>();
            joined.add(request.map().start());
            int cost = 0;
            for (SearchResult segment : segments) {
                joined.addAll(segment.path().subList(1, segment.path().size()));
                cost = Math.addExact(cost, segment.pathCost().orElseThrow());
            }
            path = List.copyOf(joined);
            pathCost = OptionalInt.of(cost);
        } else {
            path = List.of();
            pathCost = OptionalInt.empty();
        }
    }

    public RouteRequest request() { return request; }
    public SearchOutcome outcome() { return segments.getLast().outcome(); }
    public List<SearchResult> segments() { return segments; }
    public List<Cell> path() { return path; }
    public OptionalInt pathCost() { return pathCost; }
    public OptionalInt pathLength() {
        return path.isEmpty() ? OptionalInt.empty() : OptionalInt.of(path.size() - 1);
    }
    /** Zero-based index in request; absent on success. */
    public OptionalInt failedSegmentIndex() {
        return outcome() == SearchOutcome.FOUND ? OptionalInt.empty() : OptionalInt.of(segments.size() - 1);
    }
    /** Sum of per-segment explored counts; a cell may be counted in several segments. */
    public int totalExploredCells() { return segments.stream().mapToInt(SearchResult::exploredCells).sum(); }
    /** Search time only, excluding snapshot copying and route assembly. */
    public long searchElapsedNanos() { return segments.stream().mapToLong(SearchResult::elapsedNanos).sum(); }
    public String implementationVersion() { return IMPLEMENTATION_VERSION; }
}
