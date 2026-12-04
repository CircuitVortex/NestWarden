package com.nestwarden.app;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public final class Protection {

    private static final Set<String> EXACT = new HashSet<>(Arrays.asList(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.providers.settings",
            "com.android.providers.contacts",
            "com.android.providers.telephony",
            "com.android.providers.media",
            "com.android.providers.downloads",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.google.android.permissioncontroller",
            "com.android.permissioncontroller",
            "com.google.android.webview",
            "com.android.webview",
            "com.android.shell",
            "com.android.bluetooth",
            "com.android.nfc",
            "com.android.inputmethod.latin",
            "com.google.android.inputmethod.latin",
            "com.android.vending",
            "com.android.certinstaller"
    ));

    private static final String[] PREFIXES = {
            "com.android.internal.",
            "com.android.server.",
            "com.android.providers.",
            "com.android.dynsystem",
            "com.android.launcher",
            "com.google.android.setupwizard",
            "com.android.setupwizard"
    };

    private Protection() {
    }

    public static boolean isProtected(String pkg) {
        if (pkg == null || pkg.isEmpty()) return true;
        if (EXACT.contains(pkg)) return true;
        for (String p : PREFIXES) {
            if (pkg.startsWith(p)) return true;
        }
        return false;
    }

    public static boolean validPackageName(String pkg) {
        return pkg != null && pkg.matches("^[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+$");
    }
}
