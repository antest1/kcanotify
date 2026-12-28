package com.antest1.kcanotify.activity

import android.content.Context
import android.text.InputType
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antest1.kcanotify.KcaApiData
import com.antest1.kcanotify.KcaConstants
import com.antest1.kcanotify.KcaUtils
import com.antest1.kcanotify.R
import com.antest1.kcanotify.ui.component.KcaCheckBox
import com.antest1.kcanotify.ui.component.KcaPlainEditText
import com.antest1.kcanotify.ui.component.KcaScreen
import com.antest1.kcanotify.ui.component.KcaSpinner
import com.antest1.kcanotify.viewmodel.ShipInfoViewModel

private const val FILTER_ROW_HEIGHT_DP = 45

private data class FilterCriterion(
    val idx: Int,
    val op: Int,
    val value: String,
)

@Composable
fun ShipInfoFilterScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    val fieldItems = remember { context.resources.getStringArray(R.array.ship_filt_array).toList() }
    val opItems = remember { context.resources.getStringArray(R.array.ship_operations).toList() }

    var specialEquips by remember {
        mutableStateOf(loadKeySet(context, KcaConstants.PREF_SHIPINFO_SPEQUIPS))
    }
    var shipStatus by remember {
        mutableStateOf(loadKeySet(context, KcaConstants.PREF_SHIPINFO_SHIPSTAT))
    }
    var shipNat by remember {
        mutableStateOf(loadKeySet(context, KcaConstants.PREF_SHIPINFO_SHIPNAT))
    }

    fun toggleSet(prefKey: String, current: Set<String>, key: String): Set<String> {
        val next = if (key in current) current - key else current + key
        KcaUtils.setPreferences(context, prefKey, next.joinToString(","))
        return next
    }

    val criteria = remember {
        mutableStateListOf<FilterCriterion>().apply {
            val pref = KcaUtils.getStringPreferences(
                context,
                KcaConstants.PREF_SHIPINFO_FILTCOND,
            )
            pref.split("|").forEach { part ->
                if (part.isNotEmpty()) {
                    val values = part.split(",", limit = 3)
                    add(
                        FilterCriterion(
                            idx = values.getOrNull(0)?.toIntOrNull() ?: 0,
                            op = values.getOrNull(1)?.toIntOrNull() ?: 0,
                            value = values.getOrNull(2) ?: "",
                        )
                    )
                }
            }
            add(FilterCriterion(0, 0, ""))
        }
    }

    fun filterData(): String {
        val data = criteria.dropLast(1)
            .map { "${it.idx},${it.op},${it.value}" }
            .filter { !it.endsWith(",") }
        return if (data.isEmpty()) "|" else data.joinToString("|", prefix = "|", postfix = "|")
    }

    fun persistCriteria() {
        KcaUtils.setPreferences(
            context,
            KcaConstants.PREF_SHIPINFO_FILTCOND,
            filterData(),
        )
    }

    fun update(index: Int, transform: (FilterCriterion) -> FilterCriterion) {
        val updated = transform(criteria[index])
        // The spinners also report their selection when they are created: nothing to save then.
        if (updated == criteria[index]) return
        criteria[index] = updated
        persistCriteria()
    }

    fun addRemove(index: Int) {
        if (index == criteria.lastIndex) {
            criteria.add(FilterCriterion(0, 0, ""))
            persistCriteria()
        } else if (criteria.size > 1) {
            criteria.removeAt(index)
            persistCriteria()
        }
    }

    fun onFieldSelected(index: Int, position: Int) {
        val key = ShipInfoViewModel.getFilterKeyIndex(position)
        if (key != criteria[index].idx) {
            update(index) {
                it.copy(
                    idx = key,
                    op = if (ShipInfoViewModel.isBoolean(key)) 0 else it.op,
                    value = "",
                )
            }
        }
    }

    val countText = KcaUtils.format(
        context.getString(R.string.shipinfo_criteria_count),
        criteria.size - 1,
    )

    KcaScreen(
        title = stringResource(R.string.shipinfo_btn_filter),
        onBackClick = onBack,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            // Exclusions.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp),
            ) {
                SectionLabel(stringResource(R.string.ship_exclude_label))
                KcaCheckBox(
                    text = stringResource(R.string.ship_exclude_type1),
                    checked = "type1" in shipStatus,
                    onCheckedChange = {
                        shipStatus = toggleSet(
                            KcaConstants.PREF_SHIPINFO_SHIPSTAT,
                            shipStatus,
                            "type1",
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    textSizeDp = 16f,
                )
                KcaCheckBox(
                    text = stringResource(R.string.ship_exclude_type2),
                    checked = "type2" in shipStatus,
                    onCheckedChange = {
                        shipStatus = toggleSet(
                            KcaConstants.PREF_SHIPINFO_SHIPSTAT,
                            shipStatus,
                            "type2",
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    textSizeDp = 16f,
                )
            }

            // Special equipment.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp),
            ) {
                SectionLabel(stringResource(R.string.ship_stat_equip_stype_label))
                for (row in SPECIAL_EQUIP_ROWS) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        row.forEach { key ->
                            KcaCheckBox(
                                text = stringResource(
                                    context.resources.getIdentifier(
                                        "ship_stat_equip_$key",
                                        "string",
                                        context.packageName,
                                    )
                                ),
                                checked = key in specialEquips,
                                onCheckedChange = {
                                    specialEquips = toggleSet(
                                        KcaConstants.PREF_SHIPINFO_SPEQUIPS,
                                        specialEquips,
                                        key,
                                    )
                                },
                                modifier = Modifier.weight(1f),
                                textSizeDp = 16f,
                            )
                        }
                        repeat(COLUMNS_PER_ROW - row.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // Nationality. The XML section lacks the side margins the other sections have; align
            // it with them so the header and checkboxes line up.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp),
            ) {
                SectionLabel(stringResource(R.string.ship_nat_label))
                for (row in NATIONALITY_ROWS) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        row.forEach { index ->
                            val key = "nat$index"
                            KcaCheckBox(
                                text = stringResource(
                                    context.resources.getIdentifier(
                                        key,
                                        "string",
                                        context.packageName,
                                    )
                                ),
                                checked = key in shipNat,
                                onCheckedChange = {
                                    shipNat = toggleSet(
                                        KcaConstants.PREF_SHIPINFO_SHIPNAT,
                                        shipNat,
                                        key,
                                    )
                                },
                                modifier = Modifier.weight(1f),
                                textSizeDp = 16f,
                            )
                        }
                        repeat(3 - row.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Text(
                text = countText,
                fontSize = 14.sp,
                modifier = Modifier.padding(start = 5.dp, top = 5.dp),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(5.dp),
            ) {
                criteria.forEachIndexed { index, criterion ->
                    CriterionRow(
                        criterion = criterion,
                        addRow = index == criteria.lastIndex,
                        fieldItems = fieldItems,
                        opItems = opItems,
                        onFieldSelected = { position -> onFieldSelected(index, position) },
                        onOpSelected = { op ->
                            update(index) { it.copy(op = op) }
                        },
                        onBooleanChange = { checked ->
                            update(index) {
                                it.copy(op = if (checked) 3 else 0, value = "0")
                            }
                        },
                        onValueChange = { value ->
                            update(index) { it.copy(value = value) }
                        },
                        onAddRemove = { addRemove(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = colorResource(R.color.colorAccent),
    )
}

@Composable
private fun CriterionRow(
    criterion: FilterCriterion,
    addRow: Boolean,
    fieldItems: List<String>,
    opItems: List<String>,
    onFieldSelected: (Int) -> Unit,
    onOpSelected: (Int) -> Unit,
    onBooleanChange: (Boolean) -> Unit,
    onValueChange: (String) -> Unit,
    onAddRemove: () -> Unit,
) {
    val context = LocalContext.current
    val isBoolean = ShipInfoViewModel.isBoolean(criterion.idx)
    val isList = ShipInfoViewModel.isList(criterion.idx)
    val listItems = remember(criterion.idx) { listItems(context, criterion.idx) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(FILTER_ROW_HEIGHT_DP.dp)
            .background(
                if (addRow) colorResource(R.color.colorStatSortCurrentBack) else Color.Transparent
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KcaSpinner(
            items = fieldItems,
            selectedIndex = ShipInfoViewModel.getFilterIndexByKey(criterion.idx)
                .coerceIn(0, fieldItems.size - 1),
            onSelected = onFieldSelected,
            modifier = Modifier
                .weight(2.5f)
                .fillMaxHeight(),
        )
        if (isBoolean) {
            Row(
                modifier = Modifier
                    .weight(3f)
                    .fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KcaCheckBox(
                    text = "",
                    checked = criterion.op > 0,
                    onCheckedChange = onBooleanChange,
                    textSizeDp = 16f,
                )
                Spacer(modifier = Modifier.weight(1f))
            }
        } else {
            Row(
                modifier = Modifier
                    .weight(3f)
                    .fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KcaSpinner(
                    items = opItems,
                    selectedIndex = criterion.op.coerceIn(0, opItems.size - 1),
                    onSelected = onOpSelected,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                if (isList) {
                    val selectedCount = criterion.value
                        .split("_")
                        .count { it.isNotEmpty() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable {
                                showListDialog(context, criterion.idx, criterion.value) {
                                    onValueChange(it)
                                }
                            },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = "$selectedCount/${listItems.size}",
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    KcaPlainEditText(
                        value = criterion.value,
                        onValueChange = onValueChange,
                        hint = "",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        inputType = if (ShipInfoViewModel.isNumeric(criterion.idx)) {
                            InputType.TYPE_CLASS_NUMBER
                        } else {
                            InputType.TYPE_CLASS_TEXT
                        },
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .size(30.dp)
                .background(colorResource(R.color.colorBtn))
                .clickable(onClick = onAddRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(
                    if (addRow) R.drawable.ic_add_circle else R.drawable.ic_remove_circle
                ),
                contentDescription = null,
                tint = colorResource(R.color.colorBtnText),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private val SPECIAL_EQUIP_ROWS = listOf(
    listOf("stype1", "stype2"),
    listOf("stype3", "stype4"),
    listOf("stype5"),
)

private const val COLUMNS_PER_ROW = 2

private val NATIONALITY_ROWS = listOf(
    listOf(1, 2, 3),
    listOf(4, 5, 6),
    listOf(7, 8, 9),
    listOf(10, 11, 12),
)

private fun loadKeySet(context: Context, prefKey: String): Set<String> {
    val pref = KcaUtils.getStringPreferences(context, prefKey)
    return pref.split(",").filter { it.isNotEmpty() }.toSet()
}

private fun listItems(context: Context, idx: Int): List<String> = when (idx) {
    2 -> {
        val list = ArrayList<String>()
        for (i in 1 until KcaApiData.getShipTypeSize()) {
            val value = KcaApiData.getShipTypeAbbr(i)
            if (value.isNotEmpty()) list.add(value)
        }
        list
    }
    5 -> {
        val list = ArrayList<String>()
        list.add(context.getString(R.string.ship_fleet_0))
        for (i in 0 until 4) {
            list.add(KcaUtils.format(context.getString(R.string.fleet_format), i + 1))
        }
        list
    }
    7 -> (0 until 4).map {
        context.getString(
            context.resources.getIdentifier(
                "ship_hp_$it",
                "string",
                context.packageName,
            )
        )
    }
    21 -> listOf(
        context.getString(R.string.speed_slow),
        context.getString(R.string.speed_fast),
        context.getString(R.string.speed_fastplus),
        context.getString(R.string.speed_superfast),
    )
    23 -> {
        val list = ArrayList<String>()
        list.add(context.getString(R.string.ship_tag_none))
        for (i in 1..KcaApiData.TAG_COUNT) {
            list.add(
                context.getString(R.string.ship_tag_prefix) + i.toString()
            )
        }
        list
    }
    else -> emptyList()
}

private fun showListDialog(
    context: Context,
    idx: Int,
    currentValue: String,
    onValueSelected: (String) -> Unit,
) {
    val items = listItems(context, idx)
    if (items.isEmpty()) return
    val fnc = when (idx) {
        2 -> 1
        21 -> 2
        else -> 0
    }
    val selected = currentValue
        .split("_")
        .mapNotNull { it.toIntOrNull() }
        .map { realPosition(fnc, it) }
        .filter { it in items.indices }
        .toMutableList()
    val checked = BooleanArray(items.size) { it in selected }

    AlertDialog.Builder(context)
        .setTitle(context.getString(R.string.shipinfo_filt_list_dialog_title))
        .setMultiChoiceItems(items.toTypedArray(), checked) { _, which, isChecked ->
            if (isChecked) {
                if (!selected.contains(which)) selected.add(which)
            } else {
                selected.remove(Integer.valueOf(which))
            }
        }
        .setPositiveButton(context.getString(R.string.dialog_ok)) { _, _ ->
            val values = selected.sorted().map { position ->
                when (fnc) {
                    1 -> if (position == 22) KcaApiData.STYPE_CVE else position + 1
                    2 -> (position + 1) * 5
                    else -> position
                }
            }
            onValueSelected(values.joinToString("_"))
        }
        .setNegativeButton(context.getString(R.string.dialog_cancel), null)
        .show()
}

private fun realPosition(fnc: Int, value: Int): Int = when (fnc) {
    1 -> if (value == KcaApiData.STYPE_CVE) 22 else value - 1
    2 -> (value - 1) / 5
    else -> value
}
