package com.nestwarden.app;

import android.content.Context;
import android.os.Build;

public final class DeviceProfiler {

    private DeviceProfiler() {
    }

    public static String summary(Context ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("Brand: ").append(safe(Build.BRAND)).append('\n');
        sb.append("Manufacturer: ").append(safe(Build.MANUFACTURER)).append('\n');
        sb.append("Model: ").append(safe(Build.MODEL)).append('\n');
        sb.append("Device: ").append(safe(Build.DEVICE)).append(" / ").append(safe(Build.PRODUCT)).append('\n');
        sb.append("Android: ").append(safe(Build.VERSION.RELEASE)).append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("Patch: ").append(safe(Build.VERSION.SECURITY_PATCH)).append('\n');
        sb.append("Build: ").append(safe(Build.DISPLAY)).append('\n');
        sb.append("ABI: ").append(Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "?");
        return sb.toString();
    }

    public static String roProduct() {
        String out = ShizukuBridge.exec("getprop");
        if (out.startsWith("ERROR:")) return out;
        StringBuilder sb = new StringBuilder();
        for (String line : out.split("\n")) {
            if (line.contains("ro.product.") || line.contains("ro.build.version.")
                    || line.contains("ro.build.fingerprint") || line.contains("ro.config.marketing_name")) {
                sb.append(line.trim()).append('\n');
            }
        }
        return sb.toString();
    }

    private static String safe(String value) {
        return value == null || value.isEmpty() ? "?" : value;
    }
}
