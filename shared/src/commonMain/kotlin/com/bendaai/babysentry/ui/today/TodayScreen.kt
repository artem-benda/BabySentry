package com.bendaai.babysentry.ui.today

import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.Languages
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*

@Composable
fun TodayScreen(m: Model, wide: Boolean) {
    val f = m.family
    val date = f.today(m.now)
    val forecasts = remember(Languages.current, f, m.now / 60) {
        f.children.associateWith {
            f.predict(
                it,
                m.now
            )
        }
    }
    val plan = remember(Languages.current, f, m.now / 60) { f.familyPlan(m.now, forecasts) }
    val rhythmDate = remember(f, m.now / 60) { f.homeReportDate(m.now) }
    val shared = remember(f, rhythmDate, m.now / 60) { f.sharedSleep(rhythmDate, m.now) }
    val rtl =
        androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val sky = f.palette.scheme(light = false)
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        sky.surface,
                        sky.secondary.copy(alpha = 0.32f).compositeOver(sky.background),
                        sky.primary.copy(alpha = 0.38f).compositeOver(sky.background)
                    ).let { if (rtl) it.reversed() else it }
                )
            )
    ) {
        NightSky(sky, Modifier.matchParentSize().graphicsLayer { scaleX = if (rtl) -1f else 1f })
        FlowRow(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 60.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).widthIn(min = 108.dp)) {
                Text(
                    Strings.today,
                    fontSize = 19.sp,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "${date.shortDate()} · ${m.now.hm(f.zone)}",
                    fontSize = 13.sp, lineHeight = 17.sp, color = Color.White
                )
            }
            Action(Strings.dayPlan) { m.tab(Page.PLAN) }
            if (f.children.size > 1) Action(
                Strings.together,
                enabled = f.children.any { f.active(it) == null }) {
                m.sheet = Sheet.Sleep(f.children.map { it.id })
            }
        }
    }
    FlowRow(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        f.children.forEach { child ->
            KidCard(
                m, child, forecasts[child],
                Modifier.widthIn(min = 158.dp * maxOf(1f, LocalDensity.current.fontScale / 1.5f))
                    .weight(1f)
                    .appear(
                        child.id,
                        delay = child.slot * 45,
                        distance = 18.dp,
                        initialAlpha = 0.35f
                    ), !wide
            )
        }
    }
    if (plan != null && shared != null) FamilySleepCard(f, plan, shared, m.now)
    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) { Rhythm(m, rhythmDate, shared) }
        Column(Modifier.weight(1f)) { Recent(m) }
    } else {
        Rhythm(m, rhythmDate, shared)
        Recent(m)
    }
}

private fun SleepWindow.range(family: Family): String {
    val from = start.hm(family.zone)
    val to = end.hm(family.zone)
    return if (from == to) from else "$from–\u200B$to"
}

internal fun Prediction.recommendation(now: Long): String {
    val minute = now / 60
    fun until(at: Long) = duration((at / 60 - minute) * 60)
    return when {
        !window.pending(now) -> Strings.laterThanExpected
        window.waking && minute >= window.start / 60 -> Strings.wakingSoon
        window.waking -> Strings.wakingIn0(until(expectedWake ?: window.start))
        minute >= window.start / 60 -> Strings.readyForBed
        prepareAt != null && minute >= prepareAt / 60 -> Strings.timeToGetReadyForBed
        prepareAt != null && prepareAt < window.start -> Strings.getReadyIn0(until(prepareAt))
        else -> Strings.sleepWindowIn0(until(window.start))
    }
}

