package app.kidhargaya.ledger;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.Telephony;

import java.util.ArrayList;
import java.util.List;

final class SmsHistory {
    private SmsHistory() {}

    static Ledger.ImportSummary read(Context context, HistoryWindow window) {
        if (!BuildConfig.AUTO_SMS || context.checkSelfPermission(Manifest.permission.READ_SMS)
                != PackageManager.PERMISSION_GRANTED) {
            throw new SecurityException("SMS history permission is not available.");
        }
        String[] columns = {Telephony.Sms.ADDRESS, Telephony.Sms.DATE, Telephony.Sms.BODY};
        String selection = Telephony.Sms.DATE + " >= ? AND " + Telephony.Sms.DATE + " < ?";
        long start = window.startMillis();
        long end = window.endMillis();
        String[] arguments = {Long.toString(start), Long.toString(end)};
        List<Ledger.TimedAlert> parsed = new ArrayList<>();
        try (Cursor cursor = context.getContentResolver().query(Telephony.Sms.Inbox.CONTENT_URI,
                columns, selection, arguments, Telephony.Sms.DATE + " ASC")) {
            if (cursor == null) throw new IllegalStateException("Android did not return the SMS inbox.");
            while (cursor.moveToNext()) {
                long received = cursor.getLong(1);
                if (received < start || received >= end
                        || !BankAlert.supportedSender(cursor.getString(0))) continue;
                BankAlert alert = BankAlert.parse(cursor.getString(2));
                if (alert != null) parsed.add(new Ledger.TimedAlert(alert, received));
            }
        }
        try (Ledger ledger = new Ledger(context)) {
            return ledger.importHistory(parsed);
        }
    }
}
