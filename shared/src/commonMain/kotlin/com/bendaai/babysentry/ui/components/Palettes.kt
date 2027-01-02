package com.bendaai.babysentry.ui.components

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.bendaai.babysentry.domain.sleep.Family

// The id is stored in journals and backups independently of the display name and order.
internal enum class Palette(
    val id: String,
    val label: String,
    private val light: Tones,
    private val dark: Tones,
) {
    BABYSENTRY(
        "babysentry", "BabySentry",
        Tones(0xeef3fa, 0xffffff, 0x19233b, 0x116661, 0x6042a2, 0x994611),
        Tones(0x0e1427, 0x19233b, 0xf4f6ff, 0x97e3dd, 0xaca2ff, 0xffbc80),
    ),
    GITHUB(
        "github", "GitHub",
        Tones(0xf0f3f6, 0xffffff, 0x1f2328, 0x055db8, 0x187436, 0x7539b5),
        Tones(0x0d1117, 0x161b22, 0xe6edf3, 0x58a6ff, 0x56d364, 0xbc8cff),
    ),
    DRACULA(
        "dracula", "Dracula",
        Tones(0xf1edfa, 0xfffbff, 0x282a36, 0x6736a9, 0xaa216d, 0x007246),
        Tones(0x20212b, 0x282a36, 0xf8f8f2, 0xbd93f9, 0xff79c6, 0x50fa7b),
    ),
    NORD(
        "nord", "Nord",
        Tones(0xe5e9f0, 0xf8faff, 0x2e3440, 0x235f75, 0x475c91, 0x854466),
        Tones(0x262c36, 0x2e3440, 0xeceff4, 0x88c0d0, 0xa2bfea, 0xd8a9cc),
    ),
    SOLARIZED(
        "solarized", "Solarized",
        Tones(0xeee8d5, 0xfdf6e3, 0x073642, 0x00685f, 0x095b91, 0x934115),
        Tones(0x002b36, 0x073642, 0xfdf6e3, 0x4cd6be, 0x70bfff, 0xffac76),
    ),
    MONOKAI(
        "monokai", "Monokai",
        Tones(0xf2f2e9, 0xfffff8, 0x272822, 0x486600, 0xb71154, 0x006978),
        Tones(0x1d1e19, 0x272822, 0xf8f8f2, 0xa6e22e, 0xff79a7, 0x66d9ef),
    ),
    GRUVBOX(
        "gruvbox", "Gruvbox",
        Tones(0xf2e5bc, 0xfbf1c7, 0x3c3836, 0x913400, 0x39624f, 0x87314b),
        Tones(0x1d2021, 0x282828, 0xebdbb2, 0xfe903b, 0x8ec9a6, 0xf599b2),
    ),
    TOKYO_NIGHT(
        "tokyo-night", "Tokyo Night",
        Tones(0xe6e9f5, 0xf9faff, 0x24283b, 0x304faf, 0x843d9a, 0x006773),
        Tones(0x1a1b26, 0x24283b, 0xd5dfff, 0x87aaff, 0xbb9af7, 0x7dcfff),
    ),
    CATPPUCCIN(
        "catppuccin", "Catppuccin",
        Tones(0xe6e9ef, 0xf8f9ff, 0x343448, 0x7832b8, 0x006568, 0xa13d21),
        Tones(0x181825, 0x242436, 0xcdd6f4, 0xcba6f7, 0x94e2d5, 0xfab387),
    ),
    ONE(
        "one", "Atom One",
        Tones(0xebeef1, 0xfafafa, 0x282c34, 0x005f99, 0x9b373d, 0x516612),
        Tones(0x1e2229, 0x282c34, 0xe4e8f0, 0x61afef, 0xf38891, 0x98c379),
    ),
    ROSE_PINE(
        "rose-pine", "Rosé Pine",
        Tones(0xf5e9e4, 0xfffaf3, 0x403752, 0x9c3559, 0x315e76, 0x79469d),
        Tones(0x191724, 0x26233a, 0xe0def4, 0xebbcba, 0x9ccfd8, 0xc4a7e7),
    ),
    EVERFOREST(
        "everforest", "Everforest",
        Tones(0xe9efdf, 0xfdfdf1, 0x304138, 0x426321, 0x16625b, 0x934329),
        Tones(0x202b2c, 0x2a3537, 0xe2dfcc, 0xa7c080, 0x83cfba, 0xf8a782),
    ),
    AYU(
        "ayu", "Ayu",
        Tones(0xf4f2eb, 0xfffefa, 0x283241, 0x895400, 0x006486, 0x6746a4),
        Tones(0x0b0e14, 0x161e2a, 0xe6e1cf, 0xffb454, 0x59c2ff, 0xd2a6ff),
    ),
    SLACK(
        "slack", "Slack",
        Tones(0xf2e8f2, 0xfffaff, 0x38183b, 0x611f69, 0x006960, 0x954015),
        Tones(0x270e2c, 0x401a46, 0xffeffd, 0xf3a9ed, 0x58d7bf, 0xffc460),
    ),
    SPOTIFY(
        "spotify", "Spotify",
        Tones(0xe9f3ec, 0xffffff, 0x14241a, 0x00682b, 0x5c469c, 0x963b56),
        Tones(0x101010, 0x1e1e1e, 0xf8fff9, 0x1ed760, 0xbca7ff, 0xff91ad),
    ),
    SYNTHWAVE(
        "synthwave", "SynthWave ’84",
        Tones(0xf8eaf9, 0xfff8ff, 0x302049, 0xa3157b, 0x00677b, 0x914600),
        Tones(0x20182f, 0x2a2139, 0xfff1ff, 0xff7edb, 0x36f9f6, 0xffcc66),
    );

    private val day by lazy { light.scheme(true, dark) }
    private val night by lazy {
        val scheme = dark.scheme(false, light)
        if (this == BABYSENTRY) scheme.copy(
            surfaceVariant = Color(0xff273950), onSurfaceVariant = Color(0xffacb9d1),
            onPrimary = Color(0xff102431), outlineVariant = Color(0xff303c55),
        ) else scheme
    }

    fun scheme(light: Boolean): ColorScheme = if (light) day else night
}

