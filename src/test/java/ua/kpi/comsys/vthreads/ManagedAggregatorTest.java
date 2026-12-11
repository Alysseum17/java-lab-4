package ua.kpi.comsys.vthreads;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.CancellationException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ManagedAggregatorTest {
    @Test
    void awaitReturnsCompletedValue() {
        assertEquals("result", ManagedAggregator.await(CompletableFuture.completedFuture("result")));
    }

    @Test
    void awaitPreservesRuntimeException() {
        var cause = new IllegalArgumentException("Invalid value");
        var future = CompletableFuture.failedFuture(cause);
        assertSame(cause, assertThrows(IllegalArgumentException.class,
                () -> ManagedAggregator.await(future)));
    }

    @Test
    void awaitPreservesError() {
        var cause = new AssertionError("Failure");
        assertSame(cause, assertThrows(AssertionError.class,
                () -> ManagedAggregator.await(CompletableFuture.failedFuture(cause))));
    }

    @Test
    void awaitWrapsCheckedException() {
        var cause = new IOException("I/O failure");
        var error = assertThrows(IllegalStateException.class,
                () -> ManagedAggregator.await(CompletableFuture.failedFuture(cause)));
        assertEquals("Provider task failed", error.getMessage());
        assertSame(cause, error.getCause());
    }

    @Test
    void awaitRestoresInterruptedStatus() {
        var future = new FutureTask<>(() -> 42);
        Thread.currentThread().interrupt();
        try {
            var error = assertThrows(IllegalStateException.class,
                    () -> ManagedAggregator.await(future));
            assertEquals("Aggregation interrupted", error.getMessage());
            assertInstanceOf(InterruptedException.class, error.getCause());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
            future.cancel(false);
        }
    }

    @Test
    void awaitPropagatesCancellation() {
        var future = new CompletableFuture<Integer>();
        future.cancel(false);
        assertThrows(CancellationException.class, () -> ManagedAggregator.await(future));
    }
}