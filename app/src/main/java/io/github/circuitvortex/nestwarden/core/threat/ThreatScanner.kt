package io.github.circuitvortex.nestwarden.core.threat

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.SigningInfo
import android.provider.Settings
import io.github.circuitvortex.nestwarden.core.shell.Commands
import io.github.circuitvortex.nestwarden.core.shell.PrivilegedShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.zip.ZipFile

/**
 * Static APK analysis. Reads only the APK itself plus the package manifest Android already exposes:
 * no account data, contacts, location, IMEI or app-private files are touched.
 */
class ThreatScanner(private val context: Context) {

    suspend fun scanInstalled(shell: PrivilegedShell?, pkg: String): ThreatReport = withContext(Dispatchers.IO) {
        require(Commands.isValidPackage(pkg)) { "Invalid package name" }
        if (shell == null) return@withContext scanPackageMetadata(pkg, "Shizuku or root is not connected")
        try {
            val r = shell.run(listOf("pm", "path", pkg), 30_000)
            check(r.exitCode == 0) { r.output.ifBlank { "pm path failed for $pkg" } }
            val paths = r.stdout.lineSequence()
                .map { it.trim() }
                .filter { it.startsWith("package:") }
                .map { it.removePrefix("package:") }
                .toList()
            val base = paths.firstOrNull { it.endsWith("/base.apk") } ?: paths.firstOrNull()
                ?: error("No APK path reported for $pkg")
            // Android 11+ paths contain ~ and = (e.g. /data/app/~~ab==/pkg/base.apk).
            require(base.matches(Regex("^/[A-Za-z0-9._~/+=@-]+$")) && !base.contains("..")) {
                "Refusing suspicious APK path"
            }
            val bytes = shell.readFile(base, MAX_APK_BYTES) ?: error("Could not read $base")
            val dir = File(context.cacheDir, "threat").apply { mkdirs() }
            val file = File(dir, "$pkg.apk")
            file.writeBytes(bytes)
            scanFile(file, shell)
        } catch (e: Exception) {
            scanPackageMetadata(pkg, e.message ?: "The APK could not be read")
        }
    }

