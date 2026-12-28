package com.antest1.kcanotify.activity

import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antest1.kcanotify.KcaApiData
import com.antest1.kcanotify.KcaDropLogger
import com.antest1.kcanotify.KcaUtils
import com.antest1.kcanotify.R
import com.antest1.kcanotify.ui.component.KcaAutoSizeText
import com.antest1.kcanotify.ui.component.KcaChip
import com.antest1.kcanotify.ui.component.KcaScreen
import com.antest1.kcanotify.ui.theme.KcaColors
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
import java.util.TimeZone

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

    var filterVisible by rememberSaveable { mutableStateOf(true) }
    var menuExpanded by remember { mutableStateOf(false) }

    var worldIndex by rememberSaveable { mutableIntStateOf(0) }
    var mapIndex by rememberSaveable { mutableIntStateOf(0) }
    var nodeIndex by rememberSaveable { mutableIntStateOf(0) }
    var maprankIndex by rememberSaveable { mutableIntStateOf(0) }

    var boss by rememberSaveable { mutableStateOf(false) }
    var desc by rememberSaveable { mutableStateOf(true) }
    var rankS by rememberSaveable { mutableStateOf(true) }
    var rankA by rememberSaveable { mutableStateOf(true) }
    var rankB by rememberSaveable { mutableStateOf(true) }
    var rankX by rememberSaveable { mutableStateOf(false) }

    // The selections above are restored even when the view model starts over with the process.
    // Apply them to the view model once, as the restored XML widgets did through their
    // listeners, so the search uses what the panel shows.
    val restoredLists = remember {
        if (worldIndex !in worldItems.indices) worldIndex = 0
        val maps = if (viewModel.selectWorld(worldIndex)) viewModel.mapList.toList() else emptyList()
        if (mapIndex !in maps.indices) mapIndex = 0
        val nodes = if (maps.isNotEmpty() && viewModel.selectMap(mapIndex)) {
            viewModel.nodeList.toList()
        } else {
            emptyList()
        }
        if (nodeIndex !in nodes.indices) nodeIndex = 0
        if (nodes.isNotEmpty()) viewModel.selectNode(nodeIndex)
        if (maprankIndex !in maprankItems.indices) maprankIndex = 0
        viewModel.setMapRank(maprankIndex)
        viewModel.setConditionData("isboss", if (boss) 1 else 0)
        viewModel.setConditionData("isdesc", if (desc) 1 else 0)
        viewModel.setRankFlag(DropLogViewModel.RANK_S, rankS)
        viewModel.setRankFlag(DropLogViewModel.RANK_A, rankA)
        viewModel.setRankFlag(DropLogViewModel.RANK_B, rankB)
        viewModel.setRankFlag(
            DropLogViewModel.RANK_C or DropLogViewModel.RANK_D or DropLogViewModel.RANK_E,
            rankX,
        )
        maps to nodes
    }
    var mapItems by remember { mutableStateOf(restoredLists.first) }
    var nodeItems by remember { mutableStateOf(restoredLists.second) }
    var mapEnabled by remember { mutableStateOf(restoredLists.first.isNotEmpty()) }
    var nodeEnabled by remember { mutableStateOf(restoredLists.second.isNotEmpty()) }

    var startDateText by remember { mutableStateOf(viewModel.startDateText) }
    var endDateText by remember { mutableStateOf(viewModel.endDateText) }
    var dateRangePickerVisible by remember { mutableStateOf(false) }

    // Whether a search was run, so that a recreated screen shows its result again.
    var searched by rememberSaveable { mutableStateOf(false) }
    var rowItems by remember {
        mutableStateOf(if (searched) viewModel.dropLog.toList() else emptyList())
    }
    var isExporting by remember { mutableStateOf(false) }

    fun performSearch() {
        searched = true
        rowItems = viewModel.dropLog.toList()
        // `listview.setAdapter(adapter)` scrolled the ListView back to the top.
        scope.launch { listState.scrollToItem(0) }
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
                    rankS = rankS,
                    rankA = rankA,
                    rankB = rankB,
                    rankX = rankX,
                    startDateText = startDateText,
                    endDateText = endDateText,
                    onDateRangeClick = { dateRangePickerVisible = true },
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
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = countText,
                    color = countColor,
                    fontSize = 14.dp.asTextSize(),
                    fontWeight = FontWeight.Medium,
                )
                Spacer(modifier = Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            desc = !desc
                            viewModel.setConditionData("isdesc", if (desc) 1 else 0)
                            performSearch()
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        painter = painterResource(
                            if (desc) R.drawable.ic_arrow_down else R.drawable.ic_arrow_up
                        ),
                        contentDescription = null,
                        tint = MutedLabelColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(
                            if (desc) R.string.droplog_sort_desc else R.string.droplog_sort_asc
                        ),
                        color = MutedLabelColor,
                        fontSize = 13.dp.asTextSize(),
                        fontWeight = FontWeight.Medium,
                    )
                }
                IconButton(
                    onClick = { filterVisible = !filterVisible },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        painter = painterResource(
                            if (filterVisible) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down
                        ),
                        contentDescription = null,
                        tint = MutedLabelColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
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

        if (dateRangePickerVisible) {
            DropLogDateRangeDialog(
                initialStartDateText = startDateText,
                initialEndDateText = endDateText,
                onDismiss = { dateRangePickerVisible = false },
                onConfirm = { startUtcMillis, endUtcMillis ->
                    val startCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                        timeInMillis = startUtcMillis
                    }
                    val endCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                        timeInMillis = endUtcMillis
                    }
                    val ok = viewModel.applyDateRange(
                        startCal.get(Calendar.YEAR),
                        startCal.get(Calendar.MONTH),
                        startCal.get(Calendar.DAY_OF_MONTH),
                        endCal.get(Calendar.YEAR),
                        endCal.get(Calendar.MONTH),
                        endCal.get(Calendar.DAY_OF_MONTH),
                    )
                    if (ok) {
                        startDateText = viewModel.startDateText
                        endDateText = viewModel.endDateText
                    }
                    dateRangePickerVisible = false
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Material 3 filter card & date range picker
// ---------------------------------------------------------------------------------------------

private val CardShape = RoundedCornerShape(12.dp)
private val DateBarShape = RoundedCornerShape(8.dp)
private val PillShape = RoundedCornerShape(18.dp)
private val CardSurfaceColor = Color(0xFFF4F5F8)
private val SubtleBorderColor = Color(0xFFD5D7DE)
private val MutedLabelColor = Color(0xFF49454F)

@OptIn(ExperimentalLayoutApi::class)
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
    rankS: Boolean,
    rankA: Boolean,
    rankB: Boolean,
    rankX: Boolean,
    startDateText: String,
    endDateText: String,
    onDateRangeClick: () -> Unit,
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
    val accent = colorResource(R.color.colorAccent)

    Surface(
        shape = CardShape,
        color = CardSurfaceColor,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Row 1: Unified M3 Date Range bar (opens Material 3 DateRangePicker)
            Surface(
                shape = DateBarShape,
                color = Color.White,
                border = BorderStroke(1.dp, SubtleBorderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(DateBarShape)
                    .clickable(onClick = onDateRangeClick),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.DateRange,
                        contentDescription = null,
                        tint = MutedLabelColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = startDateText,
                            color = colorResource(R.color.black),
                            fontSize = 13.dp.asTextSize(),
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "  \u2192  ",
                            color = MutedLabelColor,
                            fontSize = 13.dp.asTextSize(),
                        )
                        Text(
                            text = endDateText,
                            color = colorResource(R.color.black),
                            fontSize = 13.dp.asTextSize(),
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(modifier = Modifier.width(18.dp))
                }
            }

            // Row 2: Borderless inline selectors (Area, Difficulty) + single Boss toggle chip
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InlineDropdown(
                        items = worldItems,
                        selectedIndex = worldIndex,
                        prefix = "${stringResource(R.string.droplog_label_area)}:",
                        onSelected = onWorldSelected,
                    )
                    if (mapEnabled) {
                        Text(
                            text = "-",
                            color = MutedLabelColor,
                            fontSize = 13.dp.asTextSize(),
                        )
                        InlineDropdown(
                            items = mapItems,
                            selectedIndex = mapIndex,
                            onSelected = onMapSelected,
                        )
                    }
                    if (nodeEnabled) {
                        Text(
                            text = "-",
                            color = MutedLabelColor,
                            fontSize = 13.dp.asTextSize(),
                        )
                        InlineDropdown(
                            items = nodeItems,
                            selectedIndex = nodeIndex,
                            onSelected = onNodeSelected,
                        )
                    }
                }

                InlineDropdown(
                    items = maprankItems,
                    selectedIndex = maprankIndex,
                    prefix = "${stringResource(R.string.droplog_label_level)}:",
                    onSelected = onMaprankSelected,
                )

                KcaChip(
                    text = stringResource(R.string.droplog_label_isboss),
                    onClick = { onBossChange(!boss) },
                    containerColor = if (boss) accent else Color.White,
                    contentColor = if (boss) Color.White else colorResource(R.color.colorBtnText),
                    border = BorderStroke(1.dp, if (boss) accent else SubtleBorderColor),
                    textSize = 13.dp.asTextSize(),
                    height = 30.dp,
                    icon = if (boss) {
                        {
                            Icon(
                                imageVector = Icons.Filled.Done,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    } else {
                        null
                    },
                )
            }

            // Row 3: Connected M3 multi-choice segmented rank bar + pill Search CTA
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RankSegmentedBar(
                    rankS = rankS,
                    rankA = rankA,
                    rankB = rankB,
                    rankX = rankX,
                    accent = accent,
                    onRankSChange = onRankSChange,
                    onRankAChange = onRankAChange,
                    onRankBChange = onRankBChange,
                    onRankXChange = onRankXChange,
                    modifier = Modifier.weight(1f),
                )

                Button(
                    onClick = onSearch,
                    shape = PillShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.height(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.droplog_search),
                        fontSize = 13.dp.asTextSize(),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun InlineDropdown(
    items: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    prefix: String? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val displayText = items.getOrNull(selectedIndex) ?: "*"
    val accent = colorResource(R.color.colorAccent)

    Box {
        Row(
            modifier = Modifier
                .height(30.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(enabled = items.isNotEmpty()) { expanded = true }
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!prefix.isNullOrEmpty()) {
                Text(
                    text = prefix,
                    color = MutedLabelColor,
                    fontSize = 13.dp.asTextSize(),
                    modifier = Modifier.padding(end = 4.dp),
                )
            }
            Text(
                text = displayText,
                color = colorResource(R.color.black),
                fontSize = 13.dp.asTextSize(),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = null,
                tint = MutedLabelColor,
                modifier = Modifier.size(18.dp),
            )
        }

        if (expanded) {
            DropdownMenu(
                expanded = true,
                onDismissRequest = { expanded = false },
                modifier = Modifier.heightIn(max = 300.dp),
            ) {
                items.forEachIndexed { index, label ->
                    val isSelected = index == selectedIndex
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = label,
                                color = if (isSelected) accent else colorResource(R.color.black),
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                        trailingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Done,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            expanded = false
                            onSelected(index)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RankSegmentedBar(
    rankS: Boolean,
    rankA: Boolean,
    rankB: Boolean,
    rankX: Boolean,
    accent: Color,
    onRankSChange: (Boolean) -> Unit,
    onRankAChange: (Boolean) -> Unit,
    onRankBChange: (Boolean) -> Unit,
    onRankXChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val segments = listOf(
        Triple("S", rankS, 1f) to { onRankSChange(!rankS) },
        Triple("A", rankA, 1f) to { onRankAChange(!rankA) },
        Triple("B", rankB, 1f) to { onRankBChange(!rankB) },
        Triple("C/D/E", rankX, 1.7f) to { onRankXChange(!rankX) },
    )

    Row(
        modifier = modifier
            .height(36.dp)
            .clip(PillShape)
            .border(1.dp, SubtleBorderColor, PillShape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        segments.forEachIndexed { index, (meta, onClick) ->
            val (label, selected, weight) = meta
            if (index > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(1.dp)
                        .background(SubtleBorderColor),
                )
            }
            Box(
                modifier = Modifier
                    .weight(weight)
                    .fillMaxHeight()
                    .background(if (selected) accent else Color.White)
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (selected) Color.White else MutedLabelColor,
                    fontSize = 13.dp.asTextSize(),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DropLogDateRangeDialog(
    initialStartDateText: String,
    initialEndDateText: String,
    onDismiss: () -> Unit,
    onConfirm: (startUtcMillis: Long, endUtcMillis: Long) -> Unit,
) {
    val initialStartUtc = remember(initialStartDateText) { parseDateTextToUtcMillis(initialStartDateText) }
    val initialEndUtc = remember(initialEndDateText) { parseDateTextToUtcMillis(initialEndDateText) }
    val pickerState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialStartUtc,
        initialSelectedEndDateMillis = initialEndUtc,
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = pickerState.selectedStartDateMillis != null,
                onClick = {
                    val start = pickerState.selectedStartDateMillis ?: return@TextButton
                    val end = pickerState.selectedEndDateMillis ?: start
                    onConfirm(start, end)
                },
            ) {
                Text(text = stringResource(R.string.dialog_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.dialog_cancel))
            }
        },
    ) {
        DateRangePicker(
            state = pickerState,
            title = null,
            showModeToggle = false,
            // The weight leaves room for the buttons when the window is short.
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(max = 460.dp)
                .padding(top = 12.dp),
        )
    }
}

private fun parseDateTextToUtcMillis(dateText: String): Long? {
    return try {
        val sdf = SimpleDateFormat("yyyy/MM/dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        sdf.parse(dateText)?.time
    } catch (_: Exception) {
        null
    }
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
