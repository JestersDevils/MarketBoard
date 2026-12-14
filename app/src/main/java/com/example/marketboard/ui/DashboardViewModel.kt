package com.example.marketboard.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.marketboard.data.IndexQuote
import com.example.marketboard.data.MarketHours
import com.example.marketboard.data.MarketIndex
import com.example.marketboard.data.MarketStatus
import com.example.marketboard.data.QuoteSource
import com.example.marketboard.data.TRACKED_INDICES
import com.example.marketboard.data.YahooFinanceSource
import com.example.marketboard.data.impliedOpenQuote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class IndexState(
    val index: MarketIndex,
    val quote: IndexQuote? = null,
    val error: String? = null,
)

data class DashboardState(
    val indices: List<IndexState> = TRACKED_INDICES.map { IndexState(it) },
    val status: MarketStatus = MarketHours.status(),
    val lastRefreshMillis: Long? = null,
    val refreshing: Boolean = false,
)

class DashboardViewModel(
    private val source: QuoteSource = YahooFinanceSource(),
) : ViewModel() {

    private val _state = MutableStateFlow(DashboardState())
    val state: StateFlow<DashboardState> = _state.asStateFlow()
    private val refreshLock = Mutex()

    /** Runs while the screen is visible (MainActivity ties it to the STARTED lifecycle state). */
    suspend fun pollWhileVisible() {
        while (true) {
            refresh()
            delay(MarketHours.nextRefreshDelayMillis())
        }
    }

    fun refreshNow() {
        viewModelScope.launch { refresh() }
    }

    private suspend fun refresh() = refreshLock.withLock {
        _state.update { it.copy(refreshing = true) }
        val implied = MarketHours.showImpliedOpen()
        val evening = MarketHours.showEveningIndices()
        // Asian indices are only on screen 6 PM to midnight ET, so don't poll them otherwise.
        val toFetch = TRACKED_INDICES.filter { evening || !it.isEvening }
        val results = coroutineScope {
            toFetch.map { idx ->
                async {
                    try {
                        idx to Result.success(fetchQuote(idx, implied))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        idx to Result.failure<IndexQuote>(e)
                    }
                }
            }.awaitAll()
        }
        _state.update { current ->
            val updated = current.indices.map { previous ->
                val result = results.firstOrNull { it.first == previous.index }?.second
                    ?: return@map previous // not fetched this round
                result.fold(
                    onSuccess = { IndexState(previous.index, it, null) },
                    // Keep showing the last good quote and flag the failure.
                    onFailure = { IndexState(previous.index, previous.quote, it.message ?: "Update failed") },
                )
            }
            current.copy(
                indices = updated,
                status = effectiveStatus(updated),
                lastRefreshMillis = System.currentTimeMillis(),
                refreshing = false,
            )
        }
    }

    /**
     * The cash index, or (overnight, for indices with futures) the futures-implied open.
     * A futures failure is reported like any other fetch failure (the card keeps its last good quote).
     */
    private suspend fun fetchQuote(idx: MarketIndex, implied: Boolean): IndexQuote {
        val cash = source.fetch(idx)
        val futures = idx.futuresSymbol ?: return cash
        if (!implied) return cash
        // Start an hour before the cash close so the futures price at the close is in the series.
        val series = source.fetchSeries(futures, cash.marketTime - 3600)
        return impliedOpenQuote(cash, series, idx.futuresLabel ?: futures)
    }

    /**
     * Clock says "open" but nothing has printed for 20+ minutes -> holiday or early close.
     */
    private fun effectiveStatus(indices: List<IndexState>): MarketStatus {
        val clockStatus = MarketHours.status()
        if (clockStatus != MarketStatus.OPEN) return clockStatus
        // Only the stock indices: VIX/DXY keep printing outside the NYSE session.
        val latest = indices.filter { it.index.isEquity }
            .mapNotNull { it.quote?.marketTime }.maxOrNull() ?: return clockStatus
        val ageSeconds = System.currentTimeMillis() / 1000 - latest
        return if (ageSeconds > 20 * 60) MarketStatus.CLOSED else clockStatus
    }
}
