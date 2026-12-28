package com.antest1.kcanotify.activity

import android.content.res.Configuration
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.antest1.kcanotify.R
import com.antest1.kcanotify.ui.component.KcaChip
import com.antest1.kcanotify.ui.component.KcaScreen
import com.antest1.kcanotify.ui.component.KcaSearchBar
import com.antest1.kcanotify.ui.theme.KcaColors
import com.antest1.kcanotify.ui.theme.asTextSize
import com.antest1.kcanotify.viewmodel.ExpCalcViewModel

private val ChipShape = RoundedCornerShape(8.dp)
private val TonalSurface = Color(0xFFEEEFF3)
private val MutedLabelColor = Color(0xFF49454F)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ExpCalcScreen(
    viewModel: ExpCalcViewModel,
    initialTracks: List<ExpCalcViewModel.TrackRow>,
    orientation: Int,
    onBack: () -> Unit,
) {
    val shipList = remember { viewModel.shipItemList }
    val shipLabels = remember { viewModel.shipLabelList.toList() }
    val sortieMap = remember { viewModel.sortieMap.toList() }
    val levelList = remember { viewModel.getLevelList().toList() }
    val rankList = remember { ExpCalcViewModel.getRankList().toList() }

    // Defaults reproduce the XML adapter callbacks for the first (highest-level) ship.
    val firstShip = remember { shipList.firstOrNull() }
    val firstLv = firstShip?.let { viewModel.getShipLevel(it) } ?: 0
    val firstAfterLv = firstShip?.let { viewModel.getAfterLv(it) } ?: 0
    val firstCurrentIndex = if (firstShip == null) {
        0
    } else {
        (firstLv - 1).coerceIn(0, ExpCalcViewModel.LEVEL_MAX - 1)
    }
    val firstTargetIndex = if (firstShip == null) {
        0
    } else if (firstAfterLv <= 0 || firstLv >= firstAfterLv) {
        firstLv.coerceIn(0, ExpCalcViewModel.LEVEL_MAX - 1)
    } else {
        (firstAfterLv - 1).coerceIn(0, ExpCalcViewModel.LEVEL_MAX - 1)
    }

    // The inputs are kept when the activity is recreated, like the selections the XML screen
    // restored. The defaults below only apply to a fresh screen.
    var shipIndex by rememberSaveable { mutableIntStateOf(0) }
    var currentLvIndex by rememberSaveable { mutableIntStateOf(firstCurrentIndex) }
    var targetLvIndex by rememberSaveable { mutableIntStateOf(firstTargetIndex) }
    var currentExp by rememberSaveable { mutableIntStateOf(firstShip?.let { viewModel.getShipExp(it) } ?: 0) }
    var targetExp by rememberSaveable {
        mutableIntStateOf(viewModel.getLevelExp(firstTargetIndex + 1))
    }
    var mapIndex by rememberSaveable { mutableIntStateOf(0) }
    var rankIndex by rememberSaveable { mutableIntStateOf(0) }
    var flagship by rememberSaveable { mutableStateOf(false) }
    var mvp by rememberSaveable { mutableStateOf(false) }
    var baseExp by rememberSaveable { mutableStateOf("1") }
    var mapExpVisible by remember { mutableStateOf(false) }

    val tracks = remember {
        mutableStateListOf<ExpCalcViewModel.TrackRow>().apply { addAll(initialTracks) }
    }

    val ship = shipList.getOrNull(shipIndex)
    val result = remember(currentExp, targetExp, baseExp, mvp, flagship, rankIndex) {
        ExpCalcViewModel.calcScreen(currentExp, targetExp, baseExp, mvp, flagship, rankIndex)
    }

    val mapPainter = painterResource(R.mipmap.map_base_exp)
    val mapAspect = remember(mapPainter) {
        val size = mapPainter.intrinsicSize
        if (size.width > 0f && size.height > 0f) size.width / size.height else 900f / 285f
    }

    KcaScreen(
        title = stringResource(R.string.action_expcalc),
        onBackClick = onBack,
    ) {
        val scrollState = rememberScrollState()
        val isPortrait = orientation == Configuration.ORIENTATION_PORTRAIT
        var calHidden by rememberSaveable { mutableStateOf(false) }
        val accent = colorResource(R.color.colorAccent)

        val calculatorPanel: @Composable (Modifier, Boolean) -> Unit = { panelModifier, fillHeight ->
            // ---------------------------------------------------------------------------------
            // Calculator panel
            // ---------------------------------------------------------------------------------
            Box(modifier = panelModifier) {
                Column(
                    modifier = (if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                        .verticalScroll(scrollState)
                        .background(colorResource(R.color.colorPanelBack))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    // Keep the form at a comfortable reading width and centre it on wide screens.
                    Column(
                        modifier = Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxWidth()
                            .align(Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Ship selector chip (opens searchable picker dialog for long ship lists)
                        FormRow {
                            FormLabel(
                                text = stringResource(R.string.expcalc_shipname),
                                modifier = Modifier.width(88.dp),
                            )
                            ExpDropdownChip(
                                items = shipLabels,
                                selectedIndex = shipIndex,
                                dialogTitle = stringResource(R.string.expcalc_shipname),
                                searchable = true,
                                fillWidth = true,
                                onSelected = { index ->
                                    if (index != shipIndex) {
                                        shipIndex = index
                                        shipList.getOrNull(index)?.let { selected ->
                                            val lv = viewModel.getShipLevel(selected)
                                            val afterLv = viewModel.getAfterLv(selected)
                                            currentLvIndex = (lv - 1).coerceIn(
                                                0,
                                                ExpCalcViewModel.LEVEL_MAX - 1,
                                            )
                                            targetLvIndex = if (afterLv <= 0 || lv >= afterLv) {
                                                lv.coerceIn(0, ExpCalcViewModel.LEVEL_MAX - 1)
                                            } else {
                                                (afterLv - 1).coerceIn(
                                                    0,
                                                    ExpCalcViewModel.LEVEL_MAX - 1,
                                                )
                                            }
                                            currentExp = viewModel.getShipExp(selected)
                                            targetExp = viewModel.getLevelExp(targetLvIndex + 1)
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        // Current level chip + current EXP pill
                        FormRow {
                            FormLabel(
                                text = stringResource(R.string.expcalc_currentlv),
                                modifier = Modifier.width(88.dp),
                            )
                            ExpDropdownChip(
                                items = levelList,
                                selectedIndex = currentLvIndex,
                                dialogTitle = stringResource(R.string.expcalc_currentlv),
                                prefix = "Lv.",
                                fillWidth = true,
                                onSelected = { index ->
                                    if (index != currentLvIndex) {
                                        currentLvIndex = index
                                        currentExp = viewModel.getLevelExp(index + 1)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            ValueBox(
                                text = currentExp.toString(),
                                color = MutedLabelColor,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        // Target level chip + target EXP pill
                        FormRow {
                            FormLabel(
                                text = stringResource(R.string.expcalc_targetlv),
                                modifier = Modifier.width(88.dp),
                            )
                            ExpDropdownChip(
                                items = levelList,
                                selectedIndex = targetLvIndex,
                                dialogTitle = stringResource(R.string.expcalc_targetlv),
                                prefix = "Lv.",
                                fillWidth = true,
                                onSelected = { index ->
                                    if (index != targetLvIndex) {
                                        targetLvIndex = index
                                        targetExp = viewModel.getLevelExp(index + 1)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            ValueBox(
                                text = targetExp.toString(),
                                color = MutedLabelColor,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        // Map, Rank, Flagship, and MVP chips
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ExpDropdownChip(
                                items = sortieMap,
                                selectedIndex = mapIndex,
                                prefix = "${stringResource(R.string.expcalc_map)}:",
                                onSelected = { index -> mapIndex = index },
                            )
                            ExpDropdownChip(
                                items = rankList,
                                selectedIndex = rankIndex,
                                prefix = "${stringResource(R.string.expcalc_rank)}:",
                                onSelected = { index -> rankIndex = index },
                            )
                            ModifierToggleChip(
                                text = stringResource(R.string.expcalc_flagship),
                                selected = flagship,
                                accent = accent,
                                onClick = { flagship = !flagship },
                            )
                            ModifierToggleChip(
                                text = stringResource(R.string.expcalc_mvp),
                                selected = mvp,
                                accent = accent,
                                onClick = { mvp = !mvp },
                            )
                        }

                        // Base EXP M3 input (matched to 36dp control height) + map EXP help button
                        FormRow {
                            FormLabel(
                                text = stringResource(R.string.expcalc_baseexp),
                                modifier = Modifier.width(88.dp),
                            )
                            val baseExpInteraction = remember { MutableInteractionSource() }
                            BasicTextField(
                                value = baseExp,
                                onValueChange = { next ->
                                    baseExp = next.filter { it.isDigit() }
                                },
                                singleLine = true,
                                interactionSource = baseExpInteraction,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = TextStyle(
                                    color = colorResource(R.color.black),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                ),
                                cursorBrush = SolidColor(accent),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp),
                                decorationBox = { innerTextField ->
                                    TextFieldDefaults.DecorationBox(
                                        value = baseExp,
                                        innerTextField = innerTextField,
                                        enabled = true,
                                        singleLine = true,
                                        visualTransformation = VisualTransformation.None,
                                        interactionSource = baseExpInteraction,
                                        shape = ChipShape,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        colors = TextFieldDefaults.colors(
                                            focusedContainerColor = TonalSurface,
                                            unfocusedContainerColor = TonalSurface,
                                            focusedIndicatorColor = Color.Transparent,
                                            unfocusedIndicatorColor = Color.Transparent,
                                            disabledIndicatorColor = Color.Transparent,
                                        ),
                                    )
                                },
                            )
                            IconButton(
                                onClick = { mapExpVisible = true },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_help),
                                    contentDescription = null,
                                    tint = MutedLabelColor,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        HorizontalDivider(
                            color = Color(0xFFD5D5DC),
                            thickness = 1.dp,
                        )

                        // Results + Add Plan FAB
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FormLabel(
                                        text = stringResource(R.string.expcalc_mapexp),
                                        modifier = Modifier.width(88.dp),
                                    )
                                    ValueBox(
                                        text = result.mapExp.toString(),
                                        color = MutedLabelColor,
                                        modifier = Modifier.widthIn(min = 64.dp),
                                    )
                                    Text(
                                        text = "\u00d7",
                                        color = MutedLabelColor,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 8.dp),
                                    )
                                    ValueBox(
                                        text = result.counter.toString(),
                                        color = colorResource(R.color.black),
                                        bold = true,
                                        modifier = Modifier.widthIn(min = 56.dp),
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FormLabel(
                                        text = stringResource(R.string.expcalc_remainexp),
                                        modifier = Modifier.width(88.dp),
                                    )
                                    ValueBox(
                                        text = result.remainExp.toString(),
                                        color = MutedLabelColor,
                                        modifier = Modifier.widthIn(min = 96.dp),
                                    )
                                }
                            }

                            SmallFloatingActionButton(
                                onClick = {
                                    if (ship != null) {
                                        val data = viewModel.createTrackData(
                                            ship,
                                            currentLvIndex + 1,
                                            targetLvIndex + 1,
                                            sortieMap.getOrNull(mapIndex) ?: "",
                                            rankIndex,
                                            flagship,
                                            mvp,
                                            currentExp,
                                            targetExp,
                                            result.counter,
                                            baseExp,
                                        )
                                        if (data != null) {
                                            val tag = viewModel.addTrack(data)
                                            tracks.add(viewModel.buildTrackRow(tag, data))
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                containerColor = accent,
                                contentColor = Color.White,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_add),
                                    contentDescription = null,
                                )
                            }
                        }
                    }
                }
            }
        }

        val trackList: @Composable (Modifier) -> Unit = { listModifier ->
            // ---------------------------------------------------------------------------------
            // Saved plans panel
            // ---------------------------------------------------------------------------------
            LazyColumn(
                modifier = listModifier,
                contentPadding = PaddingValues(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(tracks, key = { it.tag }) { row ->
                    TrackPlanRow(
                        row = row,
                        onRemove = {
                            val index = tracks.indexOfFirst { it.tag == row.tag }
                            if (index >= 0) tracks.removeAt(index)
                            viewModel.removeTrack(row.tag)
                        },
                    )
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            if (isPortrait) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (!calHidden) {
                        calculatorPanel(Modifier.fillMaxWidth(), false)
                    }
                    CalcHideBar(
                        expanded = !calHidden,
                        onClick = { calHidden = !calHidden },
                    )
                    trackList(Modifier.fillMaxWidth().weight(1f))
                }
            } else {
                Row(modifier = Modifier.fillMaxSize()) {
                    // Use the full width while there are no saved plans; split 0.6/0.4 once
                    // there is something to show in the plans column.
                    val hasPlans = tracks.isNotEmpty()
                    calculatorPanel(
                        Modifier
                            .weight(if (hasPlans) 0.6f else 1f)
                            .fillMaxHeight(),
                        true,
                    )
                    if (hasPlans) {
                        trackList(Modifier.weight(0.4f).fillMaxHeight())
                    }
                }
            }

            // `map_base_exp` floats over the whole screen and takes no part in its layout.
            if (mapExpVisible) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.25f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { mapExpVisible = false },
                        )
                        .padding(15.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Image(
                        painter = mapPainter,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.TopStart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(mapAspect),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Material 3 chip-based calculator controls
// ---------------------------------------------------------------------------------------------

private const val MENU_MAX_ITEMS = 50

/**
 * Material 3 chip with a trailing dropdown arrow. Opens an anchored [DropdownMenu] for short
 * lists (Map, Rank) and a fast scrollable M3 [Dialog] (with optional search) for long lists
 * (Ship, Levels).
 */
@Composable
private fun ExpDropdownChip(
    items: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    prefix: String? = null,
    dialogTitle: String = "",
    searchable: Boolean = false,
    fillWidth: Boolean = false,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedText = items.getOrNull(selectedIndex) ?: ""
    val accent = colorResource(R.color.colorAccent)

    Box(modifier = modifier) {
        Surface(
            shape = ChipShape,
            color = KcaColors.ChipSurface,
            border = BorderStroke(1.dp, KcaColors.ChipOutline),
            modifier = (if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .height(36.dp)
                .clip(ChipShape)
                .clickable(enabled = items.isNotEmpty()) { expanded = true },
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!prefix.isNullOrEmpty()) {
                    Text(
                        text = prefix,
                        color = MutedLabelColor,
                        fontSize = 13.dp.asTextSize(),
                        maxLines = 1,
                        modifier = Modifier.padding(end = 4.dp),
                    )
                }
                Text(
                    text = selectedText,
                    color = colorResource(R.color.colorBtnText),
                    fontSize = 13.dp.asTextSize(),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (fillWidth) Modifier.weight(1f) else Modifier,
                )
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = null,
                    tint = MutedLabelColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (expanded && items.size <= MENU_MAX_ITEMS) {
            DropdownMenu(
                expanded = true,
                onDismissRequest = { expanded = false },
                modifier = Modifier.heightIn(max = 320.dp),
            ) {
                items.forEachIndexed { index, label ->
                    val isSelected = index == selectedIndex
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = label,
                                color = if (isSelected) accent else colorResource(R.color.black),
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                        trailingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Done,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            expanded = false
                            onSelected(index)
                        },
                    )
                }
            }
        }
    }

    if (expanded && items.size > MENU_MAX_ITEMS) {
        ItemPickerDialog(
            title = dialogTitle,
            items = items,
            selectedIndex = selectedIndex,
            searchable = searchable,
            onDismiss = { expanded = false },
            onSelect = { index ->
                expanded = false
                onSelected(index)
            },
        )
    }
}

@Composable
private fun ItemPickerDialog(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    searchable: Boolean,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    val accent = colorResource(R.color.colorAccent)
    var search by remember { mutableStateOf("") }
    val filtered = remember(items, search) {
        if (search.isEmpty()) {
            items.mapIndexed { idx, label -> idx to label }
        } else {
            val lower = search.lowercase()
            items.mapIndexedNotNull { idx, label ->
                if (label.lowercase().contains(lower)) idx to label else null
            }
        }
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (selectedIndex - 2).coerceAtLeast(0),
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                if (title.isNotEmpty()) {
                    Text(
                        text = title,
                        color = colorResource(R.color.black),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                }
                if (searchable) {
                    KcaSearchBar(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = stringResource(R.string.shipinfo_btn_search_hint),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                    )
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                ) {
                    itemsIndexed(filtered, key = { _, pair -> pair.first }) { _, (origIndex, label) ->
                        val isSelected = origIndex == selectedIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ChipShape)
                                .background(
                                    if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent
                                )
                                .clickable { onSelect(origIndex) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) accent else colorResource(R.color.black),
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.Done,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(text = stringResource(R.string.dialog_cancel))
                    }
                }
            }
        }
    }
}

@Composable
private fun ModifierToggleChip(
    text: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    KcaChip(
        text = text,
        onClick = onClick,
        containerColor = if (selected) accent else KcaColors.ChipSurface,
        contentColor = if (selected) Color.White else colorResource(R.color.colorBtnText),
        border = BorderStroke(1.dp, if (selected) accent else KcaColors.ChipOutline),
        textSize = 13.dp.asTextSize(),
        height = 36.dp,
        icon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Filled.Done,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else {
            null
        },
    )
}

@Composable
private fun FormRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun FormLabel(text: String, modifier: Modifier) {
    Text(
        text = text,
        color = MutedLabelColor,
        fontSize = 14.dp.asTextSize(),
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun ValueBox(
    text: String,
    color: Color,
    modifier: Modifier,
    bold: Boolean = false,
) {
    Surface(
        shape = ChipShape,
        color = TonalSurface,
        modifier = modifier.height(36.dp),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                color = color,
                fontSize = 14.dp.asTextSize(),
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Saved plan row
// ---------------------------------------------------------------------------------------------

@Composable
private fun TrackPlanRow(
    row: ExpCalcViewModel.TrackRow,
    onRemove: () -> Unit,
) {
    Surface(
        shape = ChipShape,
        color = colorResource(R.color.colorAkashiTableBack),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = row.name,
                        color = colorResource(R.color.black),
                        fontSize = 16.dp.asTextSize(),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(0.35f),
                    )
                    Column(modifier = Modifier.weight(0.25f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = row.levelBefore,
                                color = colorResource(R.color.colorAccent),
                                fontSize = 14.dp.asTextSize(),
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "\u25b6",
                                color = MutedLabelColor,
                                fontSize = 10.dp.asTextSize(),
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = row.levelAfter,
                                color = colorResource(R.color.colorAccent),
                                fontSize = 14.dp.asTextSize(),
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            text = row.expLeft,
                            color = MutedLabelColor,
                            fontSize = 10.dp.asTextSize(),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Column(modifier = Modifier.weight(0.2f)) {
                        Text(
                            text = stringResource(R.string.expcalc_battle),
                            color = MutedLabelColor,
                            fontSize = 10.dp.asTextSize(),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = row.battle,
                            color = colorResource(R.color.colorBossBattle),
                            fontSize = 14.dp.asTextSize(),
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                HorizontalDivider(
                    color = colorResource(R.color.lightgray).copy(alpha = 0.5f),
                    modifier = Modifier.padding(vertical = 3.dp),
                )

                Row(modifier = Modifier.fillMaxWidth()) {
                    StatText(text = row.rank, color = colorResource(R.color.black))
                    StatText(text = row.map, color = colorResource(R.color.black))
                    StatText(
                        text = stringResource(R.string.expcalc_flagship),
                        color = if (row.flagship) {
                            colorResource(R.color.colorExpCalcFlagship)
                        } else {
                            colorResource(R.color.lightgray)
                        },
                    )
                    StatText(
                        text = stringResource(R.string.expcalc_mvp),
                        color = if (row.mvp) {
                            colorResource(R.color.colorExpCalcMVP)
                        } else {
                            colorResource(R.color.lightgray)
                        },
                    )
                }
            }

            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .size(32.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_cancel),
                    contentDescription = null,
                    tint = MutedLabelColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun RowScope.StatText(text: String, color: Color) {
    Text(
        text = text,
        color = color,
        fontSize = 12.dp.asTextSize(),
        textAlign = TextAlign.Center,
        modifier = Modifier.weight(1f),
    )
}

@Composable
private fun CalcHideBar(
    expanded: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .background(TonalSurface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(
                if (expanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down
            ),
            contentDescription = null,
            tint = MutedLabelColor,
            modifier = Modifier.size(20.dp),
        )
    }
}
