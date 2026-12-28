package com.antest1.kcanotify.activity

import android.app.DatePickerDialog
import android.content.Context
import android.content.res.Configuration
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.viewinterop.AndroidView
import com.antest1.kcanotify.KcaUtils
import com.antest1.kcanotify.R
import com.antest1.kcanotify.ui.component.KcaScreen
import com.antest1.kcanotify.ui.component.KcaSpinner
import com.antest1.kcanotify.ui.theme.asTextSize
import com.antest1.kcanotify.viewmodel.ResourceLogViewModel
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.AxisBase
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.IAxisValueFormatter
import com.github.mikephil.charting.interfaces.datasets.ILineDataSet
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val RESOURCE_KEYS = listOf("res_fuel", "res_ammo", "res_steel", "res_bauxite")
private val CONSUMABLE_KEYS = listOf("con_bucket", "con_torch", "con_devmat", "con_screw")

private val RESOURCE_COLORS = listOf(
    R.color.colorResourceFuel,
    R.color.colorResourceAmmo,
    R.color.colorResourceSteel,
    R.color.colorResourceBauxite,
)
private val CONSUMABLE_COLORS = listOf(
    R.color.colorConsumableBucket,
    R.color.colorConsumableTorch,
    R.color.colorConsumableDevmat,
    R.color.colorConsumableScrew,
)

private val RESOURCE_NAMES = listOf(
    R.string.item_fuel,
    R.string.item_ammo,
    R.string.item_stel,
    R.string.item_baux,
)
private val CONSUMABLE_NAMES = listOf(
    R.string.item_bgtz,
    R.string.item_brnr,
    R.string.item_mmat,
    R.string.item_kmat,
)

// Colours used by the Material 3 TabLayout the XML screen used.
private val TAB_TRACK_COLOR = Color(0xFFCAC4D0)
private val TAB_UNSELECTED_COLOR = Color(0xFF49454F)

// `ListView` divider colour of the original list.
private val LIST_DIVIDER_COLOR = Color(0xFFDFD9E0)

/** Y-axis granularity `KcaResoureLogFragment.setChartInfo` passes for the selected interval. */
private fun resourceYInterval(intervalValue: Int): Int = when (intervalValue) {
    ResourceLogViewModel.INTERVAL_1W,
    ResourceLogViewModel.INTERVAL_2W -> 2000
    ResourceLogViewModel.INTERVAL_1M -> 5000
    else -> 1000
}

/** Date format of the list and the chart axis for the selected interval. */
private fun intervalDateFormat(intervalValue: Int): String = when (intervalValue) {
    ResourceLogViewModel.INTERVAL_1H,
    ResourceLogViewModel.INTERVAL_3H,
    ResourceLogViewModel.INTERVAL_6H,
    ResourceLogViewModel.INTERVAL_12H -> "HH:mm"
    ResourceLogViewModel.INTERVAL_1M -> "yy/MM"
    else -> "MM/dd"
}

private fun consumableYInterval(intervalValue: Int): Int = when (intervalValue) {
    ResourceLogViewModel.INTERVAL_1W,
    ResourceLogViewModel.INTERVAL_2W -> 100
    ResourceLogViewModel.INTERVAL_1M -> 200
    else -> 50
}

/**
 * The XML screen kept these in static fields: whether the chart is hidden and which series are
 * drawn stay as the user left them while the app process lives, also after leaving the screen.
 */
private object ResourceLogChartState {
    var chartHidden = false

