package com.antest1.kcanotify.activity

import android.app.DatePickerDialog
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antest1.kcanotify.KcaApiData
import com.antest1.kcanotify.KcaDropLogger
import com.antest1.kcanotify.KcaUtils
import com.antest1.kcanotify.R
import com.antest1.kcanotify.ui.component.KcaAutoSizeText
import com.antest1.kcanotify.ui.component.KcaButton
import com.antest1.kcanotify.ui.component.KcaCheckBox
import com.antest1.kcanotify.ui.component.KcaScreen
import com.antest1.kcanotify.ui.component.KcaSpinner
import com.antest1.kcanotify.ui.theme.asTextSize
import com.antest1.kcanotify.viewmodel.DropLogViewModel
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val COLUMN_HEADER_HEIGHT = 26

@Composable
fun DropLogScreen(
    viewModel: DropLogViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val worldItems = remember { viewModel.worldList.toList() }
    val maprankItems = remember { viewModel.maprankInfo.toList() }

    var filterVisible by remember { mutableStateOf(true) }
    var menuExpanded by remember { mutableStateOf(false) }

    var worldIndex by remember { mutableIntStateOf(0) }
    var mapIndex by remember { mutableIntStateOf(0) }
    var nodeIndex by remember { mutableIntStateOf(0) }
    var maprankIndex by remember { mutableIntStateOf(0) }
    var mapItems by remember { mutableStateOf(viewModel.mapList.toList()) }
    var nodeItems by remember { mutableStateOf(viewModel.nodeList.toList()) }
    var mapEnabled by remember { mutableStateOf(false) }
    var nodeEnabled by remember { mutableStateOf(false) }

    var boss by remember { mutableStateOf(false) }
    var desc by remember { mutableStateOf(true) }
    var rankS by remember { mutableStateOf(true) }
    var rankA by remember { mutableStateOf(true) }
    var rankB by remember { mutableStateOf(true) }
    var rankX by remember { mutableStateOf(false) }

    var startDateText by remember { mutableStateOf(viewModel.startDateText) }
    var endDateText by remember { mutableStateOf(viewModel.endDateText) }

    var rowItems by remember { mutableStateOf(emptyList<JsonObject>()) }
    var isExporting by remember { mutableStateOf(false) }

    fun performSearch() {
        rowItems = viewModel.dropLog.toList()
        // `listview.setAdapter(adapter)` scrolled the ListView back to the top.
        scope.launch { listState.scrollToItem(0) }
    }

    fun showDatePicker(isStart: Boolean) {
        val listener = DatePickerDialog.OnDateSetListener { _, year, monthOfYear, dayOfMonth ->
            val timestamp = viewModel.applyDateSelection(isStart, year, monthOfYear, dayOfMonth)
            if (timestamp != null) {
                val text = DropLogViewModel.convertMillsToDate(timestamp)
                if (isStart) startDateText = text else endDateText = text
            }
        }
        var currentTime = KcaUtils.getCurrentDateTimestamp(System.currentTimeMillis())
        if (!isStart) currentTime += DropLogViewModel.DAY_MILLISECOND - 1
        val calendar = Calendar.getInstance()
        calendar.time = Date(currentTime)
        DatePickerDialog(
            context,
            listener,
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH),
        ).show()
    }

    fun exportCsv() {
        isExporting = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { viewModel.exportCsv() }
            isExporting = false
            val message = when (result.status) {
                0 -> "Exported to " + (result.path ?: "")
                1 -> "No log to export."
                2 -> "An error occurred when exporting drop log."
                else -> null
            }
            if (message != null) {
                Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun confirmClear() {
        AlertDialog.Builder(context)
            .setMessage(context.getString(R.string.droplog_clear_dialog_message))
            .setPositiveButton(context.getString(R.string.dialog_ok)) { dialog, _ ->
                viewModel.clearDropLog()
                performSearch()
                dialog.dismiss()
            }
            .setNegativeButton(context.getString(R.string.dialog_cancel)) { dialog, _ ->
                dialog.cancel()
            }
            .show()
    }

    val countText = if (isExporting) {
        stringResource(R.string.action_save_msg)
    } else {
        KcaUtils.format(context.getString(R.string.droplog_total_format), rowItems.size)
    }
    val countColor = colorResource(
        if (isExporting) R.color.colorPanelWarning else R.color.grey
    )

    KcaScreen(
        title = stringResource(R.string.action_droplog),
        onBackClick = onBack,
        actions = {
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = null,
                        tint = Color.White,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.droplog_clear)) },
                        onClick = {
                            menuExpanded = false
                            confirmClear()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.droplog_export)) },
                        onClick = {
                            menuExpanded = false
                            exportCsv()
                        },
                    )
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(5.dp),
        ) {
            if (filterVisible) {
                FilterPanel(
                    worldItems = worldItems,
                    mapItems = mapItems,
                    nodeItems = nodeItems,
                    maprankItems = maprankItems,
                    worldIndex = worldIndex,
                    mapIndex = mapIndex,
                    nodeIndex = nodeIndex,
                    maprankIndex = maprankIndex,
                    mapEnabled = mapEnabled,
                    nodeEnabled = nodeEnabled,
                    boss = boss,
                    desc = desc,
                    rankS = rankS,
                    rankA = rankA,
                    rankB = rankB,
                    rankX = rankX,
                    startDateText = startDateText,
                    endDateText = endDateText,
                    onStartDateClick = { showDatePicker(true) },
                    onEndDateClick = { showDatePicker(false) },
                    onDescChange = { checked ->
                        desc = checked
                        viewModel.setConditionData("isdesc", if (checked) 1 else 0)
                    },
                    onBossChange = { checked ->
                        boss = checked
                        viewModel.setConditionData("isboss", if (checked) 1 else 0)
                    },
                    onRankSChange = { checked ->
                        rankS = checked
                        viewModel.setRankFlag(DropLogViewModel.RANK_S, checked)
                    },
                    onRankAChange = { checked ->
                        rankA = checked
                        viewModel.setRankFlag(DropLogViewModel.RANK_A, checked)
                    },
                    onRankBChange = { checked ->
                        rankB = checked
                        viewModel.setRankFlag(DropLogViewModel.RANK_B, checked)
                    },
                    onRankXChange = { checked ->
                        rankX = checked
                        viewModel.setRankFlag(
                            DropLogViewModel.RANK_C or DropLogViewModel.RANK_D or DropLogViewModel.RANK_E,
                            checked,
                        )
                    },
                    onWorldSelected = { position ->
                        if (position in worldItems.indices && position != worldIndex) {
                            worldIndex = position
                            mapEnabled = viewModel.selectWorld(position)
                            mapItems = if (mapEnabled) viewModel.mapList.toList() else emptyList()
                            mapIndex = 0
                            nodeItems = emptyList()
                            nodeEnabled = false
                            nodeIndex = 0
                        }
                    },
                    onMapSelected = { position ->
                        if (position in mapItems.indices && position != mapIndex) {
                            mapIndex = position
                            nodeEnabled = viewModel.selectMap(position)
                            nodeItems = if (nodeEnabled) viewModel.nodeList.toList() else emptyList()
                            nodeIndex = 0
                        }
                    },
                    onNodeSelected = { position ->
                        if (position in nodeItems.indices && position != nodeIndex) {
                            nodeIndex = position
                            viewModel.selectNode(position)
                        }
                    },
                    onMaprankSelected = { position ->
                        if (position != maprankIndex) {
                            maprankIndex = position
                            viewModel.setMapRank(position)
                        }
                    },
                    onSearch = { performSearch() },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = countText,
                    color = countColor,
                    fontSize = 16.dp.asTextSize(),
                )
                Spacer(modifier = Modifier.weight(1f))
                Icon(
                    painter = painterResource(
                        if (filterVisible) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down
                    ),
                    contentDescription = null,
                    tint = colorResource(R.color.black),
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { filterVisible = !filterVisible },
                        ),
                )
            }

            ColumnHeader()

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 4.dp),
            ) {
                itemsIndexed(rowItems) { index, item ->
                    DropLogRow(item = item, index = index, maprankInfo = maprankItems)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Filter panel
// ---------------------------------------------------------------------------------------------

@Composable
private fun FilterPanel(
    worldItems: List<String>,
    mapItems: List<String>,
    nodeItems: List<String>,
    maprankItems: List<String>,
    worldIndex: Int,
    mapIndex: Int,
    nodeIndex: Int,
    maprankIndex: Int,
    mapEnabled: Boolean,
    nodeEnabled: Boolean,
    boss: Boolean,
    desc: Boolean,
    rankS: Boolean,
    rankA: Boolean,
    rankB: Boolean,
    rankX: Boolean,
    startDateText: String,
    endDateText: String,
    onStartDateClick: () -> Unit,
    onEndDateClick: () -> Unit,
    onDescChange: (Boolean) -> Unit,
    onBossChange: (Boolean) -> Unit,
    onRankSChange: (Boolean) -> Unit,
    onRankAChange: (Boolean) -> Unit,
    onRankBChange: (Boolean) -> Unit,
    onRankXChange: (Boolean) -> Unit,
    onWorldSelected: (Int) -> Unit,
    onMapSelected: (Int) -> Unit,
    onNodeSelected: (Int) -> Unit,
    onMaprankSelected: (Int) -> Unit,
    onSearch: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, bottom = 2.dp)
            .background(colorResource(R.color.colorPanelBack)),
    ) {
        // Date row.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.droplog_label_date),
                color = colorResource(R.color.black),
                fontSize = 18.dp.asTextSize(),
                modifier = Modifier.padding(end = 5.dp, top = 4.dp, bottom = 4.dp, start = 4.dp),
            )
            Text(
                text = startDateText,
                fontSize = 16.dp.asTextSize(),
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onStartDateClick,
                    )
                    .padding(4.dp),
            )
            Text(
                text = "~",
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Text(
                text = endDateText,
                fontSize = 16.dp.asTextSize(),
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onEndDateClick,
                    )
                    .padding(4.dp),
            )
            ScaledCheckBox(
                text = stringResource(
                    if (desc) R.string.droplog_sort_desc else R.string.droplog_sort_asc
                ),
                checked = desc,
                onCheckedChange = onDescChange,
                modifier = Modifier.padding(start = 4.dp),
                translationX = (-5).dp,
            )
        }

        // Area row.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.droplog_label_area),
                color = colorResource(R.color.black),
                fontSize = 18.dp.asTextSize(),
                modifier = Modifier.padding(end = 5.dp, top = 4.dp, bottom = 4.dp, start = 4.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    KcaSpinner(
                        items = worldItems,
                        selectedIndex = worldIndex,
                        onSelected = onWorldSelected,
                        modifier = Modifier.weight(2f),
                    )
                    KcaSpinner(
                        items = mapItems,
                        selectedIndex = mapIndex,
                        onSelected = onMapSelected,
                        modifier = Modifier.weight(2f),
                        enabled = mapEnabled,
                    )
                    KcaSpinner(
                        items = nodeItems,
                        selectedIndex = nodeIndex,
                        onSelected = onNodeSelected,
                        modifier = Modifier.weight(3f),
                        enabled = nodeEnabled,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ScaledCheckBox(
                        text = stringResource(R.string.droplog_label_isboss),
                        checked = boss,
                        onCheckedChange = onBossChange,
                        translationX = (-5).dp,
                    )
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.droplog_label_level),
                            color = colorResource(R.color.black),
                            fontSize = 14.dp.asTextSize(),
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f),
                        )
                        KcaSpinner(
                            items = maprankItems,
                            selectedIndex = maprankIndex,
                            onSelected = onMaprankSelected,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Search row: rank checkboxes at the start, the button at the end.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Row(modifier = Modifier.weight(1f)) {
                ScaledCheckBox(
                    text = "S",
                    checked = rankS,
                    onCheckedChange = onRankSChange,
                )
                ScaledCheckBox(
                    text = "A",
                    checked = rankA,
                    onCheckedChange = onRankAChange,
                )
                ScaledCheckBox(
                    text = "B",
                    checked = rankB,
                    onCheckedChange = onRankBChange,
                )
                ScaledCheckBox(
                    text = "C/D/E",
                    checked = rankX,
                    onCheckedChange = onRankXChange,
                    translationX = (-5).dp,
                )
            }
            KcaButton(
                text = stringResource(R.string.droplog_search),
                onClick = onSearch,
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp),
                textSize = 16.dp.asTextSize(),
            )
        }

        // `imageView9`: an ImageView without a src, only its 2dp padded grey background shows.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .alpha(0.5f)
                .height(2.dp)
                .background(colorResource(R.color.grey)),
        )
    }
}

