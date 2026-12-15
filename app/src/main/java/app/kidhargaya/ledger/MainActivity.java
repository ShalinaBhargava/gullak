package app.kidhargaya.ledger;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.DecodeHintType;
import com.google.zxing.ReaderException;
import com.google.zxing.client.android.Intents;
import com.journeyapps.barcodescanner.ScanIntentResult;
import com.journeyapps.barcodescanner.ScanOptions;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int PAPER = 0xfff7f4ed;
    private static final int SURFACE = 0xfffffcf7;
    private static final int INK = 0xff222b22;
    private static final int MUTED = 0xff60675b;
    private static final int RULE = 0xffdeded2;
    private static final int LIME = 0xffe4eeb0;
    private static final int PALE = 0xffedf0e1;
    private static final int RED = 0xffa03d29;
    private static final int ROSE = 0xfff6e5dc;
    private static final int WHITE = Color.WHITE;
    private static final int SMS_PERMISSION = 13;
    private static final int SCAN_UPI_QR = 14;
    private static final int PICK_UPI_QR = 15;
    private static final int READ_SMS_HISTORY = 16;
    private static final int UPI_PAYMENT = 17;
    private static final int SAVE_QR_IMAGE = 18;
    private static final int PAGE_SIZE = 50;
    private static final String[] CATEGORIES = CategoryModel.LABELS;
    private static final String[] ENTRY_CATEGORIES = new String[CATEGORIES.length + 1];
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM · h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    static {
        ENTRY_CATEGORIES[0] = "Automatic";
        System.arraycopy(CATEGORIES, 0, ENTRY_CATEGORIES, 1, CATEGORIES.length);
    }

    private final Runnable captureListener = () -> refresh(true);
    private Ledger ledger;
    private ScrollView pageScroll;
    private String page = "Overview";
    private String filter;
    private int limit = PAGE_SIZE;
    private boolean importingHistory;
    private QrExport pendingQrExport;

    private record PaymentDraft(String name, long paise, String note, String category) {
        PaymentDraft withAmount(long amount) {
            return new PaymentDraft(name, amount, note, category);
        }
    }

    private record QrExport(String payload, PaymentDraft payment) {
        Bundle saveState() {
            Bundle state = new Bundle();
            state.putString("payload", payload);
            state.putString("name", payment.name());
            state.putLong("paise", payment.paise());
            state.putString("note", payment.note());
            state.putString("category", payment.category());
            return state;
        }

        static QrExport restore(Bundle state) {
            if (state == null) return null;
            return new QrExport(state.getString("payload"), new PaymentDraft(state.getString("name"),
                    state.getLong("paise"), state.getString("note"), state.getString("category")));
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ledger = new Ledger(this);
        if (state != null) {
            page = state.getString("page", "Overview");
            filter = state.getString("filter");
            pendingQrExport = QrExport.restore(state.getBundle("qr_export"));
        }
        refresh(false);
        if (state == null) receiveShare(getIntent());
    }

    @Override public void onSaveInstanceState(Bundle state) {
        state.putString("page", page);
        state.putString("filter", filter);
        if (pendingQrExport != null) state.putBundle("qr_export", pendingQrExport.saveState());
        super.onSaveInstanceState(state);
    }

    @Override public void onStart() {
        super.onStart();
        if (BuildConfig.AUTO_SMS) CaptureSettings.addListener(captureListener);
    }

    @Override public void onResume() {
        super.onResume();
        refresh(true);
    }

    @Override public void onStop() {
        if (BuildConfig.AUTO_SMS) CaptureSettings.removeListener(captureListener);
        super.onStop();
    }

    @Override public void onDestroy() {
        ledger.close();
        super.onDestroy();
    }

    private void receiveShare(Intent intent) {
        if (!Intent.ACTION_SEND.equals(intent.getAction()) || !"text/plain".equals(intent.getType())) return;
        CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (text != null) openImport(text.toString());
        intent.removeExtra(Intent.EXTRA_TEXT);
        intent.setAction(Intent.ACTION_MAIN);
    }

    private void refresh(boolean keepScroll) {
        // Android 15+ enforces edge-to-edge for the target SDK.
        int scroll = keepScroll && pageScroll != null ? pageScroll.getScrollY() : 0;
        LinearLayout shell = column();
        shell.setBackgroundColor(PAPER);
        shell.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            }
            return insets;
        });
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                int appearance = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(appearance, appearance);
            }
        }
        pageScroll = new ScrollView(this);
        pageScroll.setFillViewport(true);
        pageScroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = column();
        content.setPadding(dp(22), dp(14), dp(22), dp(24));
        pageScroll.addView(content);
        shell.addView(pageScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        shell.addView(navigation());
        setContentView(shell);
        brand(content);
        switch (page) {
            case "Activity" -> activity(content);
            case "Insights" -> insights(content);
            case "Settings" -> settings(content);
            default -> overview(content);
        }
        if (scroll > 0) pageScroll.post(() -> pageScroll.scrollTo(0, scroll));
    }

    private void brand(LinearLayout content) {
        LinearLayout row = row();
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.launcher);
        row.addView(mark, new LinearLayout.LayoutParams(dp(33), dp(33)));
        TextView name = text(getString(R.string.app_name), 17, INK, true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.leftMargin = dp(9);
        row.addView(name, params);
        content.addView(row);
        gap(content, 24);
    }

    private void overview(LinearLayout content) {
        heading(content, "Your money");
        LocalDate month = LocalDate.now().withDayOfMonth(1);
        ZoneId zone = ZoneId.systemDefault();
        String monthLabel = MONTH.format(month);
        add(content, text(monthLabel, 14, MUTED, false), 5);
        long start = month.atStartOfDay(zone).toInstant().toEpochMilli();
        long end = month.plusMonths(1).atStartOfDay(zone).toInstant().toEpochMilli();
        add(content, monthCard(ledger.total(false, start, end), ledger.total(true, start, end)), 16);
        add(content, button("Pay with UPI  ↗", LIME, INK, this::openPay), 16);
        LinearLayout actions = row();
        weighted(actions, button("＋  Add entry", SURFACE, INK, this::openManual), 8);
        weighted(actions, button("↓  Import SMS", SURFACE, INK, () -> openImport("")), 0);
        add(content, actions, 8);

        int reviewCount = ledger.count(Ledger.REVIEW);
        int pendingCount = ledger.count(Ledger.PENDING);
        if (reviewCount > 0) {
            add(content, button(reviewCount + (reviewCount == 1 ? " bank alert to review  ›" : " bank alerts to review  ›"),
                    ROSE, RED, () -> showActivity(Ledger.REVIEW)), 15);
        }
        if (pendingCount > 0) {
            add(content, button(pendingCount + (pendingCount == 1 ? " payment to check  ›" : " payments to check  ›"),
                    PALE, INK, () -> showActivity(Ledger.PENDING)), 8);
        }
        LinearLayout section = row();
        section.addView(text("Recent activity", 21, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        section.addView(button("View all  ›", PAPER, RED, () -> showActivity(null)));
        add(content, section, 18);
        showEntries(content, ledger.entries(null, 4), "Your ledger is empty", "Add an entry, import a bank text, or start a UPI payment.");
    }

    private LinearLayout monthCard(long spent, long received) {
        LinearLayout card = panel(INK, false);
        TextView label = text("Spent this month", 14, LIME, true);
        card.addView(label);
        TextView amount = text(Money.display(spent), 42, WHITE, false);
        amount.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        amount.setMaxLines(1);
        amount.setAutoSizeTextTypeUniformWithConfiguration(20, 42, 1, TypedValue.COMPLEX_UNIT_SP);
        card.addView(amount, new LinearLayout.LayoutParams(-1, -2));
        gap(card, 12);
        TextView income = text("Received  " + Money.display(received), 15, WHITE, false);
        income.setBackground(shape(0xff3b4838, 12, false));
        income.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.addView(income, new LinearLayout.LayoutParams(-1, -2));
        return card;
    }

    private void activity(LinearLayout content) {
        heading(content, "Activity");
        LinearLayout filters = row();
        String[] labels = {"All", "Review", "Pending"};
        String[] states = {null, Ledger.REVIEW, Ledger.PENDING};
        for (int i = 0; i < labels.length; i++) {
            String next = states[i];
            boolean current = java.util.Objects.equals(next, filter);
            TextView control = button(labels[i], current ? INK : SURFACE, current ? WHITE : INK, () -> showActivity(next));
            control.setSelected(current);
            weighted(filters, control, i == 2 ? 0 : 7);
        }
        add(content, filters, 12);
        List<Ledger.Entry> entries = ledger.entries(filter, limit + 1);
        String title = "Your ledger is empty";
        String detail = "Add your first entry or import a bank text.";
        if (Ledger.REVIEW.equals(filter)) {
            title = "No alerts to review";
            detail = "Bank alerts that could match a UPI entry appear here.";
        } else if (Ledger.PENDING.equals(filter)) {
            title = "No pending payments";
            detail = "Payments started here appear until you review them.";
        }
        showEntries(content, entries.subList(0, Math.min(limit, entries.size())), title, detail);
        if (entries.size() > limit) add(content, button("Load more", PALE, INK, () -> {
            limit += PAGE_SIZE;
            refresh(true);
        }), 12);
    }

    private void insights(LinearLayout content) {
        heading(content, "Insights");
        LocalDate today = LocalDate.now();
        ZoneId zone = ZoneId.systemDefault();
        HistoryWindow window = HistoryWindow.previousThreeMonths(today, zone);
        add(content, text(SHORT_DATE.format(window.start()) + " through today", 14, MUTED, false), 5);
        SpendingInsights.Report report = SpendingInsights.load(ledger, today, zone);

        LinearLayout monthly = panel(SURFACE, true);
        monthly.addView(text("Monthly spending", 19, INK, true));
        long maxMonth = 0;
        for (SpendingInsights.Month month : report.months()) maxMonth = Math.max(maxMonth, month.spent());
        if (maxMonth > 0) {
            for (SpendingInsights.Month month : report.months()) {
                String label = MONTH.format(month.firstDay()) + (month.partial() ? " · partial" : "");
                addSpendingBar(monthly, label, month.spent(), maxMonth);
            }
        } else {
            add(monthly, text("Posted expenses will appear here.", 14, MUTED, false), 7);
        }
        if (supportsSmsCapture()) addHistoryButton(monthly);
        add(content, monthly, 15);

        if (!report.categories().isEmpty()) {
            LinearLayout categories = panel(SURFACE, true);
            categories.addView(text("Spending by category", 19, INK, true));
            long maxCategory = report.categories().get(0).paise();
            for (Ledger.CategoryTotal category : report.categories()) {
                addSpendingBar(categories, category.category(), category.paise(), maxCategory);
            }
            add(categories, text("Open a transaction in Activity to change its category.", 13, MUTED, false), 10);
            add(content, categories, 10);
        }

        LinearLayout loan = panel(SURFACE, true);
        loan.addView(text("Loan repayment", 19, INK, true));
        add(loan, text("Compare your current monthly payment with an extra payment toward principal.", 14, MUTED, false), 7);
        add(loan, button("Compare loan repayments", LIME, INK,
                () -> openLoanPlan(SpendingInsights.completedSurpluses(report.months()))), 10);
        add(content, loan, 10);
    }

    private void addSpendingBar(LinearLayout panel, String label, long paise, long maximum) {
        LinearLayout values = row();
        values.addView(text(label, 14, INK, false), new LinearLayout.LayoutParams(0, -2, 1));
        values.addView(text(Money.display(paise), 14, INK, true));
        add(panel, values, 14);
        if (paise <= 0) return;
        float share = (float) Math.min(1d, (double) paise / maximum);
        LinearLayout track = row();
        track.setBackground(shape(PALE, 4, false));
        View progress = new View(this);
        progress.setBackground(shape(INK, 4, false));
        track.addView(progress, new LinearLayout.LayoutParams(0, dp(6), share));
        if (share < 1f) track.addView(new View(this), new LinearLayout.LayoutParams(0, dp(6), 1f - share));
        track.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        add(panel, track, 6);
    }

    private void openLoanPlan(List<Long> surpluses) {
        LinearLayout form = form();
        form.addView(text("Use the balance, annual interest rate, and monthly payment from your loan statement.",
                14, MUTED, false));
        EditText principal = field(form, "Remaining principal (₹)", "50000", "", 16, true, false);
        EditText rate = field(form, "Annual interest rate (%)", "10.5", "", 8, true, false);
        EditText payment = field(form, "Current monthly payment (₹)", "5000", "", 16, true, false);
        EditText extra = field(form, "Extra per month (optional)", "₹", "", 16, true, false);
        CheckBox include = new CheckBox(this);
        include.setText("My ledger includes my regular loan payment and other bills");
        include.setTextColor(INK);
        add(form, include, 8);
        TextView result = text("", 15, INK, true);
        result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(form, result, 10);
        add(form, text("Fixed-rate estimate. Check your lender’s terms for prepayment charges and how extra payments are applied.",
                13, MUTED, false), 10);
        dialog("Loan repayment", form, "Compare", () -> {
            long balance = readAmount(principal);
            if (balance < 0) return false;
            BigDecimal annualRate;
            try {
                annualRate = LoanPlan.parseAnnualRate(value(rate));
            } catch (IllegalArgumentException invalid) {
                rate.setError(invalid.getMessage());
                rate.requestFocus();
                return false;
            }
            long monthlyPayment = readAmount(payment);
            if (monthlyPayment < 0) return false;
            String extraText = value(extra);
            boolean fromHistory = extraText.isEmpty();
            long additional = fromHistory ? LoanPlan.suggestedExtra(surpluses, include.isChecked())
                    : extraText.matches("0+(?:\\.0{1,2})?") ? 0 : readAmount(extra);
            if (additional < 0) return false;
            try {
                LoanPlan.Payoff regular = LoanPlan.calculate(balance, annualRate, monthlyPayment);
                String baseline = "Current plan  ·  " + regular.months() + " months\n"
                        + "Estimated interest  " + Money.display(regular.interest());
                if (additional == 0) {
                    result.setText(baseline + "\n\n" + (fromHistory
                            ? "Enter an extra amount to compare. A history-based suggestion needs a surplus in at least two complete months and confirmation above."
                            : "Enter an extra amount above ₹0 to compare."));
                } else {
                    LoanPlan.Payoff accelerated = LoanPlan.calculate(balance, annualRate, monthlyPayment + additional);
                    result.setText(baseline + "\n\n" + (fromHistory ? "Suggested extra  " : "Extra payment  ")
                            + Money.display(additional) + " a month"
                            + (fromHistory ? "\n25% of the smallest recorded monthly surplus, rounded down." : "")
                            + "\nEstimated payoff  " + accelerated.months() + " months"
                            + "\nEstimated interest saved  " + Money.display(regular.interest() - accelerated.interest()));
                }
            } catch (IllegalArgumentException invalid) {
                result.setText(invalid.getMessage());
            }
            return false;
        });
    }

    private void settings(LinearLayout content) {
        heading(content, "Settings");
        LinearLayout sms = panel(SURFACE, true);
        sms.addView(text("Bank SMS", 19, INK, true));
        if (supportsSmsCapture()) {
            boolean enabled = CaptureSettings.enabled(this);
            boolean granted = CaptureSettings.hasPermission(this);
            boolean receiving = enabled && granted;
            String status = receiving ? "Auto-capture is on" : enabled ? "SMS permission is needed" : "Auto-capture is off";
            add(sms, text(status, 15, enabled && !granted ? RED : INK, true), 8);
            add(sms, text("New bank transactions count automatically. Possible UPI matches appear in Review.", 15, MUTED, false), 7);
            add(sms, button(receiving ? "Turn off auto-capture" : "Enable auto-capture", PALE, INK,
                    () -> changeCapture(!receiving)), 12);
            if (enabled && !granted) {
                add(sms, button("Cancel auto-capture", SURFACE, MUTED, () -> changeCapture(false)), 6);
            }
            addHistoryButton(sms);
        } else {
            add(sms, text("Share a bank alert from Messages or paste it here to fill in its amount and direction.", 15, MUTED, false), 7);
        }
        add(sms, button("Import an SMS", SURFACE, INK, () -> openImport("")), 8);
        add(content, sms, 14);

        LinearLayout privacy = panel(SURFACE, true);
        privacy.addView(text("On this device", 19, INK, true));
        add(privacy, text("Your ledger, notes, and source messages stay in the app on this device. The UPI app receives the payment details.", 15, MUTED, false), 7);
        add(content, privacy, 12);
    }

    private boolean supportsSmsCapture() {
        return BuildConfig.AUTO_SMS && getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY);
    }

    private void addHistoryButton(LinearLayout content) {
        TextView control = button(importingHistory ? "Importing bank alerts…" : "Import last 3 months",
                LIME, INK, this::confirmHistoryImport);
        control.setEnabled(!importingHistory);
        add(content, control, 10);
    }

    private void confirmHistoryImport() {
        if (importingHistory || !supportsSmsCapture()) return;
        HistoryWindow window = HistoryWindow.previousThreeMonths(LocalDate.now(), ZoneId.systemDefault());
        String range = SHORT_DATE.format(window.start()) + " through " + SHORT_DATE.format(window.endExclusive().minusDays(1));
        new AlertDialog.Builder(this).setTitle("Import bank SMS history?")
                .setMessage(range + "\n\n" + getString(R.string.app_name)
                        + " saves recognized bank transactions, their original dates, and their source messages on this phone.")
                .setNegativeButton("Cancel", null).setPositiveButton("Import", (dialog, which) -> authorizeHistoryImport())
                .show();
    }

    private void authorizeHistoryImport() {
        if (checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
            importHistory();
        } else if (CaptureSettings.historyPermissionRequested(this)
                && !shouldShowRequestPermissionRationale(Manifest.permission.READ_SMS)) {
            toast("Open Permissions and allow SMS. Return here to start the import.");
            openAndroidPermissions();
        } else {
            CaptureSettings.markHistoryPermissionRequested(this);
            requestPermissions(new String[]{Manifest.permission.READ_SMS}, READ_SMS_HISTORY);
        }
    }

    private void importHistory() {
        if (importingHistory || !supportsSmsCapture()) return;
        importingHistory = true;
        refresh(true);
        HistoryWindow window = HistoryWindow.previousThreeMonths(LocalDate.now(), ZoneId.systemDefault());
        new Thread(() -> {
            try {
                Ledger.ImportSummary result = SmsHistory.read(getApplicationContext(), window);
                runOnUiThread(() -> finishHistoryImport(result, ""));
            } catch (SecurityException denied) {
                runOnUiThread(() -> finishHistoryImport(null, "Allow SMS access in Android to import older alerts."));
            } catch (RuntimeException failure) {
                runOnUiThread(() -> finishHistoryImport(null, "Couldn’t import bank alerts. Try again from Settings."));
            }
        }, "bank-sms-history").start();
    }

    private void finishHistoryImport(Ledger.ImportSummary result, String error) {
        if (isFinishing() || isDestroyed()) return;
        importingHistory = false;
        refresh(true);
        if (result == null) {
            new AlertDialog.Builder(this).setTitle("SMS import paused").setMessage(error)
                    .setPositiveButton("OK", null).show();
            return;
        }
        String summary = result.added() + " added to spending and income\n"
                + result.review() + " possible UPI matches to review\n"
                + result.updated() + " existing entries updated\n"
                + result.duplicates() + " already in the ledger";
        new AlertDialog.Builder(this).setTitle("SMS history imported").setMessage(summary)
                .setNegativeButton("Done", null).setPositiveButton("View insights", (dialog, which) -> showInsights()).show();
    }

    private void changeCapture(boolean enable) {
        CaptureSettings.setEnabled(this, enable);
        refresh(true);
        if (!enable || CaptureSettings.hasPermission(this)) return;

        if (CaptureSettings.permissionRequested(this)
                && !shouldShowRequestPermissionRationale(Manifest.permission.RECEIVE_SMS)) {
            toast("Open Permissions and allow SMS.");
            openAndroidPermissions();
            return;
        }
        CaptureSettings.markPermissionRequested(this);
        requestPermissions(new String[]{Manifest.permission.RECEIVE_SMS}, SMS_PERMISSION);
    }

    private void openAndroidPermissions() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null)));
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == READ_SMS_HISTORY) {
            if (checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) importHistory();
            else toast("SMS history access is off. You can still paste bank alerts.");
            return;
        }
        if (request != SMS_PERMISSION) return;
        if (!CaptureSettings.hasPermission(this)) toast("SMS access is off. You can still share or paste alerts.");
        refresh(true);
    }

    private LinearLayout navigation() {
        LinearLayout bar = row();
        bar.setPadding(dp(15), dp(7), dp(15), dp(7));
        bar.setBackgroundColor(SURFACE);
        for (String tab : new String[]{"Overview", "Activity", "Insights", "Settings"}) {
            boolean active = tab.equals(page);
            TextView control = button(tab, active ? LIME : SURFACE, active ? INK : MUTED, () -> {
                if ("Activity".equals(tab)) {
                    showActivity(null);
                } else {
                    page = tab;
                    refresh(false);
                }
            });
            control.setSelected(active);
            weighted(bar, control, 4);
        }
        LinearLayout container = column();
        View rule = new View(this);
        rule.setBackgroundColor(RULE);
        container.addView(rule, new LinearLayout.LayoutParams(-1, dp(1)));
        container.addView(bar);
        return container;
    }

    private void showActivity(String state) {
        page = "Activity";
        filter = state;
        limit = PAGE_SIZE;
        refresh(false);
    }

    private void showInsights() {
        page = "Insights";
        refresh(false);
    }

    private void showEntries(LinearLayout parent, List<Ledger.Entry> entries, String emptyTitle, String emptyDetail) {
        if (entries.isEmpty()) {
            LinearLayout empty = panel(SURFACE, true);
            empty.addView(text(emptyTitle, 16, INK, true));
            add(empty, text(emptyDetail, 14, MUTED, false), 6);
            add(parent, empty, 9);
            return;
        }
        for (Ledger.Entry entry : entries) add(parent, entryRow(entry), 7);
    }

    private LinearLayout entryRow(Ledger.Entry entry) {
        LinearLayout row = row();
        row.setPadding(dp(11), dp(12), dp(11), dp(12));
        interactive(row, SURFACE, true, () -> openEntry(entry.id()));
        TextView icon = text(entry.income() ? "↙" : "↗", 22, INK, false);
        icon.setGravity(Gravity.CENTER);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        icon.setBackground(shape(entry.income() ? PALE : ROSE, 12, false));
        row.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout main = column();
        TextView title = text(entry.title(), 16, INK, true);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        main.addView(title);
        String subtitle = switch (entry.state()) {
            case Ledger.REVIEW -> "SMS · Needs review";
            case Ledger.PENDING -> "UPI · Pending";
            default -> entry.note().isEmpty() ? entry.category() : entry.category() + " · " + entry.note();
        };
        TextView meta = text(subtitle, 13, Ledger.POSTED.equals(entry.state()) ? MUTED : RED, false);
        meta.setSingleLine(true);
        meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        add(main, meta, 3);
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(0, -2, 1);
        space.leftMargin = dp(10);
        space.rightMargin = dp(8);
        row.addView(main, space);
        row.addView(text(entryAmount(entry), 15, INK, true));
        return row;
    }

    private String entryAmount(Ledger.Entry entry) {
        return entry.paise() == 0 ? "Amount pending" : (entry.income() ? "+" : "−") + Money.display(entry.paise());
    }

    private void openManual() {
        LinearLayout form = form();
        Spinner direction = choose(form, "Type", new String[]{"Expense", "Income"}, 0);
        EditText title = field(form, "Name", "e.g. Lunch", "", 80, false, false);
        EditText amount = field(form, "Amount (₹)", "0.00", "", 16, true, false);
        EditText note = field(form, "Private note", "e.g. Split with Meera", "", 240, false, true);
        Spinner category = choose(form, "Category", ENTRY_CATEGORIES, 0);
        dialog("Add entry", form, "Save entry", () -> {
            String name = require(title, "Add a name.");
            if (name == null) return false;
            long paise = readAmount(amount);
            if (paise < 0) return false;
            boolean income = direction.getSelectedItemPosition() == 1;
            ledger.addManual(name, paise, income, value(note), entryCategory(category, name, value(note), income));
            refresh(true);
            return true;
        });
    }

    private void openPay() {
        new AlertDialog.Builder(this).setTitle("Pay with UPI")
                .setItems(new String[]{"Scan UPI QR", "Choose QR image", "Enter UPI ID"}, (window, choice) -> {
                    switch (choice) {
                        case 0 -> scanUpiQr();
                        case 1 -> chooseQrImage();
                        default -> openPaymentDetails(null);
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void scanUpiQr() {
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            toast("No camera is available. Enter the UPI ID instead.");
            openPaymentDetails(null);
            return;
        }
        ScanOptions options = new ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt("Point the camera at a UPI payment QR")
                .setBeepEnabled(false).setOrientationLocked(false)
                .addExtra(Intents.Scan.SCAN_TYPE, Intents.Scan.MIXED_SCAN)
                .addExtra(DecodeHintType.TRY_HARDER.name(), true);
        startActivityForResult(options.createScanIntent(this), SCAN_UPI_QR);
    }

    private void chooseQrImage() {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                startActivityForResult(new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"), PICK_UPI_QR);
                return;
            } catch (ActivityNotFoundException unavailable) {
                // Some devices omit the system photo picker.
            }
        }
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*");
        try {
            startActivityForResult(pick, PICK_UPI_QR);
        } catch (ActivityNotFoundException unavailable) {
            toast("No image picker is available. Use the camera to scan the QR.");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == UPI_PAYMENT) {
            if (data != null && Upi.reportsDecline(data.getStringExtra("response"))) {
                new AlertDialog.Builder(this).setTitle("Payment link declined")
                        .setMessage("Check your UPI app’s history before retrying. Use Scan & Pay in your UPI app to scan the original QR, or choose the recipient there.")
                        .setPositiveButton("OK", null).show();
            }
            return;
        }
        if (request == SAVE_QR_IMAGE) {
            QrExport export = pendingQrExport;
            pendingQrExport = null;
            if (result == RESULT_OK && export != null && data != null && data.getData() != null) {
                saveQrImage(export, data.getData());
            }
            return;
        }
        if (result != RESULT_OK || data == null) return;
        if (request == SCAN_UPI_QR) {
            reviewQr(ScanIntentResult.parseActivityResult(result, data).getContents());
        } else if (request == PICK_UPI_QR && data.getData() != null) {
            Uri image = data.getData();
            new Thread(() -> {
                try {
                    String payload = QrImage.read(getContentResolver(), image);
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isDestroyed()) reviewQr(payload);
                    });
                } catch (ReaderException unreadable) {
                    reportQrImageError("No QR code was found in this image. Try a clear screenshot with the whole code visible.");
                } catch (IOException | SecurityException unreadable) {
                    reportQrImageError("Android couldn’t open that image. Choose another QR screenshot.");
                }
            }, "upi-qr-image").start();
        }
    }

    private void reportQrImageError(String message) {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) showQrError(message);
        });
    }

    private void reviewQr(String payload) {
        UpiQr qr;
        try {
            qr = UpiQr.parse(payload);
        } catch (IllegalArgumentException invalid) {
            showQrError(invalid.getMessage());
            return;
        }
        openPaymentDetails(qr);
    }

    private void showQrError(String message) {
        new AlertDialog.Builder(this).setTitle("Couldn’t read a UPI payment")
                .setMessage(message).setPositiveButton("Scan again", (window, which) -> scanUpiQr())
                .setNeutralButton("Choose image", (window, which) -> chooseQrImage())
                .setNegativeButton("Cancel", null).show();
    }

    private void openPaymentDetails(UpiQr qr) {
        LinearLayout form = form();
        String instruction = qr == null ? "Approve the payment in your UPI app."
                : "Save the original QR and select it in your UPI app’s Scan & Pay gallery.";
        form.addView(text(instruction + " Your note stays in " + getString(R.string.app_name) + ".", 14, MUTED, false));
        EditText title = field(form, "Payee name", "e.g. Meera", qr == null ? "" : qr.name(), 80, false, false);
        EditText address = null;
        if (qr == null) {
            address = field(form, "UPI ID", "name@bank", "", 193, false, false);
            address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        } else {
            add(form, text("UPI ID  " + qr.address(), 14, INK, true), 10);
        }
        EditText manualAddress = address;
        EditText manualAmount = qr == null ? field(form, "Amount (₹)", "0.00", "", 16, true, false) : null;
        if (qr != null && qr.paise() > 0) {
            add(form, text("Amount from QR  " + Money.display(qr.paise()), 16, INK, true), 10);
        } else if (qr != null) {
            add(form, text("Enter the amount in your UPI app.", 14, MUTED, false), 5);
        }
        EditText note = field(form, "Private note", "e.g. My share of dinner", "", 240, false, true);
        Spinner category = choose(form, "Category", ENTRY_CATEGORIES, 0);
        AlertDialog window = dialog("Pay with UPI", form, qr == null ? "Continue to UPI app" : "Save QR for Scan & Pay", () -> {
            PaymentDraft draft = paymentDraft(title, note, category, qr == null ? 0 : qr.paise());
            if (draft == null) return false;
            if (qr != null) return beginQrSave(new QrExport(qr.payload(), draft));
            String vpa = value(manualAddress);
            if (!Upi.validAddress(vpa)) {
                manualAddress.setError("Enter a UPI ID such as name@bank.");
                return false;
            }
            long paise = readAmount(manualAmount);
            if (paise < 0) return false;
            return launchPayment(Upi.payment(vpa, draft.name(), paise), draft.withAmount(paise));
        });
        if (qr != null) {
            add(form, button("Open payment link", SURFACE, INK, () -> {
                PaymentDraft draft = paymentDraft(title, note, category, qr.paise());
                if (draft != null) openQrPaymentLink(qr, draft, window);
            }), 10);
        }
    }

    private PaymentDraft paymentDraft(EditText title, EditText note, Spinner category, long paise) {
        String name = require(title, "Add the payee name.");
        if (name == null) return null;
        String privateNote = value(note);
        return new PaymentDraft(name, paise, privateNote, entryCategory(category, name, privateNote, false));
    }

    private void openQrPaymentLink(UpiQr qr, PaymentDraft draft, AlertDialog paymentDetails) {
        if (qr.signed() || qr.paise() > 0) {
            if (launchPayment(Upi.payment(qr, draft.paise()), draft)) paymentDetails.dismiss();
            return;
        }
        LinearLayout linkForm = form();
        EditText amount = field(linkForm, "Amount (₹)", "0.00", "", 16, true, false);
        dialog("Open payment link", linkForm, "Continue to UPI app", () -> {
            long paise = readAmount(amount);
            if (paise < 0 || !launchPayment(Upi.payment(qr, paise), draft.withAmount(paise))) {
                return false;
            }
            paymentDetails.dismiss();
            return true;
        });
    }

    private boolean launchPayment(Intent payment, PaymentDraft draft) {
        long id = ledger.addPayment(draft.name(), draft.paise(), draft.note(), draft.category());
        try {
            startActivityForResult(payment, UPI_PAYMENT);
        } catch (ActivityNotFoundException unavailable) {
            ledger.delete(id);
            toast("No compatible UPI app is installed on this device.");
            return false;
        } catch (SecurityException unavailable) {
            ledger.delete(id);
            toast("Unable to open a UPI app.");
            return false;
        }
        showActivity(Ledger.PENDING);
        return true;
    }

    private boolean beginQrSave(QrExport export) {
        if (Build.VERSION.SDK_INT >= 29) {
            saveQrImage(export, null);
            return true;
        }
        Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/png")
                .putExtra(Intent.EXTRA_TITLE, "Gullak-UPI-QR.png");
        try {
            startActivityForResult(create, SAVE_QR_IMAGE);
            pendingQrExport = export;
            return true;
        } catch (ActivityNotFoundException unavailable) {
            toast("Scan the original QR directly in your UPI app.");
            return false;
        }
    }

    private void saveQrImage(QrExport export, Uri destination) {
        new Thread(() -> {
            try {
                if (destination == null) QrImage.saveToGallery(getContentResolver(), export.payload());
                else QrImage.write(getContentResolver(), destination, export.payload());
                try (Ledger background = new Ledger(getApplicationContext())) {
                    PaymentDraft draft = export.payment();
                    background.addPayment(draft.name(), draft.paise(), draft.note(), draft.category());
                }
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    showActivity(Ledger.PENDING);
                    new AlertDialog.Builder(this).setTitle("QR saved")
                            .setMessage("Open your UPI app, tap Scan & Pay, and choose the saved QR from its gallery. Gullak has kept your note and will show the payment as pending.")
                            .setPositiveButton("Done", null).show();
                });
            } catch (IOException | RuntimeException failure) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) toast("Couldn’t finish saving. Scan the original QR in your UPI app.");
                });
            }
        }, "save-original-upi-qr").start();
    }

    private void openImport(String incoming) {
        LinearLayout form = form();
        form.addView(text("Paste a bank transaction SMS and check the amount.", 14, MUTED, false));
        EditText input = field(form, "Bank SMS", "Paste your bank alert", incoming, 4000, false, true);
        input.setMinLines(3);
        input.setMaxLines(4);
        TextView preview = text("", 16, INK, true);
        add(form, preview, 10);
        TextView sample = button("Use sample SMS", PALE, INK, () -> input.setText(BankAlert.SAMPLE));
        add(form, sample, 9);
        AlertDialog window = dialog("Import bank SMS", form, "Add to ledger", () -> {
            BankAlert alert = BankAlert.parse(input.getText().toString());
            if (alert == null) {
                return false;
            }
            Ledger.ImportOutcome outcome = ledger.capture(alert, System.currentTimeMillis(), false);
            if (outcome == Ledger.ImportOutcome.DUPLICATE) toast("This bank alert is already in your ledger.");
            if (outcome == Ledger.ImportOutcome.UPDATED) toast("Source SMS attached to the existing transaction.");
            if (outcome == Ledger.ImportOutcome.REVIEW) toast("Check the possible match to a UPI entry.");
            showActivity(outcome == Ledger.ImportOutcome.REVIEW ? Ledger.REVIEW : null);
            return true;
        });
        TextView manual = button("Enter details manually", SURFACE, INK, () -> {
            window.dismiss();
            openManual();
        });
        add(form, manual, 7);
        Runnable updatePreview = () -> {
            String body = input.getText().toString();
            BankAlert.Reading reading = BankAlert.read(body);
            boolean valid = reading.alert() != null;
            preview.setText(valid ? reading.guidance() + " · " + reading.alert().category : reading.guidance());
            preview.setTextColor(valid ? INK : body.isEmpty() ? MUTED : RED);
            preview.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            window.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(valid);
            manual.setVisibility(!body.isEmpty() && !valid ? View.VISIBLE : View.GONE);
        };
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                updatePreview.run();
            }
            @Override public void afterTextChanged(Editable text) {}
        });
        updatePreview.run();
        android.widget.Button paste = window.getButton(AlertDialog.BUTTON_NEUTRAL);
        paste.setText(R.string.paste);
        paste.setVisibility(View.VISIBLE);
        paste.setOnClickListener(view -> {
            ClipboardManager clipboard = getSystemService(ClipboardManager.class);
            ClipData clip = clipboard.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0 && clip.getItemAt(0).getText() != null) {
                input.setText(clip.getItemAt(0).getText());
            } else {
                toast("Copy a bank alert first.");
            }
        });
    }

    private void openEntry(long id) {
        Ledger.Entry entry = ledger.find(id);
        if (entry == null) {
            refresh(true);
            return;
        }
        LinearLayout form = form();
        form.addView(text(entryAmount(entry), 28, INK, true));
        add(form, text(DATE.format(Instant.ofEpochMilli(entry.recordedAt()).atZone(ZoneId.systemDefault())), 13, MUTED, false), 3);
        EditText confirmedAmount = null;
        if (Ledger.PENDING.equals(entry.state())) {
            add(form, text("Check your UPI app or bank before marking this as paid. You can also open its bank alert in Activity and link it here.",
                    14, MUTED, false), 9);
            confirmedAmount = field(form, "Amount paid (₹)", "Enter after payment", entry.paise() == 0
                    ? "" : Money.decimal(entry.paise()), 16, true, false);
        }
        if (Ledger.REVIEW.equals(entry.state())) {
            add(form, text(entry.income() ? "Credit found in bank SMS." : "Debit found in bank SMS.", 14, MUTED, false), 9);
            if (!entry.reference().isEmpty()) add(form, text("Bank reference  " + entry.reference(), 13, MUTED, false), 4);
        }
        if (entry.hasSourceSms()) {
            add(form, button("View source SMS", PALE, INK, () -> showSourceSms(id)), 9);
        } else if (entry.importKey() != null) {
            add(form, text("Paste or re-import the original bank alert to attach its source message.", 13, MUTED, false), 9);
        }
        EditText title = field(form, "Name", "", entry.title(), 80, false, false);
        EditText note = field(form, "Private note", "", entry.note(), 240, false, true);
        Spinner category = choose(form, "Category", CATEGORIES, Arrays.asList(CATEGORIES).indexOf(entry.category()));
        String action = switch (entry.state()) {
            case Ledger.REVIEW -> "Add to ledger";
            case Ledger.PENDING -> "Save details";
            default -> "Save changes";
        };
        AlertDialog window = dialog("Transaction", form, action, () -> {
            String name = require(title, "Add a name.");
            if (name == null) return false;
            if (Ledger.REVIEW.equals(entry.state())) {
                if (!ledger.linkablePayments(entry).isEmpty()) {
                    new AlertDialog.Builder(this).setTitle("Possible matching payment")
                            .setMessage("A recent UPI entry could match this alert. Save it separately?")
                            .setNegativeButton("Keep reviewing", null)
                            .setPositiveButton("Save separately", (prompt, which) -> {
                                post(entry, name, value(note), selected(category));
                                refresh(true);
                            }).show();
                } else {
                    post(entry, name, value(note), selected(category));
                }
            } else {
                ledger.updateDetails(id, name, value(note), selected(category));
            }
            refresh(true);
            return true;
        });
        EditText paid = confirmedAmount;
        if (Ledger.PENDING.equals(entry.state())) {
            add(form, button("Mark as paid", PALE, INK, () -> {
                String name = require(title, "Add a name.");
                if (name == null) return;
                long paise = readAmount(paid);
                if (paise < 0) return;
                List<Ledger.Entry> matches = ledger.matchingAlerts(entry, paise);
                AlertDialog.Builder confirmation = new AlertDialog.Builder(this).setTitle("Mark payment as paid?")
                        .setMessage(matches.isEmpty()
                                ? "Use this after checking your UPI app or bank."
                                : "A matching bank alert is available. Link it to keep one transaction with your note and its source SMS.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton(matches.isEmpty() ? "Mark as paid" : "Save separately", (prompt, which) -> {
                            if (!ledger.post(entry, name, value(note), selected(category), paise)) {
                                toast("This entry was already updated.");
                            }
                            window.dismiss();
                            refresh(true);
                        });
                if (!matches.isEmpty()) confirmation.setNeutralButton("View bank alert", (prompt, which) -> {
                    ledger.updateDetails(entry.id(), name, value(note), selected(category));
                    window.dismiss();
                    if (matches.size() == 1) openEntry(matches.get(0).id());
                    else showActivity(null);
                });
                confirmation.show();
            }), 12);
        }
        if (Ledger.SMS.equals(entry.source()) && !ledger.linkablePayments(entry).isEmpty()) {
            add(form, button("Link to a UPI entry", PALE, INK, () -> chooseLink(entry, window)), 12);
        }
        add(form, button(Ledger.REVIEW.equals(entry.state()) ? "Discard alert" : "Remove entry", ROSE, RED,
                () -> remove(entry, window)), 10);
    }

    private void showSourceSms(long id) {
        String body = ledger.sourceSms(id);
        if (body == null) return;
        TextView message = text(body, 15, INK, false);
        message.setPadding(dp(24), dp(12), dp(24), dp(12));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(message);
        new AlertDialog.Builder(this).setTitle("Source SMS").setView(scroll).setPositiveButton("Done", null).show();
    }

    private void post(Ledger.Entry entry, String title, String note, String category) {
        if (!ledger.post(entry, title, note, category)) toast("This entry was already updated.");
    }

    private void chooseLink(Ledger.Entry alert, AlertDialog transaction) {
        List<Ledger.Entry> matches = ledger.linkablePayments(alert);
        if (matches.isEmpty()) {
            toast("No matching UPI entries are available.");
            return;
        }
        String[] items = matches.stream().map(entry -> entry.title() + " · "
                + DATE.format(Instant.ofEpochMilli(entry.recordedAt()).atZone(ZoneId.systemDefault()))
                + (Ledger.PENDING.equals(entry.state()) ? " · Pending" : "")).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("Choose the matching payment")
                .setItems(items, (selection, index) -> {
                    Ledger.Entry payment = matches.get(index);
                    new AlertDialog.Builder(this).setTitle("Link to " + payment.title() + "?")
                            .setMessage("Compare the bank alert and your payment first. Linking keeps the payment's private note and counts the amount once.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Link payment", (prompt, which) -> {
                                boolean linked = ledger.link(alert, payment);
                                toast(linked ? "Payment linked to the bank alert." : "This entry was already updated.");
                                transaction.dismiss();
                                refresh(true);
                            }).show();
                }).setNegativeButton("Cancel", null).show();
    }

    private void remove(Ledger.Entry entry, AlertDialog transaction) {
        String action = Ledger.REVIEW.equals(entry.state()) ? "Discard alert" : "Remove entry";
        new AlertDialog.Builder(this).setTitle(action + "?")
                .setMessage("This removes “" + entry.title() + "” from " + getString(R.string.app_name) + ".")
                .setNegativeButton("Cancel", null)
                .setPositiveButton(action, (prompt, which) -> {
                    ledger.delete(entry.id());
                    transaction.dismiss();
                    refresh(true);
                }).show();
    }

    private interface SaveAction {
        boolean save();
    }

    private AlertDialog dialog(String title, LinearLayout form, String action, SaveAction save) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(scroll)
                .setNegativeButton("Cancel", null).setPositiveButton(action, null)
                .setNeutralButton(" ", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setVisibility(View.GONE);
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (save.save()) dialog.dismiss();
        });
        return dialog;
    }

    private EditText field(LinearLayout form, String label, String hint, String initial, int max,
                           boolean decimal, boolean multiline) {
        TextView caption = text(label, 14, INK, true);
        add(form, caption, 12);
        EditText input = new EditText(this);
        input.setId(View.generateViewId());
        caption.setLabelFor(input.getId());
        input.setTextSize(16);
        input.setTextColor(INK);
        input.setHintTextColor(MUTED);
        input.setHint(hint);
        input.setMinHeight(dp(46));
        input.setPadding(dp(10), dp(7), dp(10), dp(7));
        input.setBackground(shape(SURFACE, 10, true));
        int type = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        if (decimal) type = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
        if (multiline) type |= InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        input.setInputType(type);
        input.setSingleLine(!multiline);
        if (multiline) input.setMaxLines(6);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        input.setText(initial);
        add(form, input, 5);
        return input;
    }

    private Spinner choose(LinearLayout form, String label, String[] items, int selected) {
        TextView caption = text(label, 14, INK, true);
        add(form, caption, 12);
        Spinner spinner = new Spinner(this);
        spinner.setId(View.generateViewId());
        caption.setLabelFor(spinner.getId());
        spinner.setMinimumHeight(dp(46));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(Math.max(selected, 0));
        add(form, spinner, 2);
        return spinner;
    }

    private String selected(Spinner spinner) {
        return spinner.getSelectedItem().toString();
    }

    private String entryCategory(Spinner spinner, String name, String note, boolean income) {
        return spinner.getSelectedItemPosition() == 0
                ? CategoryModel.classify(name + " " + note, income) : selected(spinner);
    }

    private String require(EditText input, String error) {
        String text = value(input);
        if (!text.isEmpty()) return text;
        input.setError(error);
        input.requestFocus();
        return null;
    }

    private String value(EditText input) {
        return input.getText().toString().trim();
    }

    private long readAmount(EditText input) {
        try {
            return Money.parse(value(input));
        } catch (IllegalArgumentException error) {
            input.setError(error.getMessage());
            input.requestFocus();
            return -1;
        }
    }

    private LinearLayout form() {
        LinearLayout form = column();
        form.setPadding(dp(24), dp(8), dp(24), dp(12));
        form.setFocusableInTouchMode(true);
        form.requestFocus();
        return form;
    }

    private LinearLayout panel(int fill, boolean border) {
        LinearLayout box = column();
        box.setBackground(shape(fill, 18, border));
        box.setPadding(dp(16), dp(15), dp(16), dp(15));
        return box;
    }

    private void heading(LinearLayout box, String title) {
        TextView heading = text(title, 37, INK, false);
        heading.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        box.addView(heading);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        text.setIncludeFontPadding(false);
        text.setLineSpacing(dp(2), 1f);
        return text;
    }

    private TextView button(String label, int fill, int color, Runnable action) {
        TextView button = text(label, 14, color, true);
        button.setMinHeight(dp(48));
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(7), dp(8), dp(7), dp(8));
        button.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.Button.class.getName());
            }
        });
        interactive(button, fill, fill == SURFACE, action);
        return button;
    }

    private void interactive(View view, int fill, boolean border, Runnable action) {
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x24000000),
                shape(fill, 13, border), shape(WHITE, 13, false)));
        view.setFocusable(true);
        view.setOnClickListener(v -> action.run());
    }

    private GradientDrawable shape(int fill, int radius, boolean border) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        if (border) shape.setStroke(dp(1), RULE);
        return shape;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private void weighted(LinearLayout row, View child, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.rightMargin = dp(margin);
        row.addView(child, params);
    }

    private void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        parent.addView(child, params);
    }

    private void gap(LinearLayout parent, int height) {
        parent.addView(new FrameLayout(this), new LinearLayout.LayoutParams(1, dp(height)));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
