package com.bendaai.babysentry.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.navigation.Model
import com.bendaai.babysentry.ui.components.*

@Composable
internal fun PaletteSettings(m: Model) {
    val current = m.family.palette
    val light = m.family.light
    var expanded by remember { mutableStateOf(false) }
    Panel {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }
                .semantics {
                    stateDescription = if (expanded) Strings.cardExpanded else Strings.cardCollapsed
                }
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Heading(Strings.colorScheme)
                Text(
                    current.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.primary
                )
            }
            Swatches(colors)
            SymbolIcon(Symbol.CHEVRON_DOWN, Modifier.size(22.dp).rotate(if (expanded) 180f else 0f))
        }
        Row(
            Modifier.fillMaxWidth().selectableGroup()
                .background(colors.background, RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (day in listOf(true, false)) {
                val active = light == day
                val tint = if (active) colors.onPrimary else colors.onBackground
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                        .background(if (active) colors.primary else colors.background)
                        .selectable(active, role = Role.RadioButton) {
                            if (!active) m.save { it.copy(light = day) }
                        }.heightIn(min = 48.dp).padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(
                        6.dp,
                        Alignment.CenterHorizontally
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SymbolIcon(if (day) Symbol.SUN else Symbol.MOON, Modifier.size(18.dp), tint)
                    Text(
                        if (day) Strings.lightTheme else Strings.darkTheme,
                        color = tint, style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
        Reveal(expanded) {
            BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
                val gap = 8.dp
                val minWidth = 128.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                val columns = ((maxWidth + gap) / (minWidth + gap)).toInt().coerceIn(1, 4)
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    Palette.entries.chunked(columns).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            row.forEach { palette ->
                                PaletteTile(
                                    palette,
                                    light,
                                    palette == current,
                                    Modifier.weight(1f)
                                ) {
                                    if (palette != current) m.save { it.copy(paletteId = palette.id) }
                                }
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaletteTile(
    palette: Palette,
    light: Boolean,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val preview = palette.scheme(light)
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier.clip(shape).background(preview.background)
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) colors.primary else preview.outlineVariant,
                shape
            )
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Swatches(preview)
            if (selected) {
                SymbolIcon(
                    Symbol.CHECK,
                    Modifier.size(20.dp).background(preview.primary, CircleShape).padding(2.dp),
                    preview.onPrimary
                )
            }
        }
        Text(
            palette.label,
            color = preview.onBackground,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun Swatches(scheme: ColorScheme) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (color in listOf(scheme.primary, scheme.secondary, scheme.tertiary)) {
            Box(Modifier.size(20.dp).background(color, CircleShape))
        }
    }
}
