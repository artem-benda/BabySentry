package com.bendaai.babysentry.ui.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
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

@Composable fun Action(label: String, modifier: Modifier = Modifier, primary: Boolean = false,
                       enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, modifier.heightIn(min = 48.dp), enabled = enabled,
        shape = RoundedCornerShape(13.dp), contentPadding = PaddingValues(6.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (primary) colors.primary else colors.surfaceVariant,
            contentColor = if (primary) colors.onPrimary else colors.onSurface
        )) { Text(label, fontSize = 14.sp) }
}

@Composable fun Field(label: String, value: String, modifier: Modifier = Modifier, change: (String) -> Unit) {
    OutlinedTextField(value, change, modifier.fillMaxWidth(), singleLine = true,
        shape = RoundedCornerShape(12.dp), label = { Text(label) })
}

@Composable fun Toggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { change(!value) }.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, change)
    }
}

@Composable fun Choices(labels: List<String>, current: Int, select: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { index, label -> Action(label, primary = current == index) { select(index) } }
    }
}

@Composable fun DateLine(date: LocalDate, limit: LocalDate, change: (LocalDate) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Action("‹") { change(date.shift(-1)) }
        TextButton({ change(limit) }) { Text("$date  ·  Сегодня") }
        Action("›", enabled = date < limit) { change(date.shift(1)) }
    }
}

@Composable fun EventLine(child: Child, e: Event, zone: TimeZone, now: Long, edit: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = edit).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(e.start.hm(zone), fontWeight = FontWeight.Bold)
        Column(Modifier.weight(1f)) {
            Text(e.label + if (e.food != null && e.title.isNotBlank()) " · " + e.title else "")
            Text("${child.symbol} ${child.name}", color = child.tint(), fontSize = 14.sp)
            if (e.note.isNotBlank()) Hint(e.note)
        }
        Hint(when {
            e.sleep && e.end == null -> if (e.paused) "Пауза" else "Спит"
            e.end != null -> duration(e.length(now))
            e.amount != null -> "${e.amount} ${e.unit}"
            else -> "›"
        })
    }
}
