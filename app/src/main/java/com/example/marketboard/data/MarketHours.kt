package com.example.marketboard.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class MarketStatus(val label: String) {
    PRE_MARKET("Pre-Market"),
    OPEN("Market Open"),
    AFTER_HOURS("After Hours"),
    CLOSED("Market Closed"),
}

/** NYSE/Nasdaq regular hours in New York time. Holidays are caught by the stale-data check in the ViewModel. */
object MarketHours {
    val NY: ZoneId = ZoneId.of("America/New_York")
    private val PRE_OPEN: LocalTime = LocalTime.of(4, 0)
    private val OPEN: LocalTime = LocalTime.of(9, 30)
    private val CLOSE: LocalTime = LocalTime.of(16, 0)
    private val POST_CLOSE: LocalTime = LocalTime.of(20, 0)
    private val IMPLIED_START: LocalTime = LocalTime.of(18, 0)
    private val IMPLIED_END: LocalTime = LocalTime.of(9, 15)
    private val EVENING_START: LocalTime = LocalTime.of(18, 0)

    private const val REFRESH_MS = 15_000L

    fun now(): ZonedDateTime = ZonedDateTime.now(NY)

    private fun isWeekday(t: ZonedDateTime) =
        t.dayOfWeek != DayOfWeek.SATURDAY && t.dayOfWeek != DayOfWeek.SUNDAY

    fun status(t: ZonedDateTime = now()): MarketStatus {
        if (!isWeekday(t)) return MarketStatus.CLOSED
        val time = t.toLocalTime()
        return when {
            time < PRE_OPEN -> MarketStatus.CLOSED
            time < OPEN -> MarketStatus.PRE_MARKET
            time < CLOSE -> MarketStatus.OPEN
            time < POST_CLOSE -> MarketStatus.AFTER_HOURS
            else -> MarketStatus.CLOSED
        }
    }

    /** 6:00 PM to 9:15 AM ET: the stock indices show the futures-implied open instead of the cash index. */
    fun showImpliedOpen(t: ZonedDateTime = now()): Boolean {
        val time = t.toLocalTime()
        return time >= IMPLIED_START || time < IMPLIED_END
    }

    /** 6:00 PM to midnight ET: the Asian indices (Nikkei, Hang Seng, Nifty) rotate with VIX / DXY / 10Y. */
    fun showEveningIndices(t: ZonedDateTime = now()): Boolean = t.toLocalTime() >= EVENING_START

    /** Epoch seconds of the first weekday 9:30 ET open after [epochSeconds]. */
    fun nextOpenAfter(epochSeconds: Long): Long {
        val t = Instant.ofEpochSecond(epochSeconds).atZone(NY)
        var open = t.with(OPEN)
        if (!open.isAfter(t)) open = open.plusDays(1)
        while (!isWeekday(open)) open = open.plusDays(1)
        return open.toEpochSecond()
    }

    /** Poll every 15 s around the clock, regardless of market status. */
    @Suppress("UNUSED_PARAMETER")
    fun nextRefreshDelayMillis(t: ZonedDateTime = now()): Long = REFRESH_MS
}
