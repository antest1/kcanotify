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
fun AkashiFilterScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    val items = remember(context) {
        KcaApiData.T3LIST_IMPROVABLE.map { type ->
            IconFilterItem(
                id = type,
                iconRes = context.resources.getIdentifier("item_$type", "mipmap", context.packageName),
            )
        }
    }
    val allIds = remember { KcaApiData.T3LIST_IMPROVABLE.toSet() }
    var filtered by remember { mutableStateOf(loadFiltered(context)) }
    val selectedIds = remember(filtered, allIds) { allIds - filtered }

    fun persist(newFiltered: Set<Int>) {
        filtered = newFiltered
        val data = if (newFiltered.isEmpty()) {
            "|"
        } else {
            newFiltered.sorted().joinToString("|", prefix = "|", postfix = "|")
        }
        KcaUtils.setPreferences(context, KcaConstants.PREF_AKASHI_FILTERLIST, data)
    }

    KcaIconFilterScreen(
        title = stringResource(R.string.action_akashi_filter),
        items = items,
        selectedIds = selectedIds,
        onToggle = { type ->
            persist(if (type in filtered) filtered - type else filtered + type)
        },
        onSelectAll = { persist(emptySet()) },
        onSelectNone = { persist(allIds) },
        onReverse = { persist(allIds - filtered) },
        onBack = onBack,
    )
}

private fun loadFiltered(context: Context): Set<Int> {
    val data = KcaUtils.getStringPreferences(context, KcaConstants.PREF_AKASHI_FILTERLIST)
    val result = mutableSetOf<Int>()
    for (token in data.split("|")) {
        if (token.isEmpty()) continue
        token.toIntOrNull()?.let { type ->
            if (type in KcaApiData.T3LIST_IMPROVABLE) result.add(type)
        }
    }
    return result
}
