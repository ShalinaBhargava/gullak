package app.kidhargaya.ledger;

import android.content.Intent;
import android.net.Uri;

import java.util.UUID;
import java.util.regex.Pattern;

final class Upi {
    private static final Pattern ADDRESS = Pattern.compile("[a-zA-Z0-9][a-zA-Z0-9._-]{1,127}@[a-zA-Z0-9][a-zA-Z0-9.-]{1,63}");
    private static final Pattern DECLINE = Pattern.compile("(?:^|[&?])\\s*status\\s*=\\s*(?:failure|failed|declined)\\s*(?:&|$)",
            Pattern.CASE_INSENSITIVE);

    private Upi() {}

    static boolean validAddress(String address) {
        return ADDRESS.matcher(address).matches();
    }

    static boolean reportsDecline(String response) {
        return response != null && DECLINE.matcher(response).find();
    }

    static Intent payment(String address, String payee, long paise) {
        String reference = UUID.randomUUID().toString().replace("-", "");
        Uri uri = new Uri.Builder()
                .scheme("upi")
                .authority("pay")
                .appendQueryParameter("pa", address)
                .appendQueryParameter("pn", payee)
                .appendQueryParameter("tr", reference)
                .appendQueryParameter("am", Money.decimal(paise))
                .appendQueryParameter("cu", "INR")
                .build();
        return new Intent(Intent.ACTION_VIEW, uri);
    }

    static Intent payment(UpiQr qr, long paise) {
        String reference = UUID.randomUUID().toString().replace("-", "");
        return new Intent(Intent.ACTION_VIEW, Uri.parse(qr.handoffPayload(paise, reference)));
    }
}