    // [tab][series]
    var drawEnabled = listOf(
        listOf(true, true, true, true),
        listOf(true, true, true, true),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ResourceLogScreen(
    viewModel: ResourceLogViewModel,
    orientation: Int,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isLandscape = orientation == Configuration.ORIENTATION_LANDSCAPE

    val pagerState = rememberPagerState(pageCount = { 2 })
    var chartHidden by remember { mutableStateOf(ResourceLogChartState.chartHidden) }
    var menuExpanded by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }

    var startDateText by remember { mutableStateOf<String>(DatePickerDialogFormat.format(viewModel.getStartTimestamp())) }
    var endDateText by remember { mutableStateOf<String>(DatePickerDialogFormat.format(viewModel.getEndTimestamp())) }
    var intervalValue by remember { mutableIntStateOf(viewModel.intervalValue) }

    val intervalNames = remember { context.resources.getStringArray(R.array.time_interval_array).toList() }

    var rowItems by remember { mutableStateOf(emptyList<JsonObject>()) }
    // Derived from the interval, so it is right however the interval was restored or set.
    val timeFormat = intervalDateFormat(intervalValue)
    val xAxisFormat = timeFormat

    // Per-tab series visibility: [position][seriesIndex]
    val isDrawEnabled = remember { mutableStateOf(ResourceLogChartState.drawEnabled) }

    fun toggleChart() {
        chartHidden = !chartHidden
        ResourceLogChartState.chartHidden = chartHidden
    }

    fun reloadData() {
        viewModel.loadResourceLogInRange(viewModel.startTimestamp, viewModel.endTimestamp)
        rowItems = viewModel.convertData(viewModel.resourceLog).toList()
    }

    // Load the data once the screen is composed (not in composition itself).
    LaunchedEffect(Unit) { reloadData() }

    fun applyDateSelection(isStart: Boolean, year: Int, monthOfYear: Int, dayOfMonth: Int) {
        val text = KcaUtils.format("%02d-%02d-%04d", monthOfYear + 1, dayOfMonth, year)
        try {
            val dateFormat = SimpleDateFormat("MM-dd-yyyy", Locale.US)
            val timestamp = dateFormat.parse(text)?.time ?: return
            val newValue = if (isStart) timestamp else timestamp + ResourceLogViewModel.DAY_MILLISECOND - 1
            val valid = if (isStart) {
                newValue < viewModel.endTimestamp
            } else {
                val timeLimit = KcaUtils.getCurrentDateTimestamp(System.currentTimeMillis()) +
                    ResourceLogViewModel.DAY_MILLISECOND
                newValue > viewModel.startTimestamp && newValue < timeLimit
            }
            if (valid) {
                if (isStart) {
                    viewModel.startTimestamp = timestamp
                    startDateText = DatePickerDialogFormat.format(timestamp)
                } else {
                    viewModel.endTimestamp = newValue
                    endDateText = DatePickerDialogFormat.format(timestamp)
                }
                reloadData()
            }
        } catch (_: Exception) {
            viewModel.recordDateParseError(java.lang.Exception("parse error"))
        }
    }

    fun setInterval(newValue: Int) {
        // The spinner also reports its selection when it is created and when the D/W/M
        // shortcuts set it.
        if (newValue == intervalValue) return
        intervalValue = newValue
        viewModel.intervalValue = newValue
        // Only the grouping changes: regroup the rows already read for the date range.
        rowItems = viewModel.convertData(viewModel.resourceLog).toList()
    }

    fun exportCsv() {
        isExporting = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { viewModel.exportCsv() }
            isExporting = false
            val message = when (result.status) {
                0 -> "Exported to " + (result.path ?: "")
                1 -> "No log to export."
                2 -> "An error occurred when exporting drop log."
                else -> null
            }
            if (message != null) {
                Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun confirmClear() {
        AlertDialog.Builder(context)
            .setMessage(context.getString(R.string.reslog_clear_dialog_message))
            .setPositiveButton(context.getString(R.string.dialog_ok)) { dialog, _ ->
                viewModel.clearResourceLog()
                reloadData()
                dialog.dismiss()
            }
            .setNegativeButton(context.getString(R.string.dialog_cancel)) { dialog, _ ->
                dialog.cancel()
            }
            .show()
    }

    KcaScreen(
        title = stringResource(R.string.action_reslog),
        onBackClick = onBack,
        actions = {
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = null,
                        tint = Color.White,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.reslog_clear)) },
                        onClick = { menuExpanded = false; confirmClear() },
                    )
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.reslog_export)) },
                        onClick = { menuExpanded = false; exportCsv() },
                    )
                }
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (isLandscape) {
                    // Wide layout (`layout/activity_resourcelog.xml`): tab strip on the left
                    // (2/11), filter panel on the right (9/11), divider below the filter.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                    ) {
                        ResLogTabStrip(
                            selectedTab = pagerState.currentPage,
                            onTabSelected = {
                                scope.launch { pagerState.animateScrollToPage(it) }
                            },
                            initials = true,
                            modifier = Modifier
                                .weight(2f)
                                .fillMaxHeight(),
                        )
                        Column(modifier = Modifier.weight(9f)) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                DateRow(
                                    modifier = Modifier.weight(4f),
                                    compact = true,
                                    startDateText = startDateText,
                                    endDateText = endDateText,
                                    chartHidden = chartHidden,
                                    onStartDateClick = {
                                        showDatePicker(context, true) { y, m, d ->
                                            applyDateSelection(true, y, m, d)
                                        }
                                    },
                                    onEndDateClick = {
                                        showDatePicker(context, false) { y, m, d ->
                                            applyDateSelection(false, y, m, d)
                                        }
                                    },
                                    onShowHideClick = { toggleChart() },
                                )
                                IntervalRow(
                                    modifier = Modifier.weight(5f),
                                    compact = true,
                                    intervalNames = intervalNames,
                                    intervalValue = intervalValue,
                                    onIntervalSelected = { setInterval(it) },
                                    onIntervalDay = {
                                        if (intervalValue != ResourceLogViewModel.INTERVAL_1D) {
                                            setInterval(ResourceLogViewModel.INTERVAL_1D)
                                        }
                                    },
                                    onIntervalWeek = {
                                        if (intervalValue != ResourceLogViewModel.INTERVAL_1W) {
                                            setInterval(ResourceLogViewModel.INTERVAL_1W)
                                        }
                                    },
                                    onIntervalMonth = {
                                        if (intervalValue != ResourceLogViewModel.INTERVAL_1M) {
                                            setInterval(ResourceLogViewModel.INTERVAL_1M)
                                        }
                                    },
                                )
                            }
                            Divider(1.dp, colorResource(R.color.colorMaterialDynamicNeutral90))
                        }
                    }
                } else {
                    // Portrait layout (`layout-port/activity_resourcelog.xml`): full-width tabs,
                    // then the date and interval rows below.
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ResLogTabStrip(
                            selectedTab = pagerState.currentPage,
                            onTabSelected = {
                                scope.launch { pagerState.animateScrollToPage(it) }
                            },
                            initials = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                        ) {
                            DateRow(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                                compact = false,
                                startDateText = startDateText,
                                endDateText = endDateText,
                                chartHidden = chartHidden,
                                onStartDateClick = {
                                    showDatePicker(context, true) { y, m, d ->
                                        applyDateSelection(true, y, m, d)
                                    }
                                },
                                onEndDateClick = {
                                    showDatePicker(context, false) { y, m, d ->
                                        applyDateSelection(false, y, m, d)
                                    }
                                },
                                onShowHideClick = { toggleChart() },
                            )
                            IntervalRow(
                                modifier = Modifier.fillMaxWidth(),
                                compact = false,
                                intervalNames = intervalNames,
                                intervalValue = intervalValue,
                                onIntervalSelected = { setInterval(it) },
                                onIntervalDay = {
                                    if (intervalValue != ResourceLogViewModel.INTERVAL_1D) {
                                        setInterval(ResourceLogViewModel.INTERVAL_1D)
                                    }
                                },
                                onIntervalWeek = {
                                    if (intervalValue != ResourceLogViewModel.INTERVAL_1W) {
                                        setInterval(ResourceLogViewModel.INTERVAL_1W)
                                    }
                                },
                                onIntervalMonth = {
                                    if (intervalValue != ResourceLogViewModel.INTERVAL_1M) {
                                        setInterval(ResourceLogViewModel.INTERVAL_1M)
                                    }
                                },
                            )
                        }
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) { page ->
                    ContentArea(
                        modifier = Modifier.fillMaxSize(),
                        isLandscape = isLandscape,
                        tabPosition = page,
                        intervalValue = intervalValue,
                        rowItems = rowItems,
                        timeFormat = timeFormat,
                        xAxisFormat = xAxisFormat,
                        chartHidden = chartHidden,
                        isDrawEnabled = isDrawEnabled.value[page],
                        onSeriesToggle = { k ->
                            val current = isDrawEnabled.value
                            val next = current.map { tabList -> tabList.toMutableList() }
                            next[page][k] = !next[page][k]
                            isDrawEnabled.value = next
                            ResourceLogChartState.drawEnabled = next
                        },
                    )
                }
            }

            if (isExporting) {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.action_save_msg),
                        color = Color.White,
                        fontSize = 18.dp.asTextSize(),
                    )
                }
            }
        }
    }
}

