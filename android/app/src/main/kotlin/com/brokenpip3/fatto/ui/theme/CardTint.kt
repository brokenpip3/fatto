package com.brokenpip3.fatto.ui.theme

internal object CardTint {
    const val MIN_PERCENT = 0
    const val DEFAULT_PERCENT = 4
    const val MAX_PERCENT = 12

    fun normalize(percent: Int): Int = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
}
