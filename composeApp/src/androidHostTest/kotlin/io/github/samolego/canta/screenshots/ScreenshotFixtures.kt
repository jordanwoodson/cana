package io.github.samolego.canta.screenshots

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Bundle
import android.os.IBinder
import android.os.RemoteException
import io.github.samolego.canta.SHIZUKU_PACKAGE_NAME
import io.github.samolego.canta.data.CantaSettings
import io.github.samolego.canta.data.HistorySerializer
import io.github.samolego.canta.data.PrivacySerializer
import io.github.samolego.canta.data.bloat.BloatListSource
import io.github.samolego.canta.data.proto.NetworkBlock
import io.github.samolego.canta.data.proto.OperationHistory
import io.github.samolego.canta.data.proto.OperationRecord
import io.github.samolego.canta.data.proto.PrivacyDesiredState
import io.github.samolego.canta.data.settingsStore
import io.github.samolego.canta.data.FileAppStorage
import io.github.samolego.canta.ops.CanaServices
import io.github.samolego.canta.testing.testStore
import io.github.samolego.canta.util.HiddenApiAccess
import io.github.samolego.canta.util.TrackerCatalog
import io.github.samolego.canta.util.TrackerScan
import io.github.samolego.canta.util.TrackerScanCache
import io.github.samolego.canta.util.TrackerSignatures
import io.github.samolego.canta.util.apps.ApkSnapshot
import io.github.samolego.canta.util.shizuku.ShizukuPermission
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import moe.shizuku.server.IRemoteProcess
import moe.shizuku.server.IShizukuApplication
import moe.shizuku.server.IShizukuService
import moe.shizuku.server.IShizukuServiceConnection
import org.json.JSONArray
import org.json.JSONObject
import org.robolectric.Shadows.shadowOf
import rikka.shizuku.Shizuku
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/** What Shizuku looks like to Cana in a screenshot. */
enum class ShizukuFixture { MISSING, STOPPED, NOT_AUTHORISED, READY }

/**
 * The fixed device a screenshot is taken on: the same apps, debloat list, history and privacy rules
 * every time, no network, and Shizuku in the state the test asks for. Everything is written before
 * [CanaServices] starts, the way the app finds it on a phone that has used Cana for a while.
 */
object ScreenshotFixtures {
    private const val INSTALLATION_ID = "00000000-0000-4000-8000-00000000ca0a"
    /** A tracker list source the app has cached; the bundled list is an asset of :androidApp only. */
    private const val TRACKER_URL = "https://trackers.invalid/exodus-trackers.json"
    private const val VERSION_CODE = 1_000L

    /** One app on the fixed device. */
    private data class App(
        val packageName: String,
        val label: String,
        val system: Boolean = true,
        val removed: Boolean = false,
        val disabled: Boolean = false,
        /** The APK's size in MB; the fixture writes an empty file of that size. */
        val sizeMb: Int = 12,
        /** The trackers a scan found in it, as Cana caches the result. */
        val trackers: List<String>? = null,
    )

    private val apps = listOf(
        App("com.android.systemui", "System UI", sizeMb = 38, trackers = emptyList()),
        App("com.android.vending", "Google Play Store", sizeMb = 64, trackers = listOf("Google Firebase Analytics")),
        App("com.google.android.gms", "Google Play services", sizeMb = 182, trackers = listOf("Google Ads", "Google Firebase Analytics")),
        App("com.google.android.youtube", "YouTube", sizeMb = 141, trackers = listOf("Google Ads", "Google Firebase Analytics")),
        App("com.google.android.apps.youtube.music", "YouTube Music", sizeMb = 96),
        App("com.google.android.apps.wellbeing", "Digital Wellbeing", disabled = true, sizeMb = 17),
        App("com.android.printspooler", "Print Spooler", sizeMb = 3, trackers = emptyList()),
        App("com.motorola.help", "Moto Help", sizeMb = 21),
        App("com.facebook.appmanager", "Meta App Manager", sizeMb = 9, trackers = listOf("Facebook Analytics", "Facebook Login")),
        App("com.facebook.services", "Meta Services", sizeMb = 4, trackers = listOf("Facebook Analytics")),
        App("com.facebook.system", "Meta App Installer", removed = true, sizeMb = 6),
        App("com.netflix.partner.activation", "Netflix Partner Activation", removed = true, sizeMb = 2),
        App("com.google.ar.core", "Google Play Services for AR", removed = true, sizeMb = 47),
        App("com.google.android.feedback", "Market Feedback Agent", removed = true, sizeMb = 1),
        App("org.mozilla.firefox", "Firefox", system = false, sizeMb = 88),
        App("org.thoughtcrime.securesms", "Signal", system = false, sizeMb = 54),
        App("com.spotify.music", "Spotify", system = false, sizeMb = 72),
    )

