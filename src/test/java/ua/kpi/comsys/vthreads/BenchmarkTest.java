package ua.kpi.comsys.vthreads;

import java.time.LocalDate;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

class BenchmarkTest {
    @Test
    @Timeout(5)
    void phaseCountsCompletedAggregations() throws Exception {
        var calls = new AtomicInteger();
        var query = new SearchQuery("KBP", "LHR", LocalDate.now().plusWeeks(1));
        var metrics = PerformanceBenchmarkMain.phase(q -> {
            assertSame(query, q);
            calls.incrementAndGet();
            return new AggregatedResult("test", q, List.of(), 0);
        }, query, 12);
        assertEquals(12, calls.get());
        assertTrue(metrics.totalMs() > 0);
        assertEquals(12_000 / metrics.totalMs(), metrics.ops(), 0.000001);
        assertTrue(0 <= metrics.p50() && metrics.p50() <= metrics.p95());
        assertTrue(metrics.p95() <= metrics.p99() && metrics.p99() <= metrics.totalMs());
        assertTrue(metrics.peak() > 0 && metrics.heap() >= 0);
    }

    @Test
    void nearestRankRoundsUpAndPreservesFractionalMilliseconds() {
        long[] sorted = {500_000, 800_000, 1_500_000};
        assertEquals(0.8, PerformanceBenchmarkMain.percentileMs(sorted, 50));
        assertEquals(1.5, PerformanceBenchmarkMain.percentileMs(sorted, 95));
        assertEquals(1.5, PerformanceBenchmarkMain.percentileMs(sorted, 99));
    }
    @ParameterizedTest
    @ValueSource(ints = {50, 95, 99})
    void singleMeasurementIsReturnedForEveryPercentile(int percent) {
        assertEquals(1.25, PerformanceBenchmarkMain.percentileMs(new long[]{1_250_000}, percent));
    }

    @ParameterizedTest
    @CsvSource({"0, 1", "1, 0", "-1, 1", "1, -1"})
    void rejectsNonPositiveCounts(String warmup, String measured) {
        assertThrows(IllegalArgumentException.class,
                () -> PerformanceBenchmarkMain.main(new String[]{warmup, measured}));
    }

    @Test
    void rejectsWrongArgumentCount() {
        assertThrows(IllegalArgumentException.class,
                () -> PerformanceBenchmarkMain.main(new String[]{"1"}));
        assertThrows(IllegalArgumentException.class,
                () -> PerformanceBenchmarkMain.main(new String[]{"1", "2", "3"}));
    }

    @Test
    void rejectsNonNumericCounts() {
        assertThrows(NumberFormatException.class,
                () -> PerformanceBenchmarkMain.main(new String[]{"x", "1"}));
        assertThrows(NumberFormatException.class,
                () -> PerformanceBenchmarkMain.main(new String[]{"1", "x"}));
    }

    @Test
    @Timeout(10)
    void phaseRunsClientsConcurrentlyOnVirtualThreads() throws Exception {
        var started = new CountDownLatch(12);
        var query = new SearchQuery("KBP", "LHR", LocalDate.now().plusWeeks(1));
        var metrics = PerformanceBenchmarkMain.phase(q -> {
            assertTrue(Thread.currentThread().isVirtual());
            started.countDown();
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
            return new AggregatedResult("test", q, List.of(), 0);
        }, query, 12);
        assertEquals(0, started.getCount());
        assertTrue(metrics.ops() > 0);
    }

    @Test
    @Timeout(5)
    void phasePropagatesClientFailure() {
        var query = new SearchQuery("KBP", "LHR", LocalDate.now().plusWeeks(1));
        var failure = new IllegalStateException("Client failed");
        var error = assertThrows(ExecutionException.class,
                () -> PerformanceBenchmarkMain.phase(q -> { throw failure; }, query, 1));
        assertSame(failure, error.getCause());
    }

    @Test
    @Timeout(20)
    void mainPrintsMetricsForAllThreeModels() throws Exception {
        var original = System.out;
        var buffer = new ByteArrayOutputStream();
        try (var output = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
            System.setOut(output);
            PerformanceBenchmarkMain.main(new String[]{"1", "2"});
        } finally {
            System.setOut(original);
        }
        var lines = buffer.toString(StandardCharsets.UTF_8).lines().toList();
        assertEquals(5, lines.size());
        assertEquals("Warm-up: 1 | Measured: 2 requests per model", lines.getFirst());
        assertTrue(lines.get(1).contains("ops/sec"));
        var models = List.of("ThreadPoolExecutor", "CompletableFuture", "Virtual Threads");
        for (int i = 0; i < models.size(); i++) {
            var name = models.get(i);
            var line = lines.get(i + 2);
            assertTrue(line.startsWith(name));
            var fields = line.substring(name.length()).trim().split("\\s+");
            assertEquals(7, fields.length);
            double total = Double.parseDouble(fields[0]);
            double ops = Double.parseDouble(fields[1]);
            double p50 = Double.parseDouble(fields[2]);
            double p95 = Double.parseDouble(fields[3]);
            double p99 = Double.parseDouble(fields[4]);
            assertTrue(total > 0 && ops > 0);
            assertTrue(0 <= p50 && p50 <= p95 && p95 <= p99 && p99 <= total);
            assertTrue(Integer.parseInt(fields[5]) > 0);
            assertTrue(Long.parseLong(fields[6]) >= 0);
        }
    }
}