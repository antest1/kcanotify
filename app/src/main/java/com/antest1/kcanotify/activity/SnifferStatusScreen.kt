package com.antest1.kcanotify.activity

import android.os.Build
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antest1.kcanotify.R
import com.antest1.kcanotify.sniffer.KcaSnifferLog
import com.antest1.kcanotify.sniffer.KcaSnifferLog.Counter
import com.antest1.kcanotify.sniffer.KcaSnifferLog.MitmStage
import com.antest1.kcanotify.sniffer.SnifferSnapshot
import com.antest1.kcanotify.sniffer.SnifferVerdict
import com.antest1.kcanotify.ui.component.KcaChip
import com.antest1.kcanotify.ui.component.KcaMainButton
import com.antest1.kcanotify.ui.component.KcaScreen
import com.antest1.kcanotify.ui.component.KcaTonalButton
import com.antest1.kcanotify.ui.theme.KcaColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SnifferStatusState(
    val snapshot: SnifferSnapshot,
    val verdict: SnifferVerdict,
    val env: SnifferVerdict.Env,
    val vpnPermission: Boolean,
    val addonInstalled: Boolean,
    val samsungSleep: Boolean,
    /** The text for inquiries, also on the screen for screenshots. */
    val summary: String,
    /** Debug builds only. */
    val debug: SnifferDebugState? = null,
)

class SnifferStatusActions(
    val back: () -> Unit,
    val startSniffer: () -> Unit,
    val startService: () -> Unit,
    val enableHttps: () -> Unit,
    val openWizard: () -> Unit,
    val openAddon: () -> Unit,
    val addonBattery: () -> Unit,
    val samsungSleep: () -> Unit,
    val retryPrefetch: () -> Unit,
    val clearLogs: () -> Unit,
    // the check lines go into the log file
    val sendEmail: (checks: List<String>) -> Unit,
    val copySummary: () -> Unit,
    val share: (checks: List<String>) -> Unit,
    /** Debug builds only. */
    val debug: SnifferDebugActions? = null,
)

private val ToneOkBack = Color(0xFFE3F5EA)
private val ToneProblemBack = Color(0xFFFDE5E7)
private val ToneNeutralBack = Color(0xFFF0F0F0)
// many HTTPS errors in a session point at the setup
private const val MANY_MITM_ERRORS = 5

@Composable
fun SnifferStatusScreen(state: SnifferStatusState, actions: SnifferStatusActions) {
    var menuOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val retryMessage = stringResource(R.string.sniffer_retry_started)
    val copiedMessage = stringResource(R.string.sniffer_send_copied)
    val withSnackbar = SnifferStatusActions(
        back = actions.back,
        startSniffer = actions.startSniffer,
        startService = actions.startService,
        enableHttps = actions.enableHttps,
        openWizard = actions.openWizard,
        openAddon = actions.openAddon,
        addonBattery = actions.addonBattery,
        samsungSleep = actions.samsungSleep,
        retryPrefetch = {
            actions.retryPrefetch()
            scope.launch { snackbar.showSnackbar(retryMessage) }
        },
        clearLogs = actions.clearLogs,
        sendEmail = actions.sendEmail,
        copySummary = {
            actions.copySummary()
            // Android 13 and later show their own notice for a copy
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
                scope.launch { snackbar.showSnackbar(copiedMessage) }
            }
        },
        share = actions.share,
        debug = actions.debug,
    )

    KcaScreen(
        title = stringResource(R.string.sniffer_status_title),
        onBackClick = actions.back,
        actions = {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = null)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.sniffer_menu_clear)) },
                        onClick = {
                            menuOpen = false
                            confirmClear = true
                        },
                    )
                }
            }
        },
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                VerdictBanner(state)
                FixSection(state, withSnackbar)
                ChecksSection(state)
                ContactSection(state, withSnackbar)
                DetailsSection(state)
                if (state.debug != null && actions.debug != null) SnifferDebugSection(state.debug, actions.debug)
            }
            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            text = { Text(stringResource(R.string.sniffer_clear_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    actions.clearLogs()
                }) { Text(stringResource(R.string.dialog_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.dialog_cancel)) }
            },
        )
    }
}

