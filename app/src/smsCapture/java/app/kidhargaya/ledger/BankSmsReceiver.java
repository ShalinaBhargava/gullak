package app.kidhargaya.ledger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class BankSmsReceiver extends BroadcastReceiver {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    @Override public void onReceive(Context context, Intent intent) {
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())
                || !CaptureSettings.enabled(context) || !CaptureSettings.hasPermission(context)) {
            return;
        }
        SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (parts == null || parts.length == 0 || parts[0] == null) return;
        String sender = parts[0].getOriginatingAddress();
        if (!BankAlert.supportedSender(sender)) return;
        StringBuilder body = new StringBuilder();
        for (SmsMessage part : parts) {
            if (part == null || !sender.equals(part.getOriginatingAddress()) || part.getMessageBody() == null) return;
            body.append(part.getMessageBody());
        }
        BankAlert alert = BankAlert.parse(body.toString());
        if (alert == null) return;
        long receivedAt = System.currentTimeMillis();
        PendingResult pending = goAsync();
        WORKER.execute(() -> {
            try (Ledger ledger = new Ledger(context)) {
                if (CaptureSettings.enabled(context) && CaptureSettings.hasPermission(context)
                        && ledger.capture(alert, receivedAt, true) != Ledger.ImportOutcome.DUPLICATE) {
                    CaptureSettings.announceImport();
                }
            } finally {
                pending.finish();
            }
        });
    }
}
