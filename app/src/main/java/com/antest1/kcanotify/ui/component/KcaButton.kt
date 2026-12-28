package com.antest1.kcanotify.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.antest1.kcanotify.R
import com.antest1.kcanotify.ui.theme.KcaColors
import com.antest1.kcanotify.ui.theme.asTextSize

/**
 * Filled Material 3 button, equivalent to a plain XML `<Button>`.
 *
 * Like the XML buttons, the caller can override the colours (most layouts set
 * `android:backgroundTint="@color/colorBtn"`, others keep the theme primary).
 */
@Composable
fun KcaButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    textSize: TextUnit? = null,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Text(text = text, fontSize = textSize ?: TextUnit.Unspecified)
    }
}

/**
 * Tonal Material 3 button, equivalent to `style="@style/Widget.Material3.Button.TonalButton"`.
 *
 * `AppTheme` sets `colorSecondaryContainer = @color/colorBtn` and the button text appearance to
 * black, so the defaults here reproduce the grey tonal buttons used throughout the app.
 */
@Composable
fun KcaTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Text(text = text)
    }
}

/** Convenience overload of [KcaButton] with the `colorMainBtn` blue used for primary actions. */
@Composable
fun KcaMainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    KcaButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        containerColor = com.antest1.kcanotify.ui.theme.KcaColors.MainBtn,
        contentColor = com.antest1.kcanotify.ui.theme.KcaColors.BtnTextAccent,
    )
}

/**
 * Compact Material 3 chip row for bulk-selection actions on the equipment filter screens:
 * clear (showing the current selected/total count, hidden when nothing is selected),
 * select all (hidden when everything is already selected), and reverse selection (shown only when
 * partially selected so it never duplicates clear or select all).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KcaBulkSelectionActions(
    selectedCount: Int,
    totalCount: Int,
    onSelectAll: () -> Unit,
    onSelectNone: () -> Unit,
    onReverse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentColor = colorResource(R.color.colorBtnText)
    val chipBorder = BorderStroke(1.dp, KcaColors.ChipOutline)
    val textSize = 13.dp.asTextSize()

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (selectedCount > 0) {
            KcaChip(
                text = "${actionLabel(stringResource(R.string.filter_equip_none))} ($selectedCount/$totalCount)",
                onClick = onSelectNone,
                containerColor = KcaColors.ChipSurface,
                contentColor = contentColor,
                border = chipBorder,
                textSize = textSize,
                icon = {
                    Icon(
                        imageVector = Icons.Filled.Clear,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
            )
        }
        if (selectedCount < totalCount) {
            KcaChip(
                text = actionLabel(stringResource(R.string.filter_equip_all)),
                onClick = onSelectAll,
                containerColor = KcaColors.ChipSurface,
                contentColor = contentColor,
                border = chipBorder,
                textSize = textSize,
                icon = {
                    Icon(
                        imageVector = Icons.Filled.Done,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
            )
        }
        if (selectedCount in 1 until totalCount) {
            KcaChip(
                text = actionLabel(stringResource(R.string.filter_equip_rev)),
                onClick = onReverse,
                containerColor = KcaColors.ChipSurface,
                contentColor = contentColor,
                border = chipBorder,
                textSize = textSize,
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_swap_horiz),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
            )
        }
    }
}

/** "ALL" -> "All", "CLEAR" -> "Clear" (Material 3 sentence-case button labels). */
private fun actionLabel(text: String): String =
    text.lowercase().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
