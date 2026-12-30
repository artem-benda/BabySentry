package com.bendaai.babysentry.ui.family

import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.Languages
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import kotlin.io.encoding.Base64
import org.jetbrains.compose.resources.decodeToImageBitmap

@Composable
internal fun MoreScreen(m: Model) {
    Heading(Strings.familyDiary)
    val links = listOf(
        Page.PLAN to Strings.todayEntriesAndPredictions,
        Page.SOLIDS to Strings.foodsPortionsAndObservations,
        Page.DIAPERS to Strings.quickChangeAndHistory,
        Page.GROWTH to Strings.measurementsMilestonesAndPhotos,
        Page.EXPORT to Strings.comparePeriodsPdfAndCsv,
        Page.SETTINGS to if (m.widgetsSupported) Strings.profilesWidgetsAndNotifications else Strings.profilesRoutinesAndNotifications,
    )
    links.forEachIndexed { index, (page, subtitle) ->
        Panel(
            Modifier.appear(page, index * 36).clickable(role = Role.Button) { m.stack.add(page) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(page.title, fontWeight = FontWeight.SemiBold, color = colors.primary)
                    Hint(subtitle)
                }
                Text("›")
            }
        }
    }
}

@Composable
internal fun PlanScreen(m: Model) {
    val f = m.family
    var selected by remember { mutableStateOf<String?>(null) }
    val plan = remember(Languages.current, f, m.now / 60) { f.dayPlan(m.now) }
    Heading(Strings.dayPlan0(f.today(m.now)))
    if (f.children.size > 1) {
        Choices(
            listOf(Strings.labelAll) + f.children.map { it.name },
            f.children.indexOfFirst { it.id == selected } + 1) {
            selected = f.children.getOrNull(it - 1)?.id
        }
    }
    Hint(Strings.basedOnRoutinesAnd14Days)
    val visible = plan.filter { selected == null || it.child.id == selected }
    for (actual in listOf(false, true)) {
        val points = visible.filter { it.actual == actual }
        Panel {
            Heading(if (actual) Strings.alreadyLogged else Strings.restOfToday)
            if (points.isEmpty()) Hint(if (actual) Strings.noEntriesYetLabel else Strings.nothingPlannedCheckRoutinesOrAdd)
            points.groupBy { it.time / 60 }.forEach { (_, rows) ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        (if (actual) "" else "≈ ") + rows.first().time.hm(f.zone),
                        fontWeight = FontWeight.Bold
                    )
                    Column {
                        rows.forEach { p ->
                            Text(
                                "${p.child.symbol} ${p.child.name} · ${p.label}",
                                color = p.child.tint()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun JournalScreen(m: Model, page: Page) {
    val f = m.family
    val c = f.children.find { it.id == m.journalChild } ?: f.children.firstOrNull() ?: return
    Heading(page.title)
    Choices(f.children.map { it.name }, f.children.indexOf(c)) {
        m.journalChild = f.children[it].id
    }
    key(c.id, page) {
        when (page) {
            Page.SOLIDS -> Solids(m, c)
            Page.DIAPERS -> Diapers(m, c)
            Page.GROWTH -> Growth(m, c)
            else -> Unit
        }
    }
}

@Composable
private fun Solids(m: Model, c: Child) {
    val products = remember(c.id, m.historyRevision) { m.products(c) }
    var search by remember { mutableStateOf("") }
    if (products.isEmpty()) Hint(Strings.foodsFromTheFeedingDiaryAppear)
    else Field(Strings.findFood0(products.size), search) { search = it }
    val results = products.filter { it.first().title.contains(search.trim(), true) }
    if (products.isNotEmpty() && results.isEmpty()) Hint(Strings.foodNotFound)
    results.forEach { rows ->
        val first = rows.first()
        key(first.id) {
            var expanded by remember { mutableStateOf(false) }
            Panel {
                Text(first.title, fontWeight = FontWeight.Bold, color = c.tint())
                Hint(Strings.firstTried0Entries1(m.family.today(first.start), rows.size))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Action(Strings.repeat) { m.solidEntry(rows.last()) }
                    TextButton({
                        expanded = !expanded
                    }) { Text(if (expanded) Strings.hideHistory else Strings.history) }
                }
                Reveal(expanded) { Entries(m, c, rows.asReversed()) }
            }
        }
    }
}

@Composable
private fun Diapers(m: Model, c: Child) {
    val f = m.family
    var limit by remember { mutableIntStateOf(12) }
    val rows = remember(c.id, m.historyRevision, limit) { m.diapers(c, limit + 1) }
    val last = rows.firstOrNull()
    val today = f.today(m.now)
    val count = remember(c.id, m.historyRevision, today) {
        f.events.count { it.child == c.id && it.kind == Kind.DIAPER && f.today(it.start) == today }
    }
    var note by remember(rows) { mutableStateOf("") }
    Panel {
        Heading(Strings.today0(count))
        Hint(
            if (last == null) Strings.noChangesYet else Strings.lastChange01Ago(
                last.start.stamp(f.zone),
                duration(m.now - last.start)
            )
        )
        Field(Strings.noteOptional, note) { note = it }
        Hint(Strings.tapToLogAChangeNow)
        Diaper.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { type ->
                    Action(type.label, Modifier.weight(1f)) {
                        if (m.recordDiaper(c.id, type, note)) note = ""
                    }
                }
            }
        }
        TextButton({
            m.sheet = Sheet.Editor(null, c.id, Kind.DIAPER, today, note = note)
        }) { Text(Strings.chooseAnotherTime) }
    }
    if (rows.isNotEmpty()) Panel {
        Entries(m, c, rows.take(limit), limit)
        if (rows.size > limit) Action(Strings.showMore) { limit += 12 }
    }
}

@Composable
private fun Growth(m: Model, c: Child) {
    val rows = remember(c.id, m.historyRevision) { m.journal(c, Kind.GROWTH, Kind.MILESTONE) }
    var metric by remember { mutableIntStateOf(0) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Action(Strings.milestoneLabel) { m.edit(child = c.id, kind = Kind.MILESTONE) }
    }
    Panel {
        Choices(Measurements.labels, metric) { metric = it }
        val points = rows.asReversed()
            .mapNotNull { e -> e.measurements?.values?.get(metric)?.let { e to it } }
        if (points.isEmpty()) Hint(Strings.noMeasurementsYetValuesAreShown)
        else {
            val max = points.maxOf { it.second }
            val scroll = rememberScrollState()
            LaunchedEffect(points.size, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
            val progress = revealProgress(metric)
            Hint(Strings.tapADateToEditScroll)
            Row(
                Modifier.horizontalScroll(scroll),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for ((e, value) in points) {
                    Column(
                        Modifier.clickable(onClickLabel = Strings.editMeasurement) { m.edit(e) }
                            .padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(value.numberText(), color = c.tint())
                        Box(Modifier.height(110.dp), contentAlignment = Alignment.BottomCenter) {
                            Box(
                                Modifier.width(32.dp)
                                    .fillMaxHeight((value / max).toFloat() * progress.value)
                                    .background(c.tint(), RoundedCornerShape(6.dp))
                            )
                        }
                        val date = m.family.today(e.start).toString()
                        Hint(date.drop(5).split("-").reversed().joinToString("."))
                        Hint(date.take(4))
                    }
                }
            }
        }
    }
    rows.groupBy { m.family.today(it.start).toString().take(7) }.forEach { (month, events) ->
        key(month) {
            var open by remember {
                mutableStateOf(
                    month == m.family.today(rows.first().start).toString().take(7)
                )
            }
            Panel {
                Action(
                    Strings.monthEntryCount(
                        month,
                        events.size
                    ) + if (open) "▴" else "▾"
                ) { open = !open }
                Reveal(open) { Entries(m, c, events) }
            }
        }
    }
}

@Composable
private fun Entries(m: Model, c: Child, rows: List<Event>, initial: Int = 12) {
    var count by remember(initial) { mutableIntStateOf(initial) }
    rows.take(count).forEach { event ->
        Hint(m.family.today(event.start).toString())
        EventLine(c, event, m.family.zone, m.now) { m.edit(event) }
        if (event.hasPhoto) remember(
            event,
            m.historyRevision
        ) { m.photo(event) }?.let { JournalPhoto(it) }
        HorizontalDivider()
    }
    if (count < rows.size) Action(Strings.showMore) { count += 12 }
}

@Composable
internal fun JournalPhoto(encoded: String) {
    val image = remember(encoded) {
        runCatching {
            Base64.decode(encoded).decodeToImageBitmap()
        }.getOrNull()
    }
    if (image != null) Image(
        image,
        Strings.diaryPhoto,
        Modifier.fillMaxWidth().heightIn(max = 280.dp).clip(RoundedCornerShape(12.dp))
    )
    else Hint(Strings.couldNotOpenPhoto)
}