/**
 * `CheckBox` with the XML `scaleX/Y = 0.75` and an optional horizontal translation.
 */
@Composable
private fun ScaledCheckBox(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    translationX: Dp = 0.dp,
) {
    KcaCheckBox(
        text = text,
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.graphicsLayer {
            scaleX = 0.75f
            scaleY = 0.75f
            this.translationX = translationX.toPx()
        },
    )
}

// ---------------------------------------------------------------------------------------------
// Column header and rows
// ---------------------------------------------------------------------------------------------

@Composable
private fun ColumnHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .height(COLUMN_HEADER_HEIGHT.dp)
            .background(colorResource(R.color.colorAccent)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeaderCell(stringResource(R.string.droplog_item_label_time), 5f)
        HeaderCell(stringResource(R.string.droplog_item_label_area), 3f)
        HeaderCell(stringResource(R.string.droplog_item_label_isboss), 1f)
        HeaderCell(stringResource(R.string.droplog_item_label_rank), 1f)
        HeaderCell(stringResource(R.string.droplog_item_label_name), 6f)
    }
}

@Composable
private fun RowScope.HeaderCell(text: String, weight: Float) {
    KcaAutoSizeText(
        text = text,
        maxTextSize = 12.sp,
        minTextSize = 7.sp,
        color = colorResource(R.color.white),
        textAlign = TextAlign.Center,
        modifier = Modifier
            .weight(weight)
            .fillMaxHeight()
            .padding(vertical = 4.dp),
    )
}

