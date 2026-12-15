package app.kidhargaya.ledger;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

record UpiQr(String payload, String address, String name, long paise, boolean signed) {
    private static final Pattern PAY_LINK = Pattern.compile("^upi://pay/?\\?", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAYMENT_FIELDS = Pattern.compile("pa|pn|am|mam|cu|mc|tr|tid|sign");

    static UpiQr parse(String raw) {
        if (raw == null || raw.length() > 4096) {
            throw new IllegalArgumentException("Scan a valid UPI payment QR.");
        }
        String text = raw.trim();
        if (text.startsWith("\uFEFF")) text = text.substring(1).trim();
        Matcher link = PAY_LINK.matcher(text);
        if (!link.find()) {
            if (text.startsWith("000201")) {
                throw new IllegalArgumentException("This looks like a BharatQR or card QR. Use the UPI QR or enter the printed UPI ID.");
            }
            throw new IllegalArgumentException("This code doesn’t contain a UPI payment link.");
        }
        String query = text.substring(link.end());
        String normalized = "upi://pay?" + query.replace(" ", "%20");
        URI uri;
        try {
            uri = URI.create(normalized);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("The QR contains an invalid UPI link.");
        }
        if (uri.getFragment() != null) {
            throw new IllegalArgumentException("The UPI QR contains an invalid payment link.");
        }

        Map<String, String> fields = new HashMap<>();
        for (String field : query.split("&")) {
            if (field.isEmpty()) continue;
            String[] parts = field.split("=", 2);
            String key = decode(parts[0]).toLowerCase(Locale.ROOT);
            if (!PAYMENT_FIELDS.matcher(key).matches()) continue;
            String value = parts.length == 2 ? decode(parts[1]) : "";
            String previous = fields.putIfAbsent(key, value);
            if (previous != null && !previous.equals(value)) {
                throw new IllegalArgumentException("The QR has conflicting payment details.");
            }
        }
        String address = fields.getOrDefault("pa", "");
        if (!Upi.validAddress(address)) {
            throw new IllegalArgumentException("The QR is missing a valid payee UPI ID.");
        }
        String currency = fields.getOrDefault("cu", "INR");
        if (!currency.isEmpty() && !"INR".equalsIgnoreCase(currency)) {
            throw new IllegalArgumentException("This QR uses a currency other than INR.");
        }
        String amount = fields.getOrDefault("am", "");
        long paise = amount.isEmpty() || amount.matches("0+(?:\\.0{1,2})?") ? 0 : Money.parse(amount);
        String name = fields.getOrDefault("pn", "").replaceAll("\\p{C}", "").trim();
        boolean signed = fields.containsKey("sign");
        return new UpiQr(text, address, name.isEmpty() ? address : name, paise, signed);
    }

    String handoffPayload(long requestedPaise, String reference) {
        // Signed payloads must reach the provider byte-for-byte.
        if (signed) return payload;
        long amount = paise > 0 ? paise : requestedPaise;
        if (amount <= 0) throw new IllegalArgumentException("Add a payment amount.");
        StringBuilder updated = new StringBuilder("upi://pay?");
        String query = payload.substring(payload.indexOf('?') + 1).replace(" ", "%20");
        boolean hasName = false;
        boolean hasReference = false;
        var emitted = new HashSet<String>();
        for (String field : query.split("&")) {
            if (field.isEmpty()) continue;
            String[] parts = field.split("=", 2);
            String key = decode(parts[0]).toLowerCase(Locale.ROOT);
            if (key.equals("am") || key.equals("cu")) continue;
            if (key.equals("pn") || key.equals("tr")) {
                if (parts.length < 2 || decode(parts[1]).trim().isEmpty()) continue;
                if (key.equals("pn")) hasName = true;
                else hasReference = true;
            }
            if (PAYMENT_FIELDS.matcher(key).matches()) {
                if (emitted.add(key)) {
                    updated.append(key).append('=').append(parts.length == 2 ? parts[1] : "").append('&');
                }
            } else {
                updated.append(field).append('&');
            }
        }
        if (!hasName) updated.append("pn=").append(encode(name)).append('&');
        if (!hasReference) updated.append("tr=").append(encode(reference)).append('&');
        return updated.append("am=").append(Money.decimal(amount)).append("&cu=INR").toString();
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("A payment field in the QR is incorrectly encoded.");
        } catch (UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