// ---- result ----

@Composable
private fun VerdictBanner(state: SnifferStatusState) {
    val v = state.verdict
    val (back, icon, tint) = when (v.tone) {
        SnifferVerdict.Tone.OK -> Triple(ToneOkBack, Icons.Filled.CheckCircle, KcaColors.Ok)
        SnifferVerdict.Tone.PROBLEM -> Triple(ToneProblemBack, Icons.Filled.Warning, KcaColors.Danger)
        else -> Triple(ToneNeutralBack, Icons.Filled.Info, KcaColors.Grey)
    }
    val (title, desc) = verdictText(state)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(back, RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = KcaColors.DarkGray)
            if (desc != null) Text(desc, fontSize = 14.sp, color = KcaColors.DarkGray)
            Text(v.fullCode(), fontSize = 11.sp, color = KcaColors.Grey, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun verdictText(state: SnifferStatusState): Pair<String, String?> {
    val s = state.snapshot
    val v = state.verdict
    val https = stringResource(R.string.tls_decryption)
    return when (v.code) {
        SnifferVerdict.PASSIVE -> stringResource(R.string.sniffer_v_passive) to null
        SnifferVerdict.REVOKED -> stringResource(R.string.sniffer_v_revoked) to null
        SnifferVerdict.MITM_SETUP -> stringResource(R.string.sniffer_v_mitm_setup, https) to null
        SnifferVerdict.MITM_STOPPED -> stringResource(R.string.sniffer_v_mitm_stopped) to stringResource(
            if (v.stage == MitmStage.BIND.key) R.string.sniffer_v_mitm_stopped_bind_desc
            else R.string.sniffer_v_mitm_stopped_desc
        )
        SnifferVerdict.STOPPED_ERROR -> stringResource(R.string.sniffer_v_stopped_error) to null
        SnifferVerdict.OFF -> stringResource(R.string.sniffer_v_off) to s.lastStopCause?.let {
            stringResource(R.string.sniffer_v_off_last, causeText(it), KcaSnifferLog.formatClock(s.lastStopTime))
        }
        SnifferVerdict.SVC_OFF -> stringResource(R.string.sniffer_v_svc_off, stringResource(R.string.app_name)) to null
        SnifferVerdict.NEEDS_RESTART -> stringResource(R.string.sniffer_v_needs_restart) to null
        SnifferVerdict.NEEDS_HTTPS -> stringResource(R.string.sniffer_v_needs_https, https) to null
        SnifferVerdict.PREFETCH_FAILED -> stringResource(R.string.sniffer_v_prefetch_failed) to null
        SnifferVerdict.NO_SERVER -> if (v.appTrafficOnly) {
            stringResource(R.string.sniffer_v_no_server_app) to stringResource(R.string.sniffer_v_no_server_app_desc)
        } else {
            stringResource(R.string.sniffer_v_no_server) to null
        }
        SnifferVerdict.NO_DATA -> stringResource(
            R.string.sniffer_v_no_data, KcaSnifferLog.formatDuration(s.now - s.problemSince)
        ) to null
        SnifferVerdict.OK -> stringResource(R.string.sniffer_v_ok, KcaSnifferLog.formatClock(s.lastDispatched)) to null
        SnifferVerdict.WAITING -> stringResource(R.string.sniffer_v_waiting) to null
        else -> stringResource(R.string.sniffer_v_idle) to if (s.lastDispatched != 0L) {
            stringResource(R.string.sniffer_v_idle_last, relativeTime(s.lastDispatched, s.now))
        } else {
            stringResource(R.string.sniffer_v_idle_none)
        }
    }
}

@Composable
private fun causeText(cause: String): String = stringResource(
    when (cause) {
        KcaSnifferLog.CAUSE_USER_TOGGLE -> R.string.sniffer_cause_user_toggle
        KcaSnifferLog.CAUSE_AUTOMATION -> R.string.sniffer_cause_automation
        KcaSnifferLog.CAUSE_PASSIVE_MODE -> R.string.sniffer_cause_passive
        KcaSnifferLog.CAUSE_SESSION_LOST -> R.string.sniffer_cause_session_lost
        "vpn_revoked" -> R.string.sniffer_cause_revoked
        "mitm_eof", "mitm_disconnected", "mitm_start_timeout" -> R.string.sniffer_cause_mitm_stopped
        "mitm_ca_missing", "mitm_bind_failed" -> R.string.sniffer_cause_mitm_setup
        else -> R.string.sniffer_cause_error
    }
)

private fun relativeTime(time: Long, now: Long): String =
    DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()

// ---- how to fix ----

private class Fix(val text: String?, val buttons: List<Pair<String, () -> Unit>>)

@Composable
private fun fixFor(state: SnifferStatusState, a: SnifferStatusActions): Fix? {
    val v = state.verdict
    val s = state.snapshot
    val restart = stringResource(R.string.sniffer_btn_restart) to a.startSniffer
    val service = stringResource(R.string.sniffer_btn_service) to a.startService
    val wizardName = stringResource(R.string.mitm_setup_wizard)
    val wizard = wizardName to a.openWizard
    val retry = stringResource(R.string.sniffer_btn_retry) to a.retryPrefetch
    val battery = buildList {
        add(stringResource(R.string.sniffer_btn_addon_battery) to a.addonBattery)
        if (state.samsungSleep) add(stringResource(R.string.sniffer_btn_samsung_sleep) to a.samsungSleep)
    }
    return when (v.code) {
        SnifferVerdict.PASSIVE -> if (state.env.serviceOn) null else Fix(null, listOf(service))
        SnifferVerdict.REVOKED -> Fix(stringResource(R.string.sniffer_fix_revoked), listOf(restart))
        SnifferVerdict.MITM_SETUP -> Fix(stringResource(R.string.sniffer_fix_mitm_setup, wizardName), listOf(wizard))
        SnifferVerdict.MITM_STOPPED -> if (v.stage == MitmStage.BIND.key) {
            val open = if (state.addonInstalled) listOf(stringResource(R.string.sniffer_btn_open_addon) to a.openAddon) else emptyList()
            Fix(null, open + restart + battery)
        } else {
            Fix(stringResource(R.string.sniffer_fix_mitm_stopped), listOf(restart) + battery)
        }
        SnifferVerdict.STOPPED_ERROR -> Fix(stringResource(R.string.sniffer_fix_stopped_error), listOf(restart))
        SnifferVerdict.OFF -> Fix(null, listOf(stringResource(R.string.sniffer_btn_start) to a.startSniffer))
        SnifferVerdict.SVC_OFF -> Fix(stringResource(R.string.sniffer_fix_svc_off), listOf(service))
        SnifferVerdict.NEEDS_RESTART -> Fix(null, listOf(restart))
        SnifferVerdict.NEEDS_HTTPS -> Fix(null, listOf(stringResource(R.string.sniffer_btn_https) to a.enableHttps))
        SnifferVerdict.PREFETCH_FAILED -> Fix(null, listOf(retry))
        SnifferVerdict.NO_SERVER -> if (v.appTrafficOnly) Fix(null, listOf(retry)) else null
        SnifferVerdict.NO_DATA -> if (mitmErrors(s) >= MANY_MITM_ERRORS) {
            Fix(stringResource(R.string.sniffer_fix_no_data_mitm, wizardName), listOf(wizard))
        } else {
            Fix(stringResource(R.string.sniffer_fix_no_data), emptyList())
        }
        else -> null
    }
}

private fun mitmErrors(s: SnifferSnapshot): Long =
    s.get(Counter.MITM_TLS_ERRORS) + s.get(Counter.MITM_HTTP_ERRORS) + s.get(Counter.MITM_TCP_ERRORS)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FixSection(state: SnifferStatusState, actions: SnifferStatusActions) {
    val fix = fixFor(state, actions) ?: return
    Section(stringResource(R.string.sniffer_fix_title)) {
        if (fix.text != null) Text(fix.text, fontSize = 14.sp, color = KcaColors.DarkGray)
        if (fix.buttons.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fix.buttons.forEachIndexed { i, (label, onClick) ->
                    if (i == 0) KcaMainButton(text = label, onClick = onClick)
                    else KcaTonalButton(text = label, onClick = onClick)
                }
            }
        }
    }
}

// ---- checks ----

private class Check(val ok: Boolean?, val text: String)

/**
 * A line of the checklist made of related checks: the first failing one, else the first that is
 * not known yet, else [allOk] (by default the last one). The report file lists every part.
 */
private class CheckGroup(val parts: List<Check>, private val allOk: Check? = null) {
    val shown: Check
        get() = parts.firstOrNull { it.ok == false } ?: parts.firstOrNull { it.ok == null } ?: allOk ?: parts.last()
}

@Composable
private fun checksFor(state: SnifferStatusState): List<CheckGroup> {
    val s = state.snapshot
    val env = state.env
    val appName = stringResource(R.string.app_name)
    val service = CheckGroup(listOf(Check(env.serviceOn, stringResource(R.string.sniffer_check_service, appName))))
    if (env.passiveMode) {
        val last = if (s.lastPassiveTime == 0L) "-" else KcaSnifferLog.formatClock(s.lastPassiveTime)
        return listOf(service, CheckGroup(listOf(
            Check(null, stringResource(R.string.sniffer_check_passive, s.get(Counter.PASSIVE_RECEIVED).toInt(), last)))))
    }
    val groups = mutableListOf<CheckGroup>()
    groups += CheckGroup(listOf(
        Check(state.vpnPermission, stringResource(R.string.sniffer_check_vpn_permission)),
        Check(
            s.sessionOpen,
            if (s.sessionOpen) stringResource(R.string.sniffer_check_on_for, KcaSnifferLog.formatDuration(s.now - s.sessionStart))
            else stringResource(R.string.sniffer_check_on),
        ),
    ))
    groups += service

    // HTTPS capture: the setting, the addon and its certificate, and the running addon
    val https = mutableListOf<Check>()
    // a setting: a problem only for the official app, which needs it
    https += Check(if (env.httpsSetting) true else if (env.officialApp) false else null,
        stringResource(R.string.sniffer_check_https, stringResource(R.string.tls_decryption)))
    if (env.httpsSetting) {
        https += Check(state.addonInstalled, stringResource(R.string.sniffer_check_addon))
        https += when (s.caState) {
            KcaSnifferLog.CA_INSTALLED -> Check(true, stringResource(R.string.sniffer_check_ca))
            KcaSnifferLog.CA_MISSING -> Check(false, stringResource(R.string.sniffer_check_ca))
            KcaSnifferLog.CA_SKIPPED -> Check(null, stringResource(R.string.sniffer_check_ca_skipped))
            else -> Check(null, stringResource(R.string.sniffer_check_ca_unknown))
        }
    }
    val mitmRunning = s.sessionOpen && KcaSnifferLog.MODE_MITM == s.mode
    if (mitmRunning) {
        https += Check(s.mitmStage.ordinal >= MitmStage.CONNECTED.ordinal, stringResource(R.string.sniffer_check_addon_connected))
        https += Check(s.mitmStage == MitmStage.RUNNING, stringResource(R.string.sniffer_check_proxy))
    }
    groups += CheckGroup(https, if (env.httpsSetting) Check(true, stringResource(R.string.sniffer_check_https_ready)) else null)

    if (s.sessionOpen) {
        // the game traffic, and before it comes the server addresses it may need
        val traffic = Check(s.kcServerSeenTime != 0L, stringResource(R.string.sniffer_check_game_traffic))
        groups += if (traffic.ok == false && mitmRunning && s.prefetchHostsOk >= 0) {
            CheckGroup(listOf(
                Check(s.prefetchHostsOk > 0 || env.knownServers > 0,
                    stringResource(R.string.sniffer_check_servers, s.prefetchHostsOk, s.prefetchHostsTotal)),
                traffic,
            ))
        } else {
            CheckGroup(listOf(traffic))
        }
        groups += CheckGroup(listOf(if (s.lastDispatched != 0L) {
            Check(true, stringResource(R.string.sniffer_check_game_data,
                s.get(Counter.DISPATCHED).toInt(), KcaSnifferLog.formatClock(s.lastDispatched)))
        } else {
            Check(false, stringResource(R.string.sniffer_check_game_data_none))
        }))
    }
    return groups
}

@Composable
private fun ChecksSection(state: SnifferStatusState) {
    Section(stringResource(R.string.sniffer_checks_title)) {
        checksFor(state).map { it.shown }.forEach { check ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (icon, tint) = when (check.ok) {
                    true -> Icons.Filled.CheckCircle to KcaColors.Ok
                    false -> Icons.Filled.Close to KcaColors.Danger
                    null -> Icons.Filled.Info to KcaColors.Grey
                }
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(check.text, fontSize = 14.sp, color = KcaColors.DarkGray)
            }
        }
    }
}

