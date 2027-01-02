package com.bendaai.babysentry.ui.today

import com.bendaai.babysentry.Strings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import com.bendaai.babysentry.ui.feeding.BottleControls
import com.bendaai.babysentry.ui.feeding.NursingControls

@Composable
internal fun ShortcutRow(m: Model, child: Child) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.surfaceVariant)) {
        m.family.shortcuts.forEach { shortcut ->
            val label = shortcut.label
            Box(
                Modifier.weight(1f).height(48.dp)
                    .clickable(role = Role.Button) { m.shortcut(child.id, shortcut) }
                    .semantics { contentDescription = "$label · ${child.name}" },
                contentAlignment = Alignment.Center
            ) {
                SymbolIcon(shortcut.symbol, Modifier.size(22.dp))
            }
        }
    }
}

@Composable
internal fun QuickSheet(m: Model, sheet: Sheet.Quick) {
    val child = m.family.children.firstOrNull { it.id == sheet.child } ?: return
    Heading("${child.name} · ${sheet.shortcut?.label ?: Strings.addEntry}")
    when (sheet.shortcut) {
        Shortcut.DIAPER -> {
            Hint(Strings.logDiaperChangeNow)
            Diaper.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { type ->
                        Action(type.label, Modifier.weight(1f)) { m.recordDiaper(child.id, type) }
                    }
                }
            }
            Action(Strings.otherTimeOrNote) { m.edit(child = child.id, kind = Kind.DIAPER) }
        }

        Shortcut.TIMER -> NursingControls(m, child)
        Shortcut.FEED -> {
            if (child.diet == Diet.TABLE) {
                Action(Strings.addMeal, primary = true) {
                    m.edit(
                        child = child.id,
                        kind = Kind.FEED,
                        food = Food.MEAL
                    )
                }
            } else {
                BottleControls(m, child)
            }
            Action(Strings.breastfeedingLabel) { m.shortcut(child.id, Shortcut.TIMER) }
            Action(Strings.otherTypeOrTime) { m.edit(child = child.id, kind = Kind.FEED) }
        }

        else -> {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Shortcut.entries.forEach { action ->
                    Action(action.label) { m.shortcut(child.id, action) }
                }
                Action(Strings.sleep) { m.sheet = Sheet.PickKind(sleepChild = child.id) }
            }
            TextButton({ m.sheet = Sheet.Profile(child) }) { Text(Strings.profileAndRoutine) }
        }
    }
}
