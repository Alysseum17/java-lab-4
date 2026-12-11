package ua.kpi.comsys.vthreads;

import java.lang.management.ManagementFactory;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class PerformanceBenchmarkMain {
    record Metrics(double totalMs, double ops, double p50, double p95,
                           double p99, int peak, long heap) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 0 && args.length != 2) {
            throw new IllegalArgumentException("Usage: [warmup measured]");
        }
        int warmup = args.length == 0 ? 1000 : Integer.parseInt(args[0]);
        int measured = args.length == 0 ? 10000 : Integer.parseInt(args[1]);
        if (warmup < 1 || measured < 1) {
            throw new IllegalArgumentException("Counts must be positive");
        }

        var query = new SearchQuery("KBP", "LHR", LocalDate.now().plusDays(7));
        System.out.printf("Warm-up: %d | Measured: %d requests per model%n", warmup, measured);
        System.out.printf("%-20s %12s %11s %11s %11s %11s %8s %9s%n",
                "Model", "Total ms", "ops/sec", "p50 ms", "p95 ms", "p99 ms", "Peak", "Heap MB");
        try (var service = new PlatformAggregator()) {
            compare("ThreadPoolExecutor", service, query, warmup, measured);
        }
        try (var service = new AsyncAggregator()) {
            compare("CompletableFuture", service, query, warmup, measured);
        }
        try (var service = new VirtualAggregator()) {
            compare("Virtual Threads", service, query, warmup, measured);
        }
    }

    private static void compare(String name, FlightHotelAggregator service, SearchQuery query,
                                int warmup, int measured) throws Exception {
        phase(service, query, warmup);
        ManagementFactory.getThreadMXBean().resetPeakThreadCount();
        Metrics m = phase(service, query, measured);
        System.out.printf(Locale.ROOT, "%-20s %12.2f %11.2f %11.2f %11.2f %11.2f %8d %9d%n",
                name, m.totalMs(), m.ops(), m.p50(), m.p95(), m.p99(), m.peak(), m.heap());
    }

    static Metrics phase(FlightHotelAggregator service, SearchQuery query, int count)
            throws Exception {
        var threads = ManagementFactory.getThreadMXBean();
        var runtime = Runtime.getRuntime();
        var requests = new ArrayList<Future<?>>(count);
        long[] latency = new long[count];
        try (var clients = Executors.newVirtualThreadPerTaskExecutor()) {
            long start = System.nanoTime();
            for (int i = 0; i < count; i++) {
                int index = i;
                long submitted = System.nanoTime();
                requests.add(clients.submit(() -> {
                    service.aggregateOffers(query);
                    latency[index] = System.nanoTime() - submitted;
                }));
            }
            for (var request : requests) {
                request.get();
            }
            long elapsed = System.nanoTime() - start;
            int peak = threads.getPeakThreadCount();
            long heap = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
            Arrays.sort(latency);
            return new Metrics(elapsed / 1e6, count * 1e9 / elapsed,
                    percentileMs(latency, 50), percentileMs(latency, 95),
                    percentileMs(latency, 99), peak, heap);
        }
    }

    static double percentileMs(long[] sortedNanos, int percent) {
        int rank = Math.toIntExact((sortedNanos.length * (long) percent + 99) / 100);
        return sortedNanos[rank - 1] / 1e6;
    }
}
