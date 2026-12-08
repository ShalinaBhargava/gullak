package app.kidhargaya.ledger;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.regex.Pattern;

final class Money {
    private static final String WHOLE = "(?:[0-9]{1,9}|[0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,2}(?:,[0-9]{2})+,[0-9]{3})";
    static final String AMOUNT = WHOLE + "(?:\\.[0-9]{1,2})?";
    private static final Pattern VALID = Pattern.compile(AMOUNT);
    private static final long LIMIT = 99_999_999_999L;

    private Money() {}

    static long parse(String value) {
        String input = value.trim();
        if (input.length() > 16 || !VALID.matcher(input).matches()) {
            throw new IllegalArgumentException("Enter a valid rupee amount with up to two decimal places.");
        }
        long paise = new BigDecimal(input.replace(",", "")).movePointRight(2).longValueExact();
        if (paise <= 0 || paise > LIMIT) {
            throw new IllegalArgumentException("Enter an amount above zero and below ₹100 crore.");
        }
        return paise;
    }

    static String decimal(long paise) {
        return BigDecimal.valueOf(paise, 2).toPlainString();
    }

    static String display(long paise) {
        String whole = Long.toString(paise / 100);
        if (whole.length() > 3) {
            int lastGroup = whole.length() - 3;
            StringBuilder groups = new StringBuilder(whole.substring(lastGroup));
            for (int end = lastGroup; end > 0; end -= 2) {
                groups.insert(0, whole.substring(Math.max(0, end - 2), end) + ",");
            }
            whole = groups.toString();
        }
        DecimalFormat cents = new DecimalFormat("00", DecimalFormatSymbols.getInstance(Locale.ROOT));
        return "₹" + whole + (paise % 100 == 0 ? "" : "." + cents.format(paise % 100));
    }
}
