package com.antest1.kcanotify.ui.component

import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import androidx.appcompat.widget.AppCompatSpinner
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.antest1.kcanotify.R

/**
 * Platform form widgets hosted in Compose.
 *
 * These three controls deliberately use `AndroidView` instead of Material 3 alternatives: the
 * existing screens are built on the platform `Spinner`, `EditText` and `CheckBox`, and the AppTheme
 * drawables, dialog-style spinner popup, text metrics and touch targets have no exact Compose
 * equivalent. Hosting the real widgets keeps the migrated screens pixel-identical to the XML.
 */

/**
 * `Spinner` with a given closed/dropdown item layout.
 *
 * The item list is expected to be stable for the lifetime of the screen; if its size changes the
 * adapter is rebuilt in [AndroidView.update]. An empty list plus `enabled = false` reproduces the
 * XML screens that clear a spinner's adapter and disable it.
 */
@Composable
fun KcaSpinner(
    items: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    itemLayout: Int = android.R.layout.simple_spinner_item,
    dropdownLayout: Int = R.layout.spinner_dropdown_item,
) {
    val currentOnSelected by rememberUpdatedState(onSelected)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { context ->
                AppCompatSpinner(context).apply {
                    adapter = spinnerAdapter(context, items, itemLayout, dropdownLayout)
                    isEnabled = enabled
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(
                            parent: AdapterView<*>?,
                            view: View?,
                            position: Int,
                            id: Long,
                        ) {
                            currentOnSelected(position)
                        }

                        override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                    }
                    setSelection(selectedIndex, false)
                }
            },
            update = { spinner ->
                if (spinner.adapter?.count != items.size) {
                    spinner.adapter = spinnerAdapter(spinner.context, items, itemLayout, dropdownLayout)
                }
                if (spinner.isEnabled != enabled) {
                    spinner.isEnabled = enabled
                }
                if (spinner.selectedItemPosition != selectedIndex) {
                    spinner.setSelection(selectedIndex, false)
                }
            },
        )
        // The platform spinner background does not draw its arrow when hosted in Compose;
        // draw the same small filled triangle the XML spinners show.
        Canvas(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 8.dp)
                .size(width = 9.dp, height = 6.dp),
        ) {
            val path = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width / 2f, size.height)
                close()
            }
            drawPath(path, Color(0xFF49454F))
        }
    }
}

private fun spinnerAdapter(
    context: android.content.Context,
    items: List<String>,
    itemLayout: Int,
    dropdownLayout: Int,
): ArrayAdapter<String> =
    ArrayAdapter(context, itemLayout, items).apply {
        setDropDownViewResource(dropdownLayout)
    }

/**
 * Numeric, centre-aligned `EditText` with the platform underline (`ems = 10`, like the XML).
 */
@Composable
fun KcaEditText(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            EditText(context).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                setEms(10)
                setText(value)
                setSelection(text.length)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(
                        s: CharSequence?,
                        start: Int,
                        count: Int,
                        after: Int,
                    ) = Unit

                    override fun onTextChanged(
                        s: CharSequence?,
                        start: Int,
                        before: Int,
                        count: Int,
                    ) = Unit

                    override fun afterTextChanged(s: Editable?) {
                        currentOnValueChange(s?.toString() ?: "")
                    }
                })
            }
        },
        update = { editText ->
            if (editText.text.toString() != value) {
                editText.setText(value)
                editText.setSelection(editText.text.length)
            }
        },
    )
}

/**
 * Platform `EditText` for free-text search fields: default underline, default alignment and the
 * caller's hint. The XML search field in Ship Info uses `textSize=14sp`.
 */
@Composable
fun KcaPlainEditText(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    inputType: Int = InputType.TYPE_CLASS_TEXT,
) {
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            EditText(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                this.hint = hint
                this.inputType = inputType
                setText(value)
                setSelection(text.length)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(
                        s: CharSequence?,
                        start: Int,
                        count: Int,
                        after: Int,
                    ) = Unit

                    override fun onTextChanged(
                        s: CharSequence?,
                        start: Int,
                        before: Int,
                        count: Int,
                    ) = Unit

                    override fun afterTextChanged(s: Editable?) {
                        currentOnValueChange(s?.toString() ?: "")
                    }
                })
            }
        },
        update = { editText ->
            if (editText.inputType != inputType) {
                editText.inputType = inputType
            }
            if (editText.text.toString() != value) {
                editText.setText(value)
                editText.setSelection(editText.text.length)
            }
        },
    )
}

/**
 * Platform `CheckBox`; the caller applies the XML `scaleX/Y = 0.75` and `translationX = -16dp`.
 */
@Composable
fun KcaCheckBox(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    textSizeDp: Float = 20f,
) {
    val currentOnCheckedChange by rememberUpdatedState(onCheckedChange)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            CheckBox(context).apply {
                this.text = text
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, textSizeDp)
                isChecked = checked
                setOnCheckedChangeListener { _, value -> currentOnCheckedChange(value) }
            }
        },
        update = { checkBox ->
            if (checkBox.text.toString() != text) {
                checkBox.text = text
            }
            checkBox.setTextSize(TypedValue.COMPLEX_UNIT_DIP, textSizeDp)
            if (checkBox.isChecked != checked) {
                checkBox.setOnCheckedChangeListener(null)
                checkBox.isChecked = checked
                checkBox.setOnCheckedChangeListener { _, value -> currentOnCheckedChange(value) }
            }
        },
    )
}
