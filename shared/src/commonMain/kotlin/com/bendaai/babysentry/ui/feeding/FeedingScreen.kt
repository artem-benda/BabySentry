package com.bendaai.babysentry.ui.feeding

import com.bendaai.babysentry.Strings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*

@Composable
internal fun FeedingScreen(m: Model, wide: Boolean) {
    val f = m.family
    val child = f.children.find { it.id == m.feedChild } ?: f.children.firstOrNull() ?: return
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically) {
        Heading(Strings.feeding)
        if (f.children.size > 1) {
            Choices(f.children.map { it.name + if (it.nursing != null) " •" else "" }, f.children.indexOf(child)) {
                m.feedChild = f.children[it].id
            }
        }
    }
    TextButton({ m.journalChild = child.id; m.stack.add(Page.SOLIDS) }) { Text(Strings.solidsDiary) }
    key(child.id) {
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FeedControls(m, child)
                }
                Column(Modifier.weight(1.35f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FeedingHistory(m, child)
                }
            }
        } else {
            FeedControls(m, child)
            FeedingHistory(m, child)
        }
    }
}

@Composable
private fun FeedControls(m: Model, child: Child) {
    val f = m.family
    val timer = child.nursing
    val latest = remember(f, child) { f.latestFeed(child) }
    val breast = remember(f, child) { f.latestFeed(child, breastOnly = true) }
    val tint = child.tint()
    val stamp = latest?.let { if (f.today(it.start) == f.today(m.now)) it.start.hm(f.zone) else it.start.stamp(f.zone) }
    Panel {
        Text("${child.symbol} ${child.name}", color = tint, fontWeight = FontWeight.SemiBold)
        when {
            timer != null -> Hint(Strings.feedingStarted0(timer.start.hm(f.zone)))
            latest == null -> Hint(Strings.noMilkFeedsYet)
            else -> {
                Text(Strings.sinceFeedingStarted0(duration(m.now - latest.start)))
                Hint(listOfNotNull(stamp, latest.label, latest.amount?.let { Strings.volumeMlMessage(it.shortNumber()) }).joinToString(" · "))
            }
        }
    }
    var expanded by remember(child.diet) { mutableStateOf(false) }
    val showBoth = child.diet in listOf(Diet.UNSPECIFIED, Diet.MIXED)
    val showBreast = timer != null || child.diet == Diet.BREAST || showBoth
    val showBottle = child.diet == Diet.FORMULA || showBoth
    if (child.diet == Diet.TABLE) {
        Action(Strings.addMeal, Modifier.fillMaxWidth(), primary = true) {
            m.edit(child = child.id, kind = Kind.FEED, food = Food.MEAL)
        }
    }
    if (showBreast || expanded) {
        Panel {
            Text(Strings.breastfeedingLabel, fontWeight = FontWeight.SemiBold)
            if (breast != null) {
                Hint(
                    when (val last = breast.lastSide) {
                        null -> Strings.lastSideUnknown
                        Strings.bothSides -> Strings.bothSidesLastTimeOrderUnknown
                        else -> Strings.lastSide0(last)
                    }
                )
            }
            NursingControls(m, child)
        }
    }
    if (showBottle || expanded) BottleControls(m, child)
    if (!showBreast || !showBottle) {
        TextButton({ expanded = !expanded }) {
            Text(if (expanded) Strings.hideOtherOptions else Strings.otherFeedingOptions)
        }
    }
    FeedingReminder(m, child)
}

@Composable
internal fun NursingControls(m: Model, child: Child) {
    val timer = child.nursing
    val reading = timer?.reading(m.now)
    var confirm by remember { mutableStateOf(false) }
    fun setTimer(value: (Long) -> NursingTimer?) {
        m.save { f -> f.updateChild(child.id) { it.copy(nursing = value(m.now)) } }
    }
    if (timer != null && reading != null) {
        Column(Modifier.fillMaxWidth().background(child.tint().copy(alpha = 0.12f), RoundedCornerShape(14.dp))
            .padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(reading.total.timerText(), fontSize = 34.sp, lineHeight = 42.sp, color = child.tint())
            Hint(if (timer.since == null) Strings.pause else Strings.now0(timer.side.label))
        }
    } else Hint(Strings.selectASideToStartThe)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BreastSide.entries.forEach { side ->
            val running = timer?.since != null && timer.side == side
            val elapsed = if (side == BreastSide.LEFT) reading?.left else reading?.right
            val label = side.label + (elapsed?.let { " · ${it.timerText()}" } ?: "")
            Action(label, Modifier.weight(1f).semantics {
                selected = running
                stateDescription = when {
                    running -> Strings.timerRunningTapToPause
                    timer == null -> Strings.startFeeding
                    timer.since == null -> Strings.resumeFeeding
                    else -> Strings.switchSides
                }
            }, primary = running) {
                setTimer { time ->
                    timer?.change(if (running) null else side, time) ?: NursingTimer(time, side)
                }
            }
        }
    }
    Reveal(timer != null) {
        if (timer != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val paused = timer.since == null
                Action(if (paused) Strings.resume else Strings.pause, Modifier.weight(1f)) {
                    setTimer { timer.change(if (paused) timer.side else null, it) }
                }
                Action(Strings.finish, Modifier.weight(1f), primary = true, enabled = (reading?.total ?: 0) > 0) {
                    if (m.save { it.finishFeed(child.id, m.now) }) m.feedDate = m.family.today(timer.start)
                }
            }
            TextButton({ confirm = true }) { Text(Strings.cancelFeeding) }
        }
    }
    if (confirm && timer != null) {
        AlertDialog({ confirm = false }, title = { Text(Strings.resetTimer) },
            text = { Text(Strings.feedingFor0WillNotBe(child.name)) },
            confirmButton = { TextButton({ confirm = false; setTimer { null } }) { Text(Strings.reset) } },
            dismissButton = { TextButton({ confirm = false }) { Text(Strings.goBack) } })
    }
}