    /** The debloat list's entries for those apps, as Cana caches the list it downloads. */
    private val bloatList = mapOf(
        "com.android.systemui" to Triple("aosp", "Unsafe", "Draws the status bar, notifications and the lock screen."),
        "com.android.vending" to Triple("google", "Expert", "The Play Store. Apps it installed stop getting updates without it."),
        "com.google.android.gms" to Triple("google", "Expert", "Google Play services. Many apps need it to sign in, sync and send notifications."),
        "com.google.android.youtube" to Triple("google", "Advanced", "The YouTube app. Videos still play in a browser."),
        "com.google.android.apps.youtube.music" to Triple("google", "Advanced", "The YouTube Music app."),
        "com.google.android.apps.wellbeing" to Triple("google", "Expert", "Screen time, app timers and bedtime mode."),
        "com.android.printspooler" to Triple("aosp", "Expert", "Sends documents to printers."),
        "com.motorola.help" to Triple("oem", "Recommended", "Motorola's help and tips app."),
        "com.facebook.appmanager" to Triple("misc", "Recommended", "Keeps preinstalled Meta apps up to date."),
        "com.facebook.services" to Triple("misc", "Recommended", "Background services for preinstalled Meta apps."),
        "com.facebook.system" to Triple("misc", "Recommended", "Installs Meta apps the carrier or maker chose."),
        "com.netflix.partner.activation" to Triple("misc", "Recommended", "Links a preinstalled Netflix app to the phone maker."),
        "com.google.ar.core" to Triple("google", "Recommended", "Augmented reality for apps that use it."),
        "com.google.android.feedback" to Triple("google", "Recommended", "Sends crash reports for apps installed from the Play Store."),
    )

    /** Monday 2026-11-16, Wednesday 2026-11-18 and Friday 2026-11-20, in the morning or afternoon (UTC). */
    private const val NOV_16 = 1_794_821_400_000L
    private const val NOV_18 = 1_795_021_500_000L
    private const val NOV_20 = 1_795_167_000_000L

    private val history = OperationHistory(
        installationId = INSTALLATION_ID,
        nextSequence = 6,
        records = listOf(
            record(1, "removed-meta", NOV_16, "com.facebook.system", "uninstall", "App removed"),
            record(2, "removed-meta", NOV_16, "com.netflix.partner.activation", "uninstall", "App removed"),
            record(3, "removed-meta", NOV_16, "com.google.ar.core", "uninstall", "App removed"),
            record(4, "disabled-wellbeing", NOV_18, "com.google.android.apps.wellbeing", "disable", "App disabled"),
            record(5, "removed-feedback", NOV_20, "com.google.android.feedback", "uninstall", "App removed"),
            record(6, "removed-feedback", NOV_20, "com.motorola.help", "uninstall", "Moto Help is in use by another profile", success = false),
        ),
    )

    private fun record(
        sequence: Long, batch: String, time: Long, packageName: String, action: String, message: String,
        success: Boolean = true,
    ) = OperationRecord(
        id = "$batch-$sequence", batchId = batch, timestampMs = time + sequence * 1_000, sequenceNumber = sequence,
        packageName = packageName, action = action, completed = true, success = success, changed = success,
        resultMessage = message,
    )

    private val privacy = PrivacyDesiredState(
        installationId = INSTALLATION_ID,
        networkBlocks = listOf(
            NetworkBlock("com.google.android.youtube", appId = 10_104, status = "applied"),
            NetworkBlock("com.spotify.music", appId = 10_117, status = "needs_review",
                statusMessage = "The app was updated; review the rule again"),
        ),
        meteredBlocks = listOf(NetworkBlock("com.google.android.youtube", appId = 10_104, status = "applied")),
    )

