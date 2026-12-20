package com.bendaai.babysentry.ui.components

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp

enum class TemporalFormat(private val pattern: String) : VisualTransformation {
    DATE("####-##-##"),
    TIME("##:##"),
    DATE_TIME("####-##-## ##:##");

    private val positions = pattern.indices.filter { pattern[it] == '#' }

    fun format(input: String): String? {
        val digits = input.filter { it in '0'..'9' }
        if (digits.length > positions.size) return null
        val formatted = buildString {
            digits.forEachIndexed { index, digit ->
                while (length < positions[index]) append(pattern[length])
                append(digit)
            }
        }
        return formatted.takeIf { input == digits || input == formatted }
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

@Composable
fun TemporalField(
    label: String,
    value: String,
    format: TemporalFormat,
    modifier: Modifier = Modifier,
    change: (String) -> Unit,
) {
    OutlinedTextField(
        value = value.filter { it in '0'..'9' },
        onValueChange = { format.format(it)?.let(change) },
        visualTransformation = format,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        label = { Text(label) },
    )
}
