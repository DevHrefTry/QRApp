package com.example.qrapp; // <- if your package is different, use your own package line here

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The history of scanned and created codes in a small SQLite database (history.db, private to the app).
 * Uses only Android's built-in SQLite classes, no extra library.
 *
 * All methods do disk work: call them on {@link #IO}, never on the main thread.
 */
final class HistoryStore extends SQLiteOpenHelper {

    /** One background thread for every database call, so they run one after another. */
    static final ExecutorService IO = Executors.newSingleThreadExecutor();

    /** Older entries are removed when a kind has more than this. */
    static final int MAX_PER_KIND = 500;

    private static final String DB_NAME = "history.db";
    private static final int DB_VERSION = 1;

    private static final String TABLE = "history";
    private static final String C_ID = "_id";
    private static final String C_KIND = "kind";
    private static final String C_CONTENT = "content";
    private static final String C_FORMAT = "format";
    private static final String C_CONTENT_TYPE = "content_type";
    private static final String C_EC_LEVEL = "ec_level";
    private static final String C_VERSION = "version";
    private static final String C_COUNTRY = "country";
    private static final String C_SOURCE = "source";
    private static final String C_TIME = "time";

    @Nullable
    private static HistoryStore instance;

    /** One shared instance for the whole app (SQLite connections are meant to be kept open). */
    @NonNull
    static synchronized HistoryStore get(@NonNull Context context) {
        if (instance == null) {
            instance = new HistoryStore(context.getApplicationContext());
        }
        return instance;
    }

    private HistoryStore(@NonNull Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE + " ("
                + C_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + C_KIND + " INTEGER NOT NULL, "          // 0 = scanned, 1 = created
                + C_CONTENT + " TEXT NOT NULL, "          // the text inside the code
                + C_FORMAT + " TEXT NOT NULL, "           // ZXing format name: QR_CODE, EAN_13, ...
                + C_CONTENT_TYPE + " TEXT, "              // wifi, url, product, ... (see ScanInfo)
                + C_EC_LEVEL + " TEXT, "                  // QR: L/M/Q/H, PDF417: 0-8, Aztec: "33%"
                + C_VERSION + " INTEGER, "                // QR version 1-40
                + C_COUNTRY + " TEXT, "                   // EAN/UPC: country of the GS1 prefix
                + C_SOURCE + " INTEGER NOT NULL DEFAULT 0, " // 0 camera, 1 picture, 2 created in the app
                + C_TIME + " INTEGER NOT NULL)");         // milliseconds since 1970
        db.execSQL("CREATE INDEX history_kind_time ON " + TABLE + " (" + C_KIND + ", " + C_TIME + ")");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Version 1 is the first one. A later version would change the table here (ALTER TABLE ...).
    }

    /**
     * Adds the entry at the top. The same code (same kind, format and content) is not kept twice:
     * the older copy is removed, so a code scanned or created again just moves to the top.
     */
    void add(@NonNull HistoryEntry entry) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete(TABLE, C_KIND + " = ? AND " + C_FORMAT + " = ? AND " + C_CONTENT + " = ?",
                    new String[]{String.valueOf(entry.kind), entry.format, entry.content});
            ContentValues values = new ContentValues();
            values.put(C_KIND, entry.kind);
            values.put(C_CONTENT, entry.content);
            values.put(C_FORMAT, entry.format);
            values.put(C_CONTENT_TYPE, entry.contentType);
            values.put(C_EC_LEVEL, entry.ecLevel);
            values.put(C_VERSION, entry.version);
            values.put(C_COUNTRY, entry.country);
            values.put(C_SOURCE, entry.source);
            values.put(C_TIME, entry.time);
            db.insert(TABLE, null, values);
            // keep only the newest MAX_PER_KIND entries of this kind
            db.execSQL("DELETE FROM " + TABLE + " WHERE " + C_KIND + " = ? AND " + C_ID + " NOT IN (SELECT "
                    + C_ID + " FROM " + TABLE + " WHERE " + C_KIND + " = ? ORDER BY " + C_TIME + " DESC LIMIT "
                    + MAX_PER_KIND + ")", new Object[]{entry.kind, entry.kind});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** All entries of one kind, newest first. */
    @NonNull
    List<HistoryEntry> list(int kind) {
        List<HistoryEntry> entries = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query(TABLE, null, C_KIND + " = ?",
                new String[]{String.valueOf(kind)}, null, null, C_TIME + " DESC, " + C_ID + " DESC")) {
            int id = c.getColumnIndexOrThrow(C_ID);
            int content = c.getColumnIndexOrThrow(C_CONTENT);
            int format = c.getColumnIndexOrThrow(C_FORMAT);
            int contentType = c.getColumnIndexOrThrow(C_CONTENT_TYPE);
            int ecLevel = c.getColumnIndexOrThrow(C_EC_LEVEL);
            int version = c.getColumnIndexOrThrow(C_VERSION);
            int country = c.getColumnIndexOrThrow(C_COUNTRY);
            int source = c.getColumnIndexOrThrow(C_SOURCE);
            int time = c.getColumnIndexOrThrow(C_TIME);
            while (c.moveToNext()) {
                HistoryEntry entry = new HistoryEntry(kind, c.getString(content), c.getString(format),
                        c.getString(contentType), c.getString(ecLevel),
                        c.isNull(version) ? null : c.getInt(version),
                        c.getString(country), c.getInt(source), c.getLong(time));
                entry.id = c.getLong(id);
                entries.add(entry);
            }
        }
        return entries;
    }

    int count(int kind) {
        return (int) DatabaseUtils.queryNumEntries(getReadableDatabase(), TABLE, C_KIND + " = ?",
                new String[]{String.valueOf(kind)});
    }

    void delete(long id) {
        getWritableDatabase().delete(TABLE, C_ID + " = ?", new String[]{String.valueOf(id)});
    }

    /** Deletes all entries of one kind (HistoryEntry.SCANNED or CREATED). */
    void deleteKind(int kind) {
        getWritableDatabase().delete(TABLE, C_KIND + " = ?", new String[]{String.valueOf(kind)});
    }

    /** Deletes the whole history. */
    void deleteAll() {
        getWritableDatabase().delete(TABLE, null, null);
    }
}
