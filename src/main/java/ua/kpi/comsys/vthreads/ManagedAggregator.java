package ua.kpi.comsys.vthreads;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

abstract class ManagedAggregator implements FlightHotelAggregator, AutoCloseable {
    final ExecutorService executor;
    private final OfferProvider provider;

    ManagedAggregator(ExecutorService executor, OfferProvider provider) {
        this.executor = executor;
        this.provider = provider;
    }

    @Override
    public final AggregatedResult aggregateOffers(SearchQuery query) {
        long start = System.nanoTime();
        QueryValidation.validate(query, LocalDate.now());
        List<TravelOffer> offers = collect(query);
        String traceId = "TRACE-FLIGHT-" + UUID.randomUUID();
        return new AggregatedResult(traceId, query, List.copyOf(offers),
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
    }

    abstract List<TravelOffer> collect(SearchQuery query);

    final List<TravelOffer> search(String name, SearchQuery query) {
        try {
            return provider.search(name, query);
        } catch (RuntimeException e) {
            if (e.getClass() == RuntimeException.class && e.getCause() == null
                    && SimulatedProvider.TIMEOUT.equals(e.getMessage())) {
                return List.of();
            }
            throw e;
        }
    }

    static <T> T await(Future<T> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Aggregation interrupted", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException cause) throw cause;
            if (e.getCause() instanceof Error cause) throw cause;
            throw new IllegalStateException("Provider task failed", e.getCause());
        }
    }

    @Override
    public final void close() {
        executor.close();
    }
}
