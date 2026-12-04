package com.nestwarden.app;

import android.content.Context;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public final class DebloatDb {

    public static final class Entry {
        public final String pkg;
        public final String list;
        public final String description;
        public final String removal;

        Entry(String pkg, String list, String description, String removal) {
            this.pkg = pkg;
            this.list = list;
            this.description = description;
            this.removal = removal;
        }

        public int tier() {
            switch (removal) {
                case "Recommended": return 1;
                case "Advanced": return 2;
                case "Expert": return 3;
                case "Unsafe": return 4;
                default: return 0;
            }
        }

        public boolean disableAllowed() {
            return tier() >= 1 && tier() <= 3;
        }
    }

    private final Map<String, Entry> entries = new HashMap<>();

    public DebloatDb(Context ctx) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(ctx.getAssets().open("uad_lists.json")))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[16384];
            int n;
            while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
            JSONObject root = new JSONObject(sb.toString());
            Iterator<String> it = root.keys();
            while (it.hasNext()) {
                String key = it.next();
                JSONObject o = root.optJSONObject(key);
                if (o == null) continue;
                entries.put(key, new Entry(key, o.optString("list"), o.optString("description"),
                        o.optString("removal", "")));
            }
        } catch (Throwable ignored) {
        }
    }

    public Entry get(String pkg) {
        return entries.get(pkg);
    }

    public int size() {
        return entries.size();
    }
}
