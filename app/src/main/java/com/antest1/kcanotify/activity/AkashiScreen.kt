package com.antest1.kcanotify.activity

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.antest1.kcanotify.KcaApiData
import com.antest1.kcanotify.KcaUtils
import com.antest1.kcanotify.R
import com.antest1.kcanotify.ui.component.KcaScreen
import com.antest1.kcanotify.ui.theme.asTextSize
import com.antest1.kcanotify.viewmodel.AkashiViewModel
import kotlinx.coroutines.launch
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
    // The picked day and the Normal/GTD choice are kept when the activity is recreated, like the
    // checked buttons of the XML screen.
    var currentDay by rememberSaveable { mutableIntStateOf(initialDay) }
    var isSafeChecked by rememberSaveable { mutableStateOf(false) }
    var isStarChecked by remember { mutableStateOf(viewModel.isStarChecked()) }
    var filterActive by remember { mutableStateOf(viewModel.isFilterActive()) }
    var rowItems by remember { mutableStateOf(emptyList<com.antest1.kcanotify.KcaAkashiListViewItem>()) }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    fun reloadList(scrollToTop: Boolean = false) {
        if (viewModel.isDataLoaded && KcaApiData.getKcItemStatusById(2, "name") != null) {
            rowItems = viewModel.buildAkashiList(currentDay, isSafeChecked, isStarChecked)
        } else {
            rowItems = emptyList()
        }
        filterActive = viewModel.isFilterActive()
        if (scrollToTop) {
            scope.launch { listState.scrollToItem(0) }
        }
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

    KcaScreen(
        title = context.getString(R.string.action_akashi),
        onBackClick = onBack,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            InfoStrip(context, viewModel)
            Divider()
            FilterPanel(
                context = context,
                currentDay = currentDay,
                isSafeChecked = isSafeChecked,
                isStarChecked = isStarChecked,
                filterActive = filterActive,
                onDaySelected = { day -> currentDay = day; reloadList(scrollToTop = true) },
                onUnsafeClick = { isSafeChecked = false; reloadList() },
                onSafeClick = { isSafeChecked = true; reloadList() },
                onStarClick = {
                    isStarChecked = !isStarChecked
                    viewModel.setStarChecked(isStarChecked)
                    reloadList(scrollToTop = true)
                },
                onFilterClick = { filterLauncher.launch(Intent(context, com.antest1.kcanotify.activity.AkashiFilterActivity::class.java)) },
            )
            Divider()
            AkashiList(
                items = rowItems,
                listState = listState,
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
) {
    val dateFormatter = SimpleDateFormat("yyyy/MM/dd", Locale.ENGLISH)
    val c = Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Tokyo"), java.util.Locale.JAPAN)
    c.setFirstDayOfWeek(Calendar.MONDAY)
    val todayDay = c.get(Calendar.DAY_OF_WEEK) - 1
    val dateText = KcaUtils.format(
        "%s (%s)",
        dateFormatter.format(c.time),
        context.getString(KcaUtils.getId("akashi_term_day_$todayDay", R.string::class.java))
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
private val AkashiChipShape = RoundedCornerShape(8.dp)

@Composable
@OptIn(ExperimentalLayoutApi::class)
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
    val dayLabels = remember(context) {
        (0 until 7).map { day ->
            context.getString(KcaUtils.getId("akashi_term_day_$day", R.string::class.java)).take(2)
        }
    }

    AdaptiveTwoGroupBar(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalGap = 6.dp,
        verticalGap = 6.dp,
        first = {
            // Filter settings, favourite toggle, and improvement mode kept together as one group.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AkashiChip(
                    label = context.getString(R.string.aa_btn_filter),
                    selected = filterActive,
                    onClick = onFilterClick,
                    leadingIcon = R.drawable.ic_filter_list,
                )
                AkashiGroupSeparator()
                AkashiStarChip(checked = isStarChecked, onClick = onStarClick)
                AkashiGroupSeparator()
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
            }
        },
        separator = {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(20.dp)
                    .background(SegmentOutlineColor),
            )
        },
        second = {
            // Compact 7-day chip group: tighter horizontal padding keeps all 7 days on 1 row on phones.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                dayLabels.forEachIndexed { day, label ->
                    AkashiChip(
                        label = label,
                        selected = day == currentDay,
                        onClick = { onDaySelected(day) },
                        horizontalPadding = 8.dp,
                        minWidth = 36.dp,
                    )
                }
            }
        },
    )
}

