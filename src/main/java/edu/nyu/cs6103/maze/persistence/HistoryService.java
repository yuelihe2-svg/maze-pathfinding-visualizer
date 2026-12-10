package edu.nyu.cs6103.maze.persistence;

import edu.nyu.cs6103.maze.execution.ComparisonResult;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Serialized, bounded database work. Construction and submission never perform JDBC on the caller. */
public final class HistoryService implements AutoCloseable {
    public static final int QUEUE_CAPACITY = 8;
    @FunctionalInterface interface RepositoryFactory { ComparisonRepository open() throws SQLException; }
    private final ThreadPoolExecutor worker;
    private final RepositoryFactory factory;
    private ComparisonRepository repository; // Owned only by the database worker.

    public HistoryService(Path database) { this(() -> new ComparisonRepository(database)); }

    HistoryService(RepositoryFactory factory) {
        this.factory = Objects.requireNonNull(factory, "factory");
        worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY), task -> new Thread(task, "maze-history"),
                new ThreadPoolExecutor.AbortPolicy());
    }

    public CompletableFuture<Void> initialize() { return submit(() -> { repository(); return null; }); }

    public CompletableFuture<StoredComparison> save(String name, ComparisonResult comparison) {
        return submit(() -> repository().save(name, comparison));
    }

    public CompletableFuture<Optional<StoredComparison>> load(long id) { return submit(() -> repository().load(id)); }

    public CompletableFuture<List<HistoryEntry>> history(int limit, int offset) {
        return submit(() -> repository().history(limit, offset));
    }

    private ComparisonRepository repository() throws SQLException {
        if (repository == null) { repository = factory.open(); }
        return repository;
    }

    private <T> CompletableFuture<T> submit(Callable<T> operation) {
        CompletableFuture<T> result = new CompletableFuture<>();
        try {
            worker.execute(() -> {
                try { result.complete(operation.call()); }
                catch (Exception failure) { result.completeExceptionally(failure); }
            });
        } catch (RejectedExecutionException rejected) {
            result.completeExceptionally(new RejectedExecutionException("History queue is full or closed", rejected));
        }
        return result;
    }

    /** Stops new requests; accepted transactions drain without waiting on the EDT. */
    @Override public void close() { worker.shutdown(); }
}
