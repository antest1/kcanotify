package com.antest1.kcanotify.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antest1.kcanotify.ui.component.KcaTonalButton
import com.antest1.kcanotify.ui.theme.KcaColors

/** Debug builds only: checks of the log paths, the verdict texts and a scenario checklist. English only. */
class SnifferDebugState(
    /** The sample shown instead of the real state, or null. */
    val preview: String?,
    val samples: List<String>,
    /** For the preview: what the main chip and the notification would say. */
    val previewChip: String?,
    val previewNotification: String?,
    val skipPrefetch: Boolean,
    val filterInput: String,
    val filterLog: String,
    val filterCrash: String,
    val scenarios: List<Pair<String, List<Pair<String, Boolean>>>>,
    val message: String?,
    /** The result of the last packet parse check, or null before the first. */
    val packetCheck: String?,
)

class SnifferDebugActions(
    val setPreview: (String?) -> Unit,
    val setSkipPrefetch: (Boolean) -> Unit,
    val testEvent: () -> Unit,
    val testNonFatal: () -> Unit,
    val testPacket: () -> Unit,
)

/** Actions, and the codes they should leave in the log after the app started. */
val SNIFFER_SCENARIOS: List<Pair<String, List<String>>> = listOf(
    "Turn the sniffer on" to listOf("vpn_started", "kc_hosts_prefetched", "mitm_connected", "mitm_running"),
    "Open the game" to listOf("kc_server_seen", "first_api"),
    "Turn the screen off and on" to listOf("#reloads"),
    "Turn the sniffer off on the main screen" to listOf("vpn_stopped cause=user_toggle"),
    "Automation broadcast on/off" to listOf("vpn_cmd", "vpn_stopped cause=automation"),
    "Force stop the MITM addon" to listOf("mitm_eof|mitm_disconnected"),
    "Turn on another VPN app" to listOf("vpn_revoked"),
    "Turn the service off and play" to listOf("no_api_after_server"),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SnifferDebugSection(state: SnifferDebugState, actions: SnifferDebugActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Self-test (debug build)", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = KcaColors.DarkGray)

        DebugTitle("Log paths")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KcaTonalButton(text = "Test event", onClick = actions.testEvent)
            KcaTonalButton(text = "Non-fatal twice", onClick = actions.testNonFatal)
        }
        state.message?.let { Mono(it) }
        Mono("in:    ${state.filterInput}\nlog:   ${state.filterLog}\ncrash: ${state.filterCrash}")

        DebugTitle("Packet parse")
        KcaTonalButton(text = "Parse a sample API call", onClick = actions.testPacket)
        state.packetCheck?.let { Mono(it) }

        DebugTitle("Address prefetch")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Skip from the next start (prefetch_failed)", fontSize = 13.sp, color = KcaColors.DarkGray,
                modifier = Modifier.weight(1f))
            Switch(checked = state.skipPrefetch, onCheckedChange = actions.setSkipPrefetch)
        }

        DebugTitle("Verdict preview")
        var open by remember { mutableStateOf(false) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box {
                KcaTonalButton(text = state.preview ?: "Choose a verdict", onClick = { open = true })
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    state.samples.forEach { name ->
                        DropdownMenuItem(text = { Text(name) }, onClick = {
                            open = false
                            actions.setPreview(name)
                        })
                    }
                }
            }
            if (state.preview != null) KcaTonalButton(text = "Real state", onClick = { actions.setPreview(null) })
        }
        if (state.preview != null) {
            Mono("The screen above shows the sample.\nchip: ${state.previewChip ?: "(hidden)"}\n" +
                    "notification: ${state.previewNotification ?: "(none)"}")
        }

        DebugTitle("Scenario checklist (since the app started)")
        state.scenarios.forEach { (action, checks) ->
            Text(action, fontSize = 13.sp, color = KcaColors.DarkGray)
            checks.forEach { (code, done) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(12.dp))
                    Icon(if (done) Icons.Filled.CheckCircle else Icons.Filled.Info, contentDescription = null,
                        tint = if (done) KcaColors.Ok else KcaColors.Grey, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(code, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = KcaColors.Grey)
                }
            }
        }
    }
}

@Composable
private fun DebugTitle(text: String) {
    Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = KcaColors.DarkGray)
}

@Composable
private fun Mono(text: String) {
    Text(text, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = KcaColors.Grey)
}
