package app.kidhargaya.ledger;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

record UpiQr(String payload, String address, String name, long paise, boolean signed) {
    static UpiQr parse(String raw) {
        if (raw == null || raw.length() > 4096) {
            throw new IllegalArgumentException("Scan a valid UPI payment QR.");
        }
        URI uri = URI.create(raw.trim());
        if (!"upi".equals(uri.getScheme()) || !"pay".equals(uri.getRawAuthority())
                || !uri.getRawPath().isEmpty() || uri.getRawQuery() == null || uri.getFragment() != null) {
            throw new IllegalArgumentException("This QR does not open a UPI payment.");
        }
        Map<String, String> fields = new HashMap<>();
        for (String field : uri.getRawQuery().split("&")) {
            String[] parts = field.split("=", 2);
            String key = decode(parts[0]).toLowerCase(Locale.ROOT);
            if (fields.containsKey(key)) {
                throw new IllegalArgumentException("The QR repeats a payment field.");
            }
            fields.put(key, parts.length == 2 ? decode(parts[1]) : "");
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
        return new UpiQr(raw.trim(), address, name.isEmpty() ? address : name, paise, fields.containsKey("sign"));
    }

    String handoffPayload(long requestedPaise) {
        // Signed payloads must reach the provider byte-for-byte.
        if (paise > 0 || signed) return payload;
        StringBuilder updated = new StringBuilder("upi://pay?");
        String query = payload.substring(payload.indexOf('?') + 1);
        for (String field : query.split("&")) {
            String key = decode(field.split("=", 2)[0]);
            if (!field.isEmpty() && !"am".equalsIgnoreCase(key)) {
                updated.append(field).append('&');
            }
        }
        return updated.append("am=").append(Money.decimal(requestedPaise)).toString();
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
