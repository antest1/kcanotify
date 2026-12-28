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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.antest1.kcanotify.viewmodel.EquipmentInfoViewModel
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.launch
import java.util.ArrayList
import java.util.HashMap
import java.util.concurrent.atomic.AtomicInteger

private val STAT_KEYS = listOf(
    "api_houg", "api_raig", "api_tyku", "api_souk", "api_tais", "api_baku",
    "api_houk", "api_saku", "api_houm", "api_leng", "api_cost", "api_distance",
)

@Composable
fun EquipmentInfoScreen(
    viewModel: EquipmentInfoViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val vibrator = remember(context) { KcaUtils.getVibrator(context) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val statLabels = remember(context) { buildStatLabels(context) }
    val summaryFormat = stringResource(R.string.equipinfo_summary)

    var rowItems by remember { mutableStateOf(viewModel.items.toList()) }
    var totalCount by remember { mutableIntStateOf(viewModel.totalCount) }
    var totalStars by remember { mutableIntStateOf(viewModel.starCount) }
    var filterCond by remember { mutableStateOf(viewModel.filterCond) }
    val filterActive = filterCond != "all"
    val totalTypeCount = remember(context) {
        var count = KcaApiData.T3_COUNT
        while (count > 0 && context.resources.getIdentifier("item_$count", "mipmap", context.packageName) == 0) {
            count--
        }
        count
    }
    val selectedTypeCount = remember(filterCond) {
        if (filterCond == "all") totalTypeCount else filterCond.split(",").count { it.isNotEmpty() }
    }
    // The view model outlives a recreation of the activity and keeps filtering by its query, so
    // the search bar starts from it.
    var query by remember { mutableStateOf(viewModel.searchQuery) }
    var expandedIds by remember { mutableStateOf(emptySet<Int>()) }
    var exportVisible by remember { mutableStateOf(false) }
    var exportText by remember { mutableStateOf("") }

    fun refreshFromViewModel() {
        rowItems = viewModel.items.toList()
        totalCount = viewModel.totalCount
        totalStars = viewModel.starCount
        scope.launch { listState.scrollToItem(0) }
    }

    fun applySearch(value: String) {
        query = value
        viewModel.setSearchQuery(value)
        viewModel.loadList()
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

    val filterLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.loadList()
            filterCond = viewModel.filterCond
            refreshFromViewModel()
        }
    }

    val countText = KcaUtils.format(
        context.getString(R.string.equipinfo_btn_total_format),
        totalCount,
    )
    val starText = KcaUtils.format(
        context.getString(R.string.equipinfo_btn_total_star_format),
        totalStars,
    )

    KcaScreen(
        title = stringResource(R.string.action_equipmentinfo),
        onBackClick = onBack,
        actions = {
            TextButton(
                onClick = {
                    exportText = viewModel.seikuukenData.toString()
                    exportVisible = true
                },
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
            ) {
                Text(
                    text = stringResource(R.string.action_export_fleetanalysis),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Normal,
                )
            }
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(5.dp),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                KcaSearchBar(
                    value = query,
                    onValueChange = ::applySearch,
                    placeholder = stringResource(R.string.equipinfo_search_hint),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .padding(bottom = 8.dp),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val accent = colorResource(R.color.colorAccent)
                    val filterLabel = if (filterActive) {
                        "${stringResource(R.string.equipinfo_filter)} ($selectedTypeCount/$totalTypeCount)"
                    } else {
                        stringResource(R.string.equipinfo_filter)
                    }
                    KcaChip(
                        text = filterLabel,
                        onClick = {
                            if (!exportVisible) {
                                filterLauncher.launch(
                                    Intent(context, EquipmentListFilterActivity::class.java)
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
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = countText,
                        color = Color(0xFF555555),
                        fontSize = 12.sp,
                        textAlign = TextAlign.End,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Text(
                        text = starText,
                        color = colorResource(R.color.itemlevel),
                        fontSize = 12.sp,
                        textAlign = TextAlign.End,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                ) {
                    items(
                        items = rowItems,
                        key = { it.get("api_id").asInt },
                    ) { item ->
                        val itemId = item.get("api_id").asInt
                        EquipmentRow(
                            item = item,
                            expanded = expandedIds.contains(itemId),
                            viewModel = viewModel,
                            statLabels = statLabels,
                            summaryFormat = summaryFormat,
                            onToggle = { id ->
                                expandedIds = if (expandedIds.contains(id)) {
                                    expandedIds - id
                                } else {
                                    expandedIds + id
                                }
                            },
                        )
                    }
                }
            }

            if (exportVisible) {
                ExportPanel(
                    content = exportText,
                    onDismiss = { exportVisible = false },
                    onCopy = { copyToClipboard(exportText) },
                    onOpen = {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://noro6.github.io/kc-web/#/manager"),
                            )
                        )
                    },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Row
// ---------------------------------------------------------------------------------------------

@Composable
private fun EquipmentRow(
    item: JsonObject,
    expanded: Boolean,
    viewModel: EquipmentInfoViewModel,
    statLabels: Map<String, String>,
    summaryFormat: String,
    onToggle: (Int) -> Unit,
) {
    val row = remember(item, statLabels) {
        buildEquipmentRow(item, viewModel.countInfo, statLabels)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colorResource(R.color.colorListItemBack)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onToggle(row.id) },
                )
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = row.idText,
                color = colorResource(R.color.grey),
                fontSize = 16.dp.asTextSize(),
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier
                    .widthIn(min = 36.dp)
                    .padding(vertical = 2.dp),
            )
            Image(
                painter = painterResource(row.iconRes),
                contentDescription = null,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(24.dp),
            )
            Text(
                text = row.name,
                color = colorResource(R.color.black),
                fontSize = 16.dp.asTextSize(),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
            Text(
                text = row.countText,
                color = colorResource(R.color.colorAccent),
                fontSize = 16.dp.asTextSize(),
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }

        if (expanded) {
            val detail = remember(item) {
                buildEquipmentDetail(
                    row = row,
                    countInfo = viewModel.countInfo,
                    shipEquipInfo = viewModel.shipEquipInfo,
                    summaryFormat = summaryFormat,
                )
            }
            EquipmentDetail(
                row = row,
                detail = detail,
                onCollapse = { onToggle(row.id) },
            )
        }
    }
}

@Composable
private fun EquipmentDetail(
    row: EquipmentRowData,
    detail: EquipmentDetailData,
    onCollapse: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colorResource(R.color.colorListItemDetailPanelBack))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCollapse,
            ),
    ) {
        DetailLine(R.color.lightgray)
        // `equipment_stat` has no line limit: a long stat list wraps.
        Text(
            text = row.statText,
            fontSize = 12.dp.asTextSize(),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        if (row.hasDistance) {
            DetailLine(R.color.lightgray)
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.text_api_cost),
                    fontSize = 12.dp.asTextSize(),
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = row.costText,
                    fontSize = 12.dp.asTextSize(),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.text_api_distance),
                    fontSize = 12.dp.asTextSize(),
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = row.distText,
                    fontSize = 12.dp.asTextSize(),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        DetailLine(R.color.lightgray)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 3.dp, end = 3.dp, top = 2.dp, bottom = 4.dp),
        ) {
            for (detailRow in detail.rows) {
                EquipmentCountRow(detailRow)
            }
        }
        DetailLine(R.color.grey)
        Text(
            text = detail.summaryText,
            color = colorResource(R.color.black),
            fontSize = 12.dp.asTextSize(),
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 5.dp),
        )
    }
}

