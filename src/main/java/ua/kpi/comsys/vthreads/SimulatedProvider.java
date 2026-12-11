package ua.kpi.comsys.vthreads;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;

final class SimulatedProvider implements OfferProvider {
    static final List<String> NAMES = List.of("SkyScanner", "Booking", "Expedia");
    static final String TIMEOUT = "Provider timeout";

    @Override
    public List<TravelOffer> search(String name, SearchQuery query) {
        var random = ThreadLocalRandom.current();
        try {
            Thread.sleep(random.nextInt(200, 801));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Provider interrupted", e);
        }
        return response(name, query, random);
    }

    static List<TravelOffer> response(String name, SearchQuery query, RandomGenerator random) {
        if (random.nextInt(100) < 15) {
            throw new RuntimeException(TIMEOUT);
        }
        BigDecimal price = BigDecimal.valueOf(random.nextInt(5000, 250001), 2);
        double rating = random.nextInt(10, 51) / 10.0;
        String details = "Flight and hotel: %s to %s on %s".formatted(
                query.origin(), query.destination(), query.date());
        return List.of(new TravelOffer(name, price, rating, details));
    }
}
