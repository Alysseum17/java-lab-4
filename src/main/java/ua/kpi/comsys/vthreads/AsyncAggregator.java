package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;

public final class AsyncAggregator extends ManagedAggregator {
    public AsyncAggregator() {
        this(new SimulatedProvider());
    }

    AsyncAggregator(OfferProvider provider) {
        super(Executors.newFixedThreadPool(10), provider);
    }

    @Override
    List<TravelOffer> collect(SearchQuery query) {
        var calls = SimulatedProvider.NAMES.stream()
                .map(name -> CompletableFuture.supplyAsync(() -> search(name, query), executor))
                .toList();
        var combined = CompletableFuture.allOf(calls.toArray(CompletableFuture<?>[]::new))
                .thenApply(done -> calls.stream()
                        .flatMap(call -> call.join().stream())
                        .toList());
        return await(combined);
    }
}