@Composable
private fun EquipmentCountRow(row: EquipmentCountRowData) {
    val lvColor = colorResource(if (row.lv == 0) R.color.grey else R.color.itemlevel)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = row.lvText,
                color = lvColor,
                fontSize = 12.dp.asTextSize(),
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.width(40.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            if (row.showAlv) {
                val alvColor = colorResource(
                    when {
                        row.alv < 0 -> R.color.grey
                        row.alv < 4 -> R.color.itemalv1
                        else -> R.color.itemalv2
                    }
                )
                Text(
                    text = row.alvText,
                    color = alvColor,
                    fontSize = 12.dp.asTextSize(),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.width(40.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = row.shipsText,
                color = colorResource(R.color.grey),
                fontSize = 12.dp.asTextSize(),
                textAlign = TextAlign.Start,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp),
            )
        }
        Text(
            text = row.summaryText,
            color = colorResource(R.color.black),
            fontSize = 11.dp.asTextSize(),
            textAlign = TextAlign.End,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 5.dp),
        )
    }
}

@Composable
private fun DetailLine(colorRes: Int) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(colorResource(colorRes)),
    )
}

// ---------------------------------------------------------------------------------------------
// Export overlay
// ---------------------------------------------------------------------------------------------

@Composable
private fun ExportPanel(
    content: String,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onOpen: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
            // Touches on the panel must not reach the list behind it.
            .pointerInput(Unit) {}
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
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = stringResource(R.string.equipinfo_export_title),
                color = colorResource(R.color.colorAccent),
                fontSize = 18.sp,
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
        // `export_content` sits in a ScrollView, which measures it at the height of its text:
        // the JSON is shown and scrolls when it is long.
        Text(
            text = content,
            fontSize = 14.sp,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(4.dp),
        )
        KcaButton(
            text = stringResource(R.string.equipinfo_export_clipboard),
            onClick = onCopy,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
        )
        KcaTonalButton(
            text = stringResource(R.string.equipinfo_export_openpage2),
            onClick = onOpen,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Row models (presentation mapping of the old KcaEquipListViewAdpater)
// ---------------------------------------------------------------------------------------------

private data class EquipmentRowData(
    val id: Int,
    val idText: String,
    val name: String,
    val iconRes: Int,
    val countText: String,
    val statText: String,
    val hasDistance: Boolean,
    val costText: String,
    val distText: String,
    val isAircraft: Boolean,
    val totalCount: Int,
)

private data class EquipmentCountRowData(
    val lv: Int,
    val alv: Int,
    val lvText: String,
    val alvText: String,
    val showAlv: Boolean,
    val shipsText: String,
    val summaryText: String,
)

private data class EquipmentDetailData(
    val rows: List<EquipmentCountRowData>,
    val summaryText: String,
)

private data class ShipDetail(val text: String, val count: Int)

private fun buildEquipmentRow(
    item: JsonObject,
    countInfo: Map<String, AtomicInteger>,
    statLabels: Map<String, String>,
): EquipmentRowData {
    val id = item.get("api_id").asInt
    val type = item.getAsJsonArray("api_type")
    val type2 = type.get(2).asInt
    val type3 = type.get(3).asInt
    val total = totalCount(countInfo, id)
    val hasDistance = item.has("api_distance")

    return EquipmentRowData(
        id = id,
        idText = id.toString(),
        name = KcaApiData.getSlotItemTranslation(item.get("api_name").asString),
        iconRes = itemIconRes(type3),
        countText = KcaUtils.format("x%d", total),
        statText = buildStatText(item, type2, statLabels),
        hasDistance = hasDistance,
        costText = if (hasDistance) item.get("api_cost").asString else "",
        distText = if (hasDistance) item.get("api_distance").asString else "",
        isAircraft = KcaApiData.isItemAircraft(type2),
        totalCount = total,
    )
}

private fun buildStatText(
    item: JsonObject,
    type2: Int,
    statLabels: Map<String, String>,
): String {
    val parts = ArrayList<String>()
    for (key in STAT_KEYS) {
        if (key == "api_cost" || key == "api_distance") continue
        if (!item.has(key)) continue
        val value = item.get(key).asInt
        if (value == 0) continue
        parts.add(
            when {
                type2 == KcaApiData.T2_ITCP_FIGHTER &&
                        (key == "api_houm" || key == "api_houk") ->
                    KcaUtils.format("%s %d", statLabels.getValue(key + "2"), value)
                key == "api_leng" ->
                    KcaUtils.format("%s %s", statLabels.getValue(key), statLabels.getValue(key + value))
                else -> KcaUtils.format("%s %d", statLabels.getValue(key), value)
            }
        )
    }
    return parts.joinToString(" | ")
}

private fun buildEquipmentDetail(
    row: EquipmentRowData,
    countInfo: Map<String, AtomicInteger>,
    shipEquipInfo: JsonObject,
    summaryFormat: String,
): EquipmentDetailData {
    val rows = ArrayList<EquipmentCountRowData>()
    var equippedCount = 0

    fun addRow(key: String, lv: Int, alv: Int) {
        if (shipEquipInfo.has(key)) equippedCount += shipEquipInfo.getAsJsonArray(key).size()
        val count = countInfo.getValue(key).get()
        val ship = getShipDetail(shipEquipInfo, key)
        rows.add(
            EquipmentCountRowData(
                lv = lv,
                alv = alv,
                lvText = KcaUtils.format("★+%d", lv),
                alvText = KcaUtils.format("+%d", if (alv > 0) alv else 0),
                showAlv = row.isAircraft,
                shipsText = ship.text,
                summaryText = KcaUtils.format(
                    summaryFormat,
                    count,
                    ship.count,
                    count - ship.count,
                ),
            )
        )
    }

    for (lv in 0..10) {
        val keyNoAlv = KcaUtils.format("%d_%d_n", row.id, lv)
        if (countInfo.containsKey(keyNoAlv)) addRow(keyNoAlv, lv, -1)
        for (alv in 0..7) {
            val keyAlv = KcaUtils.format("%d_%d_%d", row.id, lv, alv)
            if (countInfo.containsKey(keyAlv)) addRow(keyAlv, lv, alv)
        }
    }

    return EquipmentDetailData(
        rows = rows,
        summaryText = KcaUtils.format(
            summaryFormat,
            row.totalCount,
            equippedCount,
            row.totalCount - equippedCount,
        ),
    )
}

private fun getShipDetail(shipEquipInfo: JsonObject, key: String): ShipDetail {
    val data = if (shipEquipInfo.has(key)) {
        shipEquipInfo.getAsJsonArray(key)
    } else {
        JsonArray()
    }
    val groups = HashMap<Int, Int>()
    for (element in data) {
        val shipId = element.asJsonObject.get("id").asInt
        groups[shipId] = (groups[shipId] ?: 0) + 1
    }

    val values = ArrayList<String>()
    var count = 0
    for (element in data) {
        val ship = element.asJsonObject
        val shipId = ship.get("id").asInt
        val kcId = ship.get("kc_id").asInt
        val lv = ship.get("lv").asInt
        val name = KcaApiData.getShipTranslation(ship.get("name").asString, kcId, false)
        val groupCount = groups.getValue(shipId)
        val value = KcaUtils.format("%s (Lv %d) x%d", name, lv, groupCount)
        if (!values.contains(value)) {
            values.add(value)
            count += groupCount
        }
    }

    return ShipDetail(
        text = if (values.isEmpty()) "-" else values.joinToString(", "),
        count = count,
    )
}

private fun totalCount(countInfo: Map<String, AtomicInteger>, itemId: Int): Int {
    var count = 0
    for ((key, value) in countInfo) {
        val id = key.substringBefore('_').toIntOrNull() ?: continue
        if (id == itemId) count += value.get()
    }
    return count
}

private fun buildStatLabels(context: Context): Map<String, String> {
    val labels = HashMap<String, String>()
    for (key in STAT_KEYS) {
        labels[key] = context.getString(KcaUtils.getId("text_$key", R.string::class.java))
    }
    labels["api_houm2"] = context.getString(R.string.text_api_houm2)
    labels["api_houk2"] = context.getString(R.string.text_api_houk2)
    for (index in 1..5) {
        labels["api_leng$index"] =
            context.getString(KcaUtils.getId("text_api_leng_$index", R.string::class.java))
    }
    return labels
}

private fun itemIconRes(type: Int): Int = try {
    KcaUtils.getId("item_$type", R.mipmap::class.java)
} catch (exception: Exception) {
    R.mipmap.item_0
}
