package com.antest1.kcanotify.activity

import android.app.AppOpsManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.system.Os
import android.system.OsConstants
import android.util.Log
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.antest1.kcanotify.BuildConfig
import com.antest1.kcanotify.KcaConstants
import com.antest1.kcanotify.KcaDBHelper
import com.antest1.kcanotify.KcaUtils
import com.antest1.kcanotify.MainActivity
import com.antest1.kcanotify.MitmSetupWizardActivity
import com.antest1.kcanotify.R
import com.antest1.kcanotify.mitm.MitmAPI
import com.antest1.kcanotify.remote_capture.MitmAddon
import com.antest1.kcanotify.sniffer.KcaHostPrefetch
import com.antest1.kcanotify.sniffer.KcaSnifferLog
import com.antest1.kcanotify.sniffer.SnifferEnv
import com.antest1.kcanotify.sniffer.SnifferNotifier
import com.antest1.kcanotify.sniffer.SnifferMainChip
import com.antest1.kcanotify.sniffer.SnifferReport
import com.antest1.kcanotify.sniffer.SnifferSamples
import com.antest1.kcanotify.sniffer.SnifferSnapshot
import com.antest1.kcanotify.sniffer.SnifferText
import com.antest1.kcanotify.sniffer.SnifferVerdict
import com.antest1.kcanotify.ui.component.KcaComposeActivity
import com.antest1.kcanotify.ui.theme.KcaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Shows whether the game data comes in, what to do when it does not, and the information to send
 * to the developer. Reads the sniffer's state in memory once a second while it is in front.
 */
class SnifferStatusActivity : KcaComposeActivity() {
    private val state = mutableStateOf<SnifferStatusState?>(null)

    // read once per resume: they ask other processes
    private var vpnPermission = true
    private var addonInstalled = false
    private var samsungSleepIntent: Intent? = null
    private var privateDns: String? = null
    private var addonVersion = ""
    private var sending = false

    // the unexpected stop this screen was showing when it was left: acknowledged for the main chip
    // and the notification, it stays here, as its fix sends the user to other apps and back
    private var shownStopTime = 0L