// ---- for inquiries ----

private fun checkLine(check: Check): String = when (check.ok) {
    true -> "O "
    false -> "X "
    null -> "- "
} + check.text

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContactSection(state: SnifferStatusState, actions: SnifferStatusActions) {
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    // every part, not only the shown line
    val checks = checksFor(state).flatMap { it.parts }.map(::checkLine)
    Section(stringResource(R.string.sniffer_contact_title)) {
        Text(stringResource(R.string.sniffer_contact_guide), fontSize = 14.sp, color = KcaColors.DarkGray)
        Text(
            state.summary,
            fontSize = 12.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace, color = KcaColors.DarkGray,
            modifier = Modifier
                .fillMaxWidth()
                .background(ToneNeutralBack, RoundedCornerShape(8.dp))
                .padding(12.dp),
        )
        KcaMainButton(text = stringResource(R.string.sniffer_send), onClick = { sheetOpen = true })
        Text(stringResource(R.string.sniffer_send_privacy), fontSize = 12.sp, color = KcaColors.Grey)
    }
    if (!sheetOpen) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // one action per opened sheet: the items can still be tapped while it slides away
    var acted by remember { mutableStateOf(false) }
    // the sheet is a window of its own: act after it is gone, so a snackbar shows on the screen
    val closeThen: (() -> Unit) -> Unit = { then ->
        if (!acted) {
            acted = true
            scope.launch { sheetState.hide() }.invokeOnCompletion {
                sheetOpen = false
                then()
            }
        }
    }
    ModalBottomSheet(onDismissRequest = { sheetOpen = false }, sheetState = sheetState) {
        Column(modifier = Modifier.padding(bottom = 24.dp)) {
            SheetItem(rememberVectorPainter(Icons.Filled.Email),
                stringResource(R.string.sniffer_send_email), stringResource(R.string.sniffer_send_email_desc)) {
                closeThen { actions.sendEmail(checks) }
            }
            SheetItem(painterResource(R.drawable.ic_sniffer_copy),
                stringResource(R.string.sniffer_send_copy), stringResource(R.string.sniffer_send_copy_desc)) {
                closeThen { actions.copySummary() }
            }
            SheetItem(rememberVectorPainter(Icons.Filled.Share),
                stringResource(R.string.sniffer_send_share), stringResource(R.string.sniffer_send_share_desc)) {
                closeThen { actions.share(checks) }
            }
            Text(
                stringResource(R.string.sniffer_send_screenshot) + "\n" + stringResource(R.string.sniffer_send_privacy),
                fontSize = 12.sp, color = KcaColors.Grey,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp),
            )
        }
    }
}

