package com.antest1.kcanotify.activity

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antest1.kcanotify.KcaApiData
import com.antest1.kcanotify.KcaUtils
import com.antest1.kcanotify.R
import com.antest1.kcanotify.ui.component.KcaButton
import com.antest1.kcanotify.ui.component.KcaChip
import com.antest1.kcanotify.ui.component.KcaScreen
import com.antest1.kcanotify.ui.component.KcaSearchBar
import com.antest1.kcanotify.ui.component.KcaTonalButton
import com.antest1.kcanotify.ui.theme.KcaColors
import com.antest1.kcanotify.ui.theme.asTextSize
import com.antest1.kcanotify.viewmodel.ShipInfoViewModel
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.launch
import java.util.ArrayList

@Composable
fun ShipInfoScreen(
    viewModel: ShipInfoViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val vibrator = remember(context) { KcaUtils.getVibrator(context) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var rowItems by remember { mutableStateOf(viewModel.items.toList()) }
    var totalExp by remember { mutableLongStateOf(viewModel.totalExp) }
    var filterActive by remember { mutableStateOf(viewModel.isFilterActive()) }
    // The view model outlives a recreation of the activity and keeps filtering by its query, so
    // the search bar starts from it.
    var query by remember { mutableStateOf(viewModel.searchQuery) }
    var exportVisible by remember { mutableStateOf(false) }
    var kanmusuText by remember { mutableStateOf("") }
    var seikuukenText by remember { mutableStateOf("") }

    fun refreshFromViewModel() {
        rowItems = viewModel.items.toList()
        totalExp = viewModel.totalExp
        // The old setList() re-set the adapter, which scrolled the ListView back to the top.
        scope.launch { listState.scrollToItem(0) }
    }

    fun applySearch(value: String) {
        query = value
        viewModel.setSearchQuery(value)
        viewModel.loadList()
        exportVisible = false
        refreshFromViewModel()
    }

    fun copyToClipboard(text: String) {
        val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clip.setPrimaryClip(ClipData.newPlainText("text", text))
        KcaUtils.doVibrate(vibrator, 100)
        Toast.makeText(
            context.applicationContext,
            context.getString(R.string.copied_to_clipboard),
            Toast.LENGTH_LONG,
        ).show()
    }

    fun openUrl(url: String) {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    val sortLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            exportVisible = false
            viewModel.resort()
            refreshFromViewModel()
        }
    }

    val filterLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            exportVisible = false
            viewModel.loadList()
            filterActive = viewModel.isFilterActive()
            refreshFromViewModel()
        }
    }

    val countText = KcaUtils.format(
        context.getString(R.string.shipinfo_btn_total_format),
        rowItems.size,
    )
    val totalExpText = KcaUtils.format(
        context.getString(R.string.shipinfo_btn_total_exp_format),
        totalExp,
    )

    KcaScreen(
        title = stringResource(R.string.action_shipinfo),
        onBackClick = onBack,
        actions = {
            TextButton(
                onClick = {
                    kanmusuText = viewModel.getKanmusuListText()
                    seikuukenText = viewModel.getSeikuukenSimulatorText()
                    exportVisible = true
                },
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
            ) {
                Text(
                    text = stringResource(R.string.action_export_kanmusu_list),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Normal,
                )
            }
        },
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 5.dp),
            ) {
                KcaSearchBar(
                    value = query,
                    onValueChange = ::applySearch,
                    placeholder = stringResource(R.string.shipinfo_btn_search_hint),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .padding(bottom = 8.dp),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val accent = colorResource(R.color.colorAccent)
                    KcaChip(
                        text = stringResource(R.string.shipinfo_btn_sort),
                        onClick = {
                            if (!exportVisible) {
                                sortLauncher.launch(
                                    Intent(context, ShipInfoSortActivity::class.java)
                                )
                            }
                        },
                        containerColor = KcaColors.ChipSurface,
                        contentColor = colorResource(R.color.colorBtnText),
                        border = BorderStroke(1.dp, KcaColors.ChipOutline),
                        textSize = 13.dp.asTextSize(),
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_sort),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                    KcaChip(
                        text = stringResource(R.string.shipinfo_btn_filter),
                        onClick = {
                            if (!exportVisible) {
                                filterLauncher.launch(
                                    Intent(context, ShipInfoFilterActivity::class.java)
                                )
                            }
                        },
                        containerColor = if (filterActive) accent else KcaColors.ChipSurface,
                        contentColor = if (filterActive) Color.White else colorResource(R.color.colorBtnText),
                        border = BorderStroke(1.dp, if (filterActive) accent else KcaColors.ChipOutline),
                        textSize = 13.dp.asTextSize(),
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_filter_list),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.End,
                    ) {
                        Text(
                            text = countText,
                            color = Color(0xFF555555),
                            fontSize = 11.dp.asTextSize(),
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = totalExpText,
                            color = Color(0xFF555555),
                            fontSize = 11.dp.asTextSize(),
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // The rows size their stat columns from the row width. It is the list width, so
                // it is taken once here: measuring it in each row composed every row twice.
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                ) {
                    val rowWidth = maxWidth
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(
                            items = rowItems,
                            key = { it.get("api_id").asString },
                        ) { item ->
                            ShipListRow(item, rowWidth)
                        }
                    }
                }
            }

            if (exportVisible) {
                ExportPanel(
                    kanmusuText = kanmusuText,
                    seikuukenText = seikuukenText,
                    onDismiss = { exportVisible = false },
                    onCopyKanmusu = { copyToClipboard(kanmusuText) },
                    onOpenKanmusu = {
                        openUrl(
                            "http://kancolle-calc.net/kanmusu_list.html?data=" +
                                    KcaUtils.encode64(kanmusuText)
                        )
                    },
                    onCopySeikuuken = { copyToClipboard(seikuukenText) },
                    onOpenSeikuuken = {
                        openUrl("https://noro6.github.io/kc-web/#/manager")
                    },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Export overlay
// ---------------------------------------------------------------------------------------------

@Composable
private fun ExportPanel(
    kanmusuText: String,
    seikuukenText: String,
    onDismiss: () -> Unit,
    onCopyKanmusu: () -> Unit,
    onOpenKanmusu: () -> Unit,
    onCopySeikuuken: () -> Unit,
    onOpenSeikuuken: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
            .shadow(elevation = 3.dp)
            .background(colorResource(R.color.colorActivityBack))
            .padding(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            // `export_bar` is a RelativeLayout: the close icon sits at the top, not centred.
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = stringResource(R.string.shipinfo_export_title),
                color = colorResource(R.color.colorAccent),
                fontSize = 18.dp.asTextSize(),
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = 2.dp),
            )
            Icon(
                painter = painterResource(R.drawable.ic_cancel),
                contentDescription = null,
                tint = colorResource(R.color.colorAccent),
                modifier = Modifier.size(24.dp),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colorResource(R.color.colorAccent)),
        )
        Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
            ExportSection(
                title = stringResource(R.string.shipinfo_export_kanmusu_list),
                content = kanmusuText,
                onCopy = onCopyKanmusu,
                onOpen = onOpenKanmusu,
                modifier = Modifier.weight(1f),
            )
            ExportSection(
                title = stringResource(R.string.shipinfo_export_seikuukensimulator),
                content = seikuukenText,
                onCopy = onCopySeikuuken,
                onOpen = onOpenSeikuuken,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ExportSection(
    title: String,
    content: String,
    onCopy: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
    ) {
        Text(
            text = title,
            color = colorResource(R.color.white),
            fontSize = 18.dp.asTextSize(),
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .fillMaxWidth()
                .background(colorResource(R.color.colorAccent))
                .padding(start = 4.dp, end = 4.dp, bottom = 2.dp),
        )
        Text(
            text = content,
            fontSize = 12.dp.asTextSize(),
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 4.dp)
                .clipToBounds(),
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            KcaTonalButton(
                text = stringResource(R.string.shipinfo_export_clipboard),
                onClick = onCopy,
                modifier = Modifier
                    .weight(1f)
                    .padding(4.dp),
            )
            KcaTonalButton(
                text = stringResource(R.string.shipinfo_export_openpage),
                onClick = onOpen,
                modifier = Modifier
                    .weight(1f)
                    .padding(4.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Ship row
// ---------------------------------------------------------------------------------------------

@Composable
private fun ShipListRow(item: JsonObject, rowWidth: Dp) {
    val row = remember(item) { buildShipRow(item) }
    if (row == null) {
        // Unknown ship master data: the XML adapter returns the recycled view unchanged.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .background(colorResource(R.color.colorListItemBack)),
        )
        return
    }

    val backColor = colorResource(
        when {
            row.docked -> R.color.colorStatInDock
            row.expedition -> R.color.colorStatInExpedition
            else -> R.color.colorListItemBack
        }
    )
    // Ships outside an event have no sally area and no stripe: nothing to look up.
    val sallyColor = if (row.sallyArea >= 0) {
        colorResource(sallyColorRes(row.sallyArea))
    } else {
        Color.Transparent
    }
    val idColor = colorResource(
        if (row.locked) R.color.colorStatLocked else R.color.colorStatNotLocked
    )
    val nameColor = colorResource(
        if (row.married) R.color.colorStatMarried else R.color.colorStatNormal
    )
    val levelPanelColor = colorResource(
        if (row.remodel) R.color.colorStatRemodel else R.color.transparent
    )
    val levelTextColor = colorResource(
        when {
            row.remodel -> R.color.white
            row.married -> R.color.colorStatMarried
            else -> R.color.colorStatNormal
        }
    )
    val condBackground = colorResource(
        when {
            row.cond > 49 -> R.color.colorFleetShipKira
            row.cond / 10 >= 3 -> R.color.colorFleetShipNormal
            row.cond / 10 == 2 -> R.color.colorFleetShipFatigue1
            else -> R.color.colorFleetShipFatigue2
        }
    )
    val condTextColor = colorResource(
        if (row.cond / 10 >= 3 || row.cond > 49) R.color.colorStatNormal else R.color.white
    )
    val hpBackground = colorResource(
        when (row.hpState) {
            0 -> R.color.colorHeavyDmgState
            1 -> R.color.colorModerateDmgState
            2 -> R.color.colorLightDmgState
            3 -> R.color.colorNormalState
            else -> R.color.colorFullState
        }
    )
    val hpTextColor = colorResource(
        if (row.hpState == 2) R.color.colorStatNormal else R.color.white
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(backColor),
    ) {
        val sallyWidth = if (row.sallyArea >= 0) 4.dp else 0.dp
        // LinearLayout gives a weighted wrap_content child its natural width plus its share of the
        // leftover. Natural widths total 42 (id/type) + 120 (name/level) + 50 + 50 + 80 (groups),
        // so the excess is split 1:1:2 over the three groups.
        val share = (rowWidth - sallyWidth - 342.dp) / 4f
        val group1Width = (50.dp + share).coerceAtLeast(0.dp)
        val group2Width = (50.dp + share).coerceAtLeast(0.dp)
        val group3Width = (80.dp + share * 2f).coerceAtLeast(0.dp)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .padding(vertical = 4.dp),
        ) {
            if (row.sallyArea >= 0) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .background(sallyColor),
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp),
            ) {
                // Row 1: id, name/fleet, karyoku/raisou, yasen/taisen, equipment.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(15.dp)
                        .clipToBounds(),
                ) {
                    Box(
                        modifier = Modifier.width(42.dp).fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = row.idText,
                            color = idColor,
                            fontSize = 10.dp.asTextSize(),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                    Box(modifier = Modifier.width(120.dp).fillMaxHeight()) {
                        Text(
                            text = row.name,
                            color = nameColor,
                            fontSize = 12.dp.asTextSize(),
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 2.dp),
                        )
                        if (row.fleet > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(25.dp)
                                    .fillMaxHeight()
                                    .alpha(0.75f)
                                    .background(colorResource(R.color.colorStatFleetNo)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = row.fleet.toString(),
                                    color = colorResource(R.color.white),
                                    fontSize = 10.dp.asTextSize(),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Row(modifier = Modifier.width(group1Width).fillMaxHeight()) {
                        StatCell(
                            text = row.karyoku,
                            contentColor = statTextColor(row.karyokuFull, R.color.colorStatKaryoku),
                            background = statBackground(row.karyokuFull, R.color.colorStatKaryoku),
                            modifier = Modifier.weight(1f),
                        )
                        StatCell(
                            text = row.raisou,
                            contentColor = statTextColor(row.raisouFull, R.color.colorStatRaisou),
                            background = statBackground(row.raisouFull, R.color.colorStatRaisou),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(modifier = Modifier.width(group2Width).fillMaxHeight()) {
                        StatCell(
                            text = row.yasen,
                            contentColor = colorResource(R.color.white),
                            background = colorResource(R.color.colorStatYasen),
                            modifier = Modifier.weight(1f),
                        )
                        StatCell(
                            text = row.taisen,
                            contentColor = statTextColor(row.taisenFull, R.color.colorStatTaisen),
                            background = statBackground(row.taisenFull, R.color.colorStatTaisen),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    EquipmentGroup(
                        row = row,
                        modifier = Modifier.width(group3Width).fillMaxHeight(),
                    )
                }

                // Row 2: type, level/exp/cond, taiku/soukou, kaihi/sakuteki, luck/hp.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(15.dp)
                        .clipToBounds(),
                ) {
                    Box(
                        modifier = Modifier.width(42.dp).fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = row.stype,
                            color = colorResource(R.color.colorAccent),
                            fontSize = 10.dp.asTextSize(),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .width(120.dp)
                            .fillMaxHeight()
                            .background(levelPanelColor),
                    ) {
                        Text(
                            text = row.levelText,
                            color = levelTextColor,
                            fontSize = 10.dp.asTextSize(),
                            maxLines = 1,
                            modifier = Modifier
                                .align(Alignment.Bottom)
                                .padding(start = 2.dp),
                        )
                        Text(
                            text = row.expText,
                            color = levelTextColor,
                            fontSize = 8.dp.asTextSize(),
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier
                                .weight(1f)
                                .align(Alignment.Bottom)
                                .padding(horizontal = 4.dp),
                        )
                        Box(
                            modifier = Modifier
                                .width(25.dp)
                                .fillMaxHeight()
                                .background(condBackground),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = row.cond.toString(),
                                color = condTextColor,
                                fontSize = 10.dp.asTextSize(),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                    }
                    Row(modifier = Modifier.width(group1Width).fillMaxHeight()) {
                        StatCell(
                            text = row.taiku,
                            contentColor = statTextColor(row.taikuFull, R.color.colorStatTaiku),
                            background = statBackground(row.taikuFull, R.color.colorStatTaiku),
                            modifier = Modifier.weight(1f),
                        )
                        StatCell(
                            text = row.soukou,
                            contentColor = statTextColor(row.soukouFull, R.color.colorStatSoukou),
                            background = statBackground(row.soukouFull, R.color.colorStatSoukou),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(modifier = Modifier.width(group2Width).fillMaxHeight()) {
                        StatCell(
                            text = row.kaihi,
                            contentColor = colorResource(R.color.colorStatKaihi),
                            background = Color.Transparent,
                            modifier = Modifier.weight(1f),
                        )
                        StatCell(
                            text = row.sakuteki,
                            contentColor = colorResource(R.color.colorStatSakuteki),
                            background = Color.Transparent,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(modifier = Modifier.width(group3Width).fillMaxHeight()) {
                        StatCell(
                            text = row.luck,
                            contentColor = statTextColor(row.luckFull, R.color.colorStatLuck),
                            background = statBackground(row.luckFull, R.color.colorStatLuck),
                            modifier = Modifier.width(25.dp),
                        )
                        Box(
                            modifier = Modifier
                                .weight(2f)
                                .fillMaxHeight()
                                .background(hpBackground),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = row.hpText,
                                color = hpTextColor,
                                fontSize = 10.dp.asTextSize(),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EquipmentGroup(
    row: ShipRowData,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .horizontalScroll(rememberScrollState()),
        ) {
            for (i in 0 until 5) {
                val icon = row.equipIcons.getOrNull(i)
                val slot = row.slotTexts.getOrNull(i)
                // Cells 0..3 keep their 16dp even when empty; cell 4 collapses when both are gone.
                if (i < 4 || icon != null || slot != null) {
                    Box(
                        modifier = Modifier
                            .width(16.dp)
                            .fillMaxHeight(),
                    ) {
                        if (icon != null) {
                            Image(
                                painter = painterResource(icon),
                                contentDescription = null,
                                modifier = Modifier.requiredSize(16.dp),
                            )
                        }
                        if (slot != null) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .background(colorResource(R.color.colorStatEquipSlotBack)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = slot,
                                    color = colorResource(R.color.colorStatEquipSlot),
                                    fontSize = 10.dp.asTextSize(),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
        Box(modifier = Modifier.width(16.dp).fillMaxHeight()) {
            val exIcon = row.exIcon
            if (exIcon != null) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(colorResource(R.color.colorStatEquipReinforcement)),
                ) {
                    Image(
                        painter = painterResource(exIcon),
                        contentDescription = null,
                        modifier = Modifier.requiredSize(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatCell(
    text: String,
    contentColor: Color,
    background: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = contentColor,
            fontSize = 10.dp.asTextSize(),
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun statBackground(full: Boolean, statColorRes: Int): Color =
    if (full) colorResource(statColorRes) else Color.Transparent

@Composable
private fun statTextColor(full: Boolean, statColorRes: Int): Color =
    if (full) colorResource(R.color.white) else colorResource(statColorRes)

// ---------------------------------------------------------------------------------------------
// Row model (presentation mapping of the old KcaShipListViewAdpater.getView)
// ---------------------------------------------------------------------------------------------

private data class ShipRowData(
    val idText: String,
    val locked: Boolean,
    val name: String,
    val married: Boolean,
    val stype: String,
    val levelText: String,
    val expText: String,
    val cond: Int,
    val hpText: String,
    val hpState: Int,
    val karyoku: String,
    val raisou: String,
    val taiku: String,
    val soukou: String,
    val yasen: String,
    val taisen: String,
    val kaihi: String,
    val sakuteki: String,
    val luck: String,
    val karyokuFull: Boolean,
    val raisouFull: Boolean,
    val taikuFull: Boolean,
    val soukouFull: Boolean,
    val luckFull: Boolean,
    val taisenFull: Boolean,
    val remodel: Boolean,
    val docked: Boolean,
    val expedition: Boolean,
    val fleet: Int,
    val sallyArea: Int,
    val equipIcons: List<Int?>,
    val slotTexts: List<String?>,
    val exIcon: Int?,
)

private fun buildShipRow(item: JsonObject): ShipRowData? {
    val kcShipId = item.get("api_ship_id").asInt
    val kcShipData = KcaApiData.getKcShipDataById(
        kcShipId,
        "name,stype,houg,raig,tyku,souk,tais,luck,afterlv,slot_num",
    ) ?: return null

    val shipName = KcaApiData.getShipTranslation(
        kcShipData.get("name").asString,
        kcShipId,
        false,
    )
    val shipStype = kcShipData.get("stype").asInt
    val slotNum = kcShipData.get("slot_num").asInt
    val afterLv = kcShipData.get("afterlv").asInt

    val shipSlot = item.getAsJsonArray("api_slot")
    val shipOnslot = item.getAsJsonArray("api_onslot")
    val shipSlotEx = item.get("api_slot_ex").asInt

    var flag931 = false
    val itemIcons = ArrayList<Int>()
    for (index in 0 until shipSlot.size()) {
        val itemId = shipSlot.get(index).asInt
        if (itemId > 0) {
            val itemData = KcaApiData.getUserItemStatusById(itemId, "level,alv", "id,type")
            if (itemData != null) {
                val kcItemId = itemData.get("id").asInt
                if (kcItemId == 82 || kcItemId == 83) flag931 = true
                itemIcons.add(itemIconRes(itemData.getAsJsonArray("type").get(3).asInt))
            }
        } else {
            itemIcons.add(0)
        }
    }

    // 0: the reinforcement slot is not opened. -1: opened but empty, drawn as an empty grey box.
    val exIcon = when {
        shipSlotEx > 0 -> {
            val exData = KcaApiData.getUserItemStatusById(shipSlotEx, "level,alv", "type")
            val exType = if (exData != null) exData.getAsJsonArray("type").get(3).asInt else 0
            itemIconRes(exType)
        }
        shipSlotEx != 0 -> R.mipmap.item_0
        else -> null
    }

    val equipIcons = ArrayList<Int?>(5)
    for (index in 0 until 5) {
        val value = itemIcons.getOrNull(index)
        equipIcons.add(if (value == null || value == 0) null else value)
    }

    var slotSum = 0
    for (index in 0 until shipOnslot.size()) slotSum += shipOnslot.get(index).asInt

    val slotTexts = ArrayList<String?>(5)
    for (index in 0 until 5) {
        val shown = index < shipOnslot.size() &&
                index < shipSlot.size() &&
                slotSum != 0 &&
                index < slotNum
        slotTexts.add(if (shown) shipOnslot.get(index).asString else null)
    }

    val lv = item.get("api_lv").asInt
    val cond = item.get("api_cond").asInt
    val nowHp = item.get("api_nowhp").asInt
    val maxHp = item.get("api_maxhp").asInt

    val hpState = when {
        nowHp * 4 <= maxHp -> 0
        nowHp * 2 <= maxHp -> 1
        nowHp * 4 <= maxHp * 3 -> 2
        nowHp != maxHp -> 3
        else -> 4
    }

    val hpText = KcaUtils.format(
        if (maxHp >= 100) "%d/%d" else "%d / %d",
        nowHp,
        maxHp,
    )

    val kyouka = item.getAsJsonArray("api_kyouka")
    val ka = item.getAsJsonArray("api_karyoku")
    val ra = item.getAsJsonArray("api_raisou")
    val ta = item.getAsJsonArray("api_taiku")
    val so = item.getAsJsonArray("api_soukou")
    val ts = item.getAsJsonArray("api_taisen")
    val kh = item.getAsJsonArray("api_kaihi")
    val st = item.getAsJsonArray("api_sakuteki")
    val lk = item.getAsJsonArray("api_lucky")

    fun maxed(clazz: Int, kyoukaIndex: Int, values: JsonArray): Boolean =
        clazz + kyouka.get(kyoukaIndex).asInt == values.get(1).asInt

    val taisenValue = ts.get(0).asInt
    val taisenFull = taisenValue >= 100 ||
            (shipStype == 1 && taisenValue >= 60) ||
            kcShipId == 141 ||
            (kcShipId == 529 && taisenValue >= 65) ||
            ((kcShipId == 380 || kcShipId == 526) && taisenValue >= 65 && flag931)

    val sallyArea = if (item.has("api_sally_area") && !item.get("api_sally_area").isJsonNull) {
        item.get("api_sally_area").asInt
    } else {
        -1
    }

    return ShipRowData(
        idText = item.get("api_id").asString,
        locked = item.get("api_locked").asInt > 0,
        name = shipName,
        married = lv >= 100,
        stype = KcaApiData.getShipTypeAbbr(shipStype),
        levelText = KcaUtils.format("Lv %d", lv),
        expText = KcaUtils.format("Next: %d", item.getAsJsonArray("api_exp").get(1).asInt),
        cond = cond,
        hpText = hpText,
        hpState = hpState,
        karyoku = ka.get(0).asString,
        raisou = ra.get(0).asString,
        taiku = ta.get(0).asString,
        soukou = so.get(0).asString,
        yasen = KcaUtils.format("%d", ka.get(0).asInt + ra.get(0).asInt),
        taisen = ts.get(0).asString,
        kaihi = kh.get(0).asString,
        sakuteki = st.get(0).asString,
        luck = lk.get(0).asString,
        karyokuFull = maxed(kcShipData.getAsJsonArray("houg").get(0).asInt, 0, ka),
        raisouFull = maxed(kcShipData.getAsJsonArray("raig").get(0).asInt, 1, ra),
        taikuFull = maxed(kcShipData.getAsJsonArray("tyku").get(0).asInt, 2, ta),
        soukouFull = maxed(kcShipData.getAsJsonArray("souk").get(0).asInt, 3, so),
        luckFull = maxed(kcShipData.getAsJsonArray("luck").get(0).asInt, 4, lk),
        taisenFull = taisenFull,
        remodel = afterLv != 0 && lv >= afterLv,
        docked = item.get("api_docking").asInt > 0,
        expedition = item.get("api_mission").asInt > 0,
        fleet = item.get("api_deck_id").asInt,
        sallyArea = sallyArea,
        equipIcons = equipIcons,
        slotTexts = slotTexts,
        exIcon = exIcon,
    )
}

private fun itemIconRes(type: Int): Int = try {
    KcaUtils.getId("item_$type", R.mipmap::class.java)
} catch (exception: Exception) {
    R.mipmap.item_0
}

private fun sallyColorRes(area: Int): Int = try {
    KcaUtils.getId("colorStatSallyArea$area", R.color::class.java)
} catch (exception: Exception) {
    R.color.colorStatSallyArea0
}
