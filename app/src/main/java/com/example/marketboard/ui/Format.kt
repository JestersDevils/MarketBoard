package com.example.marketboard.ui

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

private val symbols = DecimalFormatSymbols(Locale.US)
private val twoDp = DecimalFormat("#,##0.00", symbols)
private val zeroDp = DecimalFormat("#,##0", symbols)

fun formatPrice(v: Double): String = twoDp.format(v)

fun formatAxis(v: Double): String = if (abs(v) >= 1000) zeroDp.format(v) else twoDp.format(v)

fun formatSigned(v: Double): String = (if (v >= 0) "+" else "−") + twoDp.format(abs(v))
