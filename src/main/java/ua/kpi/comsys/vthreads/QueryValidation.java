package ua.kpi.comsys.vthreads;

import java.time.LocalDate;
import java.util.regex.Pattern;

final class QueryValidation {
    private static final Pattern AIRPORT = Pattern.compile("[A-Z]{3}");

    private QueryValidation() {}

    static void validate(SearchQuery query, LocalDate today) {
        if (query == null) {
            throw new IllegalArgumentException("Query is required");
        }
        if (!validCode(query.origin()) || !validCode(query.destination())) {
            throw new IllegalArgumentException("Airport codes must match [A-Z]{3}");
        }
        if (query.origin().equals(query.destination())) {
            throw new IllegalArgumentException("Airports must differ");
        }
        LocalDate date = query.date();
        if (date == null || !date.isAfter(today) || date.isAfter(today.plusYears(1))) {
            throw new IllegalArgumentException("Date must be in the next year");
        }
    }

    private static boolean validCode(String value) {
        return value != null && AIRPORT.matcher(value).matches();
    }
}
