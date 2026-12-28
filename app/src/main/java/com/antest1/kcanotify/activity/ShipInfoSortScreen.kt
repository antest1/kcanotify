package com.antest1.kcanotify.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antest1.kcanotify.KcaConstants
import com.antest1.kcanotify.KcaUtils
import com.antest1.kcanotify.R
import com.antest1.kcanotify.ui.component.KcaCheckBox
import com.antest1.kcanotify.ui.component.KcaScreen
import com.antest1.kcanotify.ui.component.KcaSpinner
import com.antest1.kcanotify.viewmodel.ShipInfoViewModel

private const val SORT_ROW_HEIGHT_DP = 45

private data class SortCriterion(
    val key: Int,
    val descending: Boolean,
)

@Composable
fun ShipInfoSortScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val statValues = remember { context.resources.getStringArray(R.array.ship_stat_array).toList() }

    val criteria = remember {
        mutableStateListOf<SortCriterion>().apply {
            val pref = KcaUtils.getStringPreferences(context, KcaConstants.PREF_SHIPINFO_SORTKEY)
            pref.split("|").forEach { part ->
                if (part.isNotEmpty()) {
                    val values = part.split(",")
                    val key = values.getOrNull(0)?.toIntOrNull() ?: 0
                    val desc = values.getOrNull(1)?.toBooleanStrictOrNull() ?: false
                    add(SortCriterion(key, desc))
                }
            }
            add(SortCriterion(0, false))
        }
    }

    fun persist() {
        val data = if (criteria.size == 1) {
            "|"
        } else {
            criteria.dropLast(1).joinToString("|", prefix = "|", postfix = "|") {
                "${it.key},${it.descending}"
            }
        }
        KcaUtils.setPreferences(context, KcaConstants.PREF_SHIPINFO_SORTKEY, data)
    }

    fun update(index: Int, transform: (SortCriterion) -> SortCriterion) {
        val updated = transform(criteria[index])
        // The spinners also report their selection when they are created: nothing to save then.
        if (updated == criteria[index]) return
        criteria[index] = updated
        persist()
    }

    fun addRemove(index: Int) {
        if (index == criteria.lastIndex) {
            criteria.add(SortCriterion(0, false))
            persist()
        } else if (criteria.size > 2) {
            criteria.removeAt(index)
            persist()
        }
    }

    val countText = KcaUtils.format(
        context.getString(R.string.shipinfo_criteria_count),
        criteria.size - 1,
    )

    KcaScreen(
        title = stringResource(R.string.shipinfo_btn_sort),
        onBackClick = onBack,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = countText,
                fontSize = 14.sp,
                modifier = Modifier.padding(start = 5.dp, top = 5.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(5.dp),
            ) {
                criteria.forEachIndexed { index, criterion ->
                    SortRow(
                        criterion = criterion,
                        addRow = index == criteria.lastIndex,
                        items = statValues,
                        onKeySelected = { position ->
                            val key = ShipInfoViewModel.getSortKeyIndex(position)
                            if (key != criterion.key) {
                                update(index) { it.copy(key = key) }
                            }
                        },
                        onDescChange = { checked ->
                            update(index) { it.copy(descending = checked) }
                        },
                        onAddRemove = { addRemove(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SortRow(
    criterion: SortCriterion,
    addRow: Boolean,
    items: List<String>,
    onKeySelected: (Int) -> Unit,
    onDescChange: (Boolean) -> Unit,
    onAddRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(SORT_ROW_HEIGHT_DP.dp)
            .background(
                if (addRow) colorResource(R.color.colorStatSortCurrentBack) else Color.Transparent
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KcaSpinner(
            items = items,
            selectedIndex = ShipInfoViewModel.getSortIndexByKey(criterion.key)
                .coerceIn(0, items.size - 1),
            onSelected = onKeySelected,
            modifier = Modifier
                .weight(4f)
                .fillMaxHeight()
                .padding(end = 4.dp),
        )
        KcaCheckBox(
            text = stringResource(
                if (criterion.descending) {
                    R.string.shipinfo_sort_desc
                } else {
                    R.string.shipinfo_sort_asc
                }
            ),
            checked = criterion.descending,
            onCheckedChange = onDescChange,
            textSizeDp = 14f,
        )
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
