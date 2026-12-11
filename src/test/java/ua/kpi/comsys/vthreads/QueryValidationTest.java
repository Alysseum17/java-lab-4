package ua.kpi.comsys.vthreads;

import java.time.LocalDate;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class QueryValidationTest {
    private static final LocalDate TODAY = LocalDate.of(2028, 2, 29);
    private static final LocalDate TOMORROW = TODAY.plusDays(1);

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "kbp", "KbP", "KB", "KBPP", "KB2", " KB", "КВР", "KBP ", "KB\n"})
    void rejectsMalformedCodesInEitherPosition(String code) {
        assertThrows(IllegalArgumentException.class, () ->
                QueryValidation.validate(new SearchQuery(code, "LHR", TOMORROW), TODAY));
        assertThrows(IllegalArgumentException.class, () ->
                QueryValidation.validate(new SearchQuery("KBP", code, TOMORROW), TODAY));
    }

    @Test
    void rejectsMissingQuery() {
        assertThrows(IllegalArgumentException.class, () -> QueryValidation.validate(null, TODAY));
    }

    @Test
    void rejectsIdenticalAirports() {
        assertThrows(IllegalArgumentException.class, () ->
                QueryValidation.validate(new SearchQuery("KBP", "KBP", TOMORROW), TODAY));
    }

    @ParameterizedTest
    @MethodSource("validDates")
    void acceptsDatesInsideWindow(LocalDate date) {
        assertDoesNotThrow(() -> checkDate(date));
    }

    static Stream<LocalDate> validDates() {
        return Stream.of(TOMORROW, TODAY.plusMonths(6), TODAY.plusYears(1));
    }

    @ParameterizedTest
    @NullSource
    @MethodSource("invalidDates")
    void rejectsDatesOutsideWindow(LocalDate date) {
        assertThrows(IllegalArgumentException.class, () -> checkDate(date));
    }

    static Stream<LocalDate> invalidDates() {
        return Stream.of(TODAY.minusDays(1), TODAY, TODAY.plusYears(1).plusDays(1));
    }

    private static void checkDate(LocalDate date) {
        QueryValidation.validate(new SearchQuery("KBP", "LHR", date), TODAY);
    }
}