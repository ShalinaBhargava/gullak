package app.kidhargaya.ledger;

import java.time.LocalDate;
import java.time.ZoneId;

record HistoryWindow(LocalDate start, LocalDate endExclusive, ZoneId zone) {
    static HistoryWindow previousThreeMonths(LocalDate today, ZoneId zone) {
        return new HistoryWindow(today.minusMonths(3), today, zone);
    }

    long timestamp(LocalDate date) {
        return date.atStartOfDay(zone).toInstant().toEpochMilli();
    }

    long startMillis() {
        return timestamp(start);
    }

    long endMillis() {
        return timestamp(endExclusive);
    }
}
