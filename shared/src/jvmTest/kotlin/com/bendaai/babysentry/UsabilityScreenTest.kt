package com.bendaai.babysentry

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import com.bendaai.babysentry.ui.eventeditor.EventEditorScreen
import com.bendaai.babysentry.ui.sleepentry.SleepEntryScreen
import com.bendaai.babysentry.ui.today.QuickSheet
import java.io.File
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class UsabilityScreenTest : RussianLocaleTest() {
    private fun SemanticsNode.descendants(): List<SemanticsNode> =
        listOf(this) + children.flatMap { it.descendants() }

    @Test
    fun switchesLanguagesInPlaceAndReturnsToSystemLanguage() {
        val db = Database(":memory:")
        val preferences = object : Alerts {
            override val systemTag = "de-AT"
            override var languageTag: String? = "ru"
            override fun saveLanguage(tag: String?) {
                languageTag = tag
            }
        }
        try {
            val model = Model(db, preferences)
            val scene = ImageComposeScene(390, 844) {
                MotionProvider(false) { FamilyContent(model) }
            }
            try {
                fun welcome(): SemanticsNode {
                    repeat(3) { scene.render().close() }
                    return scene.semanticsOwners.single().rootSemanticsNode.descendants()
                        .first { node ->
                            node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                                .any { it.text == Strings.welcome }
                        }
                }

                val start = welcome()
                assertEquals(
                    androidx.compose.ui.unit.LayoutDirection.Ltr,
                    start.layoutInfo.layoutDirection
                )
                val name = scene.semanticsOwners.single().rootSemanticsNode.descendants().first {
                    it.config.contains(SemanticsActions.SetText)
                }
                name.config[SemanticsActions.SetText].action!!.invoke(
                    androidx.compose.ui.text.AnnotatedString(
                        "Саша"
                    )
                )
                model.selectLanguage(AppLanguage.AR)
                assertEquals("ar", preferences.languageTag)
                assertEquals(
                    androidx.compose.ui.unit.LayoutDirection.Rtl,
                    welcome().layoutInfo.layoutDirection
                )
                model.selectLanguage(null)
                assertNull(preferences.languageTag)
                assertEquals(AppLanguage.EN, Languages.current)
                assertEquals(
                    androidx.compose.ui.unit.LayoutDirection.Ltr,
                    welcome().layoutInfo.layoutDirection
                )
                assertTrue(scene.semanticsOwners.single().rootSemanticsNode.descendants().any {
                    it.config.getOrNull(SemanticsProperties.EditableText)?.text == "Саша"
                })
            } finally {
                scene.close()
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun primaryActionsAndTabsRemainAccessibleOnSmallScreens() {
        val db = Database(":memory:")
        try {
            val m = Model(db, object : Alerts {
                override val backups = BackupFiles("build", {}, {})
            })
            val output = File("build/reports/ux").apply { mkdirs() }
            fun capture(name: String, width: Int = 390, height: Int = 844, font: Float = 1f) {
                val scene = ImageComposeScene(width, height, density = Density(1f, font)) {
                    MotionProvider(false) {
                        val sheet = m.sheet
                        if (sheet == null) FamilyContent(m) else MaterialTheme(colorScheme = Night) {
                            Surface(color = Night.background) {
                                Column(
                                    Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                                        .padding(12.dp)
                                ) {
                                    Panel {
                                        when (sheet) {
                                            is Sheet.Editor -> EventEditorScreen(m, sheet)
                                            is Sheet.Sleep -> SleepEntryScreen(m, sheet)
                                            is Sheet.Quick -> QuickSheet(m, sheet)
                                            else -> error("Unexpected sheet")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                try {
                    repeat(5) { scene.render(it * 170000000L).close() }
                    scene.render(1500000000L).use { frame ->
                        File(
                            output,
                            "$name.png"
                        ).writeBytes(assertNotNull(frame.encodeToData()).bytes)
                    }
                    val nodes = scene.semanticsOwners.single().rootSemanticsNode.descendants()
                    if (m.family.children.isNotEmpty() && m.sheet == null) {
                        val tabs =
                            nodes.filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
                        assertEquals(5, tabs.size)
                        if (width < 800) assertEquals(
                            1,
                            tabs.map { it.boundsInRoot.top }.distinct().size
                        )
                    }
                    fun buttons(text: String) = nodes.filter { node ->
                        node.config.contains(SemanticsActions.OnClick) &&
                                node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                                    .any { it.text == text }
                    }
                    if (name.startsWith("welcome-")) {
                        assertTrue(nodes.any { node ->
                            node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                                .any { it.text == Strings.welcome }
                        })
                    }
                    if (name == "small" || name == "large") {
                        val start = buttons("Уснул сейчас")
                        assertEquals(2, start.size)
                        assertTrue(start.all { it.boundsInRoot.height >= 48f })
                    }
                    if (name == "quick-times") {
                        val labels = listOf(
                            Strings.now0("09:47"), "09:45", "09:40", "09:35", "09:30", "09:25", "09:20"
                        )
                        for (label in labels) {
                            val bounds = buttons(label).single().boundsInRoot
                            assertTrue(bounds.width > 0 && bounds.height >= 48f, label)
                        }
                    }
                    if (name == "past") {
                        assertFalse(nodes.any { node ->
                            node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                                .any { "Сейчас" in it.text }
                        })
                    }
                    if (name == "start") assertTrue(buttons("Начать дневник").single().boundsInRoot.height >= 48f)
                    if (name == "diary") assertEquals(1, buttons("＋ Добавить запись").size)
                    if (name == "feed") {
                        // The same volume also appears in the clickable history row.
                        val volume =
                            buttons("90 мл").single { it.config.contains(SemanticsProperties.Selected) }
                        assertTrue(volume.config[SemanticsActions.OnClick].action!!.invoke())
                        repeat(3) { scene.render().close() }
                        val fields = scene.semanticsOwners.single().rootSemanticsNode.descendants()
                        assertTrue(fields.any { it.config.getOrNull(SemanticsProperties.EditableText)?.text == "90" })
                        assertTrue(buttons("Левая").isEmpty())
                    }
                    if (name == "undo") {
                        assertEquals(1, buttons("Отменить").size)
                        assertEquals(1, buttons("Изменить").size)
                    }
                } finally {
                    scene.close()
                }
            }
            for (language in AppLanguage.entries) {
                m.selectLanguage(language)
                capture("welcome-${language.tag}", 360, 740)
            }
            m.selectLanguage(AppLanguage.RU)
            capture("start", 360, 740)
            val date = m.family.today(m.now).shift(-1)
            val time = date.at("09:47", m.family.zone)
            val a = Child(
                name = "Миша", birth = date.shift(-190).toString(), slot = 0, awake = 135,
                bedtime = "20:00", rise = "07:00", diet = Diet.FORMULA
            )
            val b = a.copy(id = uid(), name = "Саша", slot = 1, diet = Diet.BREAST)
            val children = listOf(a, b)
            val history = children.flatMap { c ->
                listOf(
                    Event(child = c.id, kind = Kind.DAY, start = time - 11400, end = time - 7200),
                    Event(
                        child = c.id,
                        kind = Kind.FEED,
                        food = Food.FORMULA,
                        amount = 90.0,
                        start = time - 6300
                    ),
                )
            }
            assertTrue(m.save { it.copy(children = children, events = history) })
            m.now = time
            m.diaryDate = date
            m.feedDate = date
            m.tab(Page.SETTINGS)
            capture("backup")
            m.tab(Page.TODAY)
            capture("small", 360, 740)
            for (language in AppLanguage.entries) {
                m.selectLanguage(language)
                capture("today-${language.tag}")
            }
            m.selectLanguage(AppLanguage.RU)
            capture("today")
            m.sheet = Sheet.Sleep(listOf(a.id), time, startNow = true)
            capture("quick-times", 360, 540)
            m.sheet = null
            capture("large", font = 1.5f)
            capture("wide", 1200, 820)
            m.tab(Page.DIARY)
            capture("diary")
            m.tab(Page.FEED)
            capture("feed")
            m.tab(Page.TODAY)
            m.shortcut(b.id, Shortcut.DIAPER)
            capture("quick", 360, 340)
            assertTrue(
                m.write(
                    Event(
                        child = b.id,
                        kind = Kind.DIAPER,
                        start = time,
                        diaper = Diaper.WET
                    )
                )
            )
            m.now = time
            capture("undo")
            m.undoLast()
            m.tab(Page.DIARY)
            m.filter = b.id
            m.diaryDate = date.shift(-2)
            m.addEntry()
            capture("past", 360, 800)
        } finally {
            db.close()
        }
    }
}
