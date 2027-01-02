package com.bendaai.babysentry

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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
    var generation by remember { mutableIntStateOf(0) }
    key(generation) {
        Journal(path, alerts, reduceMotion) { generation++ }
    }
}

@Composable
private fun Journal(path: String, alerts: Alerts, reduceMotion: Boolean, onRestored: () -> Unit) {
    val db = remember { Database(path) }
    DisposableEffect(db) { onDispose { db.close() } }
    val m = remember(db, alerts) {
        Languages.configure(alerts.systemTag, alerts.languageTag)
        Model(db, alerts)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val previous = Languages.current
        Languages.configure(alerts.systemTag, alerts.languageTag)
        if (previous != Languages.current) {
            m.refreshAlerts()
            m.checkAlerts()
        }
    }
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
        FamilyContent(m) {
            alerts.backups?.let { files ->
                BackupDialogs(files, alerts, path, db, onRestored)
            }
        }
    }
}

@Composable
internal fun FamilyContent(m: Model, dialogs: @Composable () -> Unit = {}) {
    val direction =
        if (Languages.current == AppLanguage.AR) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        FamilyScreens(m, dialogs)
    }
}

@Composable
private fun FamilyScreens(m: Model, dialogs: @Composable () -> Unit) {
    val motion = LocalMotion.current
    MaterialTheme(colorScheme = if (m.family.light) Day else Night) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            BoxWithConstraints(
                Modifier.safeDrawingPadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                val wide = maxWidth > 860.dp * LocalDensity.current.fontScale
                if (m.family.children.isEmpty()) {
                    Column(
                        Modifier.widthIn(max = 540.dp).appear()
                            .verticalScroll(rememberScrollState()).padding(20.dp)
                    ) {
                        ProfilesScreen(m, null)
                    }
                } else Row(Modifier.widthIn(max = 1320.dp).fillMaxSize()) {
                    if (wide) {
                        Column(
                            Modifier.width(136.dp).verticalScroll(rememberScrollState())
                                .padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(
                                painterResource(Res.drawable.babysentry),
                                "BabySentry",
                                Modifier.size(44.dp)
                            )
                            Tabs(m, vertical = true)
                        }
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        m.warning?.let { ChangingText(it) { message -> Hint(message) } }
                        NavDisplay(
                            backStack = m.stack, modifier = Modifier.weight(1f),
                            transitionSpec = {
                                val from = initialState.entries.lastOrNull()?.contentKey
                                val to = targetState.entries.lastOrNull()?.contentKey
                                val forward =
                                    Page.entries.indexOfFirst { it.name == to } > Page.entries.indexOfFirst { it.name == from }
                                pageTransition(motion, if (forward) 1 else -1)
                            },
                            popTransitionSpec = { pageTransition(motion, -1) },
                            onBack = { if (m.stack.size > 1) m.stack.removeAt(m.stack.lastIndex) },
                            entryProvider = { page ->
                                NavEntry(page, contentKey = page.name) {
                                    Column(
                                        Modifier.fillMaxSize().background(colors.background)
                                            .verticalScroll(rememberScrollState()).padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        when (page) {
                                            Page.FEED -> FeedingScreen(m, wide)
                                            Page.TODAY -> TodayScreen(m, wide)
                                            Page.DIARY, Page.REPORT -> DiaryScreen(
                                                m,
                                                page == Page.REPORT
                                            )

                                            Page.STATS -> SleepStatsScreen(m)
                                            Page.SETTINGS -> SettingsScreen(m)
                                            Page.MORE -> MoreScreen(m)
                                            Page.PLAN -> PlanScreen(m)
                                            Page.SOLIDS, Page.GROWTH, Page.DIAPERS -> JournalScreen(
                                                m,
                                                page
                                            )

                                            Page.EXPORT -> ExportScreen(m)
                                        }
                                    }
                                }
                            })
                        m.lastChange?.let { change ->
                            Surface(
                                Modifier.fillMaxWidth().appear(change)
                                    .semantics { liveRegion = LiveRegionMode.Polite },
                                color = colors.surfaceVariant,
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
                            ) {
                                FlowRow(
                                    Modifier.padding(horizontal = 12.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        change.message(m.family),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Row {
                                        change.after.singleOrNull()?.let { event ->
                                            TextButton({ m.edit(event) }) { Text(Strings.edit) }
                                        }
                                        TextButton(m::undoLast) { Text(Strings.undo) }
                                        IconButton(
                                            m::dismissChange,
                                            Modifier.semantics {
                                                contentDescription = Strings.dismissMessage
                                            }) {
                                            Text("×")
                                        }
                                    }
                                }
                            }
                        }
                        m.addLabel?.let { label ->
                            Action(
                                "＋ $label",
                                Modifier.align(Alignment.CenterHorizontally).widthIn(max = 540.dp)
                                    .fillMaxWidth().padding(horizontal = 12.dp),
                                primary = true
                            ) { m.addEntry() }
                        }
                        if (!wide) Tabs(m)
                    }
                }
            }
        }
        m.sheet?.let { sheet ->
            var dismiss by remember(sheet) { mutableStateOf(false) }
            fun close() {
                if (sheet is Sheet.Quick || sheet is Sheet.PickKind) m.sheet = null else dismiss = true
            }
            Dialog({ close() }, DialogProperties(usePlatformDefaultWidth = false)) {
                Box(
                    Modifier.fillMaxSize().safeDrawingPadding(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(Modifier.widthIn(max = 540.dp).appear(sheet, distance = 56.dp)) {
                        when (sheet) {
                            is Sheet.PickKind -> EventKindPicker(m, sheet, ::close)
                            is Sheet.Editor -> EventEditorScreen(m, sheet, ::close)
                            is Sheet.SleepChange -> SleepActionScreen(m, sheet, ::close)
                            is Sheet.Sleep -> SleepEntryScreen(m, sheet, ::close)
                            is Sheet.Quick, is Sheet.Profile -> Panel(Modifier.verticalScroll(rememberScrollState())) {
                                TextButton(::close, Modifier.align(Alignment.End)) { Text(Strings.closeLabel) }
                                if (sheet is Sheet.Quick) QuickSheet(m, sheet)
                                if (sheet is Sheet.Profile) ProfilesScreen(m, sheet.child)
                            }
                        }
                    }
                }
            }
            if (dismiss) AlertDialog(
                { dismiss = false }, title = { Text(Strings.leaveWithoutSaving) },
                confirmButton = { TextButton({ m.sheet = null }) { Text(Strings.leave) } },
                dismissButton = { TextButton({ dismiss = false }) { Text(Strings.keepEditing) } })
        }
        dialogs()
        m.error?.let { message ->
            AlertDialog(
                { m.error = null },
                title = { Text(Strings.checkEntry) },
                text = { Text(message) },
                confirmButton = { TextButton({ m.error = null }) { Text(Strings.correct) } })
        }
    }
}

