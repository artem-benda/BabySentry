package com.bendaai.babysentry.ui.today

import com.bendaai.babysentry.Strings
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import kotlinx.datetime.LocalDate

@Composable
internal fun Rhythm(m: Model, date: LocalDate, shared: SharedSleep?) {
    val f = m.family
    val (start, end) = f.bounds(date)
    val showNow = m.now in start until end
    var scale by remember { mutableIntStateOf(1) }
    val scroll = rememberScrollState()
    val zoom = animateFloatAsState(scale.toFloat(), if (LocalMotion.current) tween(330) else snap(), label = Strings.zoom)
    Panel {
        TextButton({ m.tab(Page.DIARY) }) { Heading(Strings.dailyRhythm) }
        Hint(f.periodLabel(date))
        Choices(listOf("1×", "2×", "4×", "8×"), listOf(1, 2, 4, 8).indexOf(scale)) { scale = 1 shl it }
        val nowLabel = if (showNow) "   │ " + Strings.now0(m.now.hm(f.zone)) else ""
        Hint(Strings.barSleepFoodActivity + nowLabel)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxOf(maxWidth, 300.dp * LocalDensity.current.fontScale) * zoom.value
            fun position(t: Long) = width * ((t - start).toFloat() / (end - start)).coerceIn(0f, 1f)
            LaunchedEffect(date, scroll) {
                snapshotFlow { scroll.maxValue }.collect { range ->
                    if (range == Int.MAX_VALUE) return@collect
                    val progress = (m.now.coerceIn(start, end) - start).toFloat() / (end - start)
                    scroll.scrollTo((progress * range).toInt())
                }
            }
            Column(Modifier.horizontalScroll(scroll).width(width)) {
                val subdivisions = listOf(1, 2, 4, 8).last { it <= zoom.value + 0.01f }
                val tickSeconds = 14400L / subdivisions
                Box(Modifier.fillMaxWidth().height(IntrinsicSize.Max)) {
                    for (tick in start until end step tickSeconds) {
                        HintAt(tick.hm(f.zone), Modifier.offset(x = position(tick)))
                    }
                }
                if (shared != null && shared.spans.isNotEmpty()) {
                    Text(Strings.allAsleep0(duration(shared.total)),
                        Modifier.offset { androidx.compose.ui.unit.IntOffset(scroll.value, 0) }, color = colors.primary)
                    Box(Modifier.fillMaxWidth().height(16.dp).background(colors.surfaceVariant, RoundedCornerShape(4.dp))) {
                        for (span in shared.spans) {
                            Box(Modifier.offset(x = position(span.start)).width(position(span.end) - position(span.start))
                                .fillMaxHeight().background(colors.primary, RoundedCornerShape(4.dp))
                                .semantics {
                                    contentDescription = Strings.sharedSleep01(span.start.hm(f.zone), span.end.hm(f.zone))
                                })
                        }
                        if (showNow) Box(Modifier.offset(x = position(m.now)).width(2.dp).fillMaxHeight().background(colors.error))
                    }
                }
                f.children.forEach { c ->
                    val tint = c.tint()
                    val rows = remember(f, c, date) {
                        f.events.filter { it.child == c.id && it.start < end && (it.start >= start || it.sleep && (it.end ?: end) > start) }
                    }
                    val total = remember(f, c, date, m.now / 60) { f.report(c, date, m.now).total }
                    Text("${c.symbol} ${c.name} · ${duration(total)}", Modifier.offset { androidx.compose.ui.unit.IntOffset(scroll.value, 0) }, color = tint)
                    Box(Modifier.fillMaxWidth().height(124.dp).background(colors.surfaceVariant, RoundedCornerShape(8.dp))) {
                        for (tick in start until end step tickSeconds) {
                            Box(Modifier.offset(x = position(tick)).width(1.dp).fillMaxHeight().background(colors.outline))
                        }
                        rows.forEach { e ->
                            if (e.sleep) {
                                e.segments(m.now).forEach { (a, b) ->
                                    val left = position(a)
                                    val length = position(b) - left
                                    if (length > 0.dp) Box(Modifier.offset(x = left, y = 4.dp)
                                        .width(length).height(32.dp).background(tint, RoundedCornerShape(4.dp))
                                        .semantics { contentDescription = "${c.name} ${e.label} ${a.hm(f.zone)} — ${b.hm(f.zone)}" }
                                        .clickable { m.edit(e) })
                                }
                            } else if (e.kind == Kind.FEED || e.kind == Kind.ACTIVITY) {
                                Box(Modifier.offset(x = (position(e.start) - 22.dp).coerceIn(0.dp, width - 44.dp),
                                    y = if (e.kind == Kind.FEED) 36.dp else 80.dp)
                                    .size(44.dp).clickable { m.edit(e) }
                                    .semantics { contentDescription = "${c.name} ${e.label} ${e.start.hm(f.zone)}" },
                                    contentAlignment = Alignment.Center) {
                                    Text(if (e.kind == Kind.FEED) "●" else "◆", color = tint)
                                }
                            }
                        }
                        if (showNow) Box(Modifier.offset(x = position(m.now)).width(2.dp).fillMaxHeight().background(colors.error))
                    }
                }
            }
        }
        Action(Strings.sleepStatsLabel) { m.tab(Page.STATS) }
    }
}

@Composable
private fun HintAt(time: String, modifier: Modifier) {
    Box(modifier) { Hint(time) }
}
