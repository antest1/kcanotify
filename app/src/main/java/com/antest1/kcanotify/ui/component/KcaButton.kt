package com.antest1.kcanotify.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antest1.kcanotify.R
import androidx.compose.ui.unit.TextUnit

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
 * Row of the three bulk-selection actions used by the equipment filter screens:
 * select all, select none and reverse the selection.
 *
 * Material 3 outlined buttons (secondary action emphasis) with a leading icon and a
 * title-cased label, evenly distributed with 8dp spacing.
 */
@Composable
fun KcaBulkSelectionActions(
    onSelectAll: () -> Unit,
    onSelectNone: () -> Unit,
    onReverse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KcaOutlinedActionButton(
            icon = Icons.Filled.Done,
            text = actionLabel(stringResource(R.string.filter_equip_all)),
            onClick = onSelectAll,
            modifier = Modifier.weight(1f),
        )
        KcaOutlinedActionButton(
            icon = Icons.Filled.Clear,
            text = actionLabel(stringResource(R.string.filter_equip_none)),
            onClick = onSelectNone,
            modifier = Modifier.weight(1f),
        )
        KcaOutlinedActionButton(
            icon = Icons.Filled.Refresh,
            text = actionLabel(stringResource(R.string.filter_equip_rev)),
            onClick = onReverse,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun KcaOutlinedActionButton(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.primaryContainer,
        ),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** "ALL" -> "All", "CLEAR" -> "Clear" (Material 3 sentence-case button labels). */
private fun actionLabel(text: String): String =
    text.lowercase().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
