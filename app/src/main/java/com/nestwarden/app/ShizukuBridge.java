package com.nestwarden.app;

import android.content.pm.PackageManager;
import android.os.Build;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;

public final class ShizukuBridge {

    public static boolean available() {
        try {
            return rikka.shizuku.Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean granted() {
        try {
            return rikka.shizuku.Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void request(int code) {
        try {
            rikka.shizuku.Shizuku.requestPermission(code);
        } catch (Throwable ignored) {
        }
    }

    public static String exec(String cmd) {
        return exec(new String[]{cmd});
    }

    public static String exec(String[] cmd) {
        if (!available()) return "ERROR: Shizuku is not running";
        if (!granted()) return "ERROR: Shizuku permission not granted";
        Process p = null;
        try {
            p = rikka.shizuku.Shizuku.newProcess(new String[]{"sh", "-c", join(cmd)}, null, null);
            StringBuilder out = new StringBuilder();
            drain(p.getInputStream(), out);
            StringBuilder err = new StringBuilder();
            drain(p.getErrorStream(), err);
            boolean done = p.waitFor(20, java.util.concurrent.TimeUnit.SECONDS);
            if (!done) {
                p.destroy();
                return "ERROR: command timed out";
            }
            if (out.length() == 0 && err.length() > 0) return "ERROR: " + err.toString().trim();
            return out.toString();
        } catch (Throwable t) {
            return "ERROR: " + t.getMessage();
        } finally {
            if (p != null) try { p.destroy(); } catch (Throwable ignored) {}
        }
    }

    private static String join(String[] cmd) {
        StringBuilder sb = new StringBuilder();
        for (String s : cmd) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(s);
        }
        return sb.toString();
    }

    private static void drain(InputStream in, StringBuilder out) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in))) {
            String line;
            while ((line = r.readLine()) != null) out.append(line).append('\n');
        } catch (Throwable ignored) {
        }
    }

    public static boolean isSupportedSdk() {
        return Build.VERSION.SDK_INT >= 26;
    }
}