@Composable
private fun Tabs(m: Model, vertical: Boolean = false) {
    val tabs = listOf(Page.TODAY, Page.FEED, Page.DIARY, Page.STATS, Page.MORE)
    val icons = listOf(Symbol.HOME, Symbol.BOTTLE, Symbol.BOOK, Symbol.CHART, Symbol.MORE)

    @Composable
    fun tab(index: Int, modifier: Modifier) {
        val page = tabs[index]
        val active = m.stack.last()
        val selected = page == active || page == Page.STATS && active == Page.REPORT ||
                page == Page.MORE && active !in tabs && active != Page.REPORT
        val tint by animateColorAsState(
            if (selected) colors.primary else colors.onSurfaceVariant,
            if (LocalMotion.current) tween(180) else snap(), label = Strings.tabColor
        )
        Column(modifier.clickable(role = Role.Tab) { m.tab(page) }
            .semantics { this.selected = selected }
            .heightIn(min = 60.dp).padding(vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(46.dp, 28.dp).background(
                    tint.copy(alpha = if (selected) 0.19f else 0f), CircleShape
                ), contentAlignment = Alignment.Center
            ) {
                CompositionLocalProvider(LocalContentColor provides tint) {
                    SymbolIcon(icons[index], Modifier.size(22.dp))
                }
            }
            val short = !vertical && LocalDensity.current.fontScale > 1.15f
            val label = if (short) when (page) {
                Page.TODAY -> Strings.home
                Page.FEED -> Strings.food
                Page.DIARY -> Strings.log
                Page.STATS -> Strings.stats
                else -> page.title
            } else page.title
            Text(
                label, Modifier.clearAndSetSemantics { contentDescription = page.title },
                color = tint, style = MaterialTheme.typography.labelMedium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
    if (vertical) {
        tabs.indices.forEach { tab(it, Modifier.fillMaxWidth()) }
    } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        tabs.indices.forEach { tab(it, Modifier.weight(1f).fillMaxHeight()) }
    }
}