@Composable
private fun KidCard(
    m: Model,
    child: Child,
    prediction: Prediction?,
    modifier: Modifier,
    compact: Boolean
) {
    val f = m.family
    val window = prediction?.window
    val e = f.active(child)
    val last = f.last(child)
    val r = remember(Languages.current, f, child, m.now / 60) { f.currentReport(child, m.now) }
    val tint = child.tint()
    val state = when {
        e?.paused == true -> Strings.pausedSince + e.pauses.last().start.hm(f.zone)
        e != null -> Strings.asleepSinceLabel + e.start.hm(f.zone)
        last != null -> Strings.awakeSince + last.hm(f.zone)
        else -> Strings.noEntriesYet
    }
    Panel(modifier, compact) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(tint))
        val action = if (child.compact) Strings.showSummary else Strings.hideSummary
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClickLabel = action) {
                        m.toggleSleepSummary(child.id)
                    }
                    .semantics {
                        stateDescription =
                            if (child.compact) Strings.cardCollapsed else Strings.cardExpanded
                    },
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${child.symbol} ", color = tint, fontSize = 13.sp)
                    Text(child.name, color = tint, fontSize = 18.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Hint(Strings.summary)
                    val angle = animateFloatAsState(
                        if (child.compact) 180f else 0f,
                        if (LocalMotion.current) tween(230) else snap(), label = Strings.metrics
                    )
                    Text(
                        "▴",
                        Modifier.padding(start = 4.dp).graphicsLayer { rotationZ = angle.value }
                            .clearAndSetSemantics {},
                        color = colors.primary,
                        fontSize = 15.sp
                    )
                }
            }
            IconButton(
                { m.shortcut(child.id, null) },
                Modifier.semantics { contentDescription = Strings.more0(child.name) }) {
                SymbolIcon(Symbol.MORE, Modifier.size(22.dp))
            }
        }
        val timer = when {
            e?.paused == true -> duration(m.now - e.pauses.last { it.end == null }.start)
            e != null -> duration(e.length(m.now))
            last != null -> duration(m.now - last)
            else -> "—"
        }
        ChangingText(timer to state) { (time, status) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    time.removeSuffix(Strings.zeroMinutesSuffix),
                    fontSize = if (compact) 24.sp else 32.sp,
                    lineHeight = 32.sp
                )
                Hint(status)
            }
        }
        fun label(action: String) =
            Modifier.fillMaxWidth().semantics { contentDescription = "$action • ${child.name}" }
        if (e == null) {
            Action(Strings.asleepNow, label(Strings.asleepNow), true) { m.start(child) }
            Action(Strings.asleepEarlier, label(Strings.asleepEarlier)) {
                m.sheet = Sheet.Sleep(listOf(child.id))
            }
        } else {
            if (e.paused) {
                Action(Strings.backAsleep, label(Strings.backAsleep), true) {
                    m.sheet = Sheet.SleepChange(e, SleepAction.RESUME)
                }
            } else {
                Action(Strings.awakeNow, label(Strings.awakeNow), true) { m.wake(e) }
                Action(Strings.wokeEarlier, label(Strings.wokeEarlier)) {
                    m.sheet = Sheet.SleepChange(e, SleepAction.WAKE)
                }
            }
            if (e.kind == Kind.NIGHT) {
                val secondary = if (e.paused) SleepAction.FINISH else SleepAction.PAUSE
                Action(secondary.label, label(secondary.label)) {
                    m.sheet = Sheet.SleepChange(e, secondary)
                }
            }
        }
        ShortcutRow(m, child)
        child.nursing?.let { timer ->
            val status = if (timer.since == null) Strings.pause else timer.side.label
            Action(
                "$status · ${timer.reading(m.now).total.timerText()} ›",
                label(Strings.feedingTimer)
            ) {
                m.openFeeding(child.id)
            }
        }
        Reveal(!child.compact) {
            SleepMetric(r, 0, tint)
        }
        if (e?.kind == Kind.NIGHT && e.pauses.isNotEmpty()) {
            val awake = e.pauses.sumOf { (it.end ?: m.now) - it.start }
            Hint(Strings.wakeUps0Total1(e.pauses.size, duration(awake)))
            if (e.paused) Hint(Strings.sleep0(duration(e.length(m.now))))
        }
        if (window != null) {
            Column(
                Modifier.fillMaxWidth()
                    .background(tint.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                    .padding(if (compact) 6.dp else 12.dp)
            ) {
                Text(
                    prediction.recommendation(m.now),
                    color = tint,
                    fontSize = 14.sp,
                    lineHeight = 18.sp
                )
                Text(
                    (if (window.waking) Strings.wakeLabel else Strings.predictedSleepTime) +
                            (prediction.expectedWake ?: prediction.target
                            ?: window.start).hm(f.zone),
                    color = tint, fontWeight = FontWeight.Bold,
                    fontSize = if (compact) 16.sp else 22.sp
                )
                if (window.start != window.end) Hint(Strings.window0(window.range(f)))
                var explain by remember(
                    Languages.current,
                    child.id,
                    window.waking
                ) { mutableStateOf(false) }
                TextButton({ explain = !explain }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (explain) Strings.hide else Strings.why)
                }
                Reveal(explain, spacing = 4.dp) {
                    prediction.prepareAt?.let { Hint(Strings.plannedPreparation0(it.hm(f.zone))) }
                    Hint(prediction.source)
                    Hint(Strings.entriesIn14Days0(prediction.samples))
                    Hint(Strings.confidence0(prediction.confidence))
                    if (prediction.samples > 0) Hint(Strings.accountsForRecencyAndVariation)
                }
            }
        } else if (e != null && !e.paused) {
            Hint(Strings.needs3SleepsOfTheSame)
        } else if (e == null) {
            Hint(Strings.predictionAfterFirstSleep)
        }
        if (e != null) TextButton({ m.edit(e) }) { Text(Strings.editSleep) }
        if (child.bedtime.isBlank()) TextButton({ m.sheet = Sheet.Profile(child) }) {
            Text(Strings.setRoutine)
        }
        Reveal(!child.compact, spacing = if (compact) 6.dp else 10.dp) {
            HorizontalDivider()
            Hint(Strings.ageMonths(child.age(f.today(m.now))))
            for (metric in listOf(2, 1, 3)) SleepMetric(r, metric, tint)
        }
    }
}

@Composable
private fun Recent(m: Model) {
    val f = m.family
    Panel {
        Heading(Strings.recentEvents)
        if (f.events.isEmpty()) Hint(Strings.sleepFeedingsAndActivitiesWillAppear)
        remember(Languages.current, f) { f.events.takeLast(5).asReversed() }.forEach { e ->
            EventLine(f.children.first { it.id == e.child }, e, f.zone, m.now) { m.edit(e) }
        }
        Action(Strings.diaryLabel) { m.tab(Page.DIARY) }
    }
}
