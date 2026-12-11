package app.kidhargaya.ledger;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

final class SpendingInsights {
    record Month(LocalDate firstDay, boolean partial, long spent, long income) {}
    record Report(List<Month> months, List<Ledger.CategoryTotal> categories) {}

    private SpendingInsights() {}

    static Report load(Ledger ledger, LocalDate today, ZoneId zone) {
        HistoryWindow history = HistoryWindow.previousThreeMonths(today, zone);
        LocalDate tomorrow = today.plusDays(1);
        List<Month> months = new ArrayList<>();
        for (LocalDate month = history.start().withDayOfMonth(1);
             month.isBefore(tomorrow); month = month.plusMonths(1)) {
            LocalDate next = month.plusMonths(1);
            LocalDate effectiveStart = month.isBefore(history.start()) ? history.start() : month;
            LocalDate effectiveEnd = next.isAfter(tomorrow) ? tomorrow : next;
            boolean partial = !effectiveStart.equals(month) || next.isAfter(today);
            long start = history.timestamp(effectiveStart);
            long end = history.timestamp(effectiveEnd);
            months.add(new Month(month, partial, ledger.total(false, start, end), ledger.total(true, start, end, true)));
        }
        return new Report(months, ledger.spendingByCategory(history.startMillis(), history.timestamp(tomorrow)));
    }

    static List<Long> completedSurpluses(List<Month> months) {
        List<Long> values = new ArrayList<>();
        for (Month month : months) {
            if (!month.partial() && month.income() > 0 && month.spent() > 0) {
                values.add(month.income() - month.spent());
            }
        }
        return values;
    }
}
