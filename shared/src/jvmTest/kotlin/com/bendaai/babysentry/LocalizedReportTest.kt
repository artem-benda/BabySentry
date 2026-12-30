package com.bendaai.babysentry

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import com.bendaai.babysentry.domain.sleep.FamilyReport
import com.bendaai.babysentry.ui.family.pdf
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class LocalizedReportTest {
    @Test
    fun rendersUnsupportedScriptsWithoutReplacingLettersWithQuestionMarks() {
        lateinit var measurer: TextMeasurer
        val scene = ImageComposeScene(320, 480) {
            measurer = rememberTextMeasurer()
        }
        try {
            scene.render().close()
            val sample = "المواعيد 07:30 · 睡眠时间 · नींद का समय"
            val report = FamilyReport(sample, List(55) { sample }, emptyList())
            val bytes = runBlocking { report.pdf(measurer) }
            val content = bytes.decodeToString()
            assertTrue("/Subtype /Image" in content)
            assertTrue("/Count 2 " in content)
            File("build/reports").resolve("multilingual.pdf").apply {
                parentFile.mkdirs()
                writeBytes(bytes)
            }
        } finally {
            scene.close()
        }
    }
}
