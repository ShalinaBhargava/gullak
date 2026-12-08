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
    static final String MANUAL = "manual";
    static final String SMS = "sms";
    static final String UPI = "upi";
    private static final String TABLE = "entries";
    private static final String ORDER = "recorded_at DESC, _id DESC";
    private static final long LINK_WINDOW = TimeUnit.DAYS.toMillis(2);

    record Entry(long id, String title, long paise, boolean income, String note, String category,
                 String state, String source, long recordedAt, String reference, String importKey) {}

    Ledger(Context context) {
        super(context.getApplicationContext(), "ledger.db", null, 1);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE entries ("
                + "_id INTEGER PRIMARY KEY, title TEXT NOT NULL, paise INTEGER NOT NULL CHECK (paise > 0), "
                + "income INTEGER NOT NULL, note TEXT NOT NULL, category TEXT NOT NULL, "
                + "state TEXT NOT NULL, source TEXT NOT NULL, recorded_at INTEGER NOT NULL, "
                + "reference TEXT NOT NULL DEFAULT '', import_key TEXT UNIQUE)");
        db.execSQL("CREATE INDEX entries_state_time ON entries(state, recorded_at)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Missing ledger migration from " + oldVersion + " to " + newVersion);
    }

    long addManual(String title, long paise, boolean income, String note, String category) {
        return getWritableDatabase().insertOrThrow(TABLE, null, values(title, paise, income, note,
                category, POSTED, MANUAL, System.currentTimeMillis()));
    }

    long addPayment(String title, long paise, String note, String category) {
        return getWritableDatabase().insertOrThrow(TABLE, null, values(title, paise, false, note,
                category, PENDING, UPI, System.currentTimeMillis()));
    }

    long capture(BankAlert alert, long time) {
        ContentValues values = values(alert.income ? "Bank credit" : "Bank debit", alert.paise,
                alert.income, "", "Other", REVIEW, SMS, time);
        values.put("reference", alert.reference);
        values.put("import_key", alert.key);
        return getWritableDatabase().insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_IGNORE);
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
        if (filter == null) return query(null, null, limit);
        return query("state = ?", new String[]{filter}, limit);
    }

    int count(String state) {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM entries WHERE state = ?", new String[]{state})) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    long total(boolean income, long monthStart, long nextMonth) {
        String[] args = {POSTED, income ? "1" : "0", Long.toString(monthStart), Long.toString(nextMonth)};
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT COALESCE(SUM(paise), 0) FROM entries "
                        + "WHERE state = ? AND income = ? AND recorded_at >= ? AND recorded_at < ?", args)) {
            return cursor.moveToFirst() ? cursor.getLong(0) : 0;
        }
    }

    Entry find(long id) {
        List<Entry> matches = query("_id = ?", new String[]{Long.toString(id)}, 1);
        return matches.isEmpty() ? null : matches.get(0);
    }

    void updateDetails(long id, String title, String note, String category) {
        ContentValues values = new ContentValues();
        values.put("title", title);
        values.put("note", note);
        values.put("category", category);
        getWritableDatabase().update(TABLE, values, "_id = ?", new String[]{Long.toString(id)});
    }

    boolean post(Entry entry, String title, String note, String category) {
        ContentValues values = new ContentValues();
        values.put("title", title);
        values.put("note", note);
        values.put("category", category);
        values.put("state", POSTED);
        return getWritableDatabase().update(TABLE, values, "_id = ? AND state = ?",
                new String[]{Long.toString(entry.id()), entry.state()}) == 1;
    }

    List<Entry> linkablePayments(Entry alert) {
        if (alert.income()) return Collections.emptyList();
        return query("source = ? AND state IN (?, ?) AND import_key IS NULL AND paise = ? "
                        + "AND recorded_at BETWEEN ? AND ?",
                new String[]{UPI, PENDING, POSTED, Long.toString(alert.paise()),
                        Long.toString(alert.recordedAt() - LINK_WINDOW), Long.toString(alert.recordedAt())}, 25);
    }

    boolean link(Entry alert, Entry payment) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            Entry current = find(alert.id());
            if (current == null || !REVIEW.equals(current.state())
                    || linkablePayments(current).stream().noneMatch(item -> item.id() == payment.id())) {
                return false;
            }
            delete(current.id());
            ContentValues values = new ContentValues();
            values.put("import_key", current.importKey());
            values.put("reference", current.reference());
            values.put("state", POSTED);
            db.update(TABLE, values, "_id = ?", new String[]{Long.toString(payment.id())});
            db.setTransactionSuccessful();
            return true;
        } finally {
            db.endTransaction();
        }
    }

    void delete(long id) {
        getWritableDatabase().delete(TABLE, "_id = ?", new String[]{Long.toString(id)});
    }

    private List<Entry> query(String selection, String[] args, int limit) {
        List<Entry> results = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query(TABLE,
                new String[]{"_id", "title", "paise", "income", "note", "category", "state",
                        "source", "recorded_at", "reference", "import_key"},
                selection, args, null, null, ORDER, Integer.toString(limit))) {
            while (cursor.moveToNext()) {
                results.add(new Entry(cursor.getLong(0), cursor.getString(1), cursor.getLong(2),
                        cursor.getInt(3) != 0, cursor.getString(4), cursor.getString(5), cursor.getString(6),
                        cursor.getString(7), cursor.getLong(8), cursor.getString(9), cursor.getString(10)));
            }
        }
        return results;
    }
}
