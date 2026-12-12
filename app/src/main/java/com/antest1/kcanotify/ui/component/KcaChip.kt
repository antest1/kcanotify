package com.antest1.kcanotify.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antest1.kcanotify.ui.theme.KcaColors

private val KcaChipShape = RoundedCornerShape(8.dp)

/**
 * Compact Material 3-styled chip used for world selectors, modifier toggles, and filters.
 *
 * Uses `32.dp` height and tighter horizontal padding than Material 3's default `FilterChip` /
 * `SuggestionChip` so chip groups pack cleanly into 1–2 rows on narrow phone screens.
 */
@Composable
fun KcaChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = KcaColors.Btn,
    contentColor: Color = KcaColors.BtnText,
    border: BorderStroke? = null,
    textSize: TextUnit = 13.sp,
    height: Dp = 32.dp,
    horizontalPadding: Dp = 10.dp,
    minWidth: Dp = 0.dp,
    icon: @Composable (() -> Unit)? = null,
) {
    Surface(
        shape = KcaChipShape,
        color = containerColor,
        contentColor = contentColor,
        border = border,
        modifier = modifier
            .height(height)
            .widthIn(min = minWidth)
            .clip(KcaChipShape)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                icon()
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontSize = textSize,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}