@Composable
private fun SheetItem(icon: Painter, title: String, desc: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = KcaColors.DarkGray, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, fontSize = 15.sp, color = KcaColors.DarkGray)
            Text(desc, fontSize = 12.sp, color = KcaColors.Grey)
        }
    }
}

// ---- details ----

@Composable
private fun DetailsSection(state: SnifferStatusState) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(if (open) R.string.sniffer_details_hide else R.string.sniffer_details_show),
                fontSize = 15.sp, fontWeight = FontWeight.Bold, color = KcaColors.DarkGray,
                modifier = Modifier.weight(1f),
            )
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
        }
        if (open) {
            FlowSection(state.snapshot)
            RecentSection(state.snapshot)
        }
    }
}

@Composable
private fun FlowSection(s: SnifferSnapshot) {
    val undelivered = s.get(Counter.DROPPED_NO_HANDLER) + s.get(Counter.DROPPED_SVC_GONE) + s.get(Counter.DROPPED_SVC_OFF)
    val discarded = s.get(Counter.RES_NOT_TEXT) + s.get(Counter.GZIP_FAILED) + s.get(Counter.RES_UNMATCHED) +
            s.get(Counter.PARSE_EXCEPTION) + s.get(Counter.RES_EMPTY)
    Section(stringResource(R.string.sniffer_flow_title)) {
        FlowLine(stringResource(R.string.sniffer_flow_server), "conn_matched / dns / prefetch",
            "${s.get(Counter.CONN_MATCHED)} / ${s.get(Counter.DNS_REGISTERED)} / ${s.get(Counter.PREFETCH_REGISTERED)}")
        FlowLine(stringResource(R.string.sniffer_flow_requests), "req_total / req_api",
            "${s.get(Counter.REQ_TOTAL)} / ${s.get(Counter.REQ_API)}")
        FlowLine(stringResource(R.string.sniffer_flow_responses), "res_total", "${s.get(Counter.RES_TOTAL)}")
        FlowLine(stringResource(R.string.sniffer_flow_delivered), "dispatched", "${s.get(Counter.DISPATCHED)}")
        FlowLine(stringResource(R.string.sniffer_flow_undelivered), "dropped_*", "$undelivered")
        FlowLine(stringResource(R.string.sniffer_flow_discarded), "not_text, gzip, unmatched, parse, empty", "$discarded")
        if (KcaSnifferLog.MODE_MITM == s.mode || mitmErrors(s) > 0) {
            FlowLine(stringResource(R.string.sniffer_flow_addon_errors), "tls / http / tcp",
                "${s.get(Counter.MITM_TLS_ERRORS)} / ${s.get(Counter.MITM_HTTP_ERRORS)} / ${s.get(Counter.MITM_TCP_ERRORS)}")
        }
        Text(countersText(s), fontSize = 11.sp, color = KcaColors.Grey, fontFamily = FontFamily.Monospace)
    }
}

