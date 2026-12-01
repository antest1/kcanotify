package com.antest1.kcanotify.activity

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.antest1.kcanotify.R
import com.antest1.kcanotify.ui.component.KcaCheckBox
import com.antest1.kcanotify.ui.component.KcaEditText
import com.antest1.kcanotify.ui.component.KcaScreen
import com.antest1.kcanotify.ui.component.KcaSpinner
import com.antest1.kcanotify.ui.theme.asTextSize
import com.antest1.kcanotify.viewmodel.ExpCalcViewModel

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

    var shipIndex by remember { mutableIntStateOf(0) }
    var currentLvIndex by remember { mutableIntStateOf(firstCurrentIndex) }
    var targetLvIndex by remember { mutableIntStateOf(firstTargetIndex) }
    var currentExp by remember { mutableIntStateOf(firstShip?.let { viewModel.getShipExp(it) } ?: 0) }
    var targetExp by remember {
        mutableIntStateOf(viewModel.getLevelExp(firstTargetIndex + 1))
    }
    var mapIndex by remember { mutableIntStateOf(0) }
    var rankIndex by remember { mutableIntStateOf(0) }
    var flagship by remember { mutableStateOf(false) }
    var mvp by remember { mutableStateOf(false) }
    var baseExp by remember { mutableStateOf("1") }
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

    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // The XML content root is focusable so the BaseExp EditText does not take initial focus.
        initialFocus.requestFocus()
    }

    KcaScreen(
        title = stringResource(R.string.action_expcalc),
        onBackClick = onBack,
    ) {
        val scrollState = rememberScrollState()
        val isPortrait = orientation == Configuration.ORIENTATION_PORTRAIT
        var calHidden by remember { mutableStateOf(false) }

        val calculatorPanel: @Composable (Modifier, Boolean) -> Unit = { panelModifier, fillHeight ->
            // ---------------------------------------------------------------------------------
            // Calculator panel
            // ---------------------------------------------------------------------------------
            Box(modifier = panelModifier) {
                Column(
                    modifier = (if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                        .verticalScroll(scrollState)
                        .background(colorResource(R.color.colorPanelBack))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    // Keep the form at a comfortable reading width and centre it; this only
                    // takes effect on wide screens (portrait and the 0.6 split stay as-is).
                    Column(
                        modifier = Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxWidth()
                            .align(Alignment.CenterHorizontally),
                    ) {
                    FormRow {
                        FormLabel(
                            text = stringResource(R.string.expcalc_shipname),
                            modifier = Modifier.padding(4.dp).padding(end = 8.dp),
                        )
                        KcaSpinner(
                            items = shipLabels,
                            selectedIndex = shipIndex,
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
                            modifier = Modifier.weight(3f),
                        )
                    }

                    FormRow {
                        FormLabel(
                            text = stringResource(R.string.expcalc_currentlv),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .width(100.dp)
                                .padding(4.dp),
                        )
                        KcaSpinner(
                            items = levelList,
                            selectedIndex = currentLvIndex,
                            onSelected = { index ->
                                if (index != currentLvIndex) {
                                    currentLvIndex = index
                                    currentExp = viewModel.getLevelExp(index + 1)
                                }
                            },
                            modifier = Modifier.weight(1.5f),
                        )
                        ValueBox(
                            text = currentExp.toString(),
                            color = colorResource(R.color.grey),
                            modifier = Modifier
                                .weight(1.2f)
                                .padding(horizontal = 10.dp)
                                .widthIn(min = 60.dp),
                        )
                    }

                    FormRow {
                        FormLabel(
                            text = stringResource(R.string.expcalc_targetlv),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .width(100.dp)
                                .padding(4.dp),
                        )
                        KcaSpinner(
                            items = levelList,
                            selectedIndex = targetLvIndex,
                            onSelected = { index ->
                                if (index != targetLvIndex) {
                                    targetLvIndex = index
                                    targetExp = viewModel.getLevelExp(index + 1)
                                }
                            },
                            modifier = Modifier.weight(1.5f),
                        )
                        ValueBox(
                            text = targetExp.toString(),
                            color = colorResource(R.color.grey),
                            modifier = Modifier
                                .weight(1.2f)
                                .padding(horizontal = 10.dp)
                                .widthIn(min = 60.dp),
                        )
                    }

                    FormRow {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FormLabel(
                                text = stringResource(R.string.expcalc_map),
                                modifier = Modifier.padding(4.dp).padding(end = 8.dp),
                            )
                            KcaSpinner(
                                items = sortieMap,
                                selectedIndex = mapIndex,
                                onSelected = { index -> mapIndex = index },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FormLabel(
                                text = stringResource(R.string.expcalc_rank),
                                modifier = Modifier.padding(4.dp).padding(end = 8.dp),
                            )
                            KcaSpinner(
                                items = rankList,
                                selectedIndex = rankIndex,
                                onSelected = { index -> rankIndex = index },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    FormRow {
                        FormLabel(
                            text = stringResource(R.string.expcalc_baseexp),
                            modifier = Modifier.padding(4.dp).padding(end = 8.dp),
                        )
                        KcaEditText(
                            value = baseExp,
                            onValueChange = { baseExp = it },
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { mapExpVisible = true },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_help),
                                contentDescription = null,
                                tint = colorResource(R.color.black),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth()) {
                        KcaCheckBox(
                            text = stringResource(R.string.expcalc_flagship),
                            checked = flagship,
                            onCheckedChange = { flagship = it },
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer {
                                    scaleX = 0.75f
                                    scaleY = 0.75f
                                    translationX = -16.dp.toPx()
                                },
                        )
                        KcaCheckBox(
                            text = stringResource(R.string.expcalc_mvp),
                            checked = mvp,
                            onCheckedChange = { mvp = it },
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer {
                                    scaleX = 0.75f
                                    scaleY = 0.75f
                                    translationX = -16.dp.toPx()
                                },
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp)
                            .height(2.dp)
                            .alpha(0.5f)
                            .background(colorResource(R.color.grey)),
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 5.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ResultLabel(
                                text = stringResource(R.string.expcalc_mapexp),
                                modifier = Modifier.weight(2f),
                            )
                            Row(
                                modifier = Modifier.weight(3f),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ValueBox(
                                    text = result.mapExp.toString(),
                                    color = colorResource(R.color.grey),
                                    modifier = Modifier.widthIn(min = 60.dp),
                                )
                                Text(
                                    text = "\u00d7",
                                    color = colorResource(R.color.black),
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                )
                                ValueBox(
                                    text = result.counter.toString(),
                                    color = colorResource(R.color.black),
                                    modifier = Modifier.widthIn(min = 60.dp),
                                )
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, bottom = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ResultLabel(
                                text = stringResource(R.string.expcalc_remainexp),
                                modifier = Modifier.weight(2f),
                            )
                            Row(
                                modifier = Modifier.weight(3f),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ValueBox(
                                    text = result.remainExp.toString(),
                                    color = colorResource(R.color.grey),
                                    modifier = Modifier
                                        .weight(1.5f)
                                        .widthIn(min = 60.dp),
                                )
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    }
                }

                // Keep the add button at the form's right edge on wide screens.
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxWidth()
                            .align(Alignment.Center),
                    ) {
                        FloatingActionButton(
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
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 6.dp)
                                .scale(0.8f),
                            containerColor = colorResource(R.color.colorAccent),
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            elevation = FloatingActionButtonDefaults.elevation(
                                0.dp,
                                0.dp,
                                0.dp,
                                0.dp,
                            ),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_add),
                                contentDescription = null,
                            )
                        }
                    }
                }

                if (mapExpVisible) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(15.dp),
                    ) {
                        Image(
                            painter = mapPainter,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.TopStart,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(mapAspect)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { mapExpVisible = false },
                                ),
                        )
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
                contentPadding = PaddingValues(5.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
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

        if (isPortrait) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(initialFocus)
                    .focusable(),
            ) {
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
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(initialFocus)
                    .focusable(),
            ) {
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
    }
}

// ---------------------------------------------------------------------------------------------
// Calculator building blocks
// ---------------------------------------------------------------------------------------------

@Composable
private fun FormRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun FormLabel(text: String, modifier: Modifier) {
    Text(
        text = text,
        color = colorResource(R.color.black),
        fontSize = 18.dp.asTextSize(),
        modifier = modifier,
    )
}

@Composable
private fun ResultLabel(text: String, modifier: Modifier) {
    Text(
        text = text,
        color = colorResource(R.color.black),
        fontSize = 18.dp.asTextSize(),
        modifier = modifier,
    )
}

@Composable
private fun ValueBox(text: String, color: Color, modifier: Modifier) {
    Box(
        modifier = modifier
            .background(colorResource(R.color.colorDataArea))
            .padding(5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 16.dp.asTextSize(),
            textAlign = TextAlign.Center,
        )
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colorResource(R.color.colorAkashiTableBack))
            .padding(6.dp),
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
                    fontSize = 18.dp.asTextSize(),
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
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "\u25b6",
                            color = colorResource(R.color.black),
                            fontSize = 10.dp.asTextSize(),
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = row.levelAfter,
                            color = colorResource(R.color.colorAccent),
                            fontSize = 14.dp.asTextSize(),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(
                        text = row.expLeft,
                        color = colorResource(R.color.black),
                        fontSize = 9.dp.asTextSize(),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(modifier = Modifier.weight(0.2f)) {
                    Text(
                        text = stringResource(R.string.expcalc_battle),
                        color = colorResource(R.color.black),
                        fontSize = 9.dp.asTextSize(),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = row.battle,
                        color = colorResource(R.color.colorBossBattle),
                        fontSize = 14.dp.asTextSize(),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 1.dp)
                    .height(1.dp)
                    .background(colorResource(R.color.lightgray).copy(alpha = 0.5f)),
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

        Icon(
            painter = painterResource(R.drawable.ic_cancel),
            contentDescription = null,
            tint = colorResource(R.color.colorBtnText),
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .padding(4.dp)
                .size(24.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onRemove,
                ),
        )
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
            .height(20.dp)
            .background(colorResource(R.color.colorDataArea))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(
                if (expanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down
            ),
            contentDescription = null,
            tint = colorResource(R.color.black),
            modifier = Modifier.size(20.dp),
        )
    }
}