/**
 * Places [first], [separator], and [second] on one row when they all fit within the available
 * width; otherwise stacks [first] above [second] and omits [separator] so it never dangles.
 */
@Composable
private fun AdaptiveTwoGroupBar(
    first: @Composable () -> Unit,
    separator: @Composable () -> Unit,
    second: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    horizontalGap: Dp = 6.dp,
    verticalGap: Dp = 6.dp,
) {
    Layout(
        modifier = modifier,
        content = {
            first()
            separator()
            second()
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val firstPlaceable = measurables[0].measure(loose)
        val sepPlaceable = measurables[1].measure(loose)
        val secondPlaceable = measurables[2].measure(loose)
        val hGap = horizontalGap.roundToPx()
        val vGap = verticalGap.roundToPx()

        val fitsOnOneRow =
            firstPlaceable.width + hGap + sepPlaceable.width + hGap + secondPlaceable.width <= constraints.maxWidth

        if (fitsOnOneRow) {
            val rowHeight = maxOf(firstPlaceable.height, sepPlaceable.height, secondPlaceable.height)
            layout(constraints.maxWidth, rowHeight) {
                firstPlaceable.placeRelative(0, (rowHeight - firstPlaceable.height) / 2)
                val sepX = firstPlaceable.width + hGap
                sepPlaceable.placeRelative(sepX, (rowHeight - sepPlaceable.height) / 2)
                val secondX = sepX + sepPlaceable.width + hGap
                secondPlaceable.placeRelative(secondX, (rowHeight - secondPlaceable.height) / 2)
            }
        } else {
            val totalHeight = firstPlaceable.height + vGap + secondPlaceable.height
            layout(constraints.maxWidth, totalHeight) {
                firstPlaceable.placeRelative(0, 0)
                secondPlaceable.placeRelative(0, firstPlaceable.height + vGap)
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
            .height(20.dp)
            .background(SegmentOutlineColor),
    )
}

@Composable
private fun AkashiChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: Int? = null,
    horizontalPadding: Dp = 10.dp,
    minWidth: Dp = 0.dp,
) {
    AkashiChipSurface(
        selected = selected,
        onClick = onClick,
        horizontalPadding = horizontalPadding,
        minWidth = minWidth,
    ) {
        if (leadingIcon != null) {
            Icon(
                painter = painterResource(leadingIcon),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = label,
            fontSize = 13.dp.asTextSize(),
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun AkashiStarChip(
    checked: Boolean,
    onClick: () -> Unit,
) {
    AkashiChipSurface(
        selected = checked,
        onClick = onClick,
        horizontalPadding = 8.dp,
        minWidth = 36.dp,
    ) {
        Icon(
            painter = painterResource(
                if (checked) R.drawable.ic_star_filled else R.drawable.ic_star_outline
            ),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun AkashiChipSurface(
    selected: Boolean,
    onClick: () -> Unit,
    horizontalPadding: Dp,
    minWidth: Dp,
    content: @Composable () -> Unit,
) {
    val accent = colorResource(R.color.colorAccent)
    val containerColor = if (selected) accent else Color.Transparent
    val contentColor = if (selected) Color.White else colorResource(R.color.colorBtnText)
    val borderColor = if (selected) accent else SegmentOutlineColor

    Surface(
        shape = AkashiChipShape,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .height(32.dp)
            .widthIn(min = minWidth)
            .clip(AkashiChipShape)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            content()
        }
    }
}

@Composable
private fun AkashiList(
    items: List<com.antest1.kcanotify.KcaAkashiListViewItem>,
    listState: LazyListState,
    isSafeChecked: Boolean,
    isStarred: (Int) -> Boolean,
    onItemClick: (Int, String) -> Unit,
    onStarClick: (Int) -> Unit,
) {
    LazyColumn(
        state = listState,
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
                )
            }
            Text(
                text = item.getEquipSupport(),
                color = Color(0xFF555555),
                fontSize = 12.dp.asTextSize(),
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
                modifier = Modifier.padding(start = 4.dp),
            )
            Text(
                text = item.getEquipScrews(),
                color = screwColor,
                fontSize = 12.dp.asTextSize(),
                textAlign = TextAlign.End,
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