private fun countersText(s: SnifferSnapshot): String =
    Counter.values().filter { s.get(it) != 0L }.joinToString(",") { "${it.key}:${s.get(it)}" }.ifEmpty { "-" }

@Composable
private fun FlowLine(label: String, code: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontSize = 14.sp, color = KcaColors.DarkGray)
            Text(code, fontSize = 11.sp, color = KcaColors.Grey, fontFamily = FontFamily.Monospace)
        }
        Text(value, fontSize = 14.sp, fontFamily = FontFamily.Monospace, color = KcaColors.DarkGray)
    }
}

@Composable
private fun RecentSection(s: SnifferSnapshot) {
    var sessionOnly by rememberSaveable { mutableStateOf(true) }
    val expanded = remember { mutableStateListOf<Long>() }
    val entries = if (sessionOnly) s.recent.filter { it.session == s.sessionId } else s.recent
    Section(stringResource(R.string.sniffer_recent_title)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KcaChip(
                text = stringResource(R.string.sniffer_recent_session),
                onClick = { sessionOnly = true },
                containerColor = if (sessionOnly) KcaColors.MainBtn else KcaColors.Btn,
                contentColor = if (sessionOnly) KcaColors.BtnTextAccent else KcaColors.BtnText,
                textSize = 13.sp,
            )
            KcaChip(
                text = stringResource(R.string.sniffer_recent_all),
                onClick = { sessionOnly = false },
                containerColor = if (!sessionOnly) KcaColors.MainBtn else KcaColors.Btn,
                contentColor = if (!sessionOnly) KcaColors.BtnTextAccent else KcaColors.BtnText,
                textSize = 13.sp,
            )
        }
        if (entries.isEmpty()) {
            Text(stringResource(R.string.sniffer_recent_empty), fontSize = 14.sp, color = KcaColors.Grey)
        }
        val timeFormat = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.US) }
        entries.forEach { e ->
            val key = e.time * 31 + e.code.hashCode()
            val isOpen = key in expanded
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { if (isOpen) expanded.remove(key) else expanded.add(key) }
                    .padding(vertical = 4.dp),
            ) {
                val color = when (e.level) {
                    KcaSnifferLog.Level.ERROR -> KcaColors.Danger
                    KcaSnifferLog.Level.WARN -> KcaColors.Warning
                    else -> KcaColors.DarkGray
                }
                Text(eventText(e.code) ?: e.code, fontSize = 14.sp, color = color)
                Text(
                    timeFormat.format(Date(e.time)) + "  " + e.code + if (e.detail.isEmpty()) "" else " " + e.detail,
                    fontSize = 11.sp, color = KcaColors.Grey, fontFamily = FontFamily.Monospace,
                    maxLines = if (isOpen) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                )
            }
            HorizontalDivider(color = KcaColors.LightGray.copy(alpha = 0.5f))
        }
    }
}

