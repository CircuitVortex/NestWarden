package com.nestwarden.app;

import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;

public final class ShizukuBridge {

    private static Method newProcess;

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
        return exec(new String[]{"sh", "-c", cmd});
    }

    public static String exec(String[] cmd) {
        if (!available()) return "ERROR: Shizuku is not running";
        if (!granted()) return "ERROR: Shizuku permission not granted";
        Process p = null;
        try {
            p = spawn(cmd);
            if (p == null) return "ERROR: could not start shell";
            StringBuilder out = new StringBuilder();
            drain(p.getInputStream(), out);
            StringBuilder err = new StringBuilder();
            drain(p.getErrorStream(), err);
            boolean done = p.waitFor(20, TimeUnit.SECONDS);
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

    private static synchronized Process spawn(String[] cmd) throws Exception {
        if (newProcess == null) {
            Method m = rikka.shizuku.Shizuku.class.getDeclaredMethod(
                    "newProcess", String[].class, String[].class, String.class);
            m.setAccessible(true);
            newProcess = m;
        }
        Object result = newProcess.invoke(null, new Object[]{cmd, null, null});
        return result instanceof Process ? (Process) result : null;
    }

    private static void drain(InputStream in, StringBuilder out) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in))) {
            String line;
            while ((line = r.readLine()) != null) out.append(line).append('\n');
        } catch (Throwable ignored) {
        }
    }
}
