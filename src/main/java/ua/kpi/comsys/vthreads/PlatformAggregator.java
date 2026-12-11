package ua.kpi.comsys.vthreads;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

public final class PlatformAggregator extends ManagedAggregator {
    public PlatformAggregator() {
        this(new SimulatedProvider());
    }

    PlatformAggregator(OfferProvider provider) {
        super(new ThreadPoolExecutor(10, 10, 0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>()), provider);
    }

    @Override
    List<TravelOffer> collect(SearchQuery query) {
        var tasks = new ArrayList<Future<List<TravelOffer>>>();
        for (String name : SimulatedProvider.NAMES) {
            tasks.add(executor.submit(() -> search(name, query)));
        }
        var offers = new ArrayList<TravelOffer>();
        for (var task : tasks) {
            offers.addAll(await(task));
        }
        return offers;
    }
}
