package com.bendaai.babysentry.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.Model
import com.bendaai.babysentry.ui.components.*

@Composable
internal fun QuickTimeSettings(m: Model) {
    val family = m.family
    val options = remember(family.intervals, family.disabledIntervals) { family.allIntervals }
    var editing by remember(options) { mutableStateOf<Int?>(null) }
    var adding by remember(options) { mutableStateOf(false) }

    fun close() {
        editing = null
        adding = false
    }

    Panel {
        Heading(Strings.quickTimeSelection)
        Hint(Strings.intervalsInMinutesEntryButtonsShow)
        if (adding) {
            IntervalEditor(m, null, ::close)
        } else {
            Action(Strings.addInterval, Modifier.fillMaxWidth()) {
                editing = null
                adding = true
            }
        }
        options.forEach { minutes ->
            key(minutes) {
                if (editing == minutes) {
                    IntervalEditor(m, minutes, ::close)
                } else {
                    val example = family.quickTime(m.now, minutes).hm(family.zone)
                    val label = Strings.intervalMinutes(example, minutes)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            Toggle(label, minutes in family.intervals) { enabled ->
                                m.save { it.changeInterval(minutes, minutes, enabled) }
                            }
                        }
                        IconButton(
                            onClick = { adding = false; editing = minutes },
                            modifier = Modifier.semantics { contentDescription = "${Strings.edit} · $label" }
                        ) { SymbolIcon(Symbol.EDIT, Modifier.size(20.dp), colors.primary) }
                        IconButton(
                            onClick = { m.save { it.changeInterval(minutes, null) } },
                            modifier = Modifier.semantics { contentDescription = "${Strings.delete} · $label" }
                        ) { SymbolIcon(Symbol.DELETE, Modifier.size(20.dp), colors.error) }
                    }
                }
            }
        }
        HorizontalDivider()
        Toggle(Strings.roundTo5MinuteIntervals, family.roundTimes) { round ->
            m.save { it.copy(roundTimes = round) }
        }
        Hint(Strings.currentOptions + family.quickTimes(m.now).joinToString("   ") { it.hm(family.zone) })
    }
}

@Composable
private fun IntervalEditor(m: Model, previous: Int?, close: () -> Unit) {
    var input by remember(previous) { mutableStateOf(previous?.toString().orEmpty()) }
    val minutes = input.trim().toIntOrNull()
    val error = when {
        input.isBlank() -> null
        minutes == null || minutes !in quickTimeRange -> Strings.quickIntervalRange(quickTimeRange.last)
        minutes != previous && minutes in m.family.allIntervals -> Strings.duplicateInterval
        else -> null
    }
    Field(Strings.intervalMin, input, keyboard = KeyboardType.Number, error = error) { input = it }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Action(
            Strings.save, Modifier.weight(1f), primary = true,
            enabled = error == null && minutes != null && minutes != previous
        ) {
            if (minutes != null && m.save { it.changeInterval(previous, minutes) }) close()
        }
        Action(Strings.cancel, Modifier.weight(1f), onClick = close)
    }
}
