package edu.nyu.cs6103.maze.execution;

import edu.nyu.cs6103.maze.planning.RouteRequest;
import edu.nyu.cs6103.maze.planning.RouteResult;
import edu.nyu.cs6103.maze.planning.RouteOptimization;
import java.util.Objects;
import java.util.Optional;

/** One route session; cancellation/error never masquerades as a completed route. */
public record RouteUpdate(long sessionId, RouteRequest request, State state,
                          Optional<RouteResult> result, String errorMessage, Optional<RouteOptimization> optimization) {
    public enum State { RUNNING, FINISHED, CANCELLED, ERROR }
    public RouteUpdate(long sessionId, RouteRequest request, State state, Optional<RouteResult> result, String errorMessage) {
        this(sessionId, request, state, result, errorMessage, Optional.empty());
    }
    public RouteUpdate {
        Objects.requireNonNull(request); Objects.requireNonNull(state); Objects.requireNonNull(result);
        Objects.requireNonNull(optimization);
        if (optimization.isPresent() && (state != State.FINISHED || !optimization.get().request().equals(request)
                || optimization.get().optimized().or(() -> optimization.get().original()).orElse(null) != result.orElse(null))) {
            throw new IllegalArgumentException("Optimization must match the finished session and displayed result");
        }
        if ((state == State.FINISHED) != result.isPresent()) {
            throw new IllegalArgumentException("Only finished sessions carry a route result");
        }
        if (state == State.ERROR ? errorMessage == null || errorMessage.isBlank() : errorMessage != null) {
            throw new IllegalArgumentException("Only errors carry a message");
        }
    }
    public boolean finished() { return state != State.RUNNING; }
}
