package ua.kpi.comsys.vthreads;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.*;
import java.util.function.Function;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(15)
class AggregatorTest {
    enum Model {
        PLATFORM(PlatformAggregator::new), ASYNC(AsyncAggregator::new), VIRTUAL(VirtualAggregator::new);

        final Function<OfferProvider, ManagedAggregator> create;

        Model(Function<OfferProvider, ManagedAggregator> create) {
            this.create = create;
        }
    }

    private static final SearchQuery QUERY = new SearchQuery("KBP", "LHR", LocalDate.now().plusDays(7));
    private static final List<String> NAMES = List.of("SkyScanner", "Booking", "Expedia");

    private static TravelOffer offer(String name, SearchQuery q) {
        return new TravelOffer(name, BigDecimal.valueOf(100), 4.5, q.destination());
    }

    @ParameterizedTest
    @EnumSource(Model.class)
    void keepsEveryOfferFromSurvivingProviders(Model model) {
        for (int mask = 0; mask < 8; mask++) {
            int failed = mask;
            var failures = IntStream.range(0, NAMES.size())
                    .filter(i -> (failed & (1 << i)) != 0)
                    .mapToObj(NAMES::get).toList();
            var invoked = new ConcurrentLinkedQueue<String>();
            try (var service = model.create.apply((name, q) -> {
                invoked.add(name);
                assertSame(QUERY, q);
                if (failures.contains(name)) throw new RuntimeException("Provider timeout");
                return List.of(offer(name, q), offer(name, q));
            })) {
                var result = service.aggregateOffers(QUERY);
                var expected = NAMES.stream().filter(name -> !failures.contains(name))
                        .flatMap(name -> List.of(offer(name, QUERY), offer(name, QUERY)).stream())
                        .toList();
                assertEquals(expected, result.offers());
                assertEquals(NAMES.stream().sorted().toList(), invoked.stream().sorted().toList());
                assertSame(QUERY, result.query());
                assertTrue(result.executionTimeMs() >= 0);
                assertTrue(result.traceId().startsWith("TRACE-FLIGHT-"));
                String suffix = result.traceId().substring("TRACE-FLIGHT-".length());
                assertEquals(suffix, UUID.fromString(suffix).toString());
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Model.class)
    void rejectsInvalidQueriesBeforeCallingProviders(Model model) {
        var calls = new AtomicInteger();
        try (var service = model.create.apply((name, q) -> {
            calls.incrementAndGet();
            return List.of();
        })) {
            assertThrows(IllegalArgumentException.class, () -> service.aggregateOffers(null));
            assertThrows(IllegalArgumentException.class, () -> service.aggregateOffers(
                    new SearchQuery("kbp", "LHR", QUERY.date())));
            assertThrows(IllegalArgumentException.class, () -> service.aggregateOffers(
                    new SearchQuery("KBP", "KBP", QUERY.date())));
            assertThrows(IllegalArgumentException.class, () -> service.aggregateOffers(
                    new SearchQuery("KBP", "LHR", LocalDate.now())));
            assertEquals(0, calls.get());
        }
    }

    @ParameterizedTest
    @EnumSource(Model.class)
    void propagatesUnexpectedProviderFailures(Model model) {
        var errors = List.of(
                new IllegalStateException("Provider timeout"),
                new RuntimeException("Provider timeout", new IllegalArgumentException()),
                new RuntimeException("Different failure"),
                new RuntimeException(),
                new AssertionError("Broken provider"));
        for (var error : errors) {
            try (var service = model.create.apply((name, q) -> {
                if (name.equals("Booking")) {
                    if (error instanceof RuntimeException cause) throw cause;
                    throw (Error) error;
                }
                return List.of(offer(name, q));
            })) {
                var actual = assertThrows(error.getClass(), () -> service.aggregateOffers(QUERY));
                assertSame(error, actual);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Model.class)
    void returnsImmutableSnapshot(Model model) {
        var source = new ArrayList<>(List.of(offer("Booking", QUERY)));
        try (var service = model.create.apply((name, q) ->
                name.equals("Booking") ? source : List.of())) {
            var result = service.aggregateOffers(QUERY);
            var expected = List.copyOf(source);
            source.clear();
            assertEquals(expected, result.offers());
            assertThrows(UnsupportedOperationException.class, () -> result.offers().clear());
        }
    }

    @ParameterizedTest
    @EnumSource(Model.class)
    void closesExecutorAndRejectsFurtherSubmissions(Model model) {
        var service = model.create.apply((name, q) -> List.of());
        try (service) {
            assertFalse(service.executor.isShutdown());
            service.aggregateOffers(QUERY);
        }
        assertTrue(service.executor.isShutdown());
        assertTrue(service.executor.isTerminated());
        assertThrows(RejectedExecutionException.class, () -> service.aggregateOffers(QUERY));
    }

    @ParameterizedTest
    @EnumSource(Model.class)
    void overlapsSixCallsAndKeepsRequestsSeparate(Model model) throws Exception {
        var started = new CountDownLatch(6);
        var release = new CountDownLatch(1);
        var other = new SearchQuery("CDG", "FRA", QUERY.date());
        var workers = new ConcurrentLinkedQueue<Thread>();
        try (var service = model.create.apply((name, q) -> {
            workers.add(Thread.currentThread());
            started.countDown();
            try {
                if (!release.await(8, TimeUnit.SECONDS)) throw new AssertionError("Gate timed out");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
            return List.of(offer(name, q));
        }); var clients = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = clients.submit(() -> service.aggregateOffers(QUERY));
            var second = clients.submit(() -> service.aggregateOffers(other));
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS));
                assertFalse(first.isDone());
                assertFalse(second.isDone());
            } finally {
                release.countDown();
            }
            var a = first.get();
            var b = second.get();
            assertNotEquals(a.traceId(), b.traceId());
            assertEquals(NAMES.stream().map(n -> offer(n, QUERY)).toList(), a.offers());
            assertEquals(NAMES.stream().map(n -> offer(n, other)).toList(), b.offers());
            assertTrue(workers.stream().allMatch(t -> t.isVirtual() == (model == Model.VIRTUAL)));
        }
        for (Thread thread : workers) {
            thread.join(1000);
            assertFalse(thread.isAlive());
        }
    }
}