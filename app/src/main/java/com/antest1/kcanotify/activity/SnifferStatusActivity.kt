package com.antest1.kcanotify.activity

import android.app.AppOpsManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.PreferenceManager
import com.antest1.kcanotify.KcaConstants
import com.antest1.kcanotify.KcaService
import com.antest1.kcanotify.KcaUtils
import com.antest1.kcanotify.KcaVpnData
import com.antest1.kcanotify.MainActivity
import com.antest1.kcanotify.MitmSetupWizardActivity
import com.antest1.kcanotify.mitm.MitmAPI
import com.antest1.kcanotify.remote_capture.MitmAddon
import com.antest1.kcanotify.sniffer.KcaHostPrefetch
import com.antest1.kcanotify.sniffer.KcaSnifferLog
import com.antest1.kcanotify.sniffer.SnifferVerdict
import com.antest1.kcanotify.ui.component.KcaComposeActivity
import com.antest1.kcanotify.ui.theme.KcaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
    }

    override fun onStop() {
        super.onStop()
        // seen: the main chip and the notification no longer show the unexpected stop
        if (!isChangingConfigurations) KcaSnifferLog.get().acknowledge()
    }

    private fun refresh() {
        val snapshot = KcaSnifferLog.get().snapshot()
        val env = env()
        state.value = SnifferStatusState(
            snapshot = snapshot,
            verdict = SnifferVerdict.of(snapshot, env),
            env = env,
            vpnPermission = vpnPermission,
            addonInstalled = addonInstalled,
            samsungSleep = samsungSleepIntent != null,
        )
    }

    private fun env(): SnifferVerdict.Env {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val env = SnifferVerdict.Env()
        env.officialApp = KcaConstants.KC_PACKAGE_NAME == KcaUtils.getStringPreferences(this, KcaConstants.PREF_KC_PACKAGE)
        // like MainViewModel.getSnifferMode: the official app always uses the sniffer
        val mode = KcaUtils.getStringPreferences(this, KcaConstants.PREF_SNIFFER_MODE)?.toIntOrNull()
        env.passiveMode = !env.officialApp && mode != null && mode != KcaConstants.SNIFFER_ACTIVE
        env.serviceOn = KcaService.getServiceStatus() && prefs.getBoolean(KcaConstants.PREF_SVC_ENABLED, false)
        env.httpsSetting = KcaUtils.getBooleanPreferences(this, KcaConstants.PREF_USE_TLS_DECRYPTION)
        env.knownServers = KcaVpnData.knownServerCount()
        return env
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
