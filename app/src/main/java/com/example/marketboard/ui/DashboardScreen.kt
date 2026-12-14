package com.example.marketboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.marketboard.data.MarketHours
import com.example.marketboard.data.MarketStatus
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val clockFormat = DateTimeFormatter.ofPattern("EEEE, MMM d  ·  h:mm:ss a 'ET'")
private val updatedFormat = DateTimeFormatter.ofPattern("h:mm:ss a")

/** How long each group stays in the bottom row while it rotates (6 PM to midnight ET). */
private const val ROTATE_MS = 10_000L

@Composable
fun DashboardScreen(state: DashboardState, onRefresh: () -> Unit) {
    // Small displays (e.g. Echo Show 5, 960x480) get the compact text/spacing set.
    val config = LocalConfiguration.current
    val compact = minOf(config.screenWidthDp, config.screenHeightDp) < 600
    val d = if (compact) Dimens.Compact else Dimens.Regular

    CompositionLocalProvider(LocalDimens provides d) {
        Surface(Modifier.fillMaxSize(), color = Palette.Background) {
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = d.screenPaddingH, vertical = d.screenPaddingV),
            ) {
                Header(state, onRefresh)
                Spacer(Modifier.height(d.sectionGap))
                val equities = state.indices.filter { it.index.isEquity }
                val others = rememberBottomRow(state.indices)
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val landscape = maxWidth > maxHeight
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(d.sectionGap)) {
                        if (landscape) {
                            // Landscape: stock indices across the top row
                            CardRow(equities, Modifier.weight(1f))
                        } else {
                            // Portrait: stock indices stacked
                            equities.forEach { IndexCard(it, Modifier.weight(1f).fillMaxWidth()) }
                        }
                        // VIX / DXY / 10Y share the bottom row (rotating with the Asian indices in the evening)
                        if (others.isNotEmpty()) CardRow(others, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CardRow(items: List<IndexState>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LocalDimens.current.sectionGap)) {
        items.forEach { IndexCard(it, Modifier.weight(1f).fillMaxHeight()) }
    }
}

/**
 * VIX / DXY / 10Y, except from 6 PM to midnight ET, when that group alternates every [ROTATE_MS]
 * with Nikkei 225 / Hang Seng / Nifty 50.
 */
@Composable
private fun rememberBottomRow(indices: List<IndexState>): List<IndexState> {
    val others = indices.filter { !it.index.isEquity && !it.index.isEvening }
    val evening = indices.filter { it.index.isEvening }
    var tick by remember { mutableStateOf(0L) }
    var eveningWindow by remember { mutableStateOf(MarketHours.showEveningIndices()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(ROTATE_MS)
            eveningWindow = MarketHours.showEveningIndices()
            tick = if (eveningWindow) tick + 1 else 0
        }
    }
    return if (eveningWindow && evening.isNotEmpty() && tick % 2 == 1L) evening else others
}

@Composable
private fun rememberNyClock(): ZonedDateTime {
    var now by remember { mutableStateOf(MarketHours.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            now = MarketHours.now()
        }
    }
    return now
}

@Composable
private fun Header(state: DashboardState, onRefresh: () -> Unit) {
    val d = LocalDimens.current
    val now = rememberNyClock()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("U.S. Markets", color = Palette.TextPrimary, fontSize = d.title, fontWeight = FontWeight.Bold)
            Text(now.format(clockFormat), color = Palette.TextSecondary, fontSize = d.clock)
        }
        StatusChip(state.status)
        Spacer(Modifier.width(d.sectionGap))
        Column(horizontalAlignment = Alignment.End) {
            val updated = state.lastRefreshMillis?.let {
                Instant.ofEpochMilli(it).atZone(MarketHours.NY).format(updatedFormat)
            }
            Text(
                text = when {
                    state.refreshing && updated == null -> "Loading…"
                    updated != null -> "Updated $updated"
                    else -> ""
                },
                color = Palette.TextSecondary,
                fontSize = d.updated,
            )
            TextButton(onClick = onRefresh) {
                Text("Refresh", color = Palette.TextPrimary, fontSize = d.refresh)
            }
        }
    }
}

@Composable
private fun StatusChip(status: MarketStatus) {
    val d = LocalDimens.current
    val color = when (status) {
        MarketStatus.OPEN -> Palette.Up
        MarketStatus.PRE_MARKET, MarketStatus.AFTER_HOURS -> Palette.Amber
        MarketStatus.CLOSED -> Palette.Neutral
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = d.chipPaddingH, vertical = d.chipPaddingV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(status.label, color = color, fontSize = d.chip, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun IndexCard(item: IndexState, modifier: Modifier = Modifier) {
    val d = LocalDimens.current
    BoxWithConstraints(
        modifier
            .clip(RoundedCornerShape(d.cardCorner))
            .background(Palette.Card)
            .padding(d.cardPadding),
    ) {
        // Short cards (e.g. two rows on an Echo Show 5) drop the stats row to keep room for the chart.
        IndexCardContent(item, showStats = maxHeight >= d.statsMinCardHeight)
    }
}

@Composable
private fun IndexCardContent(item: IndexState, showStats: Boolean) {
    val d = LocalDimens.current
    val quote = item.quote
    Column(Modifier.fillMaxSize()) {
        Text(
            item.index.displayName,
            color = Palette.TextSecondary,
            fontSize = d.indexName,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        if (quote == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    item.error?.let { "Couldn't load: $it" } ?: "Loading…",
                    color = Palette.TextSecondary,
                    fontSize = d.message,
                )
            }
        } else {
            val up = quote.change >= 0
            val accent: Color = if (up) Palette.Up else Palette.Down
            val arrow = if (up) "▲" else "▼"

            if (quote.impliedFrom != null) {
                Text(
                    "Implied open · ${quote.impliedFrom}",
                    color = Palette.Amber,
                    fontSize = d.statLabel,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(d.innerGap / 2))
            Text(formatPrice(quote.price), color = Palette.TextPrimary, fontSize = d.price, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
                "$arrow ${formatSigned(quote.change)}  (${formatSigned(quote.changePercent)}%)",
                color = accent,
                fontSize = d.change,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Spacer(Modifier.height(d.innerGap))
            IntradayChart(
                points = quote.points,
                previousClose = quote.previousClose,
                sessionStart = quote.sessionStart,
                sessionEnd = quote.sessionEnd,
                lineColor = accent,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            if (showStats) {
                Spacer(Modifier.height(d.innerGap))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    val implied = quote.impliedFrom != null
                    Stat(if (implied) "Close" else "Prev Close", formatPrice(quote.previousClose))
                    Stat(if (implied) "O/N Low" else "Day Low", formatPrice(quote.dayLow))
                    Stat(if (implied) "O/N High" else "Day High", formatPrice(quote.dayHigh))
                }
            }
            if (item.error != null) {
                Spacer(Modifier.height(d.innerGap / 2))
                Text(
                    "⚠ Last update failed (${item.error}); showing previous data",
                    color = Palette.Amber,
                    fontSize = d.warning,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    val d = LocalDimens.current
    Column {
        Text(label, color = Palette.TextSecondary, fontSize = d.statLabel, maxLines = 1)
        Text(value, color = Palette.TextPrimary, fontSize = d.statValue, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
