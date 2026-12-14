package com.example.marketboard.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Text sizes and spacing for the dashboard. [Compact] targets small displays like the Echo Show 5 (960x480). */
data class Dimens(
    val screenPaddingH: Dp,
    val screenPaddingV: Dp,
    val sectionGap: Dp,
    val cardPadding: Dp,
    val cardCorner: Dp,
    val title: TextUnit,
    val clock: TextUnit,
    val updated: TextUnit,
    val refresh: TextUnit,
    val chip: TextUnit,
    val chipPaddingH: Dp,
    val chipPaddingV: Dp,
    val indexName: TextUnit,
    val message: TextUnit,
    val price: TextUnit,
    val change: TextUnit,
    val innerGap: Dp,
    val statLabel: TextUnit,
    val statValue: TextUnit,
    val warning: TextUnit,
    val chartLabel: TextUnit,
    val chartRightGutter: Dp,
    val chartBottomGutter: Dp,
    /** Cards whose content area is shorter than this hide the Prev Close / Low / High row. */
    val statsMinCardHeight: Dp,
) {
    companion object {
        val Regular = Dimens(
            screenPaddingH = 28.dp, screenPaddingV = 20.dp, sectionGap = 20.dp,
            cardPadding = 24.dp, cardCorner = 20.dp,
            title = 30.sp, clock = 18.sp, updated = 15.sp, refresh = 16.sp,
            chip = 17.sp, chipPaddingH = 16.dp, chipPaddingV = 8.dp,
            indexName = 20.sp, message = 18.sp, price = 46.sp, change = 22.sp, innerGap = 16.dp,
            statLabel = 14.sp, statValue = 18.sp, warning = 13.sp,
            chartLabel = 13.sp, chartRightGutter = 72.dp, chartBottomGutter = 24.dp,
            statsMinCardHeight = 240.dp,
        )

        val Compact = Dimens(
            screenPaddingH = 12.dp, screenPaddingV = 6.dp, sectionGap = 8.dp,
            cardPadding = 10.dp, cardCorner = 12.dp,
            title = 18.sp, clock = 12.sp, updated = 11.sp, refresh = 12.sp,
            chip = 12.sp, chipPaddingH = 10.dp, chipPaddingV = 4.dp,
            indexName = 13.sp, message = 12.sp, price = 26.sp, change = 13.sp, innerGap = 6.dp,
            statLabel = 10.sp, statValue = 12.sp, warning = 10.sp,
            chartLabel = 9.sp, chartRightGutter = 50.dp, chartBottomGutter = 16.dp,
            statsMinCardHeight = 170.dp,
        )
    }
}

val LocalDimens = staticCompositionLocalOf { Dimens.Regular }
