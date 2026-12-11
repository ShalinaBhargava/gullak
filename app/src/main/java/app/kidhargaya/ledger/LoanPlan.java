package app.kidhargaya.ledger;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

final class LoanPlan {
    private static final int MONTH_LIMIT = 600;

    record Payoff(int months, long interest) {}

    private LoanPlan() {}

    static long suggestedExtra(List<Long> completedMonthSurpluses, boolean repaymentsIncluded) {
        if (!repaymentsIncluded || completedMonthSurpluses.size() < 2) return 0;
        long minimum = Long.MAX_VALUE;
        for (long surplus : completedMonthSurpluses) minimum = Math.min(minimum, surplus);
        return Math.max(0, minimum) / 400 * 100;
    }

    static BigDecimal parseAnnualRate(String text) {
        String input = text.trim();
        if (!input.matches("[0-9]{1,3}(?:\\.[0-9]{1,4})?")) {
            throw new IllegalArgumentException("Enter an annual interest rate between 0% and 100%.");
        }
        BigDecimal rate = new BigDecimal(input);
        if (rate.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalArgumentException("Enter an annual interest rate between 0% and 100%.");
        }
        return rate;
    }

    static Payoff calculate(long principal, BigDecimal annualPercentage, long monthlyPayment) {
        if (principal <= 0 || monthlyPayment <= 0 || annualPercentage.signum() < 0) {
            throw new IllegalArgumentException("Check the balance, interest rate, and monthly payment.");
        }
        BigDecimal monthlyRate = annualPercentage.movePointLeft(2)
                .divide(BigDecimal.valueOf(12), 20, RoundingMode.HALF_EVEN);
        long balance = principal;
        long interest = 0;
        for (int month = 1; month <= MONTH_LIMIT; month++) {
            long charge = BigDecimal.valueOf(balance).multiply(monthlyRate)
                    .setScale(0, RoundingMode.HALF_UP).longValueExact();
            if (monthlyPayment <= charge) {
                throw new IllegalArgumentException("The monthly payment must cover more than the monthly interest.");
            }
            interest += charge;
            long towardPrincipal = monthlyPayment - charge;
            if (towardPrincipal >= balance) return new Payoff(month, interest);
            balance -= towardPrincipal;
        }
        throw new IllegalArgumentException("That payment amount takes more than 50 years to clear the balance.");
    }
}
