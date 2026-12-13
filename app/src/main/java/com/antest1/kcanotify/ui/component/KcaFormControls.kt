package com.antest1.kcanotify.ui.component

import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import androidx.appcompat.widget.AppCompatSpinner
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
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
 * When [items] changes (size or contents) the adapter is rebuilt in [AndroidView.update]. An empty
 * list plus `enabled = false` reproduces the XML screens that clear a spinner's adapter and disable
 * it.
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
    AndroidView(
        // Give AppCompatSpinner a bounded height when the caller doesn't supply one (e.g. inside
        // verticalScroll) so MeasureSpec.EXACTLY is passed and the native dropdown arrow renders.
        modifier = modifier.heightIn(min = 36.dp, max = 40.dp),
        factory = { context ->
            AppCompatSpinner(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                adapter = spinnerAdapter(context, items, itemLayout, dropdownLayout)
                tag = items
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
                if (selectedIndex in items.indices) {
                    setSelection(selectedIndex, false)
                }
            }
        },
        update = { spinner ->
            if (spinner.tag != items) {
                spinner.adapter = spinnerAdapter(spinner.context, items, itemLayout, dropdownLayout)
                spinner.tag = items
            }
            if (spinner.isEnabled != enabled) {
                spinner.isEnabled = enabled
            }
            if (selectedIndex in items.indices && spinner.selectedItemPosition != selectedIndex) {
                spinner.setSelection(selectedIndex, false)
            }
        },
    )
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

/**
 * Material 3 pill-shaped search bar for live in-place list filtering, with a leading search icon
 * and a trailing clear icon when [value] is non-empty.
 */
@Composable
fun KcaSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
            )
        },
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(
                        imageVector = Icons.Filled.Clear,
                        contentDescription = null,
                    )
                }
            }
        } else {
            null
        },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color(0xFFEEEFF3),
            unfocusedContainerColor = Color(0xFFEEEFF3),
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            cursorColor = colorResource(R.color.colorAccent),
        ),
        modifier = modifier,
    )
}
