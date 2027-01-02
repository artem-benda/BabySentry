package com.bendaai.babysentry.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.domain.sleep.hm
import com.bendaai.babysentry.navigation.Model
import com.bendaai.babysentry.navigation.UndoNotice
import kotlinx.coroutines.delay

private val noticeRadius = 20.dp

@Composable
internal fun UndoNotices(model: Model, modifier: Modifier = Modifier) {
    val notices = model.undoNotices
    if (notices.isEmpty()) return
    Column(
        modifier.widthIn(max = 540.dp).fillMaxWidth()
            .verticalScroll(rememberScrollState(), reverseScrolling = true)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        notices.forEach { notice ->
            key(notice) { UndoCard(model, notice) }
        }
    }
}

@Composable
private fun UndoCard(model: Model, notice: UndoNotice) {
    val motion = LocalMotion.current
    val change = notice.change
    val child = model.family.children.firstOrNull { it.id == change.childId } ?: return
    val visible = remember { MutableTransitionState(!motion).apply { targetState = !notice.expired } }
    val remaining = remember { mutableFloatStateOf(notice.fraction) }
    LaunchedEffect(motion) {
        // Use the save's monotonic deadline even if composition or rendering was suspended.
        if (motion) {
            while (!notice.expired) {
                withFrameNanos { remaining.floatValue = notice.fraction }
            }
        } else {
            delay(notice.remaining)
        }
        visible.targetState = false
    }
    if (!visible.targetState && visible.isIdle) {
        LaunchedEffect(Unit) { model.dismissChange(notice) }
        return
    }
    AnimatedVisibility(
        visibleState = visible,
        enter = if (motion) {
            fadeIn(tween(160)) + expandVertically(tween(220), expandFrom = Alignment.Top)
        } else EnterTransition.None,
        exit = if (motion) {
            fadeOut(tween(200)) + slideOutVertically(tween(240)) { it / 3 } +
                shrinkVertically(tween(240), shrinkTowards = Alignment.Top)
        } else ExitTransition.None
    ) {
        val tint = child.tint()
        val dark = !model.family.light
        val base = if (dark) Color(0xff171e35) else Color.White
        val shape = RoundedCornerShape(noticeRadius)
        val enabled = visible.targetState
        Surface(
            Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
                .countdownBorder(dark, remaining, motion),
            color = base, contentColor = colors.onSurface, shape = shape, shadowElevation = 6.dp
        ) {
            Column(
                Modifier.background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.12f), Color.Transparent)))
                    .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(36.dp).background(tint.copy(alpha = 0.16f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        SymbolIcon(Symbol.CHECK, Modifier.size(21.dp), tint)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                child.name, Modifier.weight(1f, fill = false), color = tint,
                                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                change.time.hm(model.family.zone),
                                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Text(
                            change.label, style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        { visible.targetState = false },
                        Modifier.semantics { contentDescription = Strings.dismissMessage },
                        enabled = enabled
                    ) { Text("×", color = colors.onSurfaceVariant, fontSize = 21.sp) }
                }
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    change.after.singleOrNull()?.let { event ->
                        TextButton(
                            { if (!notice.expired) model.edit(event) },
                            enabled = enabled
                        ) { Text(Strings.edit, color = colors.onSurfaceVariant) }
                    }
                    FilledTonalButton(
                        { model.undo(notice) },
                        enabled = enabled,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = tint.copy(alpha = 0.16f), contentColor = tint
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp)
                    ) {
                        SymbolIcon(Symbol.UNDO, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(Strings.undo, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private fun Modifier.countdownBorder(
    dark: Boolean,
    remaining: State<Float>,
    motion: Boolean,
) = drawWithCache {
    val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
    val inset = stroke.width / 2
    val outline = Path().apply {
        addRoundRect(
            RoundRect(inset, inset, size.width - inset, size.height - inset, CornerRadius(noticeRadius.toPx() - inset))
        )
    }
    val measure = PathMeasure().apply { setPath(outline, true) }
    val segment = Path()
    val gradient = Brush.linearGradient(
        if (dark) listOf(Color(0xffffadbc), Color(0xffb49aff), Color(0xff7daaff), Color(0xff6ae4cd))
        else listOf(Color(0xffc54977), Color(0xff8250d1), Color(0xff416ccc), Color(0xff178a80)),
        start = Offset.Zero, end = Offset(size.width, size.height)
    )
    onDrawWithContent {
        drawContent()
        drawPath(outline, gradient, alpha = 0.2f, style = stroke)
        segment.reset()
        val fraction = if (motion) remaining.value else 1f
        if (measure.getSegment(0f, measure.length * fraction, segment, true)) {
            drawPath(segment, gradient, style = stroke)
        }
    }
}
