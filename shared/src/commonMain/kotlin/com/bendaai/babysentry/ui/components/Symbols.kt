package com.bendaai.babysentry.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import com.bendaai.babysentry.domain.sleep.Shortcut

internal enum class Symbol(val path: String) {
    SUN("M17 12 A5 5 0 1 1 7 12 A5 5 0 1 1 17 12 M12 2 V4 M12 20 V22 M2 12 H4 M20 12 H22 M5 5 L6.4 6.4 M17.6 17.6 L19 19 M5 19 L6.4 17.6 M17.6 6.4 L19 5"),
    MOON("M21 13 A9 9 0 1 1 11 3 A7 7 0 0 0 21 13 Z"),
    CHEVRON_DOWN("M6 9 L12 15 L18 9"),
    CHECK("M4 12 L10 18 L20 6"),
    EDIT("M4 16 L16 4 Q17 3 18 4 L20 6 Q21 7 20 8 L8 20 L3 21 Z M14 6 L18 10"),
    DELETE("M3 6 H21 M9 6 V3 H15 V6 M5 6 L6 21 H18 L19 6 M10 10 V17 M14 10 V17"),
    UNDO("M9 5 L3 11 L9 17 M4 11 H15 A6 6 0 0 1 21 17 V19"),
    HOME("M3 10 L12 3 L21 10 V20 H15 V14 H9 V20 H3 Z"),
    BOTTLE("M8 9 H16 V19 Q16 21 14 21 H10 Q8 21 8 19 Z M7 9 V6 H17 V9 Z M10 6 V4 A2 2 0 0 1 14 4 V6 M8 13 H12 M8 17 H11"),
    BOOK("M12 6 Q7 3 2 5 V19 Q7 17 12 20 Q17 17 22 19 V5 Q17 3 12 6 V20"),
    CHART("M4 20 V13 H7 V20 Z M11 20 V4 H14 V20 Z M18 20 V9 H21 V20 Z"),
    MORE("M4 12 h1 M11.5 12 h1 M19 12 h1"),
    DIAPER("M3 5 Q12 7 21 5 V11 Q21 18 14 20 H10 Q3 18 3 11 Z M3 11 Q10 12 10 20 M21 11 Q14 12 14 20 M3 8 H7 M17 8 H21"),
    TIMER("M12 6 A8 8 0 1 0 12.01 6 M10 2 H14 M12 2 V6 M18 8 L20 6 M12 10 V14 L15 16"),
    ACTIVITY("M12 3 L15 9 L22 10 L17 15 L18 21 L12 18 L6 21 L7 15 L2 10 L9 9 Z"),
    GROWTH("M7 3 H17 V21 H7 Z M7 7 H12 M7 12 H10 M7 17 H12"),
    MILESTONE("M6 22 V3 Q9 1 13 3 Q16 5 20 3 V14 Q16 16 13 14 Q9 12 6 14"),
}

internal val Shortcut.symbol: Symbol
    get() = when (this) {
        Shortcut.FEED -> Symbol.BOTTLE
        Shortcut.DIAPER -> Symbol.DIAPER
        Shortcut.TIMER -> Symbol.TIMER
        Shortcut.ACTIVITY -> Symbol.ACTIVITY
        Shortcut.GROWTH -> Symbol.GROWTH
        Shortcut.MILESTONE -> Symbol.MILESTONE
    }

@Composable
internal fun SymbolIcon(
    symbol: Symbol,
    modifier: Modifier,
    color: Color = LocalContentColor.current,
) {
    val path = remember(symbol) { PathParser().parsePathString(symbol.path).toPath() }
    Canvas(modifier) {
        scale(size.minDimension / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(
                path, color, style = Stroke(
                    if (symbol == Symbol.MORE) 3.2f else 1.8f,
                    cap = StrokeCap.Round, join = StrokeJoin.Round
                )
            )
        }
    }
}
