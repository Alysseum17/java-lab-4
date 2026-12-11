package ua.kpi.comsys.vthreads;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Random;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class SimulatedProviderTest {
    private static final SearchQuery QUERY = new SearchQuery("KBP", "LHR", LocalDate.of(2028, 5, 1));

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void generatesEndpointsAndRoute(boolean upper) {
        var random = new Random() {
            @Override public int nextInt(int bound) { return 15; }
            @Override public int nextInt(int origin, int bound) { return upper ? bound - 1 : origin; }
        };
        for (String name : SimulatedProvider.NAMES) {
            var offer = SimulatedProvider.response(name, QUERY, random).getFirst();
            assertEquals(name, offer.providerName());
            assertEquals(new BigDecimal(upper ? "2500.00" : "50.00"), offer.price());
            assertEquals(upper ? 5.0 : 1.0, offer.rating());
            assertEquals("Flight and hotel: KBP to LHR on 2028-05-01", offer.details());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 14})
    void timesOutOnDrawBelowFifteen(int draw) {
        var random = new Random() {
            @Override public int nextInt(int bound) {
                assertEquals(100, bound);
                return draw;
            }
        };
        var error = assertThrowsExactly(RuntimeException.class,
                () -> SimulatedProvider.response("Booking", QUERY, random));
        assertEquals("Provider timeout", error.getMessage());
    }

    @Test
    void generatesInteriorValues() {
        var random = new Random() {
            @Override public int nextInt(int bound) {
                assertEquals(100, bound);
                return 99;
            }

            @Override public int nextInt(int origin, int bound) {
                if (origin == 5000 && bound == 250001) return 12345;
                if (origin == 10 && bound == 51) return 47;
                throw new AssertionError("Unexpected range");
            }
        };
        var offers = SimulatedProvider.response("Booking", QUERY, random);
        assertEquals(List.of(new TravelOffer("Booking", new BigDecimal("123.45"), 4.7,
                "Flight and hotel: KBP to LHR on 2028-05-01")), offers);
    }

    @Test
    void interruptedSleepPreservesFlag() {
        Thread.currentThread().interrupt();
        try {
            var error = assertThrows(IllegalStateException.class,
                    () -> new SimulatedProvider().search("Expedia", QUERY));
            assertInstanceOf(InterruptedException.class, error.getCause());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
}