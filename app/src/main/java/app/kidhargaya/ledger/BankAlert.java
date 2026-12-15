package app.kidhargaya.ledger;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class BankAlert {
    static final String SAMPLE = "Rs. 428.50 debited from A/c XX1234 via UPI. UPI Ref 602938475612. Avl Bal Rs. 19,280.00.";

    private static final Pattern SENDER = Pattern.compile(
            "(?:[A-Z]{2}-[A-Z]{6}|HDFCBK|ICICIB|ICICIT|SBIINB|SBIPSG|AXISBK|KOTAKB|YESBNK|PNBSMS|BOBTXN|CANBNK)(?:-[TS])?");
    private static final Pattern FOOTER = Pattern.compile(
            "\\b(?:not you|not done by you|if (?:you did not|not done)|(?:never|do not) share|for (?:any )?disputes?)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REJECT = Pattern.compile(
            "\\b(?:otp|one[ -]time password|verification code|declined|failed|unsuccessful|pending|scheduled|requested|request to pay|due|will be (?:debited|credited)|could not be (?:debited|credited))\\b",
            Pattern.CASE_INSENSITIVE);
    private static final String CURRENCY = "(?:₹|\\bINR\\s*:?|\\bRs\\s*\\.?)";
    private static final Pattern BALANCE = Pattern.compile(
            "\\b(?:(?:avl|avail|available|closing|current|remaining|updated)\\.?\\s*(?:credit\\s+)?(?:bal(?:ance)?|limit|lmt)"
                    + "|(?:bal(?:ance)?|limit|lmt)(?=\\.?\\s*(?:[:=]|is\\b|" + CURRENCY + ")))"
                    + "\\.?\\s*[:=]?\\s*(?:is\\s+)?" + CURRENCY + "?\\s*" + Money.AMOUNT,
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ACCOUNT = Pattern.compile(
            "\\b(?:a\\s*/\\s*c|acct|account|card|upi|imps|neft|rtgs|atm|bank)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern DEBIT = Pattern.compile(
            "\\b(?:debited|spent|withdrawn|paid|sent)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern CREDIT = Pattern.compile(
            "\\b(?:credited|deposited|received|refunded|reversed)\\b", Pattern.CASE_INSENSITIVE);
    private static final String OWN_ACCOUNT = "(?:your\\s+)?(?:a\\s*/\\s*c|acct|account)\\b";
    private static final String MASKED_ACCOUNT = "(?:\\s+(?:[xX*#]+[0-9xX*#]*|[0-9]{2,}))?";
    private static final Pattern OWN_DEBIT = Pattern.compile(
            "\\b(?:(?:debited|withdrawn)\\s+from\\s+" + OWN_ACCOUNT
                    + "|" + OWN_ACCOUNT + MASKED_ACCOUNT + "\\s+(?:was\\s+)?debited)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern OWN_CREDIT = Pattern.compile(
            "\\b(?:(?:credited|deposited)\\s+(?:to|into)\\s+" + OWN_ACCOUNT
                    + "|" + OWN_ACCOUNT + MASKED_ACCOUNT + "\\s+(?:was\\s+)?credited)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern INR_AMOUNT = Pattern.compile(
            CURRENCY + "\\s*(" + Money.AMOUNT + ")(?![0-9A-Za-z]|[,.][0-9])",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REFERENCE = Pattern.compile(
            "\\b(?:upi\\s*(?:ref(?:erence)?|rrn|:)|txn\\s*(?:ref(?:erence)?|id)|utr|rrn|ref(?:erence)?)\\s*(?:no\\.?|number)?\\s*[:#.-]?\\s*([a-z0-9]{6,32})\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MERCHANT = Pattern.compile(
            "(?:;\\s*([^;.!?]{2,64}?)\\s+credited\\b|\\b(?:at|to|from)\\s+([\\p{L}0-9][\\p{L}0-9 &'-]{1,62}?)"
                    + "(?=\\s+(?:on|via|with)\\b|[;.!?]|$))",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ACCOUNT_DETAIL = Pattern.compile(
            "(?:\\b(?:a/c|acct|account|card|otp|pin)\\b|[0-9]{4,})", Pattern.CASE_INSENSITIVE);

    record Reading(BankAlert alert, String guidance) {}

    final long paise;
    final boolean income;
    final String reference;
    final String key;
    final String title;
    final String category;
    final String sourceBody;

    private BankAlert(long paise, boolean income, String reference, String key, String title, String category,
                      String sourceBody) {
        this.paise = paise;
        this.income = income;
        this.reference = reference;
        this.key = key;
        this.title = title;
        this.category = category;
        this.sourceBody = sourceBody;
    }

    static boolean supportedSender(String address) {
        return address != null && SENDER.matcher(address.trim().toUpperCase(Locale.ROOT)).matches();
    }

    static BankAlert parse(String body) {
        return read(body).alert();
    }

    static Reading read(String body) {
        if (body == null || body.trim().isEmpty()) {
            return new Reading(null, "Paste the full bank alert to see the amount.");
        }
        if (body.length() > 4000) {
            return new Reading(null, "Paste one bank alert at a time.");
        }
        String normalized = body.replaceAll("[\\p{Z}\\s]+", " ").trim();
        Matcher footer = FOOTER.matcher(normalized);
        String details = footer.find() ? normalized.substring(0, footer.start()) : normalized;
        if (REJECT.matcher(details).find()) {
            return new Reading(null, "This looks like a code, payment request, or an incomplete transaction.");
        }
        String transaction = BALANCE.matcher(details).replaceAll(" ");
        Matcher amounts = INR_AMOUNT.matcher(transaction);
        if (!amounts.find()) return new Reading(null, "No INR transaction amount found.");
        String value = amounts.group(1);
        if (amounts.find()) return new Reading(null, "More than one transaction amount was found.");

        boolean debit = DEBIT.matcher(transaction).find();
        boolean credit = CREDIT.matcher(transaction).find();
        if (debit && credit) {
            // Bank alerts can describe both sides of one transfer.
            debit = OWN_DEBIT.matcher(transaction).find();
            credit = OWN_CREDIT.matcher(transaction).find();
        }
        if (debit == credit || !ACCOUNT.matcher(transaction).find()) {
            return new Reading(null, "Couldn’t tell whether this was a debit or a credit.");
        }

        long paise;
        try {
            paise = Money.parse(value);
        } catch (IllegalArgumentException invalid) {
            return new Reading(null, "No valid INR transaction amount found.");
        }
        Matcher references = REFERENCE.matcher(details);
        String reference = references.find() ? references.group(1).toUpperCase(Locale.ROOT) : "";
        String direction = credit ? "in:" : "out:";
        String key = reference.isEmpty()
                ? direction + "body:" + digest(normalized.toLowerCase(Locale.ROOT))
                : direction + "ref:" + reference + ":" + paise;
        String category = CategoryModel.classify(transaction, credit);
        return new Reading(new BankAlert(paise, credit, reference, key, title(transaction, credit), category, body),
                (credit ? "Credit  +" : "Debit  −") + Money.display(paise));
    }

    private static String title(String transaction, boolean income) {
        Matcher names = MERCHANT.matcher(transaction);
        while (names.find()) {
            String candidate = (names.group(1) != null ? names.group(1) : names.group(2)).trim();
            if (candidate.matches("[\\p{L}][\\p{L}0-9 &'’-]{1,62}") && !ACCOUNT_DETAIL.matcher(candidate).find()) {
                return candidate;
            }
        }
        return income ? "Bank credit" : "Bank debit";
    }

    private static String digest(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte value : digest) {
                hex.append(Character.forDigit((value & 0xff) >>> 4, 16));
                hex.append(Character.forDigit(value & 0xf, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
