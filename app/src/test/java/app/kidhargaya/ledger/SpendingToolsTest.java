package app.kidhargaya.ledger;

import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class SpendingToolsTest {
    @Test public void historyUsesLocalMidnightAndExcludesToday() {
        HistoryWindow window = HistoryWindow.previousThreeMonths(
                LocalDate.of(2026, 12, 11), ZoneId.of("Asia/Kolkata"));
        assertEquals(Instant.parse("2026-09-10T18:30:00Z").toEpochMilli(), window.startMillis());
        assertEquals(Instant.parse("2026-12-10T18:30:00Z").toEpochMilli(), window.endMillis());
    }

    @Test public void categorizesSpendingFromWordsAndLeavesUnfamiliarExpensesAsOther() {
        assertEquals("Groceries", CategoryModel.classify("UPI debit to Swiggy Instamart", false));
        assertEquals("Health", CategoryModel.classify("Debited to Demo Pharmacy", false));
        assertEquals(CategoryModel.LOAN, CategoryModel.classify("Personal loan EMI", false));
        assertEquals(CategoryModel.OTHER, CategoryModel.classify("Rs 99 debited to DEMO", false));
        assertEquals(CategoryModel.REFUND, CategoryModel.classify("UPI reversal credited", true));
        assertEquals(CategoryModel.TRANSFER, CategoryModel.classify("Self transfer received", true));
    }

    @Test public void bankAlertSavesDerivedCategoryAndMerchantWithoutAccountDetails() {
        BankAlert alert = BankAlert.parse("INR 261.80 spent on Card XX1234 at Demo Pharmacy on 08-Dec-26. Ref 112233445566.");
        assertEquals("Demo Pharmacy", alert.title);
        assertEquals("Health", alert.category);
        assertEquals(26_180, alert.paise);
    }

    @Test public void suggestsOnlyAgainstConservativeCompletedSurplus() {
        var months = Arrays.asList(
                new SpendingInsights.Month(LocalDate.of(2026, 9, 1), true, 500, 1_000_000),
                new SpendingInsights.Month(LocalDate.of(2026, 10, 1), false, 200_000, 230_399),
                new SpendingInsights.Month(LocalDate.of(2026, 11, 1), false, 150_000, 240_000),
                new SpendingInsights.Month(LocalDate.of(2026, 12, 1), true, 500, 700));
        var surplus = SpendingInsights.completedSurpluses(months);
        assertEquals(Arrays.asList(30_399L, 90_000L), surplus);
        assertEquals(7_500, LoanPlan.suggestedExtra(surplus, true));
        assertEquals(0, LoanPlan.suggestedExtra(surplus, false));
        assertEquals(0, LoanPlan.suggestedExtra(Arrays.asList(35_000L, -200L), true));
        assertEquals(0, LoanPlan.suggestedExtra(Arrays.asList(35_000L), true));
    }

    @Test public void estimatesMonthlyInterestAndTheFinalPartialPaymentInPaise() {
        var rate = LoanPlan.parseAnnualRate("12");
        assertEquals(new LoanPlan.Payoff(2, 1_410), LoanPlan.calculate(100_000, rate, 60_000));
        assertEquals(new LoanPlan.Payoff(2, 1_110), LoanPlan.calculate(100_000, rate, 90_000));
        assertEquals(new LoanPlan.Payoff(3, 0), LoanPlan.calculate(100_000, LoanPlan.parseAnnualRate("0"), 39_000));
        assertThrows(IllegalArgumentException.class, () -> LoanPlan.calculate(100_000, rate, 1_000));
    }
}
