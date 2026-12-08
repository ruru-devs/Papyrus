package com.papyrus.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.papyrus.app.AppContainer
import com.papyrus.app.model.BookshelfStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun StatisticsScreen(container: AppContainer) {
    val sessions by container.db.sessionDao().observeAll().collectAsState(initial = emptyList())
    val docs by container.db.documentDao().observeAll().collectAsState(initial = emptyList())

    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }

    val stats = remember(sessions, docs) {
        val byDay = sessions.groupBy {
            Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate()
        }
        val todayMinutes = (byDay[today]?.sumOf { it.activeMillis } ?: 0L) / 60_000L
        val weekStart = today.minusDays(6)
        val weekMinutes = sessions.filter {
            val d = Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate()
            !d.isBefore(weekStart)
        }.sumOf { it.activeMillis } / 60_000L

        var streak = 0
        var cursor = today
        while (byDay.containsKey(cursor)) {
            streak += 1
            cursor = cursor.minusDays(1)
        }

        val totalHours = (sessions.sumOf { it.activeMillis } / 3_600_000.0).coerceAtLeast(0.001)
        val totalPages = sessions.sumOf { it.pagesRead }
        val totalWords = sessions.sumOf { it.wordsRead }
        val avgPagesPerSession = if (sessions.isEmpty()) 0.0 else totalPages.toDouble() / sessions.size
        val wpm = if (sessions.sumOf { it.activeMillis } == 0L) 0 else (totalWords / (sessions.sumOf { it.activeMillis } / 60_000.0).coerceAtLeast(1.0)).toInt()
        val completedCount = docs.count { it.bookshelfStatus == BookshelfStatus.COMPLETED.name }

        val last28Days = (27 downTo 0).map { offset ->
            val d = today.minusDays(offset.toLong())
            val mins = (byDay[d]?.sumOf { it.activeMillis } ?: 0L) / 60_000L
            d to mins
        }

        StatsSummary(todayMinutes, weekMinutes, streak, completedCount, wpm, avgPagesPerSession, last28Days)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("Reading Statistics", style = MaterialTheme.typography.headlineSmall) }
        item {
            Text("Active reading time only (idle periods over 60s are excluded).", style = MaterialTheme.typography.bodySmall)
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Today", "${stats.todayMinutes} min", Modifier.weight(1f))
                StatCard("7 Days", "${stats.weekMinutes} min", Modifier.weight(1f))
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Streak", "${stats.streak} d", Modifier.weight(1f))
                StatCard("Completed", "${stats.completedBooks}", Modifier.weight(1f))
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Speed", "${stats.wpm} wpm", Modifier.weight(1f))
                StatCard("Pages/Session", "${"%.1f".format(stats.avgPagesPerSession)}", Modifier.weight(1f))
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Last 28 Days Calendar", style = MaterialTheme.typography.titleSmall)
                    val weeks = stats.last28Days.chunked(7)
                    weeks.forEach { week ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            week.forEach { (date, mins) ->
                                val bg = when {
                                    mins >= 45 -> Color(0xFF8C4A19)
                                    mins >= 15 -> Color(0xFFC26D27)
                                    mins > 0 -> Color(0xFFE8A468)
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(bg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("${date.dayOfMonth}", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Text("Recent Sessions (${sessions.size})", style = MaterialTheme.typography.titleSmall) }
        items(sessions.take(20), key = { it.id }) { s ->
            val docTitle = docs.firstOrNull { it.id == s.docId }?.title ?: "Document"
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(docTitle, fontWeight = FontWeight.Medium)
                        Text("${s.activeMillis / 60_000L} min · ${s.pagesRead} steps", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        Instant.ofEpochMilli(s.startedAt).atZone(zone).toLocalDate().toString(),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
    }
}

private data class StatsSummary(
    val todayMinutes: Long,
    val weekMinutes: Long,
    val streak: Int,
    val completedBooks: Int,
    val wpm: Int,
    val avgPagesPerSession: Double,
    val last28Days: List<Pair<LocalDate, Long>>
)