@Composable
private fun DropLogRow(
    item: JsonObject,
    index: Int,
    maprankInfo: List<String>,
) {
    val row = remember(item, index) { buildDropRow(item, index, maprankInfo) }
    val noneColor = colorResource(R.color.grey)
    val normalColor = colorResource(R.color.black)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                colorResource(
                    if (row.accent) R.color.colorListItemBackAccent else R.color.colorListItemBack
                )
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowCell(row.timeText, 5f, 11.sp, 4.sp, normalColor)
        RowCell(row.areaText, 3f, 12.sp, 7.sp, normalColor)
        RowCell(row.bossText, 1f, 12.sp, 7.sp, normalColor)
        RowCell(row.rank, 1f, 12.sp, 7.sp, normalColor)
        RowCell(row.nameText, 6f, 12.sp, 7.sp, if (row.nameNone) noneColor else normalColor)
    }
}

@Composable
private fun RowScope.RowCell(
    text: String,
    weight: Float,
    maxSize: TextUnit,
    minSize: TextUnit,
    color: Color,
) {
    KcaAutoSizeText(
        text = text,
        maxTextSize = maxSize,
        minTextSize = minSize,
        color = color,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .weight(weight)
            .height(COLUMN_HEADER_HEIGHT.dp)
            .padding(4.dp),
    )
}

