package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.Executors;

public final class VirtualAggregator extends ManagedAggregator {
    public VirtualAggregator() {
        this(new SimulatedProvider());
    }

    VirtualAggregator(OfferProvider provider) {
        super(Executors.newVirtualThreadPerTaskExecutor(), provider);
    }

    @Override
    List<TravelOffer> collect(SearchQuery query) {
        var calls = SimulatedProvider.NAMES.stream()
                .map(name -> executor.submit(() -> search(name, query)))
                .toList();
        return calls.stream().flatMap(call -> await(call).stream()).toList();
    }
}
