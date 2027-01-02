package com.bendaai.babysentry.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.Model
import com.bendaai.babysentry.ui.components.*

@Composable
internal fun SleepGuideSettings(m: Model) {
    val family = m.family
    var expanded by remember { mutableStateOf(false) }
    Panel {
        Heading(Strings.sleepTables)
        Hint(Strings.sleepGuideScope)
        Column(Modifier.selectableGroup()) {
            for (guide in SleepGuide.entries) {
                val selected = guide == family.sleepGuide
                Row(
                    Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) {
                        if (!selected) m.save { it.copy(sleepGuide = guide) }
                    }.heightIn(min = 48.dp).padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected, onClick = null)
                    Column {
                        Text(guide.shortName, fontWeight = FontWeight.SemiBold)
                        Hint(guide.title)
                    }
                }
            }
        }
        Hint(Strings.aasmStart)
        Action(
            if (expanded) Strings.hideLabel else Strings.compareByMonth,
            Modifier.fillMaxWidth()
        ) {
            expanded = !expanded
        }
        if (expanded) {
            val today = family.today(m.now)
            MonthlyComparison(family.sleepGuide, family.children.map { it.age(today) })
        }
    }
}

private val yearBands = listOf(0..11, 12..23, 24..35)

@Composable
private fun MonthlyComparison(selected: SleepGuide, ages: List<Int>) {
    var year by remember {
        mutableIntStateOf(yearBands.indexOfFirst { band -> ages.any { it in band } }
            .coerceAtLeast(0))
    }
    var showMetrics by remember { mutableStateOf(true) }
    Choices(
        listOf(Strings.sleepAllMetrics, Strings.sleepCompareTotals),
        if (showMetrics) 0 else 1
    ) { showMetrics = it == 0 }
    Choices(yearBands.map { Strings.ageMonths("${it.first}–${it.last}") }, year) { year = it }

    val headers = if (showMetrics) {
        listOf(
            "${Strings.dailyTotal}\n${selected.shortName}",
            Strings.day,
            Strings.night,
            Strings.naps
        )
    } else {
        SleepGuide.entries.map { it.shortName }
    }
    val highlighted = if (showMetrics) 0 else SleepGuide.entries.indexOf(selected)
    BoxWithConstraints(Modifier.widthIn(max = 540.dp).fillMaxWidth()) {
        val minWidth = (if (showMetrics) 300.dp else 264.dp) * LocalDensity.current.fontScale
        Column(Modifier.horizontalScroll(rememberScrollState()).width(maxOf(maxWidth, minWidth))) {
            ComparisonRow(Strings.ageColumn, headers, highlighted, header = true)
            HorizontalDivider(color = colors.outlineVariant)
            for (month in yearBands[year]) {
                val values = if (showMetrics) {
                    headers.indices.map { metric ->
                        reference(month, metric, selected)?.caption(metric) ?: "—"
                    }
                } else {
                    SleepGuide.entries.map { it.daily(month)?.caption(0) ?: "—" }
                }
                ComparisonRow(
                    Strings.ageMonths(month),
                    values,
                    highlighted,
                    current = month in ages
                )
            }
        }
    }
    Hint(if (showMetrics) Strings.sleepBreakdownNote else Strings.sleepTableNote)
    val uri = LocalUriHandler.current
    FlowRow {
        Box(
            Modifier.heightIn(min = 48.dp),
            contentAlignment = Alignment.Center
        ) { Hint(Strings.sleepSources) }
        for (guide in SleepGuide.entries) {
            TextButton({ uri.openUri(guide.url) }) { Text("${guide.shortName} ↗") }
        }
        if (showMetrics) {
            sleepBreakdownSources.forEach { (label, url) ->
                TextButton({ uri.openUri(url) }) { Text("$label ↗") }
            }
        }
    }
}

@Composable
private fun ComparisonRow(
    age: String,
    cells: List<String>,
    highlighted: Int,
    header: Boolean = false,
    current: Boolean = false
) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
            .background(
                if (current) colors.surfaceVariant else Color.Transparent,
                RoundedCornerShape(8.dp)
            )
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            age,
            Modifier.weight(1f), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (current) FontWeight.Bold else FontWeight.Normal
        )
        cells.forEachIndexed { index, value ->
            val active = index == highlighted
            Text(
                value,
                Modifier.weight(1f), textAlign = TextAlign.Center,
                color = if (active) colors.primary else colors.onSurface,
                fontWeight = if (active || header) FontWeight.Bold else FontWeight.Normal,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
