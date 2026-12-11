package app.kidhargaya.ledger;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.CopyOnWriteArrayList;

final class CaptureSettings {
    private static final CopyOnWriteArrayList<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private CaptureSettings() {}

    static boolean enabled(Context context) {
        return context.getSharedPreferences("capture", Context.MODE_PRIVATE).getBoolean("enabled", false);
    }

    static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences("capture", Context.MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply();
    }

    static boolean hasPermission(Context context) {
        return context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean permissionRequested(Context context) {
        return context.getSharedPreferences("capture", Context.MODE_PRIVATE).getBoolean("requested", false);
    }

    static void markPermissionRequested(Context context) {
        context.getSharedPreferences("capture", Context.MODE_PRIVATE).edit().putBoolean("requested", true).apply();
    }

    static boolean historyPermissionRequested(Context context) {
        return context.getSharedPreferences("capture", Context.MODE_PRIVATE).getBoolean("history_requested", false);
    }

    static void markHistoryPermissionRequested(Context context) {
        context.getSharedPreferences("capture", Context.MODE_PRIVATE).edit().putBoolean("history_requested", true).apply();
    }

    static void addListener(Runnable listener) {
        LISTENERS.add(listener);
    }

    static void removeListener(Runnable listener) {
        LISTENERS.remove(listener);
    }

    static void announceImport() {
        new Handler(Looper.getMainLooper()).post(() -> LISTENERS.forEach(Runnable::run));
    }
}
