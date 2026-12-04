package com.nestwarden.app;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class PackageInventory {

    public static final class Row {
        public final String label;
        public final String pkg;
        public final String version;
        public final boolean system;
        public final boolean enabled;
        public final DebloatDb.Entry entry;

        Row(String label, String pkg, String version, boolean system, boolean enabled, DebloatDb.Entry entry) {
            this.label = label;
            this.pkg = pkg;
            this.version = version;
            this.system = system;
            this.enabled = enabled;
            this.entry = entry;
        }

        public String tier() {
            if (entry == null) return "UNKNOWN";
            switch (entry.removal) {
                case "Recommended": return "SAFE";
                case "Advanced": return "ADVANCED";
                case "Expert": return "EXPERT";
                case "Unsafe": return "UNSAFE";
                default: return "UNKNOWN";
            }
        }
    }

    private PackageInventory() {
    }

    public static List<Row> load(Context ctx, DebloatDb db) {
        PackageManager pm = ctx.getPackageManager();
        List<PackageInfo> infos;
        if (Build.VERSION.SDK_INT >= 33) {
            infos = pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0));
        } else {
            infos = pm.getInstalledPackages(0);
        }
        List<Row> rows = new ArrayList<>(infos.size());
        for (PackageInfo pi : infos) {
            ApplicationInfo ai = pi.applicationInfo;
            if (ai == null) continue;
            String label;
            try {
                label = pm.getApplicationLabel(ai).toString();
            } catch (Throwable t) {
                label = pi.packageName;
            }
            boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            boolean enabled = ai.enabled;
            rows.add(new Row(label, pi.packageName, pi.versionName == null ? "?" : pi.versionName,
                    system, enabled, db.get(pi.packageName)));
        }
        Collections.sort(rows, (a, b) -> a.label.compareToIgnoreCase(b.label));
        return rows;
    }
}
