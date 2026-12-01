package com.antest1.kcanotify.activity

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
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

private const val GRID_CELL_DP = 36

@Composable
fun EquipmentListFilterScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    val icons = remember {
        val list = ArrayList<Int>(KcaApiData.T3_COUNT)
        for (i in 0 until KcaApiData.T3_COUNT) {
            list.add(
                context.resources.getIdentifier("item_${i + 1}", "mipmap", context.packageName)
            )
        }
        while (list.isNotEmpty() && list.last() == 0) {
            list.removeAt(list.lastIndex)
        }
        list
    }

    var selected by remember {
        mutableStateOf(loadSelection(context, icons.size))
    }

    fun persist(next: Set<Int>) {
        val data = if (next.size == icons.size) "all" else next.joinToString(",")
        KcaUtils.setPreferences(context, KcaConstants.PREF_EQUIPINFO_FILTCOND, data)
        selected = next
    }

    fun toggle(index: Int) {
        persist(if (index in selected) selected - index else selected + index)
    }

    KcaScreen(
        title = stringResource(R.string.equipinfo_filter),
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
            KcaBulkSelectionActions(
                onSelectAll = { persist(icons.indices.toSet()) },
                onSelectNone = { persist(emptySet()) },
                onReverse = { persist(icons.indices.toSet() - selected) },
                modifier = Modifier.fillMaxWidth(),
            )
            LazyVerticalGrid(
                columns = GridCells.Adaptive(GRID_CELL_DP.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 5.dp)
                    .background(colorResource(R.color.colorFairySelectPanel)),
                contentPadding = PaddingValues(5.dp),
                horizontalArrangement = Arrangement.Start,
                verticalArrangement = Arrangement.Top,
            ) {
                items(icons.size) { index ->
                    Box(
                        modifier = Modifier
                            .size(GRID_CELL_DP.dp)
                            .background(Color.White)
                            .border(
                                width = 2.dp,
                                color = colorResource(
                                    if (index in selected) {
                                        R.color.colorAccent
                                    } else {
                                        R.color.lightgray
                                    }
                                ),
                            )
                            .clickable { toggle(index) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (icons[index] != 0) {
                            Image(
                                painter = painterResource(icons[index]),
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(6.dp)
                                    .fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun loadSelection(
    context: android.content.Context,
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
