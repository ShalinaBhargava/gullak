package app.kidhargaya.ledger;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class Ledger extends SQLiteOpenHelper {
    static final String POSTED = "posted";
    static final String PENDING = "pending";
    static final String REVIEW = "review";
    private static final String DISMISSED = "dismissed";
    static final String MANUAL = "manual";
    static final String SMS = "sms";
    static final String UPI = "upi";
    private static final String TABLE = "entries";
    private static final String ORDER = "recorded_at DESC, _id DESC";
    private static final long LINK_WINDOW = TimeUnit.DAYS.toMillis(2);
    private static final String PAYMENT_MATCH = "source = ? AND state IN (?, ?) AND import_key IS NULL "
            + "AND (paise = ? OR (paise = 0 AND ? = '1')) AND recorded_at BETWEEN ? AND ?";
    private static final String ENTRY_COLUMNS = "_id, title, paise, income, note, category, state, source, "
            + "recorded_at, reference, import_key, sms_dated, category_locked, sms_body";

    record Entry(long id, String title, long paise, boolean income, String note, String category,
                 String state, String source, long recordedAt, String reference, String importKey,
                 boolean smsDated, boolean categoryLocked, boolean hasSourceSms) {}
    record TimedAlert(BankAlert alert, long recordedAt) {}
    enum ImportOutcome { ADDED, REVIEW, UPDATED, DUPLICATE }
    record ImportSummary(int added, int review, int updated, int duplicates) {}
    record CategoryTotal(String category, long paise) {}

    Ledger(Context context) {
        super(context.getApplicationContext(), "ledger.db", null, 4);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        createEntries(db);
        createIndices(db);
    }

    private void createEntries(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE entries ("
                + "_id INTEGER PRIMARY KEY, title TEXT NOT NULL, paise INTEGER NOT NULL, "
                + "income INTEGER NOT NULL, note TEXT NOT NULL, category TEXT NOT NULL, "
                + "state TEXT NOT NULL, source TEXT NOT NULL, recorded_at INTEGER NOT NULL, "
                + "reference TEXT NOT NULL DEFAULT '', import_key TEXT UNIQUE, "
                + "sms_dated INTEGER NOT NULL DEFAULT 0, category_locked INTEGER NOT NULL DEFAULT 0, sms_body TEXT, "
                + "CHECK (paise > 0 OR (paise = 0 AND state = 'pending' AND source = 'upi' AND income = 0)))");
    }

    private void createIndices(SQLiteDatabase db) {
        db.execSQL("CREATE INDEX entries_state_time ON entries(state, recorded_at)");
        db.execSQL("CREATE INDEX entries_payment_match ON entries(source, paise, recorded_at)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 1 || oldVersion > 3 || newVersion != 4) {
            throw new IllegalStateException("Missing ledger migration from " + oldVersion + " to " + newVersion);
        }
        if (oldVersion == 1) upgradeToVersionTwo(db);
        if (oldVersion < 3) db.execSQL("ALTER TABLE entries ADD COLUMN sms_body TEXT");
        db.execSQL("ALTER TABLE entries RENAME TO entries_before_v4");
        createEntries(db);
        db.execSQL("INSERT INTO entries (" + ENTRY_COLUMNS + ") SELECT " + ENTRY_COLUMNS + " FROM entries_before_v4");
        db.execSQL("DROP TABLE entries_before_v4");
        createIndices(db);
    }

    private void upgradeToVersionTwo(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE entries ADD COLUMN sms_dated INTEGER NOT NULL DEFAULT 0");
        db.execSQL("ALTER TABLE entries ADD COLUMN category_locked INTEGER NOT NULL DEFAULT 0");
        db.execSQL("CREATE INDEX entries_payment_match ON entries(source, paise, recorded_at)");
        db.execSQL("UPDATE entries SET category_locked = 1 WHERE state = ?", new String[]{POSTED});
        db.execSQL("UPDATE entries SET state = ?, "
                        + "category = CASE WHEN income = 1 AND category = ? THEN ? ELSE category END "
                        + "WHERE state = ? AND source = ? AND (income = 1 OR NOT EXISTS ("
                        + "SELECT 1 FROM entries AS payment WHERE payment.source = ? AND payment.state IN (?, ?) "
                        + "AND payment.import_key IS NULL AND payment.paise = entries.paise "
                        + "AND payment.recorded_at BETWEEN entries.recorded_at - ? AND entries.recorded_at))",
                new Object[]{POSTED, CategoryModel.OTHER, CategoryModel.INCOME, REVIEW, SMS, UPI, PENDING, POSTED, LINK_WINDOW});
    }

    long addManual(String title, long paise, boolean income, String note, String category) {
        return getWritableDatabase().insertOrThrow(TABLE, null, values(title, paise, income, note,
                category, POSTED, MANUAL, System.currentTimeMillis()));
    }

    long addPayment(String title, long paise, String note, String category) {
        return getWritableDatabase().insertOrThrow(TABLE, null, values(title, paise, false, note,
                category, PENDING, UPI, System.currentTimeMillis()));
    }

    ImportOutcome capture(BankAlert alert, long time, boolean smsDated) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ImportOutcome outcome = saveAlert(db, alert, time, smsDated);
            db.setTransactionSuccessful();
            return outcome;
        } finally {
            db.endTransaction();
        }
    }

    ImportSummary importHistory(List<TimedAlert> alerts) {
        SQLiteDatabase db = getWritableDatabase();
        int added = 0;
        int review = 0;
        int updated = 0;
        int duplicates = 0;
        db.beginTransaction();
        try {
            for (TimedAlert item : alerts) {
                switch (saveAlert(db, item.alert(), item.recordedAt(), true)) {
                    case ADDED -> added++;
                    case REVIEW -> review++;
                    case UPDATED -> updated++;
                    case DUPLICATE -> duplicates++;
                }
            }
            db.setTransactionSuccessful();
            return new ImportSummary(added, review, updated, duplicates);
        } finally {
            db.endTransaction();
        }
    }

    private ImportOutcome saveAlert(SQLiteDatabase db, BankAlert alert, long time, boolean smsDated) {
        List<Entry> same = query("import_key = ?", new String[]{alert.key}, 1);
        if (!same.isEmpty()) {
            return updateExistingAlert(db, same.get(0), alert, time, smsDated);
        }
        String state = shouldReview(alert.income, alert.paise, time) ? REVIEW : POSTED;
        ContentValues values = values(alert.title, alert.paise, alert.income, "", alert.category, state, SMS, time);
        values.put("reference", alert.reference);
        values.put("import_key", alert.key);
        values.put("sms_dated", smsDated ? 1 : 0);
        values.put("sms_body", alert.sourceBody);
        db.insertOrThrow(TABLE, null, values);
        return REVIEW.equals(state) ? ImportOutcome.REVIEW : ImportOutcome.ADDED;
    }

    private ImportOutcome updateExistingAlert(SQLiteDatabase db, Entry existing, BankAlert alert, long time,
                                              boolean smsDated) {
        if (DISMISSED.equals(existing.state())) return ImportOutcome.DUPLICATE;
        ContentValues fields = new ContentValues();
        if (!existing.hasSourceSms()) fields.put("sms_body", alert.sourceBody);
        if (smsDated && !existing.smsDated() && SMS.equals(existing.source())) {
            fields.put("recorded_at", time);
            fields.put("sms_dated", 1);
            if (!existing.categoryLocked()) {
                fields.put("category", alert.category);
                if (existing.title().equals("Bank debit") || existing.title().equals("Bank credit")) {
                    fields.put("title", alert.title);
                }
                fields.put("state", shouldReview(alert.income, alert.paise, time) ? REVIEW : POSTED);
            }
        }
        if (fields.size() == 0) return ImportOutcome.DUPLICATE;
        db.update(TABLE, fields, "_id = ?", new String[]{Long.toString(existing.id())});
        return ImportOutcome.UPDATED;
    }

    private boolean shouldReview(boolean income, long paise, long time) {
        return !income && !query(PAYMENT_MATCH, paymentArgs(paise, time, false), 1).isEmpty();
    }

    private ContentValues values(String title, long paise, boolean income, String note,
                                 String category, String state, String source, long time) {
        ContentValues values = new ContentValues();
        values.put("title", title);
        values.put("paise", paise);
        values.put("income", income ? 1 : 0);
        values.put("note", note);
        values.put("category", category);
        values.put("state", state);
        values.put("source", source);
        values.put("recorded_at", time);
        return values;
    }

    List<Entry> entries(String filter, int limit) {
        if (filter == null) return query("state <> ?", new String[]{DISMISSED}, limit);
        return query("state = ?", new String[]{filter}, limit);
    }

    int count(String state) {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM entries WHERE state = ?", new String[]{state})) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    long total(boolean income, long monthStart, long nextMonth) {
        return total(income, monthStart, nextMonth, false);
    }

    long total(boolean income, long monthStart, long nextMonth, boolean excludeRefunds) {
        String[] args = {POSTED, income ? "1" : "0", CategoryModel.TRANSFER,
                excludeRefunds ? CategoryModel.REFUND : CategoryModel.TRANSFER,
                Long.toString(monthStart), Long.toString(nextMonth)};
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT COALESCE(SUM(paise), 0) FROM entries "
                        + "WHERE state = ? AND income = ? AND category NOT IN (?, ?) "
                        + "AND recorded_at >= ? AND recorded_at < ?", args)) {
            return cursor.moveToFirst() ? cursor.getLong(0) : 0;
        }
    }

    List<CategoryTotal> spendingByCategory(long start, long end) {
        List<CategoryTotal> results = new ArrayList<>();
        String[] args = {POSTED, CategoryModel.TRANSFER, Long.toString(start), Long.toString(end)};
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT category, SUM(paise) AS spent FROM entries WHERE state = ? AND income = 0 "
                        + "AND category <> ? AND recorded_at >= ? AND recorded_at < ? "
                        + "GROUP BY category ORDER BY spent DESC, category", args)) {
            while (cursor.moveToNext()) results.add(new CategoryTotal(cursor.getString(0), cursor.getLong(1)));
        }
        return results;
    }

    Entry find(long id) {
        List<Entry> matches = query("_id = ?", new String[]{Long.toString(id)}, 1);
        return matches.isEmpty() ? null : matches.get(0);
    }

    String sourceSms(long id) {
        try (Cursor cursor = getReadableDatabase().query(TABLE, new String[]{"sms_body"},
                "_id = ? AND state <> ?", new String[]{Long.toString(id), DISMISSED}, null, null, null)) {
            return cursor.moveToFirst() ? cursor.getString(0) : null;
        }
    }

    void updateDetails(long id, String title, String note, String category) {
        ContentValues values = new ContentValues();
        values.put("title", title);
        values.put("note", note);
        values.put("category", category);
        values.put("category_locked", 1);
        getWritableDatabase().update(TABLE, values, "_id = ?", new String[]{Long.toString(id)});
    }

    boolean post(Entry entry, String title, String note, String category) {
        return post(entry, title, note, category, entry.paise());
    }

    boolean post(Entry entry, String title, String note, String category, long paise) {
        if (paise <= 0) return false;
        ContentValues values = new ContentValues();
        values.put("title", title);
        values.put("note", note);
        values.put("category", category);
        values.put("paise", paise);
        values.put("state", POSTED);
        values.put("category_locked", 1);
        return getWritableDatabase().update(TABLE, values, "_id = ? AND state = ?",
                new String[]{Long.toString(entry.id()), entry.state()}) == 1;
    }

    List<Entry> linkablePayments(Entry alert) {
        if (alert.income() || !SMS.equals(alert.source())
                || (!REVIEW.equals(alert.state()) && !POSTED.equals(alert.state()))) {
            return Collections.emptyList();
        }
        return query(PAYMENT_MATCH, paymentArgs(alert.paise(), alert.recordedAt(), true), 25);
    }

    List<Entry> matchingAlerts(Entry payment, long paise) {
        return query("source = ? AND state IN (?, ?) AND income = 0 AND paise = ? "
                        + "AND recorded_at BETWEEN ? AND ?",
                new String[]{SMS, REVIEW, POSTED, Long.toString(paise), Long.toString(payment.recordedAt()),
                        Long.toString(payment.recordedAt() + LINK_WINDOW)}, 25);
    }

    private String[] paymentArgs(long paise, long time, boolean includeUnknown) {
        return new String[]{UPI, PENDING, POSTED, Long.toString(paise), includeUnknown ? "1" : "0",
                Long.toString(time - LINK_WINDOW), Long.toString(time)};
    }

    boolean link(Entry alert, Entry payment) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            Entry current = find(alert.id());
            if (current == null || linkablePayments(current).stream().noneMatch(item -> item.id() == payment.id())) {
                return false;
            }
            ContentValues values = new ContentValues();
            values.put("import_key", current.importKey());
            values.put("reference", current.reference());
            values.put("sms_body", sourceSms(current.id()));
            values.put("paise", current.paise());
            values.put("state", POSTED);
            values.put("category_locked", 1);
            db.delete(TABLE, "_id = ?", new String[]{Long.toString(current.id())});
            db.update(TABLE, values, "_id = ?", new String[]{Long.toString(payment.id())});
            db.setTransactionSuccessful();
            return true;
        } finally {
            db.endTransaction();
        }
    }

    void delete(long id) {
        SQLiteDatabase db = getWritableDatabase();
        String[] args = {Long.toString(id)};
        ContentValues tombstone = new ContentValues();
        tombstone.put("state", DISMISSED);
        tombstone.put("title", "");
        tombstone.put("note", "");
        tombstone.put("reference", "");
        tombstone.putNull("sms_body");
        // Keep the import key so a later history import cannot undo a dismissal.
        if (db.update(TABLE, tombstone, "_id = ? AND import_key IS NOT NULL", args) == 0) {
            db.delete(TABLE, "_id = ?", args);
        }
    }

    private List<Entry> query(String selection, String[] args, int limit) {
        List<Entry> results = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query(TABLE,
                new String[]{"_id", "title", "paise", "income", "note", "category", "state",
                        "source", "recorded_at", "reference", "import_key", "sms_dated", "category_locked",
                        "sms_body IS NOT NULL"},
                selection, args, null, null, ORDER, Integer.toString(limit))) {
            while (cursor.moveToNext()) {
                results.add(new Entry(cursor.getLong(0), cursor.getString(1), cursor.getLong(2),
                        cursor.getInt(3) != 0, cursor.getString(4), cursor.getString(5), cursor.getString(6),
                        cursor.getString(7), cursor.getLong(8), cursor.getString(9), cursor.getString(10),
                        cursor.getInt(11) != 0, cursor.getInt(12) != 0, cursor.getInt(13) != 0));
            }
        }
        return results;
    }
}