private object DatePickerDialogFormat {
    private val sdf = SimpleDateFormat("yyyy/MM/dd", Locale.US)
    fun format(timestamp: Long): String = sdf.format(Date(timestamp))
}

fun showDatePicker(
    context: Context,
    isStart: Boolean,
    onDateSelected: (Int, Int, Int) -> Unit,
) {
    val listener = DatePickerDialog.OnDateSetListener { _, year, monthOfYear, dayOfMonth ->
        onDateSelected(year, monthOfYear, dayOfMonth)
    }
    var currentTime = KcaUtils.getCurrentDateTimestamp(System.currentTimeMillis())
    if (!isStart) currentTime += ResourceLogViewModel.DAY_MILLISECOND - 1
    val calendar = Calendar.getInstance()
    calendar.time = Date(currentTime)
    DatePickerDialog(
        context,
        listener,
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH),
        calendar.get(Calendar.DAY_OF_MONTH),
    ).show()
}

// ---------------------------------------------------------------------------------------------
// Tabs (Material 3 TabLayout equivalent)
// ---------------------------------------------------------------------------------------------

@Composable
private fun ResLogTabStrip(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    initials: Boolean,
    modifier: Modifier = Modifier,
) {
    val labels = if (initials) {
        listOf(
            R.string.reslog_label_resource_initial,
            R.string.reslog_label_consumable_initial,
        )
    } else {
        listOf(
            R.string.reslog_label_resource,
            R.string.reslog_label_consumable,
        )
    }

    Box(modifier = modifier) {
        // Full-width indicator track at the bottom of the tab bar.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(1.dp)
                .background(TAB_TRACK_COLOR),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            labels.forEachIndexed { index, label ->
                ResLogTab(
                    text = stringResource(label),
                    selected = selectedTab == index,
                    onClick = { onTabSelected(index) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun ResLogTab(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var labelWidth by remember { mutableStateOf(0.dp) }

    Box(
        modifier = modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) {
                colorResource(R.color.colorPrimary)
            } else {
                TAB_UNSELECTED_COLOR
            },
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            onTextLayout = { result ->
                labelWidth = with(density) { result.size.width.toDp() }
            },
        )
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .width(labelWidth)
                    .height(3.dp)
                    .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                    .background(colorResource(R.color.colorPrimary)),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Filter panel
// ---------------------------------------------------------------------------------------------

@Composable
private fun DateRow(
    modifier: Modifier = Modifier,
    compact: Boolean,
    startDateText: String,
    endDateText: String,
    chartHidden: Boolean,
    onStartDateClick: () -> Unit,
    onEndDateClick: () -> Unit,
    onShowHideClick: () -> Unit,
) {
    val cellPadding = if (compact) 3.dp else 4.dp

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.reslog_label_date),
            color = colorResource(R.color.black),
            fontSize = 14.dp.asTextSize(),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(end = 5.dp)
                .width(75.dp)
                .padding(cellPadding),
        )
        Text(
            text = startDateText,
            color = colorResource(R.color.black),
            fontSize = 14.dp.asTextSize(),
            modifier = Modifier
                .padding(cellPadding)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onStartDateClick,
                ),
        )
        Text(
            text = "~",
            color = colorResource(R.color.black),
            fontSize = 14.dp.asTextSize(),
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            text = endDateText,
            color = colorResource(R.color.black),
            fontSize = 14.dp.asTextSize(),
            modifier = Modifier
                .padding(cellPadding)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onEndDateClick,
                ),
        )
        Spacer(modifier = Modifier.weight(1f))
        Icon(
            painter = painterResource(
                if (chartHidden) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down
            ),
            contentDescription = null,
            tint = colorResource(R.color.black),
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer { rotationZ = if (compact) 270f else 0f }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onShowHideClick,
                ),
        )
    }
}

