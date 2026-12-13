package com.antest1.kcanotify.ui.component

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antest1.kcanotify.R

data class IconFilterItem(
    val id: Int,
    val iconRes: Int,
)

/**
 * Shared equipment-type icon filter screen used by Akashi Filter and Equipment List Filter.
 *
 * Callers own their item source and preference persistence format (exclusion list vs inclusion
 * list) and pass the resolved [items] and [selectedIds] here.
 */
@Composable
fun KcaIconFilterScreen(
    title: String,
    items: List<IconFilterItem>,
    selectedIds: Set<Int>,
    onToggle: (Int) -> Unit,
    onSelectAll: () -> Unit,
    onSelectNone: () -> Unit,
    onReverse: () -> Unit,
    onBack: () -> Unit,
) {
    KcaScreen(
        title = title,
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
                modifier = Modifier.padding(bottom = 6.dp),
            )

            KcaBulkSelectionActions(
                selectedCount = selectedIds.size,
                totalCount = items.size,
                onSelectAll = onSelectAll,
                onSelectNone = onSelectNone,
                onReverse = onReverse,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
            )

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
                items(items, key = { it.id }) { item ->
                    IconFilterTile(
                        iconRes = item.iconRes,
                        selected = item.id in selectedIds,
                        onClick = { onToggle(item.id) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun IconFilterTile(
    iconRes: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .background(Color.White)
            .border(
                width = 2.dp,
                color = colorResource(
                    if (selected) R.color.colorAccent else R.color.lightgray
                ),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (iconRes != 0) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier
                    .padding(5.dp)
                    .fillMaxSize(),
            )
        }
    }
}