    /**
     * Prepares the fixed device for one test. [onboarded] skips the welcome steps, [history] and
     * [privacy] fill those pages, and without a [bloatList] the app list can't load.
     */
    fun install(
        context: Context,
        shizuku: ShizukuFixture,
        onboarded: Boolean = true,
        history: Boolean = true,
        privacy: Boolean = true,
        bloatList: Boolean = true,
    ) {
        resetProcess()
        File(context.noBackupFilesDir, "operational-installation-id").apply { parentFile?.mkdirs() }.writeText(INSTALLATION_ID)
        val datastore = File(context.filesDir, "datastore")
        runBlocking {
            val settings = CantaSettings(settingsStore(FileAppStorage(File(datastore, "app_settings.pb"))))
            settings.setAutoUpdateBloatList(false)
            settings.setDisableRiskDialog(onboarded)
            settings.setTrackerListUrl(TRACKER_URL)
            if (history) testStore(HistorySerializer) { File(datastore, "operation_history.pb") }
                .updateData { this@ScreenshotFixtures.history }
            if (privacy) testStore(PrivacySerializer) { File(datastore, "privacy_desired.pb") }
                .updateData { this@ScreenshotFixtures.privacy }
        }
        if (bloatList) writeBloatList(context)
        installApps(context, shizuku == ShizukuFixture.STOPPED)
        writeTrackerScans(context)
        // No network: the debloat and tracker lists stay as cached.
        shadowOf(context.getSystemService(ConnectivityManager::class.java)).apply {
            setActiveNetworkInfo(null)
            setDefaultNetworkActive(false)
        }
        when (shizuku) {
            ShizukuFixture.NOT_AUTHORISED -> Shizuku.onBinderReceived(FakeShizukuService(granted = false), SHIZUKU_PACKAGE_NAME)
            ShizukuFixture.READY -> Shizuku.onBinderReceived(FakeShizukuService(granted = true), SHIZUKU_PACKAGE_NAME)
            else -> Unit
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        ShizukuPermission.refresh()
        CanaServices.initialize(context)
    }

    private fun writeBloatList(context: Context) {
        val json = JSONObject()
        for ((name, entry) in bloatList) {
            val (list, removal, description) = entry
            json.put(name, JSONObject().put("list", list).put("removal", removal).put("description", description)
                .put("dependencies", JSONArray()).put("neededBy", JSONArray()).put("labels", JSONArray()))
        }
        cacheFile(context, "uad-", BloatListSource.effectiveUrl("")).writeText(json.toString())
    }

    private fun cacheFile(context: Context, prefix: String, url: String) = File(context.filesDir,
        prefix + MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) } + ".json")

    /** The APK files the apps' sizes and scan results are read from: empty files of a fixed size and time. */
    private fun apk(context: Context, app: App): File =
        File(context.filesDir, "fixture-apks/${app.packageName}.apk").apply {
            if (!isFile) {
                parentFile?.mkdirs()
                RandomAccessFile(this, "rw").use { it.setLength(app.sizeMb * 1_000_000L) }
                setLastModified(NOV_16)
            }
        }

    /** The tracker list (a copy of the one :androidApp bundles) and the scans Cana saved with it. */
    private fun writeTrackerScans(context: Context) {
        val list = File("../androidApp/src/main/assets/exodus-trackers.json").readText()
        cacheFile(context, "trackers-", TRACKER_URL).writeText(list)
        val key = TrackerScanCache.signatureKey(TrackerCatalog(TrackerSignatures.parse(JSONObject(list)), TRACKER_URL))
        val scans = apps.filter { !it.removed && it.trackers != null }.associate { app ->
            val identity = checkNotNull(ApkSnapshot.read(apk(context, app).path, emptyList())).identity
            app.packageName to TrackerScan(app.packageName, VERSION_CODE, app.trackers!!, classCount = app.sizeMb * 140,
                apkCount = 1, scannedAt = NOV_20, apkIdentity = identity)
        }
        File(context.filesDir, "tracker-scans.json").writeText(TrackerScanCache.serialize(key, scans))
    }

    private fun installApps(context: Context, shizukuInstalled: Boolean) {
        val packages = shadowOf(context.packageManager)
        FixturePackageManager.removed = apps.filter { it.removed }.mapTo(HashSet()) { it.packageName }
        val all = apps + if (shizukuInstalled) listOf(App(SHIZUKU_PACKAGE_NAME, "Shizuku", system = false)) else emptyList()
        all.forEachIndexed { index, app ->
            packages.installPackage(PackageInfo().apply {
                packageName = app.packageName
                versionName = "1.0"
                longVersionCode = VERSION_CODE
                firstInstallTime = NOV_16
                applicationInfo = ApplicationInfo().apply {
                    packageName = app.packageName
                    // A removed system app keeps its APK in the system image, as on a phone.
                    sourceDir = apk(context, app).path
                    nonLocalizedLabel = app.label
                    uid = 10_100 + index
                    // A removed app stays known to Android, without FLAG_INSTALLED: see FixturePackageManager.
                    flags = ApplicationInfo.FLAG_INSTALLED or (if (app.system) ApplicationInfo.FLAG_SYSTEM else 0)
                    enabled = !app.disabled
                }
            })
            if (app.disabled) context.packageManager.setApplicationEnabledSetting(
                app.packageName, PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER, 0)
        }
    }

    /** Robolectric keeps static state between the tests of a class; start each one from a fresh process. */
    private fun resetProcess() {
        val field = CanaServices::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (field.get(null) as CanaServices?)?.scope?.cancel()
        field.set(null, null)
        Shizuku::class.java.apply {
            for ((name, value) in listOf("binder" to null, "service" to null, "permissionGranted" to false,
                "shouldShowRequestPermissionRationale" to false, "preV11" to false, "binderReady" to false)) {
                getDeclaredField(name).apply { isAccessible = true }.set(null, value)
            }
        }
        ShizukuPermission.refresh()
        // HiddenApiBypass only runs on ART. On the JVM Android's hidden APIs are open already.
        HiddenApiAccess::class.java.getDeclaredField("initializer").apply { isAccessible = true }.get(HiddenApiAccess).let {
            it.javaClass.getDeclaredField("ready").apply { isAccessible = true }.set(it, true)
        }
    }
}

