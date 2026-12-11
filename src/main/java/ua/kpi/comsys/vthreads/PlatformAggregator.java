package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.Executors;

public final class PlatformAggregator extends ManagedAggregator {
    public PlatformAggregator() {
        this(new SimulatedProvider());
    }

    PlatformAggregator(OfferProvider provider) {
        super(Executors.newFixedThreadPool(10), provider);
    }

    @Override
    List<TravelOffer> collect(SearchQuery query) {
        var calls = SimulatedProvider.NAMES.stream()
                .map(name -> executor.submit(() -> search(name, query)))
                .toList();

        return calls.stream()
                .flatMap(call -> await(call).stream())
                .toList();
    }
}