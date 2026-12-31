package com.bendaai.babysentry.ui.settings

import com.bendaai.babysentry.Strings
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*

@Composable
fun SettingsScreen(m: Model) {
    val f = m.family
    var zone by remember(f.zoneId) { mutableStateOf(f.zoneId) }
    var deleting by remember { mutableStateOf("") }
    Heading(Strings.settings)
    m.backups?.let { BackupPanel(it) }
    Panel {
        LanguagePicker(m)
        Toggle(Strings.lightTheme, f.light) { light -> m.save { it.copy(light = light) } }
        Toggle(
            Strings.interfaceAnimations,
            f.animations
        ) { enabled -> m.save { it.copy(animations = enabled) } }
        if (f.animations && !LocalMotion.current) Hint(Strings.animationsDisabledBySystem)
        Field(Strings.familyTimeZone, zone) { zone = it }
        Reveal(zone != f.zoneId) {
            Hint(Strings.reportPeriodsWillChangeAndConfirmations)
            Action(Strings.applyTimeZone) {
                m.save { it.copy(zoneId = parseZone(zone), confirmed = emptySet()) }
            }
        }
    }
    Panel {
        Heading(Strings.cardShortcuts)
        Hint(Strings.selectThreeButtonsUncheckOneTo)
        var shortcuts by remember(f.shortcuts) { mutableStateOf(f.shortcuts) }
        Shortcut.entries.forEach { action ->
            val selected = action in shortcuts
            val enabled = selected || shortcuts.size < 3
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(selected, enabled, role = Role.Checkbox) { checked ->
                        shortcuts = if (checked) shortcuts + action else shortcuts - action
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SymbolIcon(action.symbol, Modifier.size(24.dp))
                Text(action.label, Modifier.weight(1f))
                Checkbox(selected, onCheckedChange = null, enabled = enabled)
            }
        }
        Action(
            Strings.saveButtons03(shortcuts.size), primary = true,
            enabled = shortcuts.size == 3 && shortcuts != f.shortcuts
        ) {
            m.save { it.copy(shortcuts = shortcuts) }
        }
    }
    Panel {
        Heading(Strings.quickTimeSelection)
        Hint(Strings.intervalsInMinutesEntryButtonsShow)
        val options = listOf(5, 10, 15, 20, 30)
        options.forEach { minutes ->
            val example = f.copy(intervals = listOf(minutes)).quickTimes(m.now).last().hm(f.zone)
            Toggle(Strings.intervalMinutes(example, minutes), minutes in f.intervals) { enabled ->
                m.save {
                    val chosen = if (enabled) it.intervals + minutes else it.intervals - minutes
                    it.copy(
                        intervals = chosen.sorted(),
                        roundTimes = it.roundTimes && chosen.all { n -> n % 10 == 0 })
                }
            }
        }
        if (f.intervals.all { it % 10 == 0 }) {
            Toggle(Strings.roundTo10MinuteIntervals, f.roundTimes) { round ->
                m.save {
                    it.copy(
                        roundTimes = round
                    )
                }
            }
        } else Hint(Strings.shortStepsDisableRounding)
        Hint(Strings.currentOptions + f.quickTimes(m.now).joinToString("   ") { it.hm(f.zone) })
    }
    Panel {
        Heading(Strings.reportingDayBoundary)
        var boundary by remember(f.boundary) { mutableStateOf(f.boundary) }
        TemporalField(Strings.endOfDay, boundary, TemporalFormat.TIME, zone = f.zone) {
            boundary = it
        }
        Hint(Strings.now0(f.periodLabel(f.reportDate(m.now))))
        if (boundary != f.boundary && runCatching { parseTime(boundary, "") }.isSuccess) {
            val proposed = f.copy(boundary = boundary, confirmed = emptySet())
            val first = remember(m.historyRevision) { m.firstDate() }
            val end = proposed.reportDate(m.now)
            Hint(Strings.newDay0(proposed.periodLabel(end)))
            if (first != null) Hint(Strings.recalculatesAllPeriodsFrom0Through(first, end))
            if (f.confirmed.isNotEmpty()) Hint(Strings.confirmationsToClear0(f.confirmed.size))
            Action(Strings.applyBoundary) { m.save { proposed } }
        }
    }
    Panel {
        Heading(Strings.notifications)
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { m.checkAlerts() }
        ChangingText(m.alertStatus) { Text(it) }
        Action(Strings.notificationPermissions) { m.enableAlerts() }
        Action(Strings.testNotification) { m.testAlerts() }
    }
    if (m.widgetsSupported) Panel {
        Heading(Strings.widgetsAndLockScreen)
        Toggle(Strings.showRoutineAndQuickActions, f.widgets) { active ->
            m.save { it.copy(widgets = active) }
        }
        Hint(Strings.widgetPrivacy)
        if (f.widgets) Hint(Strings.widgetInstructions)
    }
    f.children.forEach { child ->
        Panel {
            Text("${child.symbol} ${child.name}", color = child.tint())
            Hint("${child.birth} · ${child.diet.label}" + if (child.solid) Strings.solidsLabel else "")
            Hint(if (child.reminders) Strings.sleepRemindersOn else Strings.sleepRemindersOff)
            child.feedInterval?.let { Hint(Strings.feedingReminderIn0(duration(it * 60L))) }
            Action(Strings.profileFeedingAndRoutine) { m.sheet = Sheet.Profile(child) }
            TextButton({ deleting = child.id }) {
                Text(
                    Strings.deleteProfile,
                    color = colors.error
                )
            }
        }
    }
    if (f.children.size < 3) Action(Strings.addChild, primary = true) {
        m.sheet = Sheet.Profile(null)
    }
    TextButton({ deleting = "*" }) { Text(Strings.deleteAllData, color = colors.error) }
    if (deleting.isNotEmpty()) {
        val c = f.children.find { it.id == deleting }
        AlertDialog(
            { deleting = "" }, title = { Text(c?.name ?: Strings.entireFamily) },
            text = { Text(Strings.permanentlyDeleteTheProfileAndAll) },
            confirmButton = {
                TextButton({
                    m.save { old ->
                        if (c == null || old.children.size == 1) Family()
                        else old.copy(
                            children = old.children - c,
                            events = old.events.filterNot { it.child == c.id },
                            snoozed = old.snoozed - c.id,
                            confirmed = old.confirmed.filterNot { it.startsWith(c.id) }.toSet()
                        )
                    }
                    deleting = ""
                }) { Text(Strings.delete) }
            },
            dismissButton = { TextButton({ deleting = "" }) { Text(Strings.cancel) } })
    }
}
