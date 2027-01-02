package com.bendaai.babysentry

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.bendaai.babysentry.domain.sleep.Family
import com.bendaai.babysentry.ui.components.*
import kotlinx.serialization.json.Json
import kotlin.test.*

class PaletteTest {
    @Test
    fun legacyAndUnknownPalettesKeepTheChosenBrightness() {
        val old = Json.decodeFromString<Family>("""{"light":true}""")
        assertTrue(old.light)
        assertEquals(Palette.BABYSENTRY, old.palette)
        assertEquals(Palette.BABYSENTRY, old.copy(paletteId = "unknown").palette)
        assertFalse(Family().light)
    }

    @Test
    fun eachPaletteHasTwoDistinctModesAndAStableId() {
        val palettes = Palette.entries
        assertTrue(palettes.size >= 16)
        assertEquals(palettes.size, palettes.map { it.id }.distinct().size)
        for (palette in palettes) {
            assertEquals(palette, Family(paletteId = palette.id).palette)
            assertTrue(palette.scheme(true).background.luminance() > 0.5f)
            assertTrue(palette.scheme(false).background.luminance() < 0.5f)
        }
    }

    @Test
    fun textAndAccentsHaveSufficientContrast() {
        for (palette in Palette.entries) for (light in listOf(true, false)) {
            val scheme = palette.scheme(light)
            fun checkContrast(ink: Color, paper: Color) {
                val a = ink.luminance() + 0.05f
                val b = paper.luminance() + 0.05f
                val ratio = maxOf(a, b) / minOf(a, b)
                assertTrue(
                    ratio >= 4.5f,
                    "$palette light=$light, $ink on $paper has contrast $ratio"
                )
            }
            with(scheme) {
                val inks =
                    listOf(onSurface, onSurfaceVariant, primary, secondary, tertiary) + childTints
                for (paper in listOf(background, surface, surfaceVariant)) {
                    for (ink in inks) checkContrast(ink, paper)
                }
                checkContrast(onBackground, background)
                checkContrast(onPrimary, primary)
                checkContrast(onSecondary, secondary)
                checkContrast(onTertiary, tertiary)
                checkContrast(error, surface)
                checkContrast(onSurface, surfaceContainerHigh)
            }
        }
    }
}
