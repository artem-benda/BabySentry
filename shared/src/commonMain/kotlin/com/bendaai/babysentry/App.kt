package com.bendaai.babysentry

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import com.bendaai.babysentry.ui.profiles.*
import com.bendaai.babysentry.ui.today.*
import com.bendaai.babysentry.ui.family.*
import com.bendaai.babysentry.ui.feeding.FeedingScreen
import com.bendaai.babysentry.ui.sleepentry.*
import com.bendaai.babysentry.ui.diary.*
import com.bendaai.babysentry.ui.eventeditor.*
import com.bendaai.babysentry.ui.sleepstats.*
import com.bendaai.babysentry.ui.settings.*
import kotlinx.coroutines.delay
import babysentry.shared.generated.resources.Res
import babysentry.shared.generated.resources.babysentry
import org.jetbrains.compose.resources.painterResource

@Composable
fun App(path: String, alerts: Alerts, reduceMotion: Boolean = false) {
    val db = remember { Database(path) }
    DisposableEffect(db) { onDispose { db.close() } }
    val m = remember { Model(db, alerts) }
    DisposableEffect(alerts) {
        alerts.listen(m::respond)
        onDispose { alerts.listen(null) }
    }
    LaunchedEffect(m) {
        m.refreshAlerts()
        while (true) {
            delay(1000)
            m.refreshExternal()
            val t = timestamp()
            if (m.now != t) {
                val f = m.family
                if (m.feedDate == f.today(m.now)) m.feedDate = f.today(t)
                if (m.diaryDate == f.today(m.now)) m.diaryDate = f.today(t)
                if (m.reportDate == f.reportDate(m.now)) {
                    if (m.selected == m.reportDate) m.selected = f.reportDate(t)
                    m.reportDate = f.reportDate(t)
                }
                val minuteChanged = m.now / 60 != t / 60
                m.now = t
                if (minuteChanged) m.refreshAlerts(timer = true)
            }
        }
    }
    MotionProvider(m.family.animations && !reduceMotion) {
        FamilyContent(m)
    }
}