private data class DropRowData(
    val timeText: String,
    val areaText: String,
    val bossText: String,
    val rank: String,
    val nameText: String,
    val nameNone: Boolean,
    val accent: Boolean,
)

private fun buildDropRow(
    item: JsonObject,
    index: Int,
    maprankInfo: List<String>,
): DropRowData {
    val dateFormat = SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.US)
    val timeText = dateFormat.format(Date(item.get("timestamp").asLong))

    val world = item.get("world").asInt
    val map = item.get("map").asInt
    val node = item.get("node").asInt
    val maprank = item.get("maprank").asInt
    val nodeAlpha = KcaApiData.getCurrentNodeAlphabet(world, map, node)
    val areaText = if (maprank in 1..4 && maprankInfo.size > maprank) {
        KcaUtils.format("%d-%d[%s]-%s", world, map, maprankInfo[maprank], nodeAlpha)
    } else {
        KcaUtils.format("%d-%d-%s", world, map, nodeAlpha)
    }

    val shipId = item.get("ship_id").asInt
    val name: String
    val nameNone: Boolean
    if (shipId <= 0) {
        nameNone = true
        name = when (shipId) {
            -1 -> KcaDropLogger.ship_full ?: ""
            0 -> KcaDropLogger.ship_none ?: ""
            else -> ""
        }
    } else {
        nameNone = false
        val kcData = KcaApiData.getKcShipDataById(shipId, "name")
        name = if (kcData != null) {
            KcaApiData.getShipTranslation(kcData.get("name").asString, shipId, false)
        } else {
            ""
        }
    }

    return DropRowData(
        timeText = timeText,
        areaText = areaText,
        bossText = if (item.get("isboss").asInt > 0) "✓" else "",
        rank = item.get("rank").asString,
        nameText = name,
        nameNone = nameNone,
        accent = (index + 1) % 5 == 0,
    )
}