internal val Family.palette: Palette
    get() = Palette.entries.firstOrNull { it.id == paletteId } ?: Palette.BABYSENTRY

val Day get() = Palette.BABYSENTRY.scheme(true)
val Night get() = Palette.BABYSENTRY.scheme(false)

private fun rgb(value: Int) = Color(value or 0xff000000.toInt())

// Derive the intermediate surfaces from each palette's own ink and paper.
private class Tones(
    background: Int,
    surface: Int,
    text: Int,
    primary: Int,
    secondary: Int,
    tertiary: Int
) {
    val background = rgb(background)
    val surface = rgb(surface)
    val text = rgb(text)
    val primary = rgb(primary)
    val secondary = rgb(secondary)
    val tertiary = rgb(tertiary)

    fun scheme(light: Boolean, inverse: Tones): ColorScheme {
        fun layer(amount: Float, color: Color = text) =
            color.copy(alpha = amount).compositeOver(surface)

        val variant = layer(0.10f, primary)
        val onAccent = if (light) Color.White else background
        val base = if (light) lightColorScheme() else darkColorScheme()
        return base.copy(
            primary = primary, onPrimary = onAccent, inversePrimary = inverse.primary,
            primaryContainer = layer(0.16f, primary), onPrimaryContainer = text,
            secondary = secondary, onSecondary = onAccent,
            secondaryContainer = layer(0.16f, secondary), onSecondaryContainer = text,
            tertiary = tertiary, onTertiary = onAccent,
            tertiaryContainer = layer(0.16f, tertiary), onTertiaryContainer = text,
            background = background, onBackground = text, surface = surface, onSurface = text,
            surfaceTint = primary, surfaceVariant = variant, onSurfaceVariant = layer(0.78f),
            outline = layer(0.58f), outlineVariant = layer(0.20f),
            inverseSurface = inverse.surface, inverseOnSurface = inverse.text,
            surfaceDim = if (light) layer(0.12f) else background,
            surfaceBright = if (light) surface else layer(0.14f),
            surfaceContainerLowest = if (light) surface else background,
            surfaceContainerLow = if (light) layer(0.02f) else surface,
            surfaceContainer = layer(0.04f), surfaceContainerHigh = layer(0.06f),
            surfaceContainerHighest = variant,
        )
    }
}
