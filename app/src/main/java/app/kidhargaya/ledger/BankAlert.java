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
            "(?:[A-Z]{2}-)?(HDFCBK|ICICIB|ICICIT|SBIINB|SBIPSG|AXISBK|KOTAKB|YESBNK|PNBSMS|BOBTXN|CANBNK)(?:-T)?");
    private static final Pattern REJECT = Pattern.compile(
            "\\b(?:otp|one[ -]time password|verification code|declined|failed|unsuccessful|pending|scheduled|requested|request to pay|due|will be (?:debited|credited)|could not be (?:debited|credited))\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BALANCE = Pattern.compile(
            "\\b(?:avl\\.?\\s*(?:bal|balance)|(?:available|closing|current|remaining)\\s+(?:bal|balance)|balance\\s+(?:is|after|INR|Rs))\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ACCOUNT = Pattern.compile(
            "\\b(?:a/c|acct|account|card|upi|imps|neft|rtgs|atm)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern DEBIT = Pattern.compile(
            "\\b(?:debited|spent|withdrawn|paid|sent)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern CREDIT = Pattern.compile(
            "\\b(?:credited|deposited|received|refunded|reversed)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern INR_AMOUNT = Pattern.compile(
            "(?:₹|\\bINR\\s*:?|\\bRs\\s*\\.?)\\s*(" + Money.AMOUNT + ")(?![0-9A-Za-z]|[,.][0-9])",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REFERENCE = Pattern.compile(
            "\\b(?:upi\\s*(?:ref(?:erence)?|rrn)|txn\\s*(?:ref(?:erence)?|id)|utr|rrn|ref(?:erence)?)\\s*(?:no\\.?|number)?\\s*[:#.-]?\\s*([a-z0-9]{6,32})\\b",
            Pattern.CASE_INSENSITIVE);

    final long paise;
    final boolean income;
    final String reference;
    final String key;

    private BankAlert(long paise, boolean income, String reference, String key) {
        this.paise = paise;
        this.income = income;
        this.reference = reference;
        this.key = key;
    }

    static boolean supportedSender(String address) {
        return address != null && SENDER.matcher(address.trim().toUpperCase(Locale.ROOT)).matches();
    }

    static BankAlert parse(String body) {
        if (body == null || body.length() > 4000 || REJECT.matcher(body).find()) {
            return null;
        }
        String normalized = body.replaceAll("[\\p{Z}\\s]+", " ").trim();
        Matcher balance = BALANCE.matcher(normalized);
        String transaction = balance.find() ? normalized.substring(0, balance.start()) : normalized;
        boolean debit = DEBIT.matcher(transaction).find();
        boolean credit = CREDIT.matcher(transaction).find();
        if (debit == credit || !ACCOUNT.matcher(transaction).find()) {
            return null;
        }
        Matcher amounts = INR_AMOUNT.matcher(transaction);
        if (!amounts.find()) return null;
        String value = amounts.group(1);
        if (amounts.find()) return null;

        long paise;
        try {
            paise = Money.parse(value);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
        Matcher references = REFERENCE.matcher(normalized);
        String reference = references.find() ? references.group(1).toUpperCase(Locale.ROOT) : "";
        String direction = credit ? "in:" : "out:";
        String key = reference.isEmpty()
                ? direction + "body:" + digest(normalized.toLowerCase(Locale.ROOT))
                : direction + "ref:" + reference + ":" + paise;
        return new BankAlert(paise, credit, reference, key);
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