@Composable
private fun IntervalRow(
    modifier: Modifier = Modifier,
    compact: Boolean,
    intervalNames: List<String>,
    intervalValue: Int,
    onIntervalSelected: (Int) -> Unit,
    onIntervalDay: () -> Unit,
    onIntervalWeek: () -> Unit,
    onIntervalMonth: () -> Unit,
) {
    val cellPadding = if (compact) 3.dp else 4.dp

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.reslog_label_interval),
            color = colorResource(R.color.black),
            fontSize = 14.dp.asTextSize(),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(end = 5.dp)
                .width(75.dp)
                .padding(cellPadding),
        )
        KcaSpinner(
            items = intervalNames,
            selectedIndex = intervalValue,
            onSelected = onIntervalSelected,
            modifier = Modifier.width(110.dp),
            itemLayout = R.layout.spinner_item_14dp,
            dropdownLayout = R.layout.spinner_dropdown_item_14dp,
        )
        Row(modifier = Modifier.weight(1f)) {
            QuickIntervalText(
                text = stringResource(
                    if (compact) R.string.reslog_interval_day_initial else R.string.reslog_interval_day
                ),
                onClick = onIntervalDay,
                modifier = Modifier.weight(1f),
            )
            QuickIntervalText(
                text = stringResource(
                    if (compact) R.string.reslog_interval_week_initial else R.string.reslog_interval_week
                ),
                onClick = onIntervalWeek,
                modifier = Modifier.weight(1f),
            )
            QuickIntervalText(
                text = stringResource(
                    if (compact) R.string.reslog_interval_month_initial else R.string.reslog_interval_month
                ),
                onClick = onIntervalMonth,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun QuickIntervalText(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colorResource(R.color.colorAccent),
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Content area (chart + list)
// ---------------------------------------------------------------------------------------------

@Composable
private fun ContentArea(
    modifier: Modifier = Modifier,
    isLandscape: Boolean,
    tabPosition: Int,
    intervalValue: Int,
    rowItems: List<JsonObject>,
    timeFormat: String,
    xAxisFormat: String,
    chartHidden: Boolean,
    isDrawEnabled: List<Boolean>,
    onSeriesToggle: (Int) -> Unit,
) {
    val isResource = tabPosition == 0
    val keys = if (isResource) RESOURCE_KEYS else CONSUMABLE_KEYS
    val colors = if (isResource) RESOURCE_COLORS else CONSUMABLE_COLORS
    val names = if (isResource) RESOURCE_NAMES else CONSUMABLE_NAMES

    val contentModifier = modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp)

    if (isLandscape) {
        // Landscape: chart (weight 1.2) beside the list (weight 1).
        Row(modifier = contentModifier) {
            if (!chartHidden) {
                ChartColumn(
                    modifier = Modifier.weight(1.2f).fillMaxHeight(),
                    tabPosition = tabPosition,
                    intervalValue = intervalValue,
                    rowItems = rowItems,
                    colors = colors,
                    names = names,
                    isDrawEnabled = isDrawEnabled,
                    xAxisFormat = xAxisFormat,
                    onSeriesToggle = onSeriesToggle,
                )
            }
            ListColumn(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                names = names,
                keys = keys,
                items = rowItems,
                timeFormat = timeFormat,
            )
        }
    } else {
        // Portrait: chart (weight 1.4) above the list (weight 1).
        Column(modifier = contentModifier) {
            if (!chartHidden) {
                ChartColumn(
                    modifier = Modifier.weight(1.4f).fillMaxWidth(),
                    tabPosition = tabPosition,
                    intervalValue = intervalValue,
                    rowItems = rowItems,
                    colors = colors,
                    names = names,
                    isDrawEnabled = isDrawEnabled,
                    xAxisFormat = xAxisFormat,
                    onSeriesToggle = onSeriesToggle,
                )
            }
            ListColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                names = names,
                keys = keys,
                items = rowItems,
                timeFormat = timeFormat,
            )
        }
    }
}

@Composable
private fun ChartColumn(
    modifier: Modifier = Modifier,
    tabPosition: Int,
    intervalValue: Int,
    rowItems: List<JsonObject>,
    colors: List<Int>,
    names: List<Int>,
    isDrawEnabled: List<Boolean>,
    xAxisFormat: String,
    onSeriesToggle: (Int) -> Unit,
) {
    Column(modifier = modifier) {
        ResourceChart(
            data = rowItems,
            position = tabPosition,
            colors = colors,
            isDrawEnabled = isDrawEnabled,
            timeFormat = xAxisFormat,
            yInterval = if (tabPosition == 0) {
                resourceYInterval(intervalValue)
            } else {
                consumableYInterval(intervalValue)
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        ChartFilterBoxes(
            position = tabPosition,
            colors = colors,
            names = names,
            isDrawEnabled = isDrawEnabled,
            onToggle = onSeriesToggle,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ListColumn(
    modifier: Modifier = Modifier,
    names: List<Int>,
    keys: List<String>,
    items: List<JsonObject>,
    timeFormat: String,
) {
    Column(modifier = modifier) {
        ListHeader(names = names)
        ResourceList(
            items = items,
            keys = keys,
            timeFormat = timeFormat,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Chart (MPAndroidChart LineChart wrapped in AndroidView)
// ---------------------------------------------------------------------------------------------

@Composable
private fun ResourceChart(
    data: List<JsonObject>,
    position: Int,
    colors: List<Int>,
    isDrawEnabled: List<Boolean>,
    timeFormat: String,
    yInterval: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val keyList = if (position == 0) RESOURCE_KEYS else CONSUMABLE_KEYS

    AndroidView(
        modifier = modifier,
        factory = { c ->
            LineChart(c).apply {
                description.isEnabled = false
                legend.isEnabled = false
            }
        },
        update = { chart ->
            if (data.isNotEmpty()) {
                val interval = yInterval
                val maximum = if (position == 0) 300000 else 3000

                val dataSets = ArrayList<ILineDataSet>(4)
                var maxValue = 0
                var minValue = maximum

                for (k in 0 until 4) {
                    val key = keyList[k]
                    val entries = ArrayList<Entry>()
                    for (item in data) {
                        val time = item.get("timestamp").asLong
                        val value = item.get(key).asInt
                        entries.add(Entry(time.toFloat(), value.toFloat()))
                    }
                    entries.sortWith(compareBy { it.x })
                    // The original recomputes the Y range from the visible series when a series
                    // is toggled; keep the same behaviour for the interactive toggles.
                    if (isDrawEnabled[k]) {
                        val seriesMax = entries.maxOfOrNull { it.y.toInt() } ?: 0
                        val seriesMin = entries.minOfOrNull { it.y.toInt() } ?: maximum
                        if (maxValue < seriesMax) maxValue = seriesMax
                        if (minValue > seriesMin) minValue = seriesMin
                    }

                    val dataset = LineDataSet(entries, "data$k")
                    dataset.setDrawValues(false)
                    dataset.setColor(context.resources.getColor(colors[k]))
                    dataset.setCircleColor(context.resources.getColor(colors[k]))
                    dataset.setVisible(isDrawEnabled[k])
                    dataset.setHighlightEnabled(false)
                    dataSets.add(dataset)
                }

                maxValue = Math.ceil(maxValue.toDouble() / interval.toDouble()).toInt() * interval
                minValue = Math.floor(minValue.toDouble() / interval.toDouble()).toInt() * interval
                val range = maxValue - minValue
                var yCount = 7
                while (yCount > 2 && range % (yCount - 1) != 0) yCount -= 1

                val formatter = object : IAxisValueFormatter {
                    private val sdf = SimpleDateFormat(timeFormat, Locale.US)
                    override fun getFormattedValue(value: Float, axis: AxisBase): String {
                        return sdf.format(Date(value.toLong()))
                    }
                }

                val lineData = LineData(dataSets)
                chart.setData(lineData)

                val xAxis = chart.getXAxis()
                xAxis.valueFormatter = formatter
                xAxis.position = XAxis.XAxisPosition.BOTTOM

                // Y-range margins (same as the original fragment).
                if (maxValue + interval < maximum) maxValue += interval
                if (minValue - interval > 0) minValue -= interval

                val yAxisLeft = chart.getAxisLeft()
                yAxisLeft.setAxisMaximum(maxValue.toFloat())
                yAxisLeft.setAxisMinimum(minValue.toFloat())
                yAxisLeft.setLabelCount(yCount, false)

                val yAxisRight = chart.getAxisRight()
                yAxisRight.setAxisMaximum(maxValue.toFloat())
                yAxisRight.setAxisMinimum(minValue.toFloat())
                yAxisRight.setLabelCount(yCount, false)

                chart.notifyDataSetChanged()
            } else {
                chart.clear()
            }
            chart.invalidate()
        },
    )
}

// ---------------------------------------------------------------------------------------------
// Chart filter checkboxes (one row per tab, packed to the left)
// ---------------------------------------------------------------------------------------------

@Composable
private fun ChartFilterBoxes(
    position: Int,
    colors: List<Int>,
    names: List<Int>,
    isDrawEnabled: List<Boolean>,
    onToggle: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val textSize = if (position == 0) 14.dp.asTextSize() else 12.dp.asTextSize()

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (k in 0 until 4) {
            SeriesToggle(
                text = stringResource(names[k]),
                checked = isDrawEnabled[k],
                color = colorResource(colors[k]),
                textSize = textSize,
                onClick = { onToggle(k) },
            )
        }
    }
}

@Composable
private fun SeriesToggle(
    text: String,
    checked: Boolean,
    color: Color,
    textSize: TextUnit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = 0.75f
                scaleY = 0.75f
                translationX = (-5).dp.toPx()
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(
                checkedColor = color,
                uncheckedColor = color,
                checkmarkColor = Color.White,
            ),
        )
        Text(
            text = text,
            color = colorResource(R.color.black),
            fontSize = textSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// List header and rows
// ---------------------------------------------------------------------------------------------

@Composable
private fun ListHeader(names: List<Int>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colorResource(R.color.colorAccent)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeaderCell(text = stringResource(R.string.reslog_label_date))
        for (name in names) {
            HeaderCell(text = stringResource(name))
        }
    }
}

@Composable
private fun RowScope.HeaderCell(text: String) {
    Text(
        text = text,
        color = colorResource(R.color.white),
        fontSize = 12.dp.asTextSize(),
        lineHeight = 16.dp.asTextSize(),
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .weight(1f)
            .padding(4.dp),
    )
}

@Composable
private fun ResourceList(
    items: List<JsonObject>,
    keys: List<String>,
    timeFormat: String,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier) {
        itemsIndexed(items) { index: Int, item: JsonObject ->
            ResourceRow(
                item = item,
                index = index,
                keys = keys,
                timeFormat = timeFormat,
            )
            Divider(1.dp, LIST_DIVIDER_COLOR)
        }
    }
}

@Composable
private fun ResourceRow(
    item: JsonObject,
    index: Int,
    keys: List<String>,
    timeFormat: String,
) {
    val dateFormat = SimpleDateFormat(timeFormat, Locale.US)
    val timeText = dateFormat.format(Date(item.get("timestamp").asLong))
    val accent = (index + 1) % 5 == 0

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colorResource(
                if (accent) R.color.colorListItemBackAccent else R.color.colorListItemBack
            )),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ListCell(text = timeText)
        for (k in keys.indices) {
            val value = item.get(keys[k]).asString
            ListCell(text = value)
        }
    }
}

@Composable
private fun RowScope.ListCell(text: String) {
    Text(
        text = text,
        color = colorResource(R.color.black),
        fontSize = 12.dp.asTextSize(),
        lineHeight = 16.dp.asTextSize(),
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .weight(1f)
            .padding(4.dp),
    )
}

// ---------------------------------------------------------------------------------------------
// Divider
// ---------------------------------------------------------------------------------------------

@Composable
private fun Divider(thickness: Dp, color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(thickness)
            .background(color),
    )
}
