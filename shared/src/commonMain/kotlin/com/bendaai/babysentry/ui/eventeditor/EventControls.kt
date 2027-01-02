package com.bendaai.babysentry.ui.eventeditor

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.Model
import com.bendaai.babysentry.navigation.Sheet
import com.bendaai.babysentry.ui.components.*

@Composable
internal fun EventKindPicker(m: Model, sheet: Sheet.PickKind, close: () -> Unit) {
    val sleep = sheet.sleepChild != null
    val kinds = if (sleep) listOf(Kind.DAY, Kind.NIGHT) else Kind.entries
    EventForm(if (sleep) Strings.selectSleepType else Strings.addEntry, close) {
        kinds.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { kind ->
                    Action(kind.label, Modifier.weight(1f)) {
                        m.edit(child = sheet.sleepChild, kind = kind)
                    }
                }
            }
        }
    }
}

internal fun Kind.formTitle(editing: Boolean) = if (editing) "$label · ${Strings.edit}" else when (this) {
    Kind.DAY -> Strings.addNap
    Kind.NIGHT -> Strings.addNightSleep
    Kind.FEED -> Strings.addFeeding
    Kind.ACTIVITY -> Strings.addActivity
    Kind.DIAPER -> Strings.addDiaper
    Kind.GROWTH -> Strings.addMeasurement
    Kind.MILESTONE -> Strings.addMilestone
}

@Composable
internal fun ChildSelector(
    children: List<Child>,
    selected: Set<String>,
    multiple: Boolean,
    onSelection: (Set<String>) -> Unit,
) {
    if (children.size < 2) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (multiple) {
            Hint(if (selected.size > 1) Strings.sharedEventDetails else Strings.chooseEventChildren)
        }
        FlowRow(
            if (multiple) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            children.forEach { child ->
                val active = child.id in selected
                val tint = child.tint()
                val shape = RoundedCornerShape(13.dp)
                val interaction = if (multiple) {
                    Modifier.toggleable(active, role = Role.Checkbox) { checked ->
                        onSelection(if (checked) selected + child.id else selected - child.id)
                    }
                } else {
                    Modifier.selectable(active, role = Role.RadioButton) { onSelection(setOf(child.id)) }
                }
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                        .background(if (active) tint.copy(alpha = 0.14f) else colors.background)
                        .border(1.dp, if (active) tint else colors.outlineVariant, shape)
                        .then(interaction).padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (multiple) {
                        Box(
                            Modifier.size(18.dp).border(1.5.dp, tint, CircleShape)
                                .background(if (active) tint else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (active) SymbolIcon(Symbol.CHECK, Modifier.size(16.dp), colors.background)
                        }
                    } else {
                        Text(child.symbol, color = tint)
                    }
                    Text(child.name, color = if (active) colors.onSurface else colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun Suggestions(
    m: Model,
    children: List<Child>,
    kind: Kind,
    active: Favorite?,
    apply: (Favorite) -> Unit,
) {
    val ids = children.map { it.id }
    val pinned = remember(children, kind) {
        children.flatMap { it.favorites }.filter { it.kind == kind }.distinct()
    }
    val recent = remember(ids, pinned, kind, m.historyRevision) {
        m.suggestions(ids, kind).filterNot { it in pinned }.take(5)
    }
    if (pinned.isEmpty() && recent.isEmpty()) return
    Column {
        Hint(Strings.favoritesAndRecent)
        key(ids) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                (pinned + recent).forEach { item ->
                    val saved = item in pinned
                    val label = item.caption()
                    val group = if (saved) Strings.favoriteLabel else Strings.recentLabel
                    PresetChip(
                        label, item == active, description = "$group · $label",
                        icon = {
                            if (saved) {
                                val gold = if (colors.background == Night.background) Color(0xffffce81) else Color(0xff8a5700)
                                Text("★", color = gold)
                            } else {
                                SymbolIcon(Symbol.TIMER, Modifier.size(16.dp))
                            }
                        }
                    ) { apply(item) }
                }
            }
        }
    }
}

private fun Favorite.caption() = listOfNotNull(
    food?.label, title.takeIf { it.isNotBlank() }, amount?.let { "${it.numberText()} ${VolumeUnit.label(unit)}" },
    minutes?.let { Strings.durationMinutes(it) }, side.takeIf { it.isNotBlank() }?.let(FeedSide::label),
).joinToString(" · ")

@Composable
internal fun RelatedFields(count: Int, field: @Composable (Int, Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val minWidth = 132.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = ((maxWidth + 10.dp) / (minWidth + 10.dp)).toInt().coerceIn(1, count)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            (0 until count).chunked(columns).forEach { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    group.forEach { index -> field(index, Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
internal fun EditorField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    error: String? = null,
    change: (String) -> Unit,
) {
    TextField(
        value, { change(if (keyboard == KeyboardType.Text) it else it.normalizeDigits()) },
        modifier.fillMaxWidth(),
        label = { Text(label) },
        shape = RoundedCornerShape(12.dp),
        singleLine = keyboard != KeyboardType.Text,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.surfaceVariant,
            unfocusedContainerColor = colors.surfaceVariant,
            unfocusedIndicatorColor = Color.Transparent
        )
    )
}

@Composable
internal fun FeedingType(
    preferred: List<Food>,
    food: Food?,
    modifier: Modifier = Modifier,
    select: (Food) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .background(colors.surfaceVariant, RoundedCornerShape(12.dp))
                .clickable(role = Role.DropdownList) { expanded = true }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Hint(Strings.foodKind)
                Text(food?.label ?: Strings.select)
            }
            Text("▾")
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            (preferred + Food.entries).distinct().forEachIndexed { index, item ->
                if (index == preferred.size) HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(item.label) },
                    modifier = Modifier.semantics { selected = item == food },
                    trailingIcon = { if (item == food) Text("✓") },
                    onClick = {
                        expanded = false
                        select(item)
                    }
                )
            }
        }
    }
}
