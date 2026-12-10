package com.example.ui.components.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.dashboard.AgentStats
import com.example.dashboard.DashboardPeriod
import com.example.dashboard.Outcome
import com.example.dashboard.PeriodStats
import com.example.dashboard.changeLabel
import com.example.dashboard.talkHours
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalDimens
import java.util.Locale

/** The name shown for an agent: the part of their email before the @, or "Unassigned". */
fun agentDisplayName(agent: String): String = when {
    agent.isBlank() -> "Unassigned"
    "@" in agent -> agent.substringBefore('@')
    else -> agent
}

/** "up 5", "down 2", "no change" or "new", read aloud instead of "+5". */
fun changeWords(current: Int, previous: Int): String = when (changeLabel(current, previous)) {
    "new" -> "new, nothing before"
    "0" -> "no change"
    else -> if (current > previous) "up ${current - previous}" else "down ${previous - current}"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeriodChips(selected: DashboardPeriod, onSelect: (DashboardPeriod) -> Unit, modifier: Modifier = Modifier) {
    // A flow row, so the chips wrap onto a second line at large text sizes instead of squeezing.
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        DashboardPeriod.entries.forEach { period ->
            FilterChip(
                selected = period == selected,
                onClick = { onSelect(period) },
                label = { Text(period.label) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("dashboard_period_${period.name.lowercase()}")
            )
        }
    }
}

@Composable
fun GoalRing(done: Int, target: Int, caption: String, modifier: Modifier = Modifier) {
    val safeTarget = target.coerceAtLeast(1)
    val progress = (done.toFloat() / safeTarget).coerceIn(0f, 1f)
    val track = MaterialTheme.colorScheme.surfaceVariant
    val color = if (done >= safeTarget) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = "Conversations $done of $safeTarget. $caption" }
            .testTag("dashboard_goal_ring"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(120.dp)) {
            Canvas(Modifier.size(120.dp)) {
                val stroke = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                val inset = stroke.width / 2
                val arcSize = Size(size.width - stroke.width, size.height - stroke.width)
                drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = stroke)
                drawArc(color, -90f, 360f * progress, false, Offset(inset, inset), arcSize, style = stroke)
            }
            Text(
                "$done/$safeTarget",
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                maxLines = 1,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clearAndSetSemantics { }
            )
        }
        Column(Modifier.clearAndSetSemantics { }) {
            Text("Conversations", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(caption, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private data class FunnelRow(val label: String, val current: Int, val previous: Int)

@Composable
fun FunnelCard(stats: AgentStats, modifier: Modifier = Modifier) {
    val c = stats.current
    val p = stats.previous
    val rows = listOf(
        FunnelRow("Outgoing calls", c.callsMade, p.callsMade),
        FunnelRow("  New contacts called", c.newCalls, p.newCalls),
        FunnelRow("  Follow-up calls", c.followUps, p.followUps),
        FunnelRow("Outgoing picked up", c.pickedUp, p.pickedUp),
        FunnelRow("Conversations (in + out)", c.conversations, p.conversations),
        FunnelRow("Interested", c.outcomes[Outcome.INTERESTED] ?: 0, p.outcomes[Outcome.INTERESTED] ?: 0),
        FunnelRow("Leads", c.leads, p.leads),
        FunnelRow("Deals", c.deals, p.deals)
    )
    val widest = rows.maxOf { it.current }.coerceAtLeast(1)
    SectionCard(modifier.testTag("dashboard_funnel")) {
        rows.forEach { row ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "${row.label} ${row.current}, ${changeWords(row.current, row.previous)} compared with before"
                    },
                verticalArrangement = Arrangement.Center
            ) {
                Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
                    Text(row.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(
                        "${row.current}",
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        changeLabel(row.current, row.previous),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(44.dp)
                    )
                }
                Box(
                    Modifier
                        .padding(top = 2.dp)
                        .fillMaxWidth(row.current.toFloat() / widest)
                        .heightIn(min = 4.dp, max = 4.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
                )
            }
        }
    }
}

@Composable
fun OutcomesBar(stats: PeriodStats, modifier: Modifier = Modifier) {
    val total = stats.outcomes.values.sum()
    SectionCard(modifier.testTag("dashboard_outcomes")) {
        Text("Outcomes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (total == 0) {
            Text("No calls in this period yet.", style = MaterialTheme.typography.bodyMedium)
        } else {
            val colors = listOf(
                MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.secondary,
                MaterialTheme.colorScheme.outline, MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onSurfaceVariant,
                MaterialTheme.colorScheme.surfaceVariant
            )
            Row(Modifier.fillMaxWidth().heightIn(min = 10.dp, max = 10.dp).clip(RoundedCornerShape(99.dp))) {
                Outcome.entries.forEachIndexed { i, outcome ->
                    val n = stats.outcomes[outcome] ?: 0
                    if (n > 0) Box(Modifier.weight(n.toFloat()).heightIn(min = 10.dp).background(colors[i]))
                }
            }
            Outcome.entries.forEachIndexed { i, outcome ->
                val n = stats.outcomes[outcome] ?: 0
                if (n > 0) Row(
                    Modifier.fillMaxWidth().heightIn(min = 36.dp)
                        .semantics(mergeDescendants = true) { contentDescription = "${outcome.label} $n of $total calls" },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(99.dp)).background(colors[i]))
                    Spacer(Modifier.width(8.dp))
                    Text(outcome.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text("$n", style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun TalkTimeCard(stats: AgentStats, modifier: Modifier = Modifier) {
    val now = "%.1f".format(Locale.US, stats.current.talkHours())
    val before = "%.1f".format(Locale.US, stats.previous.talkHours())
    SectionCard(modifier.testTag("dashboard_talk_time")) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .semantics(mergeDescendants = true) { contentDescription = "Talk time $now hours, compared with $before hours before" },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Talk time", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text("$now h", style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono), fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text("was $before h", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun TeamTable(
    team: List<AgentStats>,
    me: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    SectionCard(modifier.testTag("dashboard_team_table")) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text("Agent", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(2.6f))
            listOf("Out", "Conv", "Intr", "Leads", "Deals").forEach {
                Text(it, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            }
        }
        team.forEach { a ->
            val name = agentDisplayName(a.agent) + if (a.agent == me && me.isNotBlank()) " (you)" else ""
            val c = a.current
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClickLabel = "Open $name") { onSelect(a.agent) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = "$name: ${c.callsMade} outgoing calls, ${c.conversations} conversations, " +
                            "${c.outcomes[Outcome.INTERESTED] ?: 0} interested, ${c.leads} leads, ${c.deals} deals"
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(2.6f))
                listOf(c.callsMade, c.conversations, c.outcomes[Outcome.INTERESTED] ?: 0, c.leads, c.deals).forEach {
                    Text("$it", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono), modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val dimens = LocalDimens.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
    ) {
        Column(Modifier.padding(dimens.cardPad), verticalArrangement = Arrangement.spacedBy(dimens.cardGap)) { content() }
    }
}
