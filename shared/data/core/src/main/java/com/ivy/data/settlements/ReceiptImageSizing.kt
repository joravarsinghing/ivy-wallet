package com.ivy.data.settlements

import kotlin.math.max

/**
 * Power-of-two decode sample that keeps the longest decoded edge at or below roughly
 * twice [target] pixels, so a later scale-down stays cheap without losing detail.
 */
internal fun receiptSampleSize(width: Int, height: Int, target: Int): Int {
    if (width <= 0 || height <= 0 || target <= 0) return 1
    var sample = 1
    while (max(width, height) / sample > target * 2) sample *= 2
    return sample
}

/** Scale factor that fits the longest edge into [maxDimension]; never enlarges. */
internal fun receiptScale(width: Int, height: Int, maxDimension: Int): Float {
    if (width <= 0 || height <= 0 || maxDimension <= 0) return 1f
    val longest = max(width, height)
    return if (longest <= maxDimension) 1f else maxDimension.toFloat() / longest
}
