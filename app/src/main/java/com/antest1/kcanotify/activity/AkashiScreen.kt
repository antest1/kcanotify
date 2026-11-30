package com.antest1.kcanotify.activity

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antest1.kcanotify.KcaUtils
import com.antest1.kcanotify.R
import com.antest1.kcanotify.ui.component.KcaScreen
import com.antest1.kcanotify.ui.theme.asTextSize
import com.antest1.kcanotify.viewmodel.AkashiViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun AkashiScreen(
    viewModel: AkashiViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current

    val calendar = KcaUtils.getJapanCalendarInstance()
    val initialDay = calendar.get(Calendar.DAY_OF_WEEK) - 1
    var currentDay by remember { mutableIntStateOf(initialDay) }
    var isSafeChecked by remember { mutableStateOf(false) }
    var isStarChecked by remember { mutableStateOf(viewModel.isStarChecked()) }
    var filterActive by remember { mutableStateOf(viewModel.isFilterActive()) }
    var rowItems by remember { mutableStateOf(emptyList<com.antest1.kcanotify.KcaAkashiListViewItem>()) }

    val dmatCount by remember { mutableStateOf(viewModel.getMaterialCount(6) ?: "0") }
    val smatCount by remember { mutableStateOf(viewModel.getMaterialCount(7) ?: "0") }

    fun reloadList() {
        rowItems = viewModel.buildAkashiList(currentDay, isSafeChecked, isStarChecked)
        filterActive = viewModel.isFilterActive()
    }

    val filterLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            reloadList()
        }
    }

    LaunchedEffect(Unit) {
        reloadList()
    }

    val dateFormatter = SimpleDateFormat("yyyy/MM/dd", Locale.ENGLISH)

    KcaScreen(
        title = context.getString(R.string.action_akashi),
        onBackClick = onBack,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            InfoStrip(context, viewModel, currentDay)
            Divider()
            FilterPanel(
                context = context,
                currentDay = currentDay,
                isSafeChecked = isSafeChecked,
                isStarChecked = isStarChecked,
                filterActive = filterActive,
                onDaySelected = { day -> currentDay = day; reloadList() },
                onUnsafeClick = { isSafeChecked = false; reloadList() },
                onSafeClick = { isSafeChecked = true; reloadList() },
                onStarClick = { isStarChecked = !isStarChecked; viewModel.setStarChecked(isStarChecked); reloadList() },
                onFilterClick = { filterLauncher.launch(Intent(context, com.antest1.kcanotify.activity.AkashiFilterActivity::class.java)) },
            )
            Divider()
            AkashiList(
                items = rowItems,
                isSafeChecked = isSafeChecked,
                isStarred = { viewModel.isStarred(it) },
                onItemClick = { equipId, itemInfo ->
                    val intent = Intent(context, com.antest1.kcanotify.AkashiDetailActivity::class.java)
                    intent.putExtra("item_id", equipId)
                    intent.putExtra("item_info", itemInfo)
                    context.startActivity(intent)
                },
                onStarClick = { equipId ->
                    viewModel.toggleStar(equipId)
                    reloadList()
                },
            )
        }
    }
}

@Composable
private fun InfoStrip(
    context: Context,
    viewModel: AkashiViewModel,
    currentDay: Int,
) {
    val dateFormatter = SimpleDateFormat("yyyy/MM/dd", Locale.ENGLISH)
    val c = Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Tokyo"), java.util.Locale.JAPAN)
    c.setFirstDayOfWeek(Calendar.MONDAY)
    val dateText = KcaUtils.format(
        "%s (%s)",
        dateFormatter.format(c.time),
        context.getString(KcaUtils.getId("akashi_term_day_$currentDay", R.string::class.java))
    )
    val dmatCount = viewModel.getMaterialCount(6) ?: "0"
    val smatCount = viewModel.getMaterialCount(7) ?: "0"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = dateText,
                fontSize = 14.dp.asTextSize(),
            )
            Spacer(modifier = Modifier.weight(1f))
            MaterialIconRow(
                iconRes = R.mipmap.icon_dmat,
                count = dmatCount,
                countColor = R.color.colorConsumableDevmat,
            )
            Spacer(modifier = Modifier.width(10.dp))
            MaterialIconRow(
                iconRes = R.mipmap.icon_smat,
                count = smatCount,
                countColor = R.color.colorConsumableScrew,
            )
        }
    }
}

@Composable
private fun MaterialIconRow(
    iconRes: Int,
    count: String,
    countColor: Int,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = count,
            color = colorResource(countColor),
            fontSize = 14.dp.asTextSize(),
        )
    }
}

@Composable
private fun Divider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(colorResource(R.color.colorAccent)),
    )
}

private val SegmentOutlineColor = Color(0xFF9E9E9E)

