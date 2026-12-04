package com.nestwarden.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final int REQ_SHIZUKU = 4001;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<PackageInventory.Row> rows = new ArrayList<>();

    private TextView deviceView;
    private TextView statusView;
    private TextView summaryView;
    private ProgressBar progress;
    private ArrayAdapter<String> adapter;

    private DebloatDb db;
    private Journal journal;

    private final rikka.shizuku.Shizuku.OnRequestPermissionResultListener permListener =
            (requestCode, grantResult) -> ui.post(this::refreshStatus);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        deviceView = findViewById(R.id.device);
        statusView = findViewById(R.id.status);
        summaryView = findViewById(R.id.summary);
        progress = findViewById(R.id.progress);
        ListView listView = findViewById(R.id.list);

        db = new DebloatDb(this);
        journal = new Journal(this);

        deviceView.setText(DeviceProfiler.summary(this));

        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> showPackageDialog(rows.get(position)));

        findViewById(R.id.btnShizuku).setOnClickListener(v -> connectShizuku());
        findViewById(R.id.btnRescan).setOnClickListener(v -> loadPackages());
        findViewById(R.id.btnRestore).setOnClickListener(v -> restoreAll());

        try {
            rikka.shizuku.Shizuku.addRequestPermissionResultListener(permListener);
        } catch (Throwable ignored) {
        }

        refreshStatus();
        loadPackages();
    }

    @Override
    protected void onDestroy() {
        try {
            rikka.shizuku.Shizuku.removeRequestPermissionResultListener(permListener);
        } catch (Throwable ignored) {
        }
        io.shutdownNow();
        super.onDestroy();
    }

    private void connectShizuku() {
        if (!ShizukuBridge.available()) {
            new AlertDialog.Builder(this)
                    .setTitle("Shizuku not running")
                    .setMessage("NestWarden needs Shizuku to disable packages without root.\n\n"
                            + "1. Install Shizuku from the Play Store or GitHub\n"
                            + "2. Enable Developer options → Wireless debugging\n"
                            + "3. In Shizuku tap 'Start via Wireless debugging'\n"
                            + "4. Come back and tap Connect Shizuku")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        if (ShizukuBridge.granted()) {
            Toast.makeText(this, "Shizuku already connected", Toast.LENGTH_SHORT).show();
            refreshStatus();
            return;
        }
        ShizukuBridge.request(REQ_SHIZUKU);
    }

    private void refreshStatus() {
        boolean available = ShizukuBridge.available();
        boolean granted = ShizukuBridge.granted();
        String s;
        if (!available) {
            s = "Shizuku: NOT RUNNING — read-only mode";
        } else if (!granted) {
            s = "Shizuku: running, permission not granted";
        } else {
            s = "Shizuku: connected";
        }
        statusView.setText(s);
        statusView.setTextColor(granted ? 0xFF15803D : (available ? 0xFFB45309 : 0xFFB91C1C));
        ((Button) findViewById(R.id.btnShizuku)).setText(granted ? "Test command" : "Connect Shizuku");
        if (granted) {
            ((Button) findViewById(R.id.btnShizuku)).setOnClickListener(v -> verifyShell());
        } else {
            ((Button) findViewById(R.id.btnShizuku)).setOnClickListener(v -> connectShizuku());
        }
        updateSummary();
    }

    private void verifyShell() {
        io.execute(() -> {
            String out = ShizukuBridge.exec("id");
            ui.post(() -> Toast.makeText(this, out.trim(), Toast.LENGTH_LONG).show());
        });
    }

    private void updateSummary() {
        int disabled = journal.disabledPackages().size();
        summaryView.setText(rows.size() + " packages · " + db.size()
                + " in knowledge base · " + disabled + " disabled by NestWarden");
    }

    private void loadPackages() {
        progress.setVisibility(View.VISIBLE);
        final DebloatDb localDb = db;
        io.execute(() -> {
            final List<PackageInventory.Row> loaded = PackageInventory.load(this, localDb);
            ui.post(() -> {
                rows.clear();
                rows.addAll(loaded);
                List<String> lines = new ArrayList<>(rows.size());
                for (PackageInventory.Row r : rows) {
                    lines.add(r.label + "\n" + r.pkg + "  ·  " + r.tier()
                            + (r.enabled ? "" : "  ·  DISABLED"));
                }
                adapter.clear();
                adapter.addAll(lines);
                adapter.notifyDataSetChanged();
                progress.setVisibility(View.GONE);
                updateSummary();
            });
        });
    }

    private void showPackageDialog(PackageInventory.Row row) {
        StringBuilder msg = new StringBuilder();
        msg.append(row.pkg).append('\n');
        msg.append("Version: ").append(row.version).append('\n');
        msg.append("Type: ").append(row.system ? "system app" : "user app").append('\n');
        msg.append("Tier: ").append(row.tier());
        if (row.entry != null && row.entry.description != null && !row.entry.description.isEmpty()) {
            msg.append("\n\n").append(row.entry.description);
        }
        msg.append("\n\nStatus: ").append(row.enabled ? "enabled" : "disabled");

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(row.label)
                .setMessage(msg.toString())
                .setNegativeButton("Close", null);

        if (Protection.isProtected(row.pkg)) {
            b.setNeutralButton("Protected", (d, w) -> Toast.makeText(this,
                    "This package is on the hard-protected list.", Toast.LENGTH_LONG).show());
        } else if (row.enabled) {
            b.setPositiveButton("Disable", (d, w) -> confirmDisable(row));
        } else {
            b.setPositiveButton("Enable", (d, w) -> enablePackage(row));
        }
        b.show();
    }

    private void confirmDisable(PackageInventory.Row row) {
        if (!ShizukuBridge.granted()) {
            Toast.makeText(this, "Connect Shizuku first", Toast.LENGTH_SHORT).show();
            connectShizuku();
            return;
        }
        if (row.entry != null && row.entry.tier() >= 3) {
            new AlertDialog.Builder(this)
                    .setTitle("Expert tier")
                    .setMessage(row.label + " is marked Expert. Disabling it may break a feature. Continue?")
                    .setPositiveButton("Disable anyway", (d, w) -> disablePackage(row))
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            disablePackage(row);
        }
    }

    private void disablePackage(PackageInventory.Row row) {
        if (!Protection.validPackageName(row.pkg) || Protection.isProtected(row.pkg)) {
            Toast.makeText(this, "Blocked by protection list", Toast.LENGTH_SHORT).show();
            return;
        }
        io.execute(() -> {
            String out = ShizukuBridge.exec("pm disable-user --user 0 " + row.pkg);
            boolean ok = !out.startsWith("ERROR");
            if (ok && out.toLowerCase().contains("error")) ok = false;
            if (ok) {
                journal.markDisabled(row.pkg, "enabled");
            } else {
                journal.markFailed(row.pkg, "disable", out.trim());
            }
            final boolean success = ok;
            final String result = out.trim();
            ui.post(() -> {
                Toast.makeText(this, success ? "Disabled " + row.pkg : result, Toast.LENGTH_LONG).show();
                loadPackages();
            });
        });
    }

    private void enablePackage(PackageInventory.Row row) {
        if (!ShizukuBridge.granted()) {
            Toast.makeText(this, "Connect Shizuku first", Toast.LENGTH_SHORT).show();
            return;
        }
        io.execute(() -> {
            String out = ShizukuBridge.exec("pm enable " + row.pkg);
            boolean ok = !out.startsWith("ERROR");
            if (ok) {
                journal.markEnabled(row.pkg, "ok");
            } else {
                journal.markFailed(row.pkg, "enable", out.trim());
            }
            final boolean success = ok;
            final String result = out.trim();
            ui.post(() -> {
                Toast.makeText(this, success ? "Enabled " + row.pkg : result, Toast.LENGTH_LONG).show();
                loadPackages();
            });
        });
    }

    private void restoreAll() {
        final List<String> disabled = journal.disabledPackages();
        if (disabled.isEmpty()) {
            Toast.makeText(this, "Nothing to restore", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!ShizukuBridge.granted()) {
            Toast.makeText(this, "Connect Shizuku first", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Restore " + disabled.size() + " packages")
                .setMessage("Re-enable everything NestWarden disabled?")
                .setPositiveButton("Restore", (d, w) -> io.execute(() -> {
                    int ok = 0;
                    for (String pkg : disabled) {
                        if (!Protection.validPackageName(pkg)) continue;
                        String out = ShizukuBridge.exec("pm enable " + pkg);
                        if (!out.startsWith("ERROR")) {
                            journal.markEnabled(pkg, "ok");
                            ok++;
                        } else {
                            journal.markFailed(pkg, "enable", out.trim());
                        }
                    }
                    final int count = ok;
                    ui.post(() -> {
                        Toast.makeText(this, "Restored " + count + " packages", Toast.LENGTH_LONG).show();
                        loadPackages();
                    });
                }))
                .setNegativeButton("Cancel", null)
                .show();
    }
}