@Composable
private fun FamilyContent(m: Model) {
    val motion = LocalMotion.current
    MaterialTheme(colorScheme = if (m.family.light) Day else Night) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            BoxWithConstraints(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                val wide = maxWidth > 860.dp * LocalDensity.current.fontScale
                if (m.family.children.isEmpty()) {
                    Column(Modifier.widthIn(max = 540.dp).appear().verticalScroll(rememberScrollState()).padding(20.dp)) {
                        ProfilesScreen(m, null)
                    }
                } else Column(Modifier.widthIn(max = 1200.dp).fillMaxSize()) {
                    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Image(painterResource(Res.drawable.babysentry), null, Modifier.size(32.dp))
                            Heading("BabySentry")
                        }
                        if (wide) Tabs(m)
                        if (wide) Action("＋ Добавить", primary = true) { m.addEntry() }
                    }
                    m.warning?.let { ChangingText(it) { message -> Hint(message) } }
                    m.quickStart?.let { event ->
                        val name = m.family.children.first { it.id == event.child }.name
                        TextButton({ m.undoStart() },
                            Modifier.appear(event.id, distance = (-8).dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                            Text("$name · ${event.kind.label} с ${event.start.hm(m.family.zone)} · Отменить")
                        }
                    }
                    m.undo?.let { event ->
                        TextButton({ m.undoRemove() }, Modifier.appear(event.id, distance = (-8).dp)) { Text("Запись удалена • Отменить") }
                    }
                    NavDisplay(backStack = m.stack, modifier = Modifier.weight(1f),
                        transitionSpec = {
                            val from = initialState.entries.lastOrNull()?.contentKey
                            val to = targetState.entries.lastOrNull()?.contentKey
                            val forward = Page.entries.indexOfFirst { it.name == to } > Page.entries.indexOfFirst { it.name == from }
                            pageTransition(motion, if (forward) 1 else -1)
                        },
                        popTransitionSpec = { pageTransition(motion, -1) },
                        onBack = { if (m.stack.size > 1) m.stack.removeAt(m.stack.lastIndex) },
                        entryProvider = { page -> NavEntry(page, contentKey = page.name) {
                            Column(Modifier.fillMaxSize().background(colors.background).verticalScroll(rememberScrollState()).padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                when (page) {
                                    Page.FEED -> FeedingScreen(m, wide)
                                    Page.TODAY -> TodayScreen(m, wide)
                                    Page.DIARY, Page.REPORT -> DiaryScreen(m, page == Page.REPORT)
                                    Page.STATS -> SleepStatsScreen(m)
                                    Page.SETTINGS -> SettingsScreen(m)
                                    Page.MORE -> MoreScreen(m)
                                    Page.PLAN -> PlanScreen(m)
                                    Page.SOLIDS, Page.GROWTH, Page.DIAPERS -> JournalScreen(m, page)
                                    Page.EXPORT -> ExportScreen(m)
                                }
                            }
                        } })
                    if (!wide) {
                        Action("＋ Добавить запись", Modifier.fillMaxWidth().padding(horizontal = 12.dp), primary = true) { m.addEntry() }
                        Tabs(m, Modifier.fillMaxWidth())
                    }
                }
            }
        }
        m.sheet?.let { sheet ->
            var dismiss by remember(sheet) { mutableStateOf(false) }
            Dialog({ dismiss = true }, DialogProperties(usePlatformDefaultWidth = false)) {
                Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
                    Panel(Modifier.widthIn(max = 540.dp).appear(sheet, distance = 56.dp).verticalScroll(rememberScrollState())) {
                        TextButton({ dismiss = true }, Modifier.align(Alignment.End)) { Text("Закрыть ×") }
                        when (sheet) {
                            is Sheet.Profile -> ProfilesScreen(m, sheet.child)
                            is Sheet.SleepChange -> SleepActionScreen(m, sheet)
                            is Sheet.Sleep -> SleepEntryScreen(m, sheet)
                            is Sheet.Editor -> EventEditorScreen(m, sheet)
                        }
                    }
                }
            }
            if (dismiss) AlertDialog({ dismiss = false }, title = { Text("Выйти без сохранения?") },
                confirmButton = { TextButton({ m.sheet = null }) { Text("Выйти") } },
                dismissButton = { TextButton({ dismiss = false }) { Text("Продолжить ввод") } })
        }
        m.error?.let { message ->
            AlertDialog({ m.error = null }, title = { Text("Проверьте запись") }, text = { Text(message) },
                confirmButton = { TextButton({ m.error = null }) { Text("Исправить") } })
        }
    }
}

@Composable
private fun Tabs(m: Model, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.SpaceEvenly) {
        val tabs = listOf(Page.TODAY, Page.FEED, Page.DIARY, Page.STATS, Page.MORE)
        tabs.forEach { page ->
            val selected = page == m.stack.last() || page == Page.STATS && m.stack.last() == Page.REPORT ||
                page == Page.MORE && m.stack.last() !in tabs && m.stack.last() != Page.REPORT
            val motion = LocalMotion.current
            val focus = animateFloatAsState(if (selected) 1f else 0f, if (motion) tween(230) else snap(), label = "Вкладка")
            val tint by animateColorAsState(if (selected) colors.primary else colors.onSurfaceVariant,
                if (motion) tween(180) else snap(), label = "Цвет вкладки")
            TextButton({ m.tab(page) }, Modifier.semantics { this.selected = selected; role = Role.Tab }, contentPadding = PaddingValues(4.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(Modifier.size(44.dp, 24.dp).graphicsLayer {
                            alpha = focus.value
                            scaleX = 0.4f + 0.6f * focus.value
                        }.background(colors.primary.copy(alpha = 0.16f), CircleShape))
                        Text(when (page) {
                            Page.TODAY -> "☾"
                            Page.FEED -> "♨"
                            Page.DIARY -> "▤"
                            Page.STATS, Page.REPORT -> "▥"
                            else -> "•••"
                        }, Modifier.graphicsLayer {
                            scaleX = 1f + 0.12f * focus.value
                            scaleY = scaleX
                        }.clearAndSetSemantics {}, color = tint)
                    }
                    Text(page.title, color = tint, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
