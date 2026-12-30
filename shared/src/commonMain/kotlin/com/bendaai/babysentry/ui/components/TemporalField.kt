package com.bendaai.babysentry.ui.components

import com.bendaai.babysentry.Strings
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import com.bendaai.babysentry.domain.sleep.*
import kotlinx.datetime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp

enum class TemporalFormat(private val pattern: String) : VisualTransformation {
    DATE("####-##-##"),
    TIME("##:##"),
    DATE_TIME("####-##-## ##:##");

    private val positions = pattern.indices.filter { pattern[it] == '#' }

    fun format(input: String): String? {
        val normalized = input.normalizeDigits()
        val digits = normalized.filter { it in '0'..'9' }
        if (digits.length > positions.size) return null
        val formatted = buildString {
            digits.forEachIndexed { index, digit ->
                while (length < positions[index]) append(pattern[length])
                append(digit)
            }
        }
        return formatted.takeIf { normalized == digits || normalized == formatted }
    }

    override fun filter(text: AnnotatedString): TransformedText {
        val display = format(text.text) ?: return TransformedText(text, OffsetMapping.Identity)
        val offsets = object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = positions.getOrNull(offset)
                ?.coerceAtMost(display.length) ?: display.length

            override fun transformedToOriginal(offset: Int) = positions.count { it < offset }
        }
        return TransformedText(AnnotatedString(display), offsets)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemporalField(
    label: String,
    value: String,
    format: TemporalFormat,
    modifier: Modifier = Modifier,
    zone: TimeZone = TimeZone.currentSystemDefault(),
    error: String? = null,
    onMinuteStep: ((Int) -> Unit)? = null,
    change: (String) -> Unit,
) {
    var calendar by remember { mutableStateOf(false) }
    var clock by remember { mutableStateOf(false) }
    val issue = error ?: if (value.isBlank()) null else runCatching {
        when (format) {
            TemporalFormat.DATE -> parseDate(value, label)
            TemporalFormat.TIME -> parseTime(value, label)
            TemporalFormat.DATE_TIME -> value.parse(zone, label)
        }
    }.exceptionOrNull()?.message?.substringAfter(" — ")
    Column(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Match the space Material reserves above the outline for its floating label.
            val labelInset =
                with(LocalDensity.current) { MaterialTheme.typography.bodySmall.lineHeight.toDp() / 2 }
            val stepButton = Modifier.padding(top = labelInset)
            if (onMinuteStep != null) {
                Action(
                    "−1",
                    stepButton.semantics {
                        contentDescription = Strings.oneMinuteEarlier
                    }) { onMinuteStep(-1) }
            }
            OutlinedTextField(
                value = value.filter { it in '0'..'9' },
                onValueChange = { format.format(it)?.let(change) },
                visualTransformation = format,
                textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
                isError = issue != null,
                supportingText = issue?.takeIf { onMinuteStep == null }?.let { { Text(it) } },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                label = { Text(label) },
            )
            if (onMinuteStep != null) {
                Action(
                    "+1",
                    stepButton.semantics {
                        contentDescription = Strings.oneMinuteLater
                    }) { onMinuteStep(1) }
            }
        }
        if (onMinuteStep != null && issue != null) {
            Text(
                issue,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        FlowRow(Modifier.align(if (onMinuteStep == null) Alignment.Start else Alignment.CenterHorizontally)) {
            if (format != TemporalFormat.TIME) TextButton({
                calendar = true
            }) { Text(Strings.date) }
            if (format != TemporalFormat.DATE) TextButton({ clock = true }) { Text(Strings.time) }
        }
    }
    if (calendar || clock) {
        val today = timestamp().local(zone)
        val date = LocalDate.Formats.ISO.parseOrNull(value.substringBefore(' ')) ?: today.date
        val time = LocalTime.Formats.ISO.parseOrNull(value.substringAfter(' ')) ?: today.time
        if (calendar) CalendarDialog(minOf(today.date, date), today.date, { calendar = false }) {
            calendar = false
            change(
                if (format == TemporalFormat.DATE) it.toString() else "$it ${
                    time.toString().take(5)
                }"
            )
        }
        if (clock) {
            val state = rememberTimePickerState(time.hour, time.minute, is24Hour = true)
            AlertDialog(
                { clock = false },
                text = {
                    Box(
                        Modifier.verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                    ) {
                        TimePicker(state, layoutType = TimePickerLayoutType.Vertical)
                    }
                },
                confirmButton = {
                    TextButton({
                        val hm = LocalTime(state.hour, state.minute).toString().take(5)
                        change(if (format == TemporalFormat.TIME) hm else "$date $hm")
                        clock = false
                    }) { Text(Strings.select) }
                },
                dismissButton = { TextButton({ clock = false }) { Text(Strings.cancel) } })
        }
    }
}
