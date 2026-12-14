package com.example.marketboard.data

/**
 * An index we track. [symbol] is the data-provider ticker.
 * [isEquity] marks the U.S. stock indices that trade on the regular NYSE session; those are shown
 * in the top row and drive the open/closed status. Others (VIX, DXY) are shown in a second row.
 * [futuresSymbol] is the futures contract used for the overnight implied open; [futuresLabel] is how it's shown.
 * [isEvening] marks the Asian indices that are only fetched and shown from 6 PM to midnight ET, when they rotate
 * with the second row.
 */
data class MarketIndex(
    val symbol: String,
    val displayName: String,
    val isEquity: Boolean = true,
    val futuresSymbol: String? = null,
    val futuresLabel: String? = null,
    val isEvening: Boolean = false,
)

val TRACKED_INDICES = listOf(
    MarketIndex("^DJI", "Dow Jones Industrial Average", futuresSymbol = "YM=F", futuresLabel = "Dow futures"),
    // No futures track the Nasdaq Composite; Nasdaq-100 futures are the standard proxy.
    MarketIndex("^IXIC", "Nasdaq Composite", futuresSymbol = "NQ=F", futuresLabel = "Nasdaq-100 futures"),
    MarketIndex("^GSPC", "S&P 500", futuresSymbol = "ES=F", futuresLabel = "S&P 500 futures"),
    MarketIndex("^VIX", "CBOE Volatility Index (VIX)", isEquity = false),
    MarketIndex("DX-Y.NYB", "U.S. Dollar Index (DXY)", isEquity = false),
    MarketIndex("^TNX", "U.S. 10-Year Treasury Yield (%)", isEquity = false),
    // Asian sessions open during the U.S. evening; shown 6 PM to midnight ET only.
    MarketIndex("^N225", "Nikkei 225", isEquity = false, isEvening = true),
    MarketIndex("^HSI", "Hang Seng", isEquity = false, isEvening = true),
    MarketIndex("^NSEI", "Nifty 50", isEquity = false, isEvening = true),
)

/** One intraday price sample. [epochSeconds] is UTC. */
data class PricePoint(val epochSeconds: Long, val price: Double)

data class IndexQuote(
    val index: MarketIndex,
    val price: Double,
    val previousClose: Double,
    val dayHigh: Double,
    val dayLow: Double,
    val points: List<PricePoint>,
    /** Regular session bounds (epoch seconds) for the trading day being shown. */
    val sessionStart: Long,
    val sessionEnd: Long,
    /** Time of the last trade/print reported by the provider (epoch seconds). */
    val marketTime: Long,
    /** Set when [price] is a futures-implied open rather than the index itself; names the futures used. */
    val impliedFrom: String? = null,
) {
    val change: Double get() = price - previousClose
    val changePercent: Double get() = if (previousClose != 0.0) change / previousClose * 100.0 else 0.0
}

/** A raw price series for any symbol (used for futures). */
data class PriceSeries(val price: Double, val previousClose: Double, val points: List<PricePoint>)

/** Anything that can supply a quote. Swap in a licensed feed by implementing this. */
interface QuoteSource {
    suspend fun fetch(index: MarketIndex): IndexQuote

    /** 1-minute series for [symbol] from [fromEpochSeconds] until now. */
    suspend fun fetchSeries(symbol: String, fromEpochSeconds: Long): PriceSeries
}

/**
 * Futures-implied open: the index's last close moved by the same % the futures have moved since that close.
 * The reference is the futures price at the cash close (not the futures settlement), so the day session's
 * move isn't double counted. The chart shows the implied level from the cash close to the next open.
 */
fun impliedOpenQuote(cash: IndexQuote, futures: PriceSeries, label: String): IndexQuote {
    val closeTime = cash.marketTime
    val indexClose = cash.price
    val futuresAtClose = futures.points.lastOrNull { it.epochSeconds <= closeTime }?.price
        ?: futures.previousClose
    val ratio = indexClose / futuresAtClose

    val points = futures.points
        .filter { it.epochSeconds >= closeTime }
        .map { PricePoint(it.epochSeconds, it.price * ratio) }
    val implied = futures.price * ratio
    val prices = points.map { it.price } + implied
    val lastTime = points.lastOrNull()?.epochSeconds ?: closeTime

    return IndexQuote(
        index = cash.index,
        price = implied,
        previousClose = indexClose,
        dayHigh = prices.max(),
        dayLow = prices.min(),
        points = points,
        sessionStart = closeTime,
        sessionEnd = maxOf(MarketHours.nextOpenAfter(closeTime), lastTime),
        marketTime = cash.marketTime,
        impliedFrom = label,
    )
}
