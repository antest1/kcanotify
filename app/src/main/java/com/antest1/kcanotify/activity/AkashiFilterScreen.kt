package com.antest1.kcanotify.activity

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antest1.kcanotify.KcaApiData
import com.antest1.kcanotify.KcaConstants
import com.antest1.kcanotify.KcaUtils
import com.antest1.kcanotify.R
import com.antest1.kcanotify.ui.component.KcaBulkSelectionActions
import com.antest1.kcanotify.ui.component.KcaScreen

private val ROW_GROUPS = listOf(
    listOf(1, 2, 3, 4, 5, 6),
    listOf(7, 8, 9, 10, 11, 12),
    listOf(13, 15, 16, 17, 18, 19),
    listOf(20, 21, 22, 23, 24, 28),
    listOf(29, 30, 31, 32, 34, 36),
    listOf(37, 38, 42, 43, 44, 45),
    listOf(46, 49, 50, 52, 54, 57),
    listOf(58),
)

/** All improvable equipment types, in the order the XML groups declare them. */
private val ALL_EQUIP_TYPES = ROW_GROUPS.flatten()

@Composable
fun AkashiFilterScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var filtered by remember { mutableStateOf(loadFiltered(context)) }

    fun persist(newFiltered: Set<Int>) {
        filtered = newFiltered
        val data = if (newFiltered.isEmpty()) {
            "|"
        } else {
            newFiltered.sorted().joinToString("|", prefix = "|", postfix = "|")
        }
        KcaUtils.setPreferences(context, KcaConstants.PREF_AKASHI_FILTERLIST, data)
    }

    fun toggle(type: Int) {
        persist(
            if (type in filtered) filtered - type else filtered + type
        )
    }

    fun setAll(all: Boolean) {
        persist(if (all) emptySet() else KcaApiData.T3LIST_IMPROVABLE.toSet())
    }

    fun reverse() {
        persist(KcaApiData.T3LIST_IMPROVABLE.toSet() - filtered)
    }

    KcaScreen(
        title = stringResource(R.string.action_akashi_filter),
        onBackClick = onBack,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(5.dp),
        ) {
            Text(
                text = stringResource(R.string.filter_equip_title),
                fontSize = 15.sp,
                color = colorResource(R.color.colorAccent),
                modifier = Modifier.padding(bottom = 4.dp),
            )

            // Adaptive grid: the same dynamically sized grid the equipment list filter uses
            // (more columns on wider windows), filling the remaining height.
            LazyVerticalGrid(
                columns = GridCells.Adaptive(45.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(colorResource(R.color.colorAkashiEquipFilterPanel)),
                contentPadding = PaddingValues(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(ALL_EQUIP_TYPES) { type ->
                    EquipFilterButton(
                        type = type,
                        enabled = type !in filtered,
                        onClick = { toggle(type) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f),
                    )
                }
            }

            KcaBulkSelectionActions(
                onSelectAll = { setAll(true) },
                onSelectNone = { setAll(false) },
                onReverse = { reverse() },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun EquipFilterButton(
    type: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val mipmapId = remember(type, context) {
        context.resources.getIdentifier(
            "item_$type",
            "mipmap",
            context.packageName,
        )
    }
    Box(
        modifier = modifier
            .background(Color.White)
            .border(
                width = 2.dp,
                color = colorResource(
                    if (enabled) R.color.colorAccent else R.color.lightgray
                ),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (mipmapId != 0) {
            Image(
                painter = painterResource(mipmapId),
                contentDescription = null,
                modifier = Modifier
                    .padding(5.dp)
                    .fillMaxSize(),
            )
        }
    }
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