/**
 * A running Shizuku server that answers only what Cana asks when it connects. It runs no commands,
 * so screens that would read live state from it show what they show when that fails.
 */
private class FakeShizukuService(private val granted: Boolean) : IShizukuService.Stub() {
    override fun getVersion() = 13
    override fun getUid() = 2000
    override fun checkPermission(permission: String?) = PackageManager.PERMISSION_DENIED
    override fun newProcess(cmd: Array<out String>?, env: Array<out String>?, dir: String?): IRemoteProcess =
        throw RemoteException("No commands in screenshots")
    override fun getSELinuxContext() = "u:r:shell:s0"
    override fun getSystemProperty(name: String?, defaultValue: String?) = defaultValue
    override fun setSystemProperty(name: String?, value: String?) = Unit
    override fun addUserService(conn: IShizukuServiceConnection?, args: Bundle?) = -1
    override fun removeUserService(conn: IShizukuServiceConnection?, args: Bundle?) = -1
    override fun requestPermission(requestCode: Int) = Unit
    override fun checkSelfPermission() = granted
    override fun shouldShowRequestPermissionRationale() = false
    override fun attachApplication(application: IShizukuApplication, args: Bundle?) {
        application.bindApplication(Bundle().apply {
            putInt("shizuku:attach-reply-uid", 2000)
            putInt("shizuku:attach-reply-version", 13)
            putInt("shizuku:attach-reply-patch-version", 0)
            putString("shizuku:attach-reply-secontext", "u:r:shell:s0")
            putBoolean("shizuku:attach-reply-permission-granted", granted)
            putBoolean("shizuku:attach-reply-should-show-request-permission-rationale", false)
        })
    }
    override fun exit() = Unit
    override fun attachUserService(binder: IBinder?, options: Bundle?) = Unit
    override fun dispatchPackageChanged(intent: Intent?) = Unit
    override fun isHidden(uid: Int) = false
    override fun dispatchPermissionConfirmationResult(requestUid: Int, requestPid: Int, requestCode: Int, data: Bundle?) = Unit
    override fun getFlagsForUid(uid: Int, mask: Int) = 0
    override fun updateFlagsForUid(uid: Int, mask: Int, value: Int) = Unit
}