@Composable
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
private fun FilterPanel(
    context: Context,
    currentDay: Int,
    isSafeChecked: Boolean,
    isStarChecked: Boolean,
    filterActive: Boolean,
    onDaySelected: (Int) -> Unit,
    onUnsafeClick: () -> Unit,
    onSafeClick: () -> Unit,
    onStarClick: () -> Unit,
    onFilterClick: () -> Unit,
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Filter settings first, with the filter icon.
        AkashiChip(
            label = context.getString(R.string.aa_btn_filter),
            selected = filterActive,
            onClick = onFilterClick,
            leadingIcon = R.drawable.ic_filter_list,
        )
        AkashiGroupSeparator()
        // Favourite-only filter (Material star icon).
        AkashiStarChip(checked = isStarChecked, onClick = onStarClick)
        AkashiGroupSeparator()
        // Improvement mode.
        AkashiChip(
            label = context.getString(R.string.aa_btn_safe_state0),
            selected = !isSafeChecked,
            onClick = onUnsafeClick,
        )
        AkashiChip(
            label = context.getString(R.string.aa_btn_safe_state1),
            selected = isSafeChecked,
            onClick = onSafeClick,
        )
        AkashiGroupSeparator()
        // Day of the week, kept together as one wrapping group.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (day in 0 until 7) {
                // Keep the day chips compact with 2-letter labels (Su, Mo, ...).
                AkashiChip(
                    label = context.getString(
                        KcaUtils.getId("akashi_term_day_$day", R.string::class.java)
                    ).take(2),
                    selected = day == currentDay,
                    onClick = { onDaySelected(day) },
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun FlowRowScope.AkashiGroupSeparator() {
    Box(
        modifier = Modifier
            .align(Alignment.CenterVertically)
            .width(1.dp)
            .height(24.dp)
            .background(SegmentOutlineColor),
    )
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun AkashiChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: Int? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(text = label)
        },
        leadingIcon = leadingIcon?.let { res ->
            {
                Icon(
                    painter = painterResource(res),
                    contentDescription = null,
                )
            }
        },
        colors = akashiChipColors(),
        border = akashiChipBorder(selected),
    )
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun AkashiStarChip(
    checked: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = checked,
        onClick = onClick,
        label = {
            Icon(
                painter = painterResource(
                    if (checked) R.drawable.ic_star_filled else R.drawable.ic_star_outline
                ),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        },
        colors = akashiChipColors(),
        border = akashiChipBorder(checked),
    )
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun akashiChipColors(): SelectableChipColors =
    FilterChipDefaults.filterChipColors(
        containerColor = Color.Transparent,
        labelColor = colorResource(R.color.colorBtnText),
        selectedContainerColor = colorResource(R.color.colorAccent),
        selectedLabelColor = Color.White,
    )

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun akashiChipBorder(selected: Boolean): BorderStroke =
    FilterChipDefaults.filterChipBorder(
        enabled = true,
        selected = selected,
        borderColor = SegmentOutlineColor,
        selectedBorderColor = colorResource(R.color.colorAccent),
        borderWidth = 1.dp,
        selectedBorderWidth = 1.dp,
    )

@Composable
private fun AkashiList(
    items: List<com.antest1.kcanotify.KcaAkashiListViewItem>,
    isSafeChecked: Boolean,
    isStarred: (Int) -> Boolean,
    onItemClick: (Int, String) -> Unit,
    onStarClick: (Int) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .padding(horizontal = 4.dp),
    ) {
        itemsIndexed(items) { index, item ->
            AkashiRow(
                item = item,
                index = index,
                isSafeChecked = isSafeChecked,
                isStarred = isStarred,
                onItemClick = onItemClick,
                onStarClick = onStarClick,
            )
            if (index < items.lastIndex) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color(0xFFDFD9E0)),
                )
            }
        }
    }
}

@Composable
private fun AkashiRow(
    item: com.antest1.kcanotify.KcaAkashiListViewItem,
    index: Int,
    isSafeChecked: Boolean,
    isStarred: (Int) -> Boolean,
    onItemClick: (Int, String) -> Unit,
    onStarClick: (Int) -> Unit,
) {
    val equipId = item.getEquipId()
    val itemInfo = item.getEquipImprovementData().toString()
    val starred = isStarred(equipId)

    val materialColor = colorResource(
        if (isSafeChecked) R.color.colorAkashiGtdMaterial else R.color.colorAkashiNormalMaterial
    )
    val screwColor = colorResource(
        if (isSafeChecked) R.color.colorAkashiGtdScrew else R.color.colorAkashiNormalScrew
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onItemClick(equipId, itemInfo) },
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(item.getEquipIconMipmap()),
                    contentDescription = null,
                    modifier = Modifier.size(30.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = item.getEquipName(),
                    fontSize = 14.dp.asTextSize(),
                    maxLines = 1,
                )
            }
            Text(
                text = item.getEquipSupport(),
                color = Color(0xFF555555),
                fontSize = 12.dp.asTextSize(),
                maxLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, top = 2.dp),
            )
        }

        Column(
            modifier = Modifier.padding(horizontal = 2.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = item.getEquipMaterials(),
                color = materialColor,
                fontSize = 12.dp.asTextSize(),
                textAlign = TextAlign.End,
                maxLines = 2,
                modifier = Modifier.padding(start = 4.dp),
            )
            Text(
                text = item.getEquipScrews(),
                color = screwColor,
                fontSize = 12.dp.asTextSize(),
                textAlign = TextAlign.End,
                maxLines = 2,
                modifier = Modifier.padding(start = 4.dp),
            )
        }

        StarIcon(
            checked = starred,
            onClick = { onStarClick(equipId) },
        )
    }
}

@Composable
private fun StarIcon(
    checked: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .padding(end = 4.dp)
            .width(32.dp)
            .height(32.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(
                if (checked) R.drawable.ic_star_filled else R.drawable.ic_star_outline
            ),
            contentDescription = null,
            tint = colorResource(R.color.colorAccent),
            modifier = Modifier.size(24.dp),
        )
    }
}