@Composable
private fun eventText(code: String): String? {
    val id = when (code) {
        "vpn_started" -> R.string.sniffer_ev_vpn_started
        "vpn_stopped" -> R.string.sniffer_ev_vpn_stopped
        "vpn_revoked" -> R.string.sniffer_ev_vpn_revoked
        "vpn_establish_failed" -> R.string.sniffer_ev_vpn_establish_failed
        "vpn_handover_failed", "vpn_handover_retry" -> R.string.sniffer_ev_vpn_handover_failed
        "vpn_native_exit" -> R.string.sniffer_ev_vpn_native_exit
        "vpn_cmd", "vpn_cmd_failed" -> R.string.sniffer_ev_vpn_cmd
        "session_lost" -> R.string.sniffer_ev_session_lost
        "session_end" -> R.string.sniffer_ev_session_end
        "checkpoint" -> R.string.sniffer_ev_checkpoint
        "kc_hosts_prefetched" -> R.string.sniffer_ev_kc_hosts_prefetched
        "kc_hosts_prefetch_failed" -> R.string.sniffer_ev_kc_hosts_prefetch_failed
        "kc_server_seen" -> R.string.sniffer_ev_kc_server_seen
        "first_api" -> R.string.sniffer_ev_first_api
        "no_api_after_server" -> R.string.sniffer_ev_no_api_after_server
        "data_resumed" -> R.string.sniffer_ev_data_resumed
        "mitm_connected" -> R.string.sniffer_ev_mitm_connected
        "mitm_running" -> R.string.sniffer_ev_mitm_running
        "mitm_ca_missing" -> R.string.sniffer_ev_mitm_ca_missing
        "mitm_bind_failed" -> R.string.sniffer_ev_mitm_bind_failed
        "mitm_ca_request_failed", "mitm_proxy_start_failed" -> R.string.sniffer_ev_mitm_start_failed
        "mitm_start_timeout" -> R.string.sniffer_ev_mitm_start_timeout
        "mitm_eof", "mitm_disconnected" -> R.string.sniffer_ev_mitm_stopped
        "mitm_tls_error" -> R.string.sniffer_ev_mitm_tls_error
        "mitm_http_error", "mitm_tcp_error", "mitm_addon_log", "mitm_bad_header" -> R.string.sniffer_ev_mitm_error
        else -> return null
    }
    return stringResource(id)
}

// ---- common ----

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
        content()
    }
}
