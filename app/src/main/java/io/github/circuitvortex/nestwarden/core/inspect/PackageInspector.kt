package io.github.circuitvortex.nestwarden.core.inspect

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.content.pm.ProviderInfo
import android.content.pm.Signature
import android.net.NetworkSecurityPolicy
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.storage.StorageManager
import android.os.storage.StorageStatsManager
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Locale

enum class ComponentKind(val label: String) {
    ACTIVITY("Activity"),
    SERVICE("Service"),
    RECEIVER("Broadcast receiver"),
    PROVIDER("Content provider"),
}

enum class CapabilitySeverity { INFO, ATTENTION, SENSITIVE }

/** A declared component (activity, service, receiver or provider) with the security-relevant flags. */
data class ComponentEntry(
    val name: String,
    val kind: ComponentKind,
    val exported: Boolean,
    val enabled: Boolean,
    val permission: String?,
    val detail: String? = null,
    val isLauncher: Boolean = false,
) {
    val shortName: String get() = name.substringAfter('/', name).substringAfterLast('.')
}

/** One permission the package asks for, with Android's own protection classification. */
data class PermissionEntry(
    val name: String,
    val label: String,
    val group: String?,
    val protection: String,
    val dangerous: Boolean,
    val granted: Boolean,
)

/** A notable capability read from the manifest, not a guess based on the app's name. */
data class CapabilityEntry(
    val key: String,
    val title: String,
    val detail: String,
    val severity: CapabilitySeverity,
    val active: Boolean? = null,
)

/** Everything Android exposes about one installed package without privileged access. */
data class PackageDna(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long,
    val targetSdk: Int,
    val minSdk: Int,
    val isSystem: Boolean,
    val isUpdatedSystem: Boolean,
    val isDebuggable: Boolean,
    val isTestOnly: Boolean,
    val allowBackup: Boolean,
    val hasCode: Boolean,
    val usesCleartextTraffic: Boolean?,
    val installerPackage: String?,
    val initiatingPackage: String?,
    val originatingPackage: String?,
    val firstInstallTime: Long?,
    val lastUpdateTime: Long?,
    val apkBytes: Long?,
    val dataBytes: Long?,
    val cacheBytes: Long?,
    val signerSha256: List<String>,
    val signerSubject: String?,
    val sharedLibraries: List<String>,
    val processName: String?,
    val splitCount: Int,
    val requestedPermissions: List<PermissionEntry>,
    val components: List<ComponentEntry>,
    val capabilities: List<CapabilityEntry>,
    val standbyBucket: String?,
    val batteryExemption: Boolean?,
    val launcherActivity: String?,
    val notes: List<String>,
) {
    val grantedPermissions get() = requestedPermissions.count { it.granted }
    val dangerousPermissions get() = requestedPermissions.filter { it.dangerous }
    val exportedComponents get() = components.filter { it.exported && it.enabled }
    val componentCount get() = components.groupingBy { it.kind }.eachCount()
}

/**
 * Reads a detailed "DNA" page for an installed package through public PackageManager / StorageStatsManager APIs.
 * Nothing here changes the device. Missing values are kept as null or listed in [PackageDna.notes] instead of being
 * invented: OEMs and Android versions expose different amounts of information.
 */
class PackageInspector(private val context: Context) {

    private val pm: PackageManager = context.packageManager

