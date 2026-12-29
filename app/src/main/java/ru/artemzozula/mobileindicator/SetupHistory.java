package ru.artemzozula.mobileindicator;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class SetupHistory extends SQLiteOpenHelper {
    static final int MAX_EVENTS = 480;
    record Attempt(long id, long updated, String scenario, String model, String firmware, String version,
                   String status, String phase, String reason) {
        String label() {
            return routerLabel(scenario, model);
        }
    }

    static String routerLabel(String scenario, String model) {
        return switch (scenario) {
            case "Xiaomi/Qualcomm" -> "Xiaomi " + (model.isEmpty() ? "AX3000t" : model) + " (Qualcomm)";
            case "Xiaomi/Mediatek" -> "Xiaomi " + (model.isEmpty() ? "AX3000t" : model) + " (Mediatek)";
            case "Tenda/ax", "Tenda/wan" -> "Tenda AX12 Pro";
            case "Tenda/rx" -> "Tenda RX2 Pro";
            case "Tenda/tx" -> "Tenda TX2L Pro";
            case "Tenda/merge" -> "Tenda · объединение Wi-Fi";
            default -> scenario;
        };
    }

    SetupHistory(Context context) {
        super(context.getApplicationContext(), "router-attempts.db", null, 1);
        setWriteAheadLoggingEnabled(true);
    }

    @Override public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE attempt (id INTEGER PRIMARY KEY, updated INTEGER NOT NULL,"
                + " scenario TEXT NOT NULL, model TEXT NOT NULL DEFAULT '', firmware TEXT NOT NULL DEFAULT '',"
                + " version TEXT NOT NULL, status TEXT NOT NULL, phase TEXT NOT NULL, reason TEXT NOT NULL DEFAULT '')");
        db.execSQL("CREATE TABLE event (seq INTEGER PRIMARY KEY, attempt INTEGER NOT NULL"
                + " REFERENCES attempt(id) ON DELETE CASCADE, payload TEXT NOT NULL)");
        db.execSQL("CREATE INDEX event_attempt ON event(attempt, seq)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("No setup history migration");
    }

    void start(long id, String scenario, String version) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues row = new ContentValues();
        row.put("id", id);
        row.put("updated", System.currentTimeMillis());
        row.put("scenario", scenario);
        row.put("version", version);
        row.put("status", "running");
        row.put("phase", "PANEL");
        db.beginTransaction();
        try {
            db.insertWithOnConflict("attempt", null, row, SQLiteDatabase.CONFLICT_IGNORE);
            db.execSQL("DELETE FROM attempt WHERE id NOT IN (SELECT id FROM attempt ORDER BY id DESC LIMIT 30)");
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void state(long id, String status, String phase, String reason) {
        ContentValues values = new ContentValues();
        values.put("updated", System.currentTimeMillis());
        values.put("status", status);
        values.put("phase", phase);
        values.put("reason", reason);
        getWritableDatabase().update("attempt", values, "id=?", args(id));
    }

    void identity(long id, RouterIdentity identity) {
        if (identity == null) return;
        ContentValues values = new ContentValues();
        if (!identity.model().isEmpty()) values.put("model", identity.model());
        if (!identity.firmware().isEmpty()) values.put("firmware", identity.firmware());
        if (values.size() != 0) getWritableDatabase().update("attempt", values, "id=?", args(id));
    }

    void event(long id, JSONObject entry) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("attempt", id);
        values.put("payload", entry.toString());
        db.beginTransaction();
        try {
            db.insertOrThrow("event", null, values);
            // Preserve the opening context and a rolling window of recent activity.
            db.execSQL("DELETE FROM event WHERE attempt=? AND seq NOT IN ("
                    + "SELECT seq FROM event WHERE attempt=? ORDER BY seq LIMIT 25)"
                    + " AND seq NOT IN (SELECT seq FROM event WHERE attempt=? ORDER BY seq DESC LIMIT "
                    + (MAX_EVENTS - 25) + ")", new Object[]{id, id, id});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    List<Attempt> attempts() {
        List<Attempt> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery("SELECT * FROM attempt ORDER BY id DESC", null)) {
            while (cursor.moveToNext()) result.add(attempt(cursor));
        }
        return result;
    }

    JSONObject report(long id) throws JSONException {
        try (Cursor cursor = getReadableDatabase().rawQuery("SELECT * FROM attempt WHERE id=?", args(id))) {
            if (!cursor.moveToFirst()) return null;
            Attempt a = attempt(cursor);
            JSONArray events = new JSONArray();
            try (Cursor rows = getReadableDatabase().rawQuery(
                    "SELECT payload FROM event WHERE attempt=? ORDER BY seq", args(id))) {
                while (rows.moveToNext()) events.put(new JSONObject(rows.getString(0)));
            }
            return new JSONObject().put("format", 1).put("startedAt", a.id()).put("updatedAt", a.updated())
                    .put("durationMs", Math.max(0, a.updated() - a.id())).put("scenario", a.scenario())
                    .put("router", a.label()).put("model", a.model()).put("firmware", a.firmware())
                    .put("appVersion", a.version()).put("androidSdk", android.os.Build.VERSION.SDK_INT)
                    .put("eventLimit", MAX_EVENTS)
                    .put("status", a.status()).put("phase", a.phase()).put("reason", a.reason()).put("events", events);
        }
    }

    private static Attempt attempt(Cursor cursor) {
        return new Attempt(cursor.getLong(0), cursor.getLong(1), cursor.getString(2), cursor.getString(3),
                cursor.getString(4), cursor.getString(5), cursor.getString(6), cursor.getString(7), cursor.getString(8));
    }

    private static String[] args(long id) { return new String[]{Long.toString(id)}; }
}