    suspend fun scanFile(file: File, shell: PrivilegedShell? = null): ThreatReport = withContext(Dispatchers.IO) {
        check(file.isFile && file.length() > 0) { "APK file not found" }
        val pm = context.packageManager
        val info = runCatching {
            pm.getPackageArchiveInfo(
                file.absolutePath,
                PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES,
            )
        }.getOrNull()

        val appInfo = info?.applicationInfo
        val label = if (appInfo != null) {
            appInfo.sourceDir = file.absolutePath
            appInfo.publicSourceDir = file.absolutePath
            runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(info.packageName ?: "?")
        } else "?"
        val pkg = info?.packageName ?: "?"
        val version = info?.versionName ?: "?"
        val targetSdk = appInfo?.targetSdkVersion ?: 0
        val systemApp = appInfo != null && (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
        val debuggable = appInfo != null && (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val allowBackup = appInfo != null && (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP) != 0
        val permissions = info?.requestedPermissions?.toList().orEmpty()

        val (certSubject, certSha) = certInfo(info?.signingInfo)

        val dex = analyseDex(file)
        val nativeLibs = nativeLibraries(file)
        val findings = ArrayList<ThreatFinding>()
        val notes = ArrayList<String>()
        if (info == null) {
            notes += "Android could not parse the APK manifest. It may be corrupt, split-only, or not a real APK."
            findings += ThreatFinding(
                "Manifest unreadable", "getPackageArchiveInfo returned null",
                "Almost no static checks could run, so the score is meaningless for this file.",
                ThreatSeverity.INFO, 0,
            )
        }
        if (dex.classCount == 0 && info != null) {
            notes += "No DEX classes were parsed. DEX checks, string extraction and much of the score were skipped (packed, split APK, or unsupported format)."
        }

        addPermissionFinding(permissions, findings)
        addMethodFindings(dex.methods, findings)
        addSuperclassFindings(dex.superclasses, findings)
        if (debuggable) findings += ThreatFinding(
            "Debuggable build",
            "ApplicationInfo.FLAG_DEBUGGABLE set",
            "Anyone with ADB can attach a debugger and read runtime data.",
            ThreatSeverity.MEDIUM, 10,
        )
        if (allowBackup) findings += ThreatFinding(
            "Backup allowed",
            "android:allowBackup is true",
            "App data can be extracted through backup channels.",
            ThreatSeverity.LOW, 3,
        )
        addNetworkFindings(dex.printable, findings)
        addCertificateFindings(certSubject, findings)
        addLiveFindings(pkg, findings, notes)

        val score = findings.sumOf { it.weight }.coerceAtMost(100)
        ThreatReport(
            label = label,
            pkg = pkg,
            version = version,
            apkPath = file.absolutePath,
            sha256 = sha256(file),
            certSubject = certSubject,
            certSha256 = certSha,
            targetSdk = targetSdk,
            systemApp = systemApp,
            debuggable = debuggable,
            allowBackup = allowBackup,
            classCount = dex.classCount,
            nativeLibs = nativeLibs,
            permissions = permissions,
            score = score,
            findings = findings.sortedByDescending { it.weight },
            notes = notes,
        )
    }

    private data class DexInfo(
        val classCount: Int,
        val superclasses: Set<String>,
        val methods: Set<String>,
        val printable: String,
    )

    private fun analyseDex(file: File): DexInfo {
        var classes = 0
        val supers = HashSet<String>()
        val methods = HashSet<String>()
        val printable = StringBuilder()
        runCatching {
            val container = DexFileFactory.loadDexContainer(file, Opcodes.getDefault())
            container.dexEntryNames.forEach { name ->
                runCatching {
                    val entry = container.getEntry(name) ?: return@runCatching
                    val dex = entry.dexFile
                    dex.classes.forEach { cd ->
                        classes++
                        cd.superclass?.let { supers.add(it) }
                        cd.methods.forEach { m -> methods.add(m.definingClass + "#" + m.name) }
                    }
                }
            }
        }
        runCatching {
            ZipFile(file).use { zip ->
                zip.entries().asSequence()
                    .filter { it.name == "classes.dex" || it.name.matches(Regex("classes\\d+\\.dex")) }
                    .forEach { entry ->
                        if (printable.length < MAX_STRING_SCAN) {
                            zip.getInputStream(entry).use { input ->
                                collectPrintable(input.readBytes(), printable)
                            }
                        }
                    }
            }
        }
        return DexInfo(classes, supers, methods, printable.toString())
    }

    private fun nativeLibraries(file: File): Int = runCatching {
        ZipFile(file).use { zip ->
            zip.entries().asSequence().count { !it.isDirectory && it.name.endsWith(".so") }
        }
    }.getOrDefault(0)

    private fun addPermissionFinding(permissions: List<String>, out: MutableList<ThreatFinding>) {
        var score = 0
        val risky = ArrayList<String>()
        permissions.forEach { p ->
            val w = RISKY_PERMISSIONS[p] ?: return@forEach
            score += w
            risky += p.substringAfterLast('.')
        }
        if (risky.isEmpty()) return
        out += ThreatFinding(
            "Risky permission set (${risky.size})",
            risky.joinToString(", "),
            "Access to messages, calls, contacts, microphone, camera, overlays or installing other apps.",
            if (score >= 30) ThreatSeverity.HIGH else ThreatSeverity.MEDIUM,
            score.coerceAtMost(45),
        )
    }

    private fun addMethodFindings(methods: Set<String>, out: MutableList<ThreatFinding>) {
        fun has(sig: String) = sig in methods

        if (has("java/lang/Runtime#exec") || has("java/lang/ProcessBuilder#start")) {
            out += ThreatFinding(
                "Executes shell commands", "Runtime.exec / ProcessBuilder referenced",
                "Legitimate apps rarely spawn shell processes; malware uses them for persistence and payload staging.",
                ThreatSeverity.HIGH, 18,
            )
        }
        if (has("dalvik/system/DexClassLoader#<init>") || has("dalvik/system/InMemoryDexClassLoader#<init>")) {
            out += ThreatFinding(
                "Loads code at runtime", "DexClassLoader / InMemoryDexClassLoader referenced",
                "Dynamic code loading is the classic way to hide a payload from static checks.",
                ThreatSeverity.CRITICAL, 22,
            )
        }
        if (has("android/telephony/SmsManager#sendTextMessage") || has("android/telephony/SmsManager#sendMultipartTextMessage")) {
            out += ThreatFinding(
                "Can send SMS directly", "SmsManager.sendTextMessage referenced",
                "SMS sending is a premium-rate fraud and spyware signal.",
                ThreatSeverity.HIGH, 16,
            )
        }
        if (has("android/telephony/TelephonyManager#getDeviceId") ||
            has("android/telephony/TelephonyManager#getImei") ||
            has("android/telephony/TelephonyManager#getSubscriberId")
        ) {
            out += ThreatFinding(
                "Reads device identifiers", "IMEI / subscriber ID access referenced",
                "Persistent identifiers enable tracking across reinstalls.",
                ThreatSeverity.HIGH, 12,
            )
        }
        if (has("android/content/pm/PackageManager#setComponentEnabledSetting")) {
            out += ThreatFinding(
                "Can hide its own components", "setComponentEnabledSetting referenced",
                "Disabling the launcher icon while the app keeps running is a stalkerware pattern.",
                ThreatSeverity.HIGH, 16,
            )
        }
        if (has("java/lang/reflect/Method#invoke")) {
            out += ThreatFinding(
                "Heavy reflection", "java.lang.reflect.Method.invoke referenced",
                "Common in obfuscated code and in attempts to reach hidden APIs.",
                ThreatSeverity.LOW, 6,
            )
        }
    }

    private fun addSuperclassFindings(supers: Set<String>, out: MutableList<ThreatFinding>) {
        supers.forEach { s ->
            when (s) {
                "android/accessibilityservice/AccessibilityService" -> out += ThreatFinding(
                    "Declares an Accessibility Service", "extends AccessibilityService",
                    "Accessibility can read the screen and perform input — the highest-value spyware capability.",
                    ThreatSeverity.CRITICAL, 28,
                )
                "android/app/admin/DeviceAdminReceiver" -> out += ThreatFinding(
                    "Declares a Device Admin Receiver", "extends DeviceAdminReceiver",
                    "Device admin can lock, wipe and resist uninstall.",
                    ThreatSeverity.CRITICAL, 22,
                )
                "android/service/notification/NotificationListenerService" -> out += ThreatFinding(
                    "Declares a Notification Listener", "extends NotificationListenerService",
                    "Reads all notifications, including one-time codes and message previews.",
                    ThreatSeverity.HIGH, 14,
                )
            }
        }
    }

    private fun addCertificateFindings(subject: String, out: MutableList<ThreatFinding>) {
        val s = subject.lowercase(Locale.ROOT)
        if (s.contains("cn=android debug")) {
            out += ThreatFinding(
                "Signed with the Android debug key", subject,
                "Debug-signed apps are built outside a release pipeline and cannot be trusted for distribution.",
                ThreatSeverity.HIGH, 20,
            )
        }
    }

    private fun addNetworkFindings(blob: String, out: MutableList<ThreatFinding>) {
        if (blob.isBlank()) return
        val ips = HashSet<String>()
        IP_REGEX.findAll(blob).forEach { m ->
            if (ips.size < 6 && !isPrivate(m.value)) ips += m.value
        }
        val hosts = HashSet<String>()
        URL_REGEX.findAll(blob).forEach { m ->
            if (hosts.size < 8) {
                val host = hostOf(m.value) ?: return@forEach
                if (host !in IGNORED_HOSTS && !host.contains("googleapis.com") && !host.contains("gstatic.com")) {
                    hosts += host
                }
            }
        }
        if (ips.isNotEmpty()) out += ThreatFinding(
            "Hard-coded IP addresses", ips.joinToString(", "),
            "Direct IP endpoints bypass DNS filtering and are common in command-and-control infrastructure.",
            ThreatSeverity.MEDIUM, 8,
        )
        if (hosts.isNotEmpty()) out += ThreatFinding(
            "Embedded endpoints", hosts.joinToString(", "),
            "Review these hosts if you do not recognise them.",
            ThreatSeverity.INFO, 1,
        )
    }

    private fun addLiveFindings(
        pkg: String,
        out: MutableList<ThreatFinding>,
        notes: MutableList<String>,
    ) {
        if (pkg == "?") return
        val needle = pkg.lowercase(Locale.ROOT)
        val cr = context.contentResolver
        val acc = runCatching {
            Settings.Secure.getString(cr, "enabled_accessibility_services")
        }.getOrNull()
        if (acc == null) notes += "Enabled accessibility services could not be read on this device."
        if (acc != null && acc.lowercase(Locale.ROOT).contains(needle)) {
            out += ThreatFinding(
                "Accessibility service is ACTIVE",
                "Listed in enabled_accessibility_services",
                "The app can currently read the screen and simulate input.",
                ThreatSeverity.CRITICAL, 30,
            )
        }
        val nl = runCatching {
            Settings.Secure.getString(cr, "enabled_notification_listeners")
        }.getOrNull()
        if (nl == null) notes += "Enabled notification listeners could not be read on this device."
        if (nl != null && nl.lowercase(Locale.ROOT).contains(needle)) {
            out += ThreatFinding(
                "Notification listener is ACTIVE",
                "Listed in enabled_notification_listeners",
                "The app can currently read all notifications.",
                ThreatSeverity.HIGH, 12,
            )
        }
    }

    /** Manifest-level analysis that works even when the APK file itself cannot be read. */
    fun scanPackageMetadata(pkg: String, reason: String? = null): ThreatReport {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
        val info = runCatching { pm.getPackageInfo(pkg, flags) }.getOrNull()
            ?: return ThreatReport(
                label = pkg, pkg = pkg, version = "?", apkPath = "", sha256 = "",
                certSubject = "", certSha256 = "", targetSdk = 0, systemApp = false,
                debuggable = false, allowBackup = false, classCount = 0, nativeLibs = 0,
                permissions = emptyList(), score = 0,
                findings = listOf(
                    ThreatFinding(
                        "Package not readable", "getPackageInfo failed",
                        "NestWarden cannot see this package. Check that it is still installed.",
                        ThreatSeverity.INFO, 0,
                    )
                ),
                notes = listOfNotNull(reason),
            )
        val ai = info.applicationInfo ?: return ThreatReport(
            label = pkg, pkg = pkg, version = "?", apkPath = "", sha256 = "",
            certSubject = "", certSha256 = "", targetSdk = 0, systemApp = false,
            debuggable = false, allowBackup = false, classCount = 0, nativeLibs = 0,
            permissions = emptyList(), score = 0,
            findings = listOf(ThreatFinding("No application info", "PackageInfo.applicationInfo is null", "Android returned no metadata for this package.", ThreatSeverity.INFO, 0)),
            notes = listOfNotNull(reason),
        )
        val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pkg)
        val (subject, certSha) = certInfo(info.signingInfo)
        val permissions = info.requestedPermissions?.toList().orEmpty()
        val debug = (ai.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val backup = (ai.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP) != 0
        val system = (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
        val findings = ArrayList<ThreatFinding>()
        val notes = ArrayList<String>()
        reason?.let { notes += "Fallback: $it" }
        notes += "Manifest-only scan: the APK file was not readable, so DEX, strings, native libraries and SHA-256 were skipped. Start Shizuku for a full scan."
        addPermissionFinding(permissions, findings)
        addCertificateFindings(subject, findings)
        addLiveFindings(pkg, findings, notes)
        if (debug) findings += ThreatFinding(
            "Debuggable build", "ApplicationInfo.FLAG_DEBUGGABLE set",
            "Anyone with ADB can attach a debugger and read runtime data.",
            ThreatSeverity.MEDIUM, 10,
        )
        if (backup) findings += ThreatFinding(
            "Backup allowed", "android:allowBackup is true",
            "App data can be extracted through backup channels.",
            ThreatSeverity.LOW, 3,
        )
        return ThreatReport(
            label = label, pkg = pkg, version = info.versionName ?: "?", apkPath = ai.sourceDir,
            sha256 = "", certSubject = subject, certSha256 = certSha,
            targetSdk = ai.targetSdkVersion, systemApp = system, debuggable = debug, allowBackup = backup,
            classCount = 0, nativeLibs = 0, permissions = permissions,
            score = findings.sumOf { it.weight }.coerceAtMost(100),
            findings = findings.sortedByDescending { it.weight }, notes = notes,
        )
    }

    private fun certInfo(signing: SigningInfo?): Pair<String, String> {
        var subject = ""
        var sha = ""
        val sigs = signing?.let {
            if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory
        }
        if (!sigs.isNullOrEmpty()) {
            runCatching {
                val cert = CertificateFactory.getInstance("X.509")
                    .generateCertificate(ByteArrayInputStream(sigs[0].toByteArray())) as X509Certificate
                subject = cert.subjectX500Principal.name
                sha = sha256(cert.encoded)
            }
        }
        return subject to sha
    }

    private fun collectPrintable(data: ByteArray, out: StringBuilder) {
        var start = -1
        var i = 0
        while (i < data.size && out.length < MAX_STRING_SCAN) {
            val b = data[i].toInt() and 0xFF
            val printable = b in 32..126
            if (printable) {
                if (start < 0) start = i
            } else {
                if (start >= 0 && i - start >= 6) {
                    out.append(String(data, start, minOf(i - start, 200), Charsets.US_ASCII)).append('\n')
                }
                start = -1
            }
            i++
        }
    }

    private fun isPrivate(ip: String): Boolean {
        val p = ip.split(".")
        if (p.size != 4) return true
        val a = p[0].toIntOrNull() ?: return true
        val b = p[1].toIntOrNull() ?: return true
        return a == 10 || a == 127 || (a == 192 && b == 168) ||
            (a == 172 && b in 16..31) || (a == 169 && b == 254) || a == 0
    }

    private fun hostOf(url: String): String? = runCatching {
        var s = url.substringAfter("://")
        val cut = s.indexOfFirst { it == '/' || it == ':' || it == '?' || it == '#' }
        if (cut >= 0) s = s.substring(0, cut)
        s.lowercase(Locale.ROOT).ifBlank { null }
    }.getOrNull()

    private fun sha256(file: File): String = runCatching {
        file.inputStream().use { input ->
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(65536)
            var n = input.read(buf)
            while (n > 0) {
                md.update(buf, 0, n)
                n = input.read(buf)
            }
            hex(md.digest())
        }
    }.getOrDefault("")

    private fun sha256(bytes: ByteArray): String =
        hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    companion object {
        private const val MAX_APK_BYTES = 64L * 1024 * 1024
        private const val MAX_STRING_SCAN = 8_000_000

        private val RISKY_PERMISSIONS = mapOf(
            "android.permission.READ_SMS" to 12,
            "android.permission.RECEIVE_SMS" to 10,
            "android.permission.SEND_SMS" to 14,
            "android.permission.READ_CALL_LOG" to 10,
            "android.permission.WRITE_CALL_LOG" to 8,
            "android.permission.CALL_PHONE" to 6,
            "android.permission.READ_CONTACTS" to 8,
            "android.permission.WRITE_CONTACTS" to 6,
            "android.permission.RECORD_AUDIO" to 10,
            "android.permission.CAMERA" to 6,
            "android.permission.ACCESS_FINE_LOCATION" to 6,
            "android.permission.SYSTEM_ALERT_WINDOW" to 12,
            "android.permission.REQUEST_INSTALL_PACKAGES" to 14,
            "android.permission.PACKAGE_USAGE_STATS" to 8,
            "android.permission.READ_PHONE_STATE" to 4,
            "android.permission.READ_PHONE_NUMBERS" to 4,
            "android.permission.PROCESS_OUTGOING_CALLS" to 6,
            "android.permission.RECEIVE_BOOT_COMPLETED" to 3,
            "android.permission.BIND_DEVICE_ADMIN" to 20,
            "android.permission.BIND_ACCESSIBILITY_SERVICE" to 26,
        )

        private val URL_REGEX = Regex("(?i)https?://[a-z0-9._~:/?#\\[\\]@!$&'()*+,;=%-]{4,200}")
        private val IP_REGEX = Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b")
        private val IGNORED_HOSTS = setOf(
            "schemas.android.com", "www.w3.org", "ns.adobe.com", "xmlpull.org",
            "www.apache.org", "apache.org", "opensource.org", "json-schema.org",
        )
    }
}
