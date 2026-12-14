package com.example.marketboard.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Pulls today's 1-minute intraday series from Yahoo Finance's public chart endpoint.
 * No API key needed. This endpoint is unofficial: fine for a personal display,
 * but it can change or rate-limit without notice.
 */
class YahooFinanceSource : QuoteSource {

    override suspend fun fetch(index: MarketIndex): IndexQuote =
        parse(index, get(index.symbol, "interval=1m&range=1d"))

    override suspend fun fetchSeries(symbol: String, fromEpochSeconds: Long): PriceSeries {
        val to = System.currentTimeMillis() / 1000 + 60
        val result = chartResult(get(symbol, "interval=1m&period1=$fromEpochSeconds&period2=$to"))
        val meta = result.getJSONObject("meta")
        val points = points(result)
        val price = meta.optDouble("regularMarketPrice").takeUnless { it.isNaN() }
            ?: points.lastOrNull()?.price ?: throw IOException("No price")
        val prevClose = meta.optDouble("chartPreviousClose").takeUnless { it.isNaN() }
            ?: meta.optDouble("previousClose").takeUnless { it.isNaN() }
            ?: price
        return PriceSeries(price, prevClose, points)
    }

    private suspend fun get(rawSymbol: String, query: String): String = withContext(Dispatchers.IO) {
        val symbol = URLEncoder.encode(rawSymbol, "UTF-8")
        val url = URL("https://query1.finance.yahoo.com/v8/finance/chart/$symbol?$query")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) MarketBoard/1.0")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun chartResult(body: String): JSONObject {
        val chart = JSONObject(body).getJSONObject("chart")
        return chart.optJSONArray("result")?.optJSONObject(0)
            ?: throw IOException(chart.optJSONObject("error")?.optString("description") ?: "No data")
    }

    private fun points(result: JSONObject): List<PricePoint> {
        val timestamps = result.optJSONArray("timestamp")
        val closes = result.optJSONObject("indicators")
            ?.optJSONArray("quote")?.optJSONObject(0)?.optJSONArray("close")

        val points = ArrayList<PricePoint>()
        if (timestamps != null && closes != null) {
            for (i in 0 until minOf(timestamps.length(), closes.length())) {
                if (closes.isNull(i)) continue
                val p = closes.getDouble(i)
                if (!p.isNaN()) points += PricePoint(timestamps.getLong(i), p)
            }
        }
        return points
    }

    private fun parse(index: MarketIndex, body: String): IndexQuote {
        val result = chartResult(body)
        val meta = result.getJSONObject("meta")
        val points = points(result)

        val price = meta.optDouble("regularMarketPrice").takeUnless { it.isNaN() }
            ?: points.lastOrNull()?.price ?: throw IOException("No price")
        val prevClose = meta.optDouble("chartPreviousClose").takeUnless { it.isNaN() }
            ?: meta.optDouble("previousClose").takeUnless { it.isNaN() }
            ?: price

        val regular = meta.optJSONObject("currentTradingPeriod")?.optJSONObject("regular")
        val first = points.firstOrNull()?.epochSeconds ?: (System.currentTimeMillis() / 1000)
        // Near-24h instruments (e.g. DXY) can print outside the reported regular period,
        // so widen the bounds to cover every point instead of squashing them at the chart edge.
        val sessionStart = minOf(regular?.optLong("start")?.takeIf { it > 0 } ?: first, first)
        val last = points.lastOrNull()?.epochSeconds ?: sessionStart
        val sessionEnd = maxOf(
            regular?.optLong("end")?.takeIf { it > sessionStart } ?: (sessionStart + 390 * 60),
            last,
        )

        val high = meta.optDouble("regularMarketDayHigh").takeUnless { it.isNaN() }
            ?: points.maxOfOrNull { it.price } ?: price
        val low = meta.optDouble("regularMarketDayLow").takeUnless { it.isNaN() }
            ?: points.minOfOrNull { it.price } ?: price
        val marketTime = meta.optLong("regularMarketTime").takeIf { it > 0 }
            ?: points.lastOrNull()?.epochSeconds ?: 0L

        return IndexQuote(index, price, prevClose, high, low, points, sessionStart, sessionEnd, marketTime)
    }
}
