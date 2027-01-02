package com.bendaai.babysentry.ui.components

import com.bendaai.babysentry.Strings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bendaai.babysentry.domain.sleep.*
import kotlinx.datetime.*

val Night = darkColorScheme(
    background = Color(0xff0e1427), surface = Color(0xff19233b),
    surfaceVariant = Color(0xff273950), onSurface = Color(0xfff4f6ff),
    onBackground = Color(0xfff4f6ff), onSurfaceVariant = Color(0xffacb9d1),
    primary = Color(0xff97e3dd), onPrimary = Color(0xff102431),
    outlineVariant = Color(0xff303c55)
)
val Day = lightColorScheme(primary = Color(0xff116661), background = Color(0xffeef3fa), surface = Color.White)
val colors @Composable get() = MaterialTheme.colorScheme
val Child.symbol get() = listOf("●", "◆", "▲")[slot]
@Composable fun Child.tint() = if (colors.background == Night.background)
    listOf(Color(0xffaca2ff),Color(0xff70ddd2),Color(0xffffbc80))[slot]
else listOf(Color(0xff6042a2),Color(0xff126457),Color(0xff994611))[slot]

@Composable fun Heading(text: String) = Text(text, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
@Composable fun Hint(text: String) = Text(text, color = colors.onSurfaceVariant, fontSize = 13.sp, lineHeight = 17.sp)
@Composable fun Panel(modifier: Modifier = Modifier, compact: Boolean = false, body: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.surface) {
        Column(Modifier.padding(if (compact) 8.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp), content = body)
    }
}

internal val actionCornerRadius = 13.dp

@Composable fun Action(label: String, modifier: Modifier = Modifier, primary: Boolean = false,
                       enabled: Boolean = true, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val motion = LocalMotion.current
    val scale = animateFloatAsState(
        if (pressed && enabled && motion) 0.96f else 1f,
        if (!motion) snap() else if (pressed) tween(75) else spring(0.65f, 550f),
        label = Strings.press,
    )
    val background by animateColorAsState(
        if (primary) colors.primary else colors.surfaceVariant,
        if (motion) tween(170) else snap(), label = Strings.selection,
    )
    val foreground by animateColorAsState(
        if (primary) colors.onPrimary else colors.onSurface,
        if (motion) tween(170) else snap(), label = Strings.buttonText,
    )
    Button({
        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
        onClick()
    }, modifier.heightIn(min = 48.dp).graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }, enabled = enabled, interactionSource = interactions,
        shape = RoundedCornerShape(actionCornerRadius), contentPadding = PaddingValues(6.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = background,
            contentColor = foreground
        )) { Text(label, fontSize = 14.sp) }
}

internal fun String.normalizeDigits() = buildString {
    this@normalizeDigits.forEach { append(it.digitToIntOrNull()?.digitToChar() ?: if (it == '٫') '.' else it) }
}

@Composable fun Field(label: String, value: String, modifier: Modifier = Modifier,
                      keyboard: KeyboardType = KeyboardType.Text, error: String? = null, change: (String) -> Unit) {
    val numeric = keyboard == KeyboardType.Number || keyboard == KeyboardType.Decimal
    OutlinedTextField(value, { change(if (numeric) it.normalizeDigits() else it) }, modifier.fillMaxWidth(), singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard), isError = error != null,
        supportingText = error?.let { { Text(it) } },
        shape = RoundedCornerShape(12.dp), label = { Text(label) })
}

@Composable fun Toggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = change).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, null)
    }
}

@Composable fun Choices(labels: List<String>, current: Int, select: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { index, label -> Action(label, Modifier.semantics { selected = current == index }, primary = current == index) { select(index) } }
    }
}

@Composable fun EventLine(child: Child, e: Event, zone: TimeZone, now: Long, edit: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = Strings.editEntry, onClick = edit).heightIn(min = 48.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(e.start.hm(zone), fontWeight = FontWeight.Bold)
        Column(Modifier.weight(1f)) {
            Text(e.label + if (e.food != null && e.title.isNotBlank()) " · " + e.title else "")
            Text("${child.symbol} ${child.name}", color = child.tint(), fontSize = 14.sp)
            if (e.food == Food.BREAST) {
                val time = e.nursing
                if (time != null) Hint(Strings.left0Right1Last2(time.left.timerText(), time.right.timerText(), time.last.label.lowercase()))
                else if (e.side.isNotBlank()) Hint(FeedSide.label(e.side))
            }
            if (e.kind == Kind.NIGHT && e.pauses.isNotEmpty()) {
                val awake = e.pauses.sumOf { (it.end ?: now) - it.start }
                Hint(Strings.wakeUps01(e.pauses.size, duration(awake)))
            }
            if (e.hasPhoto) Hint(Strings.photoOpenEntry)
            if (e.note.isNotBlank()) Hint(e.note)
        }
        Hint(when {
            e.sleep && e.end == null -> if (e.paused) Strings.pause else Strings.sleeping
            e.nursing != null -> e.nursing.total.timerText()
            e.end != null -> duration(e.length(now))
            e.amount != null -> "${e.amount.numberText()} ${VolumeUnit.label(e.unit)}"
            else -> "›"
        })
    }
}

internal fun Long.timerText(): String {
    val hours = this / 3600
    val minutes = (this / 60 % 60).toString().padStart(2, '0')
    val seconds = (this % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:$minutes:$seconds" else "$minutes:$seconds"
}