    // debug builds: the sample shown instead of the real state, and the last self-test result
    private var preview: String? = null
    private var debugMessage: String? = null
    private var packetCheck: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shownStopTime = savedInstanceState?.getLong(STATE_SHOWN_STOP) ?: 0L
        val actions = SnifferStatusActions(
            back = { finish() },
            startSniffer = { openMain(MainActivity.ACTION_RESTART_SNIFFER) },
            startService = { openMain(MainActivity.ACTION_RESTART_SERVICE) },
            enableHttps = {
                KcaUtils.setPreferences(this, KcaConstants.PREF_USE_TLS_DECRYPTION, true)
                openMain(MainActivity.ACTION_RESTART_SNIFFER)
            },
            openWizard = { startActivity(Intent(this, MitmSetupWizardActivity::class.java)) },
            openAddon = {
                packageManager.getLaunchIntentForPackage(MitmAPI.PACKAGE_NAME)?.let { startSafely(it) }
            },
            addonBattery = {
                startSafely(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", MitmAPI.PACKAGE_NAME, null)))
            },
            samsungSleep = { samsungSleepIntent?.let { startSafely(it) } },
            retryPrefetch = {
                KcaHostPrefetch.start(this, true)
                refresh()
            },
            clearLogs = {
                KcaSnifferLog.get().clearLogs()
                refresh()
            },
            sendEmail = { checks -> send(checks, email = true) },
            copySummary = { copySummary() },
            share = { checks -> send(checks, email = false) },
            debug = if (BuildConfig.DEBUG) debugActions() else null,
        )
        setContent {
            KcaTheme {
                state.value?.let { SnifferStatusScreen(state = it, actions = actions) }
            }
        }
        // for the first refresh, which comes before onResume
        readEnv()
        lifecycleScope.launch {
            // while visible: also in split screen without the focus, where Android 7-9 pause it
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    refresh()
                    delay(1000)
                }
            }
        }
    }

    override fun onResume() {
        // the user may have changed these in another app
        readEnv()
        super.onResume()
        refresh()
    }

    // VpnService.prepare() is no query: with the consent it takes the VPN from another app.
    // This reads the app op that prepare() checks.
    private fun hasVpnConsent(): Boolean = try {
        // AppOpsManager.OPSTR_ACTIVATE_VPN, which is not in the public API
        val op = "android:activate_vpn"
        val ops = getSystemService(APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(op, Process.myUid(), packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(op, Process.myUid(), packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    } catch (e: RuntimeException) {
        // not known on this device: no failed check without a reason
        true
    }

    // read when the screen comes to the front, not every second
    private fun readEnv() {
        vpnPermission = hasVpnConsent()
        addonInstalled = MitmAddon.isInstalled(this)
        samsungSleepIntent = samsungSleepIntent()
        privateDns = privateDnsMode()
        addonVersion = if (addonInstalled) MitmAddon.getInstalledVersionName(this) else ""
    }

    override fun onStart() {
        super.onStart()
        SnifferNotifier.statusScreenVisible = true
        SnifferNotifier.cancel(this)
    }

    override fun onStop() {
        SnifferNotifier.statusScreenVisible = false
        super.onStop()
        // seen: the main chip and the notification no longer show the unexpected stop
        if (!isChangingConfigurations) {
            shownStopTime = stopToKeep()
            KcaSnifferLog.get().acknowledge()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // before Android 9 this comes before onStop()
        outState.putLong(STATE_SHOWN_STOP, stopToKeep())
    }

    // the unexpected stop on the screen now, or the one kept from before
    private fun stopToKeep(): Long {
        val snapshot = KcaSnifferLog.get().snapshot()
        return if (snapshot.hasUnseenUnexpectedStop()) snapshot.lastStopTime else shownStopTime
    }

    private fun refresh() {
        val real = KcaSnifferLog.get().snapshot()
        if (!real.sessionOpen && real.lastStopUnexpected && real.lastStopTime == shownStopTime) {
            real.acknowledged = false
        }
        val sample = preview?.let { name -> SnifferSamples.all(real.now).firstOrNull { it.name == name } }
        val snapshot = sample?.snapshot ?: real
        val env = sample?.env ?: SnifferEnv.read(this)
        val verdict = SnifferVerdict.of(snapshot, env)
        state.value = SnifferStatusState(
            snapshot = snapshot,
            verdict = verdict,
            env = env,
            vpnPermission = vpnPermission,
            addonInstalled = addonInstalled,
            samsungSleep = samsungSleepIntent != null,
            summary = SnifferReport.summary(snapshot, verdict, env, reportInfo(snapshot.mitmAddonVersion), ::label),
            debug = if (BuildConfig.DEBUG) debugState(real, verdict, sample != null) else null,
        )
    }

    // ---- self-test, debug builds ----

    private fun debugActions() = SnifferDebugActions(
        setPreview = {
            preview = it
            refresh()
        },
        setSkipPrefetch = {
            KcaUtils.setPreferences(this, KcaHostPrefetch.PREF_DEBUG_SKIP, it)
            refresh()
        },
        testEvent = {
            KcaSnifferLog.get().event(KcaSnifferLog.Level.INFO, "self_test", "")
            debugMessage = "self_test: in the records, the log files and the Crashlytics log"
            refresh()
        },
        testNonFatal = {
            repeat(2) { KcaSnifferLog.get().event(KcaSnifferLog.Level.ERROR, "self_test_error", "n=$it") }
            debugMessage = "self_test_error twice: Crashlytics gets one non-fatal"
            refresh()
        },
        testPacket = {
            packetCheck = SnifferSamples.packetCheck()
            refresh()
        },
    )

    private fun debugState(real: SnifferSnapshot, verdict: SnifferVerdict, previewing: Boolean): SnifferDebugState {
        // the checklist counts what happened after the app started, across sessions
        val since = System.currentTimeMillis() - (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime())
        val entries = real.recent.filter { it.time >= since }
        val scenarios = SNIFFER_SCENARIOS.map { (action, specs) ->
            action to specs.map { spec ->
                spec to if (spec == "#reloads") {
                    real.get(KcaSnifferLog.Counter.RELOADS) > 0
                } else {
                    spec.split("|").any { alternative ->
                        val code = alternative.substringBefore(' ')
                        val detail = alternative.substringAfter(' ', "")
                        entries.any { it.code == code && it.detail.contains(detail) }
                    }
                }
            }
        }
        val chip = when (SnifferMainChip.stateOf(verdict)) {
            SnifferMainChip.OK -> getString(R.string.sniffer_chip_ok)
            SnifferMainChip.WAITING -> getString(R.string.sniffer_chip_waiting)
            SnifferMainChip.PROBLEM -> getString(R.string.sniffer_chip_problem)
            SnifferMainChip.SERVICE_OFF -> getString(R.string.sniffer_chip_service_off)
            SnifferMainChip.SERVICE_OFF_PROBLEM -> getString(R.string.sniffer_chip_service_off) + " (red)"
            else -> null
        }
        val notification = if (SnifferNotifier.isNotified(verdict)) {
            getString(R.string.sniffer_noti_title) + " · " + SnifferNotifier.reasonText(this, verdict)
        } else {
            null
        }
        return SnifferDebugState(
            preview = preview,
            samples = SnifferSamples.all(real.now).map { it.name },
            previewChip = if (previewing) chip else null,
            previewNotification = if (previewing) notification else null,
            skipPrefetch = KcaUtils.getBooleanPreferences(this, KcaHostPrefetch.PREF_DEBUG_SKIP),
            filterInput = FILTER_SAMPLE,
            filterLog = KcaSnifferLog.get().sanitize(FILTER_SAMPLE),
            filterCrash = SnifferText.numbersOnly(FILTER_SAMPLE),
            scenarios = scenarios,
            message = debugMessage,
            packetCheck = packetCheck,
        )
    }

    private fun reportInfo(connectedAddonVersion: String?): SnifferReport.Info {
        val info = SnifferReport.Info()
        info.appVersion = BuildConfig.VERSION_NAME
        info.android = Build.VERSION.RELEASE
        info.model = Build.MODEL
        info.privateDns = privateDns
        info.vpnPermission = vpnPermission
        // the version the addon told when it connected, else the installed one
        info.addonVersion = connectedAddonVersion?.takeIf { it.isNotEmpty() } ?: addonVersion
        info.pageSize = PAGE_SIZE
        return info
    }

    private fun label(key: String): String = LABELS[key]?.let { getString(it) } ?: key

    // null when unknown; Android 9 and later
    private fun privateDnsMode(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        val mode = try {
            // unset follows the device default, which some makers set to off
            Settings.Global.getString(contentResolver, "private_dns_mode")
                ?: Settings.Global.getString(contentResolver, "private_dns_default_mode")
        } catch (e: RuntimeException) {
            return null
        }
        return when (mode) {
            null -> null
            "off" -> "off"
            "opportunistic" -> "auto"
            "hostname" -> "on"
            else -> mode
        }
    }

    // ---- sending to the developer ----

    private fun copySummary() {
        val summary = state.value?.summary ?: return
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.sniffer_status_title), summary))
    }

    private fun send(checks: List<String>, email: Boolean) {
        val current = state.value ?: return
        if (sending) return
        sending = true
        lifecycleScope.launch {
            val uri = withContext(Dispatchers.IO) { writeLogFile(current, checks) }
            sending = false
            // left while the file was written: a stopped screen may not start other apps
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@launch
            val intent = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_EMAIL, arrayOf(getString(R.string.developer_email)))
                .putExtra(Intent.EXTRA_SUBJECT, SnifferReport.subject(
                    getString(R.string.sniffer_send_subject), current.verdict, BuildConfig.VERSION_NAME))
                .putExtra(Intent.EXTRA_TEXT, getString(R.string.sniffer_send_body) + "\n\n\n\n" + current.summary)
            if (uri != null) {
                intent.putExtra(Intent.EXTRA_STREAM, uri)
                intent.clipData = ClipData.newRawUri("", uri)
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (email) {
                // mail apps only; the share sheet when there is none
                intent.selector = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
                try {
                    startActivity(intent)
                    return@launch
                } catch (e: ActivityNotFoundException) {
                    intent.selector = null
                }
            }
            startSafely(Intent.createChooser(intent, null))
        }
    }

    // the summary, the checks, the counters, the log and recent sniffer errors, in a folder of its own;
    // null when no folder can be shared
    private fun writeLogFile(current: SnifferStatusState, checks: List<String>): Uri? {
        val errorRows = try {
            val db = KcaDBHelper(applicationContext, null, KcaConstants.KCANOTIFY_DB_VERSION)
            try {
                db.getSnifferErrorRows(ERROR_ROWS)
            } finally {
                db.close()
            }
        } catch (e: RuntimeException) {
            emptyList()
        }
        val text = SnifferReport.logFile(current.summary, checks, current.snapshot,
            KcaSnifferLog.get().readLogLines(), errorRows)
        val external = getExternalFilesDir(null)?.let { File(it, REPORT_DIR) }
        for (dir in listOfNotNull(external, File(cacheDir, REPORT_DIR))) {
            try {
                if (!dir.isDirectory && !dir.mkdirs()) continue
                val file = File(dir, SnifferReport.fileName(System.currentTimeMillis()))
                file.writeText(text)
                SnifferReport.filesToDelete(dir.list()?.toList().orEmpty(), SnifferReport.KEEP_FILES)
                    .forEach { File(dir, it).delete() }
                // fails for a folder the provider did not know when it started: then the next one
                return FileProvider.getUriForFile(this, "$packageName.sniffer.files", file)
            } catch (e: Exception) {
                Log.e("KCA", "sniffer log file: " + e.javaClass.simpleName)
            }
        }
        return null
    }

    private fun openMain(action: String) {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(intent)
    }

    private fun startSafely(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: RuntimeException) {
            // no screen for it on this device
        }
    }

    private companion object {
        const val ERROR_ROWS = 20
        const val STATE_SHOWN_STOP = "shown_stop"
        // a token, a game server host, an address at the end of a sentence and a local one
        const val FILTER_SAMPLE = "GET /kcsapi/api_port/port?api_token=0123abcd&api_verno=1 " +
            "via w05o.kancolle-server.com to 198.51.100.7. from 192.168.0.2:443"
        // also in res/xml/sniffer_file_paths.xml
        const val REPORT_DIR = "sniffer_reports"
        val PAGE_SIZE: Long = try {
            Os.sysconf(OsConstants._SC_PAGESIZE)
        } catch (e: Exception) {
            0L
        }
        val LABELS = mapOf(
            "title" to R.string.sniffer_rep_title,
            "verdict" to R.string.sniffer_rep_verdict,
            "mode" to R.string.sniffer_rep_mode,
            "game" to R.string.sniffer_rep_game,
            "official" to R.string.sniffer_rep_official,
            "other" to R.string.sniffer_rep_other,
            "private_dns" to R.string.sniffer_rep_private_dns,
            "vpn_permission" to R.string.sniffer_rep_vpn_permission,
            "https" to R.string.sniffer_rep_https,
            "service" to R.string.sniffer_rep_service,
            "addon" to R.string.sniffer_rep_addon,
            "connected" to R.string.sniffer_rep_connected,
            "running" to R.string.sniffer_rep_running,
            "page" to R.string.sniffer_rep_page,
            "on_for" to R.string.sniffer_rep_on_for,
            "reloads" to R.string.sniffer_rep_reloads,
            "last_delivery" to R.string.sniffer_rep_last_delivery,
            "none" to R.string.sniffer_rep_none,
            "server" to R.string.sniffer_rep_server,
            "prefetch" to R.string.sniffer_rep_prefetch,
            "requests" to R.string.sniffer_rep_requests,
            "responses" to R.string.sniffer_rep_responses,
            "delivered" to R.string.sniffer_rep_delivered,
            "undelivered" to R.string.sniffer_rep_undelivered,
            "recent" to R.string.sniffer_rep_recent,
            "last_stop" to R.string.sniffer_rep_last_stop,
        )
    }

    // Samsung's list of apps that are never put to sleep; hidden where the screen is not there
    private fun samsungSleepIntent(): Intent? {
        val intent = Intent("com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY")
            .setPackage("com.samsung.android.lool")
            .putExtra("activity_type", 2)
        val found = try {
            packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
        } catch (e: RuntimeException) {
            false
        }
        return if (found) intent else null
    }
}