    suspend fun inspect(packageName: String): PackageDna = withContext(Dispatchers.IO) {
        val flags = PackageManager.GET_PERMISSIONS or
            PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_META_DATA
        val info: PackageInfo = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, flags)
        }
        val ai = info.applicationInfo ?: error("Android returned no application info for $packageName")
        val notes = mutableListOf<String>()

        val installSource = installSource(packageName)
        val signer = signerOf(info)
        if (signer.first.isEmpty()) notes += "Android did not expose a signing certificate for this package."
        if (signer.first.size > 1) notes += "This APK is signed by ${signer.first.size} certificates."

        val storage = storageOf(packageName)
        if (storage == null) notes += "Storage usage is unavailable. Grant usage access to let Android report it."
        val apkBytes = apkSize(ai)
        if (apkBytes == null) notes += "The installed APK file size is not readable for this package."

        val requested = permissionsOf(info)
        val launcherComponents = launcherComponents(packageName)
        val components = componentsOf(info, launcherComponents)
        val capabilities = capabilitiesOf(packageName, requested, components)
        val standby = standbyBucket(packageName)
        if (standby == null) notes += "App standby bucket is unavailable without usage access."

        val launcher = components.firstOrNull { it.isLauncher }?.name
        val battery = runCatching {
            context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(packageName)
        }.getOrNull()

        val cleartext = runCatching {
            NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(packageName)
        }.getOrNull()

        val splits = runCatching { ai.splitSourceDirs.orEmpty().size }.getOrDefault(0)

        PackageDna(
            packageName = packageName,
            label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(packageName),
            versionName = info.versionName,
            versionCode = info.longVersionCode,
            targetSdk = ai.targetSdkVersion,
            minSdk = if (Build.VERSION.SDK_INT >= 24) ai.minSdkVersion else 0,
            isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            isUpdatedSystem = (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0,
            isDebuggable = (ai.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
            isTestOnly = (ai.flags and ApplicationInfo.FLAG_TEST_ONLY) != 0,
            allowBackup = (ai.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0,
            hasCode = (ai.flags and ApplicationInfo.FLAG_HAS_CODE) != 0,
            usesCleartextTraffic = cleartext,
            installerPackage = installSource.installer,
            initiatingPackage = installSource.initiator,
            originatingPackage = installSource.originator,
            firstInstallTime = info.firstInstallTime.takeIf { it > 0 },
            lastUpdateTime = info.lastUpdateTime.takeIf { it > 0 },
            apkBytes = apkBytes,
            dataBytes = storage?.first,
            cacheBytes = storage?.second,
            signerSha256 = signer.first,
            signerSubject = signer.second,
            sharedLibraries = ai.sharedLibraryFiles.orEmpty().distinct(),
            processName = ai.processName,
            splitCount = splits,
            requestedPermissions = requested,
            components = components,
            capabilities = capabilities,
            standbyBucket = standby,
            batteryExemption = battery,
            launcherActivity = launcher,
            notes = notes.distinct(),
        )
    }

    private data class InstallSource(val installer: String?, val initiator: String?, val originator: String?)

    @Suppress("DEPRECATION")
    private fun installSource(pkg: String): InstallSource = runCatching {
        if (Build.VERSION.SDK_INT >= 30) {
            val s = pm.getInstallSourceInfo(pkg)
            InstallSource(s.installingPackageName, s.initiatingPackageName, s.originatingPackageName)
        } else {
            InstallSource(pm.getInstallerPackageName(pkg), null, null)
        }
    }.getOrDefault(InstallSource(null, null, null))

    /** Returns (SHA-256 fingerprints, signer subject). */
    private fun signerOf(info: PackageInfo): Pair<List<String>, String?> = runCatching {
        val signing = info.signingInfo ?: return@runCatching emptyList<String>() to null
        val signatures: Array<Signature> =
            if (signing.hasMultipleSigners()) signing.apkContentsSigners
            else signing.signingCertificateHistory
        val hashes = signatures.mapNotNull { signature ->
            runCatching { sha256(certificateBytes(signature)) }.getOrNull()
        }
        val subject = signatures.firstOrNull()?.let { sig ->
            runCatching {
                (CertificateFactory.getInstance("X.509")
                    .generateCertificate(ByteArrayInputStream(certificateBytes(sig))) as X509Certificate)
                    .subjectDN.name
            }.getOrNull()
        }
        hashes to subject
    }.getOrDefault(emptyList<String>() to null)

    private fun certificateBytes(signature: Signature): ByteArray = signature.toByteArray()

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString(":") { "%02X".format(Locale.US, it) }

    @Suppress("DEPRECATION")
    private fun permissionsOf(info: PackageInfo): List<PermissionEntry> {
        val names = info.requestedPermissions ?: return emptyList()
        val flags = info.requestedPermissionsFlags ?: IntArray(names.size)
        return names.mapIndexedNotNull { i, name ->
            if (name.isBlank()) return@mapIndexedNotNull null
            val meta = runCatching { pm.getPermissionInfo(name, 0) }.getOrNull()
            val level = meta?.protectionLevel ?: PermissionInfo.PROTECTION_NORMAL
            val base = level and PermissionInfo.PROTECTION_MASK_BASE
            val dangerous = base == PermissionInfo.PROTECTION_DANGEROUS
            PermissionEntry(
                name = name,
                label = runCatching { meta?.loadLabel(pm)?.toString() }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: name.substringAfterLast('.').replace('_', ' ').lowercase(Locale.getDefault()),
                group = runCatching { meta?.group }.getOrNull(),
                protection = protectionLabel(level),
                dangerous = dangerous,
                granted = (flags.getOrElse(i) { 0 } and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0,
            )
        }
    }

    private fun protectionLabel(level: Int): String {
        val base = level and PermissionInfo.PROTECTION_MASK_BASE
        val name = when (base) {
            PermissionInfo.PROTECTION_DANGEROUS -> "dangerous"
            PermissionInfo.PROTECTION_SIGNATURE -> "signature"
            PermissionInfo.PROTECTION_INTERNAL -> "internal"
            else -> "normal"
        }
        val extras = buildList {
            if (level and PermissionInfo.PROTECTION_FLAG_APPOP != 0) add("appop")
            if (level and PermissionInfo.PROTECTION_FLAG_DEVELOPMENT != 0) add("development")
            if (level and PermissionInfo.PROTECTION_FLAG_PRE23 != 0) add("pre-23")
            if (level and PermissionInfo.PROTECTION_FLAG_PRIVILEGED != 0) add("privileged")
            if (level and PermissionInfo.PROTECTION_FLAG_SYSTEM != 0) add("system")
        }
        return if (extras.isEmpty()) name else "$name, ${extras.joinToString()}"
    }

    @Suppress("DEPRECATION")
    private fun componentsOf(info: PackageInfo, launcherComponents: Set<String>): List<ComponentEntry> {
        val out = ArrayList<ComponentEntry>()
        info.activities.orEmpty().forEach { a ->
            out += ComponentEntry(
                name = a.name, kind = ComponentKind.ACTIVITY, exported = a.exported,
                enabled = a.enabled, permission = a.permission,
                detail = if (a.exported && a.permission == null) "Exported without a permission" else null,
                isLauncher = "${info.packageName}/${a.name}" in launcherComponents,
            )
        }
        info.services.orEmpty().forEach { s ->
            out += ComponentEntry(
                name = s.name, kind = ComponentKind.SERVICE, exported = s.exported,
                enabled = s.enabled, permission = s.permission,
                detail = if (s.exported && s.permission == null) "Exported without a permission" else null,
            )
        }
        info.receivers.orEmpty().forEach { r ->
            out += ComponentEntry(
                name = r.name, kind = ComponentKind.RECEIVER, exported = r.exported,
                enabled = r.enabled, permission = r.permission,
                detail = if (r.exported && r.permission == null) "Exported without a permission" else null,
            )
        }
        info.providers.orEmpty().forEach { p: ProviderInfo ->
            out += ComponentEntry(
                name = p.name, kind = ComponentKind.PROVIDER, exported = p.exported,
                enabled = p.enabled, permission = p.readPermission ?: p.writePermission,
                detail = p.authority,
            )
        }
        return out.sortedWith(compareBy({ it.kind.ordinal }, { it.name }))
    }

    @Suppress("DEPRECATION")
    private fun launcherComponents(pkg: String): Set<String> = runCatching {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        val list = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
        } else {
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        }
        list.mapNotNull { ri -> ri.activityInfo?.let { "${it.packageName}/${it.name}" } }.toSet()
    }.getOrDefault(emptySet())

    private fun capabilitiesOf(
        packageName: String,
        permissions: List<PermissionEntry>,
        components: List<ComponentEntry>,
    ): List<CapabilityEntry> {
        val requested = permissions.map { it.name }.toSet()
        val enabledAccessibility = secureList(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        val activeAdmins = runCatching {
            context.getSystemService(DevicePolicyManager::class.java)?.activeAdmins.orEmpty().map { it.packageName }
        }.getOrDefault(emptyList()).toSet()
        val listeners = secureList("enabled_notification_listeners")
        val defaultIme = runCatching { Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) }
            .getOrNull()?.substringBefore('/')

        val out = mutableListOf<CapabilityEntry>()
        fun hasServicePermission(permission: String) = components.any {
            it.kind == ComponentKind.SERVICE && it.permission == permission
        }
        fun componentActive(permission: String): Boolean? = when (permission) {
            Manifest.permission.BIND_ACCESSIBILITY_SERVICE ->
                components.any { it.kind == ComponentKind.SERVICE && it.permission == permission && "$packageName/${it.name}" in enabledAccessibility }
            Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE ->
                components.any { it.kind == ComponentKind.SERVICE && it.permission == permission && "$packageName/${it.name}" in listeners }
            else -> null
        }

        if (hasServicePermission(Manifest.permission.BIND_ACCESSIBILITY_SERVICE)) {
            out += CapabilityEntry(
                "accessibility", "Accessibility service",
                "Can read screen content and interact with other apps. Only trustworthy accessibility apps should have this.",
                CapabilitySeverity.SENSITIVE, componentActive(Manifest.permission.BIND_ACCESSIBILITY_SERVICE),
            )
        }
        if (components.any { it.kind == ComponentKind.RECEIVER && it.permission == Manifest.permission.BIND_DEVICE_ADMIN }) {
            out += CapabilityEntry(
                "device_admin", "Device administrator",
                "Can lock the screen, wipe data or enforce policies. NestWarden protects active device admins.",
                CapabilitySeverity.SENSITIVE, packageName in activeAdmins,
            )
        }
        if (hasServicePermission(Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE)) {
            out += CapabilityEntry(
                "notification_listener", "Notification access",
                "Can read and dismiss notifications from every app, including message previews.",
                CapabilitySeverity.SENSITIVE, componentActive(Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE),
            )
        }
        if (hasServicePermission(Manifest.permission.BIND_VPN_SERVICE)) {
            out += CapabilityEntry(
                "vpn", "VPN service", "Can route this device's network traffic through its own tunnel.",
                CapabilitySeverity.SENSITIVE, null,
            )
        }
        if (hasServicePermission(Manifest.permission.BIND_INPUT_METHOD)) {
            out += CapabilityEntry(
                "ime", "Keyboard (input method)", "Can see everything you type while it is your active keyboard.",
                CapabilitySeverity.SENSITIVE, defaultIme == packageName,
            )
        }
        if (requested.contains(Manifest.permission.SYSTEM_ALERT_WINDOW)) {
            out += CapabilityEntry(
                "overlay", "Draw over other apps",
                "Can show windows on top of other apps. This is how tapjacking overlays work.",
                CapabilitySeverity.ATTENTION, null,
            )
        }
        if (requested.contains(Manifest.permission.REQUEST_INSTALL_PACKAGES)) {
            out += CapabilityEntry(
                "install_packages", "Install other apps",
                "Can ask Android to install APKs. Sideloading installers use this.",
                CapabilitySeverity.ATTENTION, null,
            )
        }
        if (requested.contains(Manifest.permission.PACKAGE_USAGE_STATS)) {
            out += CapabilityEntry(
                "usage_stats", "App usage access",
                "Can read which apps you open and for how long when the user grants usage access.",
                CapabilitySeverity.ATTENTION, null,
            )
        }
        if (requested.contains("android.permission.MANAGE_EXTERNAL_STORAGE")) {
            out += CapabilityEntry(
                "all_files", "All files access",
                "Can read and modify most files in shared storage.",
                CapabilitySeverity.SENSITIVE, null,
            )
        }
        if (requested.contains(Manifest.permission.READ_SMS) || requested.contains(Manifest.permission.RECEIVE_SMS)) {
            out += CapabilityEntry(
                "sms", "SMS access", "Can read incoming text messages, including one-time codes.",
                CapabilitySeverity.SENSITIVE, null,
            )
        }
        val launcher = components.firstOrNull { it.isLauncher }
        if (launcher != null) {
            out += CapabilityEntry(
                "launcher", "App launcher entry", "Shows an icon in the app drawer and can be opened normally.",
                CapabilitySeverity.INFO, null,
            )
        }
        return out
    }

    private fun secureList(key: String): Set<String> = runCatching {
        Settings.Secure.getString(context.contentResolver, key).orEmpty()
            .split(':').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }.getOrDefault(emptySet())

    /** (data bytes excluding cache, cache bytes) or null when Android does not expose storage stats. */
    private fun storageOf(pkg: String): Pair<Long, Long>? = runCatching {
        val ssm = context.getSystemService(StorageStatsManager::class.java) ?: return@runCatching null
        val stats = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, pkg, Process.myUserHandle())
        (stats.dataBytes - stats.cacheBytes).coerceAtLeast(0) to stats.cacheBytes
    }.getOrNull()

    private fun apkSize(ai: ApplicationInfo): Long? = runCatching {
        val paths = buildList {
            ai.sourceDir?.let(::add)
            ai.splitSourceDirs?.let { addAll(it) }
        }.distinct()
        if (paths.isEmpty()) return@runCatching null
        paths.sumOf { File(it).length() }.takeIf { it > 0 }
    }.getOrNull()

    private fun standbyBucket(pkg: String): String? = runCatching {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return@runCatching null
        val bucket = usm.appStandbyBuckets.firstOrNull { it.packageName == pkg }?.bucket ?: return@runCatching null
        when (bucket) {
            UsageStatsManager.STANDBY_BUCKET_EXEMPTED -> "Exempted (never restricted)"
            UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "Active"
            UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "Working set"
            UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "Frequent"
            UsageStatsManager.STANDBY_BUCKET_RARE -> "Rare"
            UsageStatsManager.STANDBY_BUCKET_RESTRICTED -> "Restricted"
            else -> "Bucket $bucket"
        }
    }.getOrNull()
}
