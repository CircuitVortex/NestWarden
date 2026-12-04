package com.nestwarden.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

public final class Journal extends SQLiteOpenHelper {

    public static final class Action {
        public final long id;
        public final String pkg;
        public final String action;
        public final String prior;
        public final long ts;
        public final String result;

        Action(long id, String pkg, String action, String prior, long ts, String result) {
            this.id = id;
            this.pkg = pkg;
            this.action = action;
            this.prior = prior;
            this.ts = ts;
            this.result = result;
        }
    }

    public Journal(Context ctx) {
        super(ctx, "nestwarden_journal.db", null, 1);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE actions (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "pkg TEXT NOT NULL," +
                "action TEXT NOT NULL," +
                "prior TEXT NOT NULL," +
                "ts INTEGER NOT NULL," +
                "result TEXT)");
        db.execSQL("CREATE TABLE state (" +
                "pkg TEXT PRIMARY KEY," +
                "disabled INTEGER NOT NULL," +
                "ts INTEGER NOT NULL)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
    }

    public void markDisabled(String pkg, String prior) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("pkg", pkg);
        v.put("action", "disable");
        v.put("prior", prior);
        v.put("ts", System.currentTimeMillis());
        v.put("result", "pending");
        long id = db.insert("actions", null, v);

        ContentValues s = new ContentValues();
        s.put("pkg", pkg);
        s.put("disabled", 1);
        s.put("ts", System.currentTimeMillis());
        db.insertWithOnConflict("state", null, s, SQLiteDatabase.CONFLICT_REPLACE);

        ContentValues ok = new ContentValues();
        ok.put("result", "ok");
        db.update("actions", ok, "id=?", new String[]{String.valueOf(id)});
    }

    public void markEnabled(String pkg, String result) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("pkg", pkg);
        v.put("action", "enable");
        v.put("prior", "disabled");
        v.put("ts", System.currentTimeMillis());
        v.put("result", result);
        db.insert("actions", null, v);

        ContentValues s = new ContentValues();
        s.put("pkg", pkg);
        s.put("disabled", 0);
        s.put("ts", System.currentTimeMillis());
        db.insertWithOnConflict("state", null, s, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void markFailed(String pkg, String action, String error) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("pkg", pkg);
        v.put("action", action);
        v.put("prior", "unknown");
        v.put("ts", System.currentTimeMillis());
        v.put("result", "error: " + error);
        db.insert("actions", null, v);
    }

    public List<String> disabledPackages() {
        List<String> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT pkg FROM state WHERE disabled=1 ORDER BY ts DESC", null)) {
            while (c.moveToNext()) out.add(c.getString(0));
        }
        return out;
    }

    public List<Action> recent(int limit) {
        List<Action> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id,pkg,action,prior,ts,result FROM actions ORDER BY id DESC LIMIT ?",
                new String[]{String.valueOf(limit)})) {
            while (c.moveToNext()) {
                out.add(new Action(c.getLong(0), c.getString(1), c.getString(2),
                        c.getString(3), c.getLong(4), c.getString(5)));
            }
        }
        return out;
    }
}
