package edu.nyu.cs6103.maze.persistence;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(15)
class HistoryServiceTest {
    @TempDir Path directory;

    @Test void initializationAndRequestsDoNotBlockTheEdt() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var edtResponsive = new CountDownLatch(1);
        var databaseOnEdt = new AtomicBoolean();
        var result = new AtomicReference<CompletableFuture<Void>>();
        try (var service = new HistoryService(() -> {
            databaseOnEdt.set(SwingUtilities.isEventDispatchThread());
            started.countDown();
            await(release);
            return new ComparisonRepository(directory.resolve("edt.db"));
        })) {
            SwingUtilities.invokeAndWait(() -> result.set(service.initialize()));
            assertTrue(started.await(5, TimeUnit.SECONDS));
            SwingUtilities.invokeLater(edtResponsive::countDown);
            assertTrue(edtResponsive.await(5, TimeUnit.SECONDS));
            assertFalse(result.get().isDone());
            assertFalse(databaseOnEdt.get());
            release.countDown();
            result.get().get(5, TimeUnit.SECONDS);
            assertTrue(service.history(10, 0).get(5, TimeUnit.SECONDS).isEmpty());
        } finally { release.countDown(); }
    }

    @Test void fullQueueFailsPromptlyAndCloseDrainsAcceptedRequests() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var service = new HistoryService(() -> {
            started.countDown(); await(release);
            return new ComparisonRepository(directory.resolve("bounded.db"));
        });
        try {
            var accepted = new ArrayList<CompletableFuture<Void>>();
            accepted.add(service.initialize());
            assertTrue(started.await(5, TimeUnit.SECONDS));
            for (int index = 0; index < HistoryService.QUEUE_CAPACITY; index++) { accepted.add(service.initialize()); }
            var rejected = service.initialize();
            ExecutionException error = assertThrows(ExecutionException.class, () -> rejected.get(1, TimeUnit.SECONDS));
            assertInstanceOf(RejectedExecutionException.class, error.getCause());
            service.close();
            assertTrue(service.initialize().isCompletedExceptionally());
            release.countDown();
            for (var future : accepted) { future.get(5, TimeUnit.SECONDS); }
        } finally { release.countDown(); service.close(); }
    }

    @Test void databaseFailureIsReportedThroughTheFuture() throws Exception {
        try (var service = new HistoryService(() -> { throw new SQLException("controlled open failure"); })) {
            ExecutionException error = assertThrows(ExecutionException.class,
                    () -> service.history(10, 0).get(5, TimeUnit.SECONDS));
            assertInstanceOf(SQLException.class, error.getCause());
            assertEquals("controlled open failure", error.getCause().getMessage());
        }
    }

    private static void await(CountDownLatch latch) throws SQLException {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) { throw new SQLException("Controlled database was not released"); }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt(); throw new SQLException("Interrupted", interrupted);
        }
    }
}
