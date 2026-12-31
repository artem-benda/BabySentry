package com.bendaai.babysentry.ui.profiles

import com.bendaai.babysentry.Strings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*

@Composable
fun ProfilesScreen(m: Model, existing: Child?) {
    val family = m.family
    val first = family.children.isEmpty()
    val drafts = remember {
        (0..2).map { slot -> existing ?: Child(name = "", birth = "", slot = slot) }
            .toMutableStateList()
    }
    val awake = remember { drafts.map { it.awakeMinutes.toString() }.toMutableStateList() }
    val prepare = remember { drafts.map { it.prepare.toString() }.toMutableStateList() }
    var shareSchedule by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(1) }
    val start = existing?.slot ?: (0..2).first { slot -> family.children.none { it.slot == slot } }
    Column(Modifier.resizeSmoothly(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading(if (first) Strings.welcome else Strings.childProfile)
        if (first) {
            LanguagePicker(m)
            m.backups?.let { files ->
                Action(Strings.openBackup, Modifier.fillMaxWidth()) { files.pick() }
            }
            Hint(Strings.addChildrenToShareADiary)
            Choices(listOf(Strings.oneBaby, Strings.twins, Strings.triplets), count - 1) {
                count = it + 1
            }
        }
        repeat(count) { index ->
            val slot = start + index
            val c = drafts[slot]
            Text(Strings.childHeading(c.symbol, slot + 1), color = c.tint())
            Field(Strings.childName, c.name) { drafts[slot] = c.copy(name = it) }
            TemporalField(
                Strings.birthDateYyyyMmDd, c.birth, TemporalFormat.DATE, zone = family.zone,
                error = if (c.birth > family.today(m.now).toString()) Strings.futureDate else null
            ) { drafts[slot] = c.copy(birth = it) }
            val other = if (index > 0) drafts[0] else family.children.firstOrNull { it.id != c.id }
            if (other != null) TextButton({ drafts[slot] = c.copy(birth = other.birth) }) {
                Text(Strings.copyDate(other.name))
            }
            if (!first) {
                Hint(Strings.feedingType)
                Choices(Diet.entries.map { it.label }, c.diet.ordinal) {
                    drafts[slot] = c.copy(diet = Diet.entries[it])
                }
                Reveal(c.diet !in listOf(Diet.UNSPECIFIED, Diet.TABLE)) {
                    Toggle(Strings.startedSolids, c.solid) { drafts[slot] = c.copy(solid = it) }
                }
                Toggle(Strings.compareSleepWithGuidelines, c.compare) {
                    drafts[slot] = c.copy(compare = it)
                }
                Toggle(Strings.bedtimeReminders, c.reminders) {
                    drafts[slot] = c.copy(reminders = it)
                }
                Hint(Strings.scheduleForSleepTypeHhMm)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TemporalField(
                        Strings.bedtimeLabel,
                        c.bedtime,
                        TemporalFormat.TIME,
                        Modifier.widthIn(min = 138.dp).weight(1f),
                        zone = family.zone
                    ) { drafts[slot] = c.copy(bedtime = it) }
                    TemporalField(
                        Strings.wakeTime,
                        c.rise,
                        TemporalFormat.TIME,
                        Modifier.widthIn(min = 138.dp).weight(1f),
                        zone = family.zone,
                        error = if (c.rise.isNotBlank() && c.bedtime == c.rise) Strings.wakeTimeMatchesBedtime else null
                    ) { drafts[slot] = c.copy(rise = it) }
                }
                Toggle(Strings.useAwakeTimeHistory, c.adaptive) {
                    drafts[slot] = c.copy(adaptive = it)
                }
                Field(
                    if (c.adaptive) Strings.fallbackIntervalMin else Strings.awakeTimeMin,
                    awake[slot],
                    keyboard = KeyboardType.Number,
                    error = if ((awake[slot].toIntOrNull()
                            ?: 0) <= 0
                    ) Strings.enterANumberAboveZeroLabel else null
                ) {
                    awake[slot] = it
                }
                Hint(Strings.predictionHelp)
                Field(
                    Strings.preparationMin, prepare[slot], keyboard = KeyboardType.Number,
                    error = if ((prepare[slot].ifBlank { "0" }.toIntOrNull()
                            ?: -1) < 0
                    ) Strings.enter0OrMore else null
                ) {
                    prepare[slot] = it
                }
                if (family.children.any { it.id != existing?.id }) {
                    Toggle(Strings.applySleepScheduleToAllChildren, shareSchedule) {
                        shareSchedule = it
                    }
                    if (shareSchedule) Hint(Strings.copiesBedtimeWakeTimeIntervalsAnd)
                }
            }
            HorizontalDivider()
        }
        if (first) Hint(Strings.setUpFeedingSleepAndReminders)
        Action(
            if (first) Strings.startDiary else Strings.saveProfile,
            Modifier.fillMaxWidth(),
            true
        ) {
            m.save { f ->
                val updated = drafts.subList(start, start + count).map { child ->
                    val c = child.copy(name = child.name.trim())
                    val label = c.name.ifBlank { Strings.child0(c.slot + 1) }
                    c.copy(
                        awake = parseMinutes(awake[c.slot], Strings.childAwake(label)),
                        prepare = parseMinutes(
                            prepare[c.slot].ifBlank { "0" },
                            Strings.childPreparation(label),
                            allowZero = true
                        ),
                    )
                }
                val others = f.children.filterNot { it.id == existing?.id }
                val siblings = if (shareSchedule) {
                    val source = updated.single()
                    others.map {
                        it.copy(
                            bedtime = source.bedtime, rise = source.rise, awake = source.awake,
                            prepare = source.prepare, adaptive = source.adaptive
                        )
                    }
                } else others
                f.copy(children = (siblings + updated).sortedBy { it.slot })
            }
        }
    }
}
