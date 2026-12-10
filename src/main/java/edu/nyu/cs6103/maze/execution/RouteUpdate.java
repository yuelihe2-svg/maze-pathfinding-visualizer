package edu.nyu.cs6103.maze.execution;

import edu.nyu.cs6103.maze.planning.RouteRequest;
import edu.nyu.cs6103.maze.planning.RouteResult;
import java.util.Objects;
import java.util.Optional;

/** One route session; cancellation/error never masquerades as a completed route. */
public record RouteUpdate(long sessionId, RouteRequest request, State state,
                          Optional<RouteResult> result, String errorMessage) {
    public enum State { RUNNING, FINISHED, CANCELLED, ERROR }
    public RouteUpdate {
        Objects.requireNonNull(request); Objects.requireNonNull(state); Objects.requireNonNull(result);
        if ((state == State.FINISHED) != result.isPresent()) {
            throw new IllegalArgumentException("Only finished sessions carry a route result");
        }
        if (state == State.ERROR ? errorMessage == null || errorMessage.isBlank() : errorMessage != null) {
            throw new IllegalArgumentException("Only errors carry a message");
        }
    }
    public boolean finished() { return state != State.RUNNING; }
}