@Composable
internal fun BottleControls(m: Model, child: Child) {
    val types = listOf(Food.FORMULA, Food.MILK)
    val history = remember(child.id, m.historyRevision) {
        m.family.events.asReversed()
            .filter { it.child == child.id && it.food in types && it.unit == VolumeUnit.ML }
    }
    var food by remember(child.diet) {
        mutableStateOf(
            when (child.diet) {
                Diet.BREAST -> Food.MILK
                Diet.FORMULA -> Food.FORMULA
                else -> history.firstOrNull()?.food ?: Food.FORMULA
            }
        )
    }
    val volumes = remember(history, food) { history.frequentVolumes(food) }
    var amount by remember(food) { mutableStateOf("") }
    val ml = amount.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
    Panel {
        Text(Strings.bottle, fontWeight = FontWeight.SemiBold)
        Choices(listOf(Strings.formula, Strings.expressedMilk), types.indexOf(food)) { food = types[it] }
        if (volumes.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                volumes.forEach { volume ->
                    PresetChip(Strings.volumeMlMessage(volume.numberText()), volume == ml) {
                        amount = volume.numberText()
                    }
                }
            }
        }
        val largeText = LocalDensity.current.fontScale > 1.15f
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(Strings.volumeMl, amount, Modifier.weight(1f), KeyboardType.Decimal,
                error = if (amount.isNotBlank() && ml == null) Strings.enterAVolumeAbove0 else null) { amount = it }
            Action(if (largeText) Strings.logLabel else Strings.logNow, Modifier.weight(1f), enabled = ml != null) {
                val id = uid()
                val saved = m.quickSave("bottle/${child.id}") { f ->
                    val event = Event(
                        id = id,
                        child = child.id,
                        kind = Kind.FEED,
                        start = m.now,
                        food = food,
                        amount = ml
                    )
                    f.change(listOf(event), m.now)
                }
                if (saved) {
                    amount = ""
                    m.feedDate = m.family.today(m.now)
                }
            }
        }
    }
}

internal fun List<Event>.frequentVolumes(food: Food): List<Double> =
    filter { it.food == food }.mapNotNull { it.amount?.takeIf { value -> value > 0 } }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3)
        .map { it.key }

@Composable
private fun FeedingReminder(m: Model, child: Child) {
    val f = m.family
    val interval = child.feedInterval
    var editing by remember(interval) { mutableStateOf(false) }
    var minutes by remember(interval) { mutableStateOf(interval?.toString().orEmpty()) }
    val next = remember(f, child) { f.nextFeedReminder(child) }
    fun save(value: Int?) {
        if (m.save { it.updateChild(child.id) { c -> c.copy(feedInterval = value) } }) editing = false
    }
    Panel(compact = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 6.dp)) {
                Text(Strings.feedingReminder)
                Hint(when {
                    interval == null -> Strings.off
                    child.nursing != null -> Strings.recalculatesWhenFinished
                    next == null -> Strings.afterFirstEntry0(duration(interval * 60L))
                    next <= m.now -> Strings.intervalElapsed0(duration(interval * 60L))
                    else -> Strings.timeFromStart(duration(interval * 60L)) +
                        if (f.today(next) == f.today(m.now)) next.hm(f.zone) else next.stamp(f.zone)
                })
            }
            TextButton({ editing = !editing }) { Text(if (editing) Strings.hide else Strings.setUp) }
        }
        Reveal(editing) {
            Hint(Strings.oneReminderFromTheStartOf)
            Field(Strings.intervalMin, minutes, keyboard = KeyboardType.Number,
                error = if (minutes.isNotBlank() && (minutes.toIntOrNull() ?: 0) <= 0) Strings.enterAPositiveWholeNumber else null) {
                minutes = it
            }
            val pending = minutes.toIntOrNull()?.takeIf { it > 0 }
            if (pending != null) {
                val start = child.nursing?.start ?: f.latestFeed(child)?.start
                val at = start?.plus(pending * 60L)
                Hint(when {
                    at == null -> Strings.afterFirstFeeding
                    at <= m.now -> Strings.intervalElapsedTimingStartsWithThe
                    else -> Strings.nextReminder0(at.stamp(f.zone))
                })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action(Strings.save, primary = true, enabled = pending != null) { save(pending) }
                if (interval != null) Action(Strings.turnOff) { save(null) }
            }
            Hint(Strings.permissionsAndTestNotificationsAreIn)
        }
    }
}
