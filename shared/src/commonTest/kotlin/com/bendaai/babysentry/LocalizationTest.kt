package com.bendaai.babysentry

import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.Page
import com.bendaai.babysentry.ui.components.TemporalFormat
import kotlin.test.*

// Existing UI and validation fixtures assert Russian copy verbatim.
abstract class RussianLocaleTest {
    @BeforeTest
    fun useRussian() = Languages.configure("ru-RU", null)

    @AfterTest
    fun restoreLocale() = Languages.configure("en-US", null)
}

class LocalizationTest {
    @AfterTest
    fun restoreLocale() = Languages.configure("en-US", null)

    @Test
    fun matchesLanguageAcrossRegionsAndFallsBackToUsEnglish() {
        val tags = listOf("en-GB", "zh_Hans_CN", "hi-IN", "ES-mx", "ar-EG", "ru-KZ")
        val titles = listOf("Language", "语言", "भाषा", "Idioma", "اللغة", "Язык")
        assertEquals(6, AppLanguage.entries.size)
        tags.forEachIndexed { index, tag ->
            Languages.configure(tag, null)
            assertEquals(titles[index], Strings.language)
            assertEquals(Strings.today, Page.TODAY.title)
            assertEquals(Strings.left, BreastSide.LEFT.label)
        }
        listOf("", "fr-CA", "und", "de-DE").forEach {
            Languages.configure(it, null)
            assertEquals("en-US", Languages.current.tag)
            assertEquals("Language", Strings.language)
        }
    }

    @Test
    fun preferenceOverridesSystemWithoutChangingStoredCodes() {
        Languages.configure("ru-RU", "es")
        assertEquals(AppLanguage.ES, Languages.current)
        assertEquals("мл", VolumeUnit.ML)
        assertEquals("Левая", NursingTime(60, 0, BreastSide.LEFT).sides)
        assertEquals(Strings.left, FeedSide.label("Левая"))
        assertTrue(Strings.copyDate("%2\$s").contains("%2\$s"))
        Languages.configure("ru-RU", null)
        assertNull(Languages.preference)
        assertEquals("Левая", BreastSide.LEFT.label)
        Languages.configure("hi-IN", "unknown")
        assertEquals(AppLanguage.HI, Languages.current)
    }

    @Test
    fun normalizesLocalDigitsForStorage() {
        assertEquals("2026-03-19", TemporalFormat.DATE.format("٢٠٢٦٠٣١٩"))
        assertEquals("07:30", TemporalFormat.TIME.format("०७३०"))
    }
}
