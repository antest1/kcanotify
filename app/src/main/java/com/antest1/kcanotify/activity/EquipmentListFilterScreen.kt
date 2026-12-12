package com.antest1.kcanotify.activity

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.antest1.kcanotify.KcaApiData
import com.antest1.kcanotify.KcaConstants
import com.antest1.kcanotify.KcaUtils
import com.antest1.kcanotify.R
import com.antest1.kcanotify.ui.component.IconFilterItem
import com.antest1.kcanotify.ui.component.KcaIconFilterScreen

@Composable
fun EquipmentListFilterScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    val items = remember(context) {
        val list = ArrayList<IconFilterItem>(KcaApiData.T3_COUNT)
        for (i in 0 until KcaApiData.T3_COUNT) {
            list.add(
                IconFilterItem(
                    id = i,
                    iconRes = context.resources.getIdentifier("item_${i + 1}", "mipmap", context.packageName),
                )
            )
        }
        while (list.isNotEmpty() && list.last().iconRes == 0) {
            list.removeAt(list.lastIndex)
        }
        list
    }
    val allIds = remember(items) { items.indices.toSet() }
    var selected by remember { mutableStateOf(loadSelection(context, items.size)) }

    fun persist(next: Set<Int>) {
        val data = if (next.size == items.size) "all" else next.joinToString(",")
        KcaUtils.setPreferences(context, KcaConstants.PREF_EQUIPINFO_FILTCOND, data)
        selected = next
    }

    KcaIconFilterScreen(
        title = stringResource(R.string.equipinfo_filter),
        items = items,
        selectedIds = selected,
        onToggle = { index ->
            persist(if (index in selected) selected - index else selected + index)
        },
        onSelectAll = { persist(allIds) },
        onSelectNone = { persist(emptySet()) },
        onReverse = { persist(allIds - selected) },
        onBack = onBack,
    )
}

private fun loadSelection(
    context: Context,
    count: Int,
): Set<Int> {
    val pref = KcaUtils.getStringPreferences(
        context,
        KcaConstants.PREF_EQUIPINFO_FILTCOND,
    )
    return when {
        pref == "all" -> (0 until count).toSet()
        pref.isEmpty() -> emptySet()
        else -> pref.split(",")
            .mapNotNull { it.toIntOrNull() }
            .filter { it in 0 until count }
            .toSet()
    }
}
