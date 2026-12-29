package ru.artemzozula.mobileindicator;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Shared by the main process and :router. Installation ids match the setup journal. */
final class SurveyStore extends SQLiteOpenHelper {
    private static final int LIMIT = 30;

    SurveyStore(Context context) {
        super(context.getApplicationContext(), "wifi-surveys.db", null, 1);
        setWriteAheadLoggingEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE survey (id INTEGER PRIMARY KEY, updated INTEGER NOT NULL, data TEXT NOT NULL,"
                + " label TEXT NOT NULL DEFAULT '')");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("No survey migration");
    }

    void save(Survey survey) throws JSONException {
        ContentValues row = new ContentValues();
        row.put("id", survey.id());
        row.put("updated", survey.updated());
        row.put("data", survey.json().toString());
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            if (db.update("survey", row, "id=?", new String[]{Long.toString(survey.id())}) == 0)
                db.insertOrThrow("survey", null, row);
            db.execSQL("DELETE FROM survey WHERE id NOT IN (SELECT id FROM survey ORDER BY updated DESC LIMIT "
                    + LIMIT + ")");
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    record Entry(Survey survey, String label) {}

    List<Entry> list() {
        List<Entry> results = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery("SELECT data, label FROM survey ORDER BY updated DESC", null)) {
            while (rows.moveToNext()) {
                try { results.add(new Entry(Survey.parse(rows.getString(0)), rows.getString(1))); }
                catch (JSONException | IllegalArgumentException ignored) { /* Skip just the damaged row. */ }
            }
        }
        return results;
    }

    static Survey read(Context context, long id) {
        try (SurveyStore store = new SurveyStore(context);
             Cursor rows = store.getReadableDatabase().rawQuery("SELECT data FROM survey WHERE id=?",
                     new String[]{Long.toString(id)})) {
            return rows.moveToFirst() ? Survey.parse(rows.getString(0)) : null;
        } catch (SQLiteException | JSONException | IllegalArgumentException ignored) {
            return null;
        }
    }

    void delete(long id) {
        getWritableDatabase().delete("survey", "id=?", new String[]{Long.toString(id)});
    }

    void rename(long id, String label) {
        ContentValues values = new ContentValues();
        values.put("label", label);
        getWritableDatabase().update("survey", values, "id=?", new String[]{Long.toString(id)});
    }
}
