package edu.nyu.cs6103.maze.planning;

import edu.nyu.cs6103.maze.search.SearchOptions;
import edu.nyu.cs6103.maze.search.SearchOutcome;
import edu.nyu.cs6103.maze.search.SearchResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.function.BooleanSupplier;

/** Stateless synchronous planner. Call on an existing background worker, never the EDT. */
public final class RoutePlanner {
    public RouteResult plan(RouteRequest request) { return plan(request, SearchOptions.traced()); }

    public RouteResult plan(RouteRequest request, SearchOptions options) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(options, "options");
        // Cancellation is sticky for this call even if a caller later resets its supplier.
        boolean[] cancelled = {false};
        BooleanSupplier cancellation = () -> {
            cancelled[0] = cancelled[0] || Thread.currentThread().isInterrupted()
                    || options.cancellationRequested().getAsBoolean();
            return cancelled[0];
        };
        var segmentOptions = new SearchOptions(options.captureTrace(), cancellation);
        var segments = new ArrayList<SearchResult>();
        for (int i = 0; i < request.segmentCount(); i++) {
            SearchResult segment = request.algorithm().search(request.segmentSnapshot(i), segmentOptions);
            // Observe cancellation arriving while the final path was being reconstructed too.
            if (cancellation.getAsBoolean() && segment.outcome() != SearchOutcome.CANCELLED) {
                segment = new SearchResult(request.algorithm(), SearchOutcome.CANCELLED, List.of(),
                        OptionalInt.empty(), segment.exploredCells(), segment.steps(), segment.elapsedNanos(), null);
            }
            segments.add(segment);
            if (segment.outcome() != SearchOutcome.FOUND) { break; }
        }
        return new RouteResult(request, segments);
    }
}
