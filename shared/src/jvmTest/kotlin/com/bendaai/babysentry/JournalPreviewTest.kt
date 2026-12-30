package com.bendaai.babysentry

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import com.bendaai.babysentry.ui.family.*
import java.io.File
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class JournalPreviewTest {
    @Test
    fun renderJournal() {
        val db = Database(":memory:")
        try {
            renderPages(db)
        } finally {
            db.close()
        }
    }

    private fun renderPages(db: Database) {
        val output = File("build/reports/journal").apply { mkdirs() }
        val f = db.load()
        val date = f.today(timestamp()).shift(-1)
        val t = date.at("13:00", f.zone)
        val c = Child(name = "Миша", birth = date.shift(-190).toString(), slot = 0, awake = 130, bedtime = "20:30", rise = "07:00")
        val s = c.copy(id = uid(), name = "Саша", slot = 1, awake = 145)
        fun event(k: Kind, time: String, n: Int = 0) = Event(child = c.id, kind = k, start = date.shift(-n).at(time, f.zone))
        val events = (0..5).flatMap {
            listOf(
                event(Kind.GROWTH, "12:00", it * 30).copy(measurements = Measurements(7.5 - it * 0.6, 66.0 - it, null)),
                event(Kind.FEED, "10:00", it).copy(food = Food.PUREE, title = listOf("Кабачок", "Тыква", "Яблоко")[it % 3], unit = "г", amount = 30.0),
                event(Kind.FEED, "08:05", it).copy(food = Food.MILK, amount = 90.0),
                event(Kind.DAY, "10:30", it).copy(end = date.shift(-it).at("11:45", f.zone)),
                event(Kind.DAY, "10:30", it).copy(child = s.id, end = date.shift(-it).at("11:45", f.zone)),
            )
        } + listOf(event(Kind.DIAPER, "11:55").copy(diaper = Diaper.WET),
            event(Kind.DIAPER, "07:30").copy(diaper = Diaper.MIXED), event(Kind.MILESTONE, "11:50").copy(title = "Первый зуб"))
        db.save(f, f.copy(widgets = true, children = listOf(c, s), events = events), t)
        val m = Model(db, object : Alerts {})
        m.now = t
        for (page in listOf(Page.MORE, Page.SOLIDS, Page.GROWTH, Page.DIAPERS, Page.PLAN, Page.EXPORT)) {
            m.tab(page)
            val theme = if (page == Page.GROWTH || page == Page.EXPORT) Day else Night
            val scene = ImageComposeScene(390, 870) {
                MotionProvider(false) {
                    MaterialTheme(colorScheme = theme) {
                        Surface(color = theme.background) {
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                when (page) {
                                    Page.MORE -> MoreScreen(m)
                                    Page.EXPORT -> ExportScreen(m)
                                    Page.PLAN -> PlanScreen(m)
                                    else -> JournalScreen(m, page)
                                }
                            }
                        }
                    }
                }
            }
            try {
                repeat(5) { scene.render().close() }
                scene.render().use { frame ->
                    val bytes = assertNotNull(frame.encodeToData()).bytes
                    assertTrue(bytes.isNotEmpty())
                    File(output, "$page.png").writeBytes(bytes)
                }
            } finally { scene.close() }
        }
    }
}
