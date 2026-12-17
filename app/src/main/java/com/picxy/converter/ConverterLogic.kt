package com.picxy.converter

/**
 * Pure conversion-window & progress math — no Android dependencies (unit-testable on JVM).
 */
object ConverterLogic {

    /** "12.5" → 12500 ms; invalid input → null */
    fun parseSecondsToMs(raw: String): Long? =
        raw.trim().toDoubleOrNull()?.let { (it * 1000.0).toLong() }

    /**
     * Clamp a trim window into [0, duration]. An end <= start (or missing)
     * falls back to the full duration — never produces an inverted window.
     */
    fun clampWindow(startMs: Long, endMs: Long, durationMs: Long): Pair<Long, Long> {
        val s = startMs.coerceIn(0L, durationMs)
        val e = if (endMs <= s) durationMs else endMs.coerceAtMost(durationMs)
        return s to e
    }

    /** Progress percent for a sample timestamp inside [startMs, endMs], always 0..100. */
    fun progressPercent(sampleTimeUs: Long, startMs: Long, endMs: Long): Int {
        val spanUs = (endMs - startMs).coerceAtLeast(1L) * 1000L
        val elapsedUs = sampleTimeUs - startMs * 1000L
        return ((elapsedUs * 100L) / spanUs).toInt().coerceIn(0, 100)
    }

    /** Progress percent across a whole media duration (sampleTime in µs). */
    fun progressPercentOfDuration(sampleTimeUs: Long, durationMs: Long): Int {
        if (durationMs <= 0L) return 0
        return ((sampleTimeUs * 100L) / (durationMs * 1000L)).toInt().coerceIn(0, 100)
    }

    /** Stable, collision-free output file name. */
    fun outputFileName(kind: String, timestampMs: Long, ext: String): String =
        "PICXY_${kind}_$timestampMs.$ext"
}

data class QualityPreset(val label: String, val maxWidth: Int, val bitrate: Int) {
    companion object {
        val ALL = listOf(
            QualityPreset("Small · 480p", 854, 800_000),
            QualityPreset("Medium · 720p", 1280, 1_500_000),
            QualityPreset("Large · 1080p", 1920, 3_000_000)
        )
    }
}

object ConverterPresets {
    /** Even, aspect-preserving target size capped at [maxWidth]. */
    fun targetDimensions(srcWidth: Int, srcHeight: Int, maxWidth: Int): Pair<Int, Int> {
        if (srcWidth <= 0 || srcHeight <= 0) return 640 to 360
        val capped = minOf(srcWidth, maxWidth)
        val w = (capped / 2) * 2
        val h = ((srcHeight.toLong() * w) / srcWidth / 2L).toInt().coerceAtLeast(2)
        return w to h
    }

    /** Rough output size for a re-encode: bitrate × duration (video+audio overhead ~10%). */
    fun estimateSizeBytes(bitrate: Int, durationMs: Long): Long =
        ((bitrate.toLong() * durationMs) / 8_000L) + (bitrate.toLong() * durationMs / 80_000L)
}
