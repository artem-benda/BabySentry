package com.bendaai.babysentry.ui.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bendaai.babysentry.Strings

@Composable
internal fun EventForm(
    title: String,
    close: () -> Unit,
    save: (() -> Unit)? = null,
    saveLabel: String = Strings.save,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(shape = RoundedCornerShape(22.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            // Let the heading scroll out of the way when the keyboard leaves little space.
            val compact = maxHeight < 320.dp * LocalDensity.current.fontScale
            Column {
                if (!compact) FormHeader(title, close)
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()).padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (compact) FormHeader(title, close)
                    content()
                }
                if (save != null) {
                    Action(saveLabel, Modifier.fillMaxWidth(), primary = true, enabled = enabled, onClick = save)
                }
            }
        }
    }
}

@Composable
private fun FormHeader(title: String, close: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title, Modifier.weight(1f).semantics { heading() },
            fontSize = 21.sp, fontWeight = FontWeight.SemiBold
        )
        IconButton(close, Modifier.semantics { contentDescription = Strings.close }) {
            Text("×", color = colors.onSurfaceVariant, fontSize = 24.sp)
        }
    }
}

@Composable
internal fun PresetChip(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    stretch: Boolean = false,
    description: String? = null,
    icon: (@Composable () -> Unit)? = null,
    select: () -> Unit,
) {
    val tint = if (active) colors.primary else colors.onSurface
    val border = if (active) tint else colors.onSurfaceVariant.copy(alpha = 0.42f)
    Box(
        modifier.heightIn(min = 48.dp).clip(CircleShape)
            .clickable(role = Role.Button, onClick = select)
            .semantics {
                selected = active
                if (description != null) contentDescription = description
            },
        contentAlignment = Alignment.Center
    ) {
        Row(
            (if (stretch) Modifier.fillMaxWidth() else Modifier).border(1.dp, border, CircleShape)
                .background(if (active) tint.copy(alpha = 0.08f) else Color.Transparent, CircleShape)
                .heightIn(min = 34.dp).padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon?.invoke()
            Text(label, color = tint, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}
