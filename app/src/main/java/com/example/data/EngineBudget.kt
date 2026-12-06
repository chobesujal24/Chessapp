package com.example.data

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/**
 * One place that decides how much of the phone a local engine may occupy.
 *
 * The old defaults asked every device for four threads and a 256 MB transposition
 * table. On a 3-4 GB phone that starves the WebView and the UI (and is a common
 * cause of Android killing the renderer mid-game), while on an 8-12 GB flagship it
 * leaves most of the machine idle. Everything here is derived from what the device
 * actually reports, so the same build lands on a sensible budget everywhere.
 */
data class EngineBudget(
    val stockfishThreads: Int,
    val stockfishHashMb: Int,
    val stockfishMoveTimeMs: Int,
    val liteThreads: Int,
    val liteHashMb: Int,
    val liteMoveTimeMs: Int,
    val kotlinThreads: Int,
    val kotlinHashMb: Int,
    val kotlinMoveTimeMs: Int
) {
    /**
     * Applies this budget to profiles that have never been tuned.
     *
     * Each profile is compared against its own historical fixed default
     * (4 threads / 256 MB for Full and External WS, 2 / 64 for Lite and variant
     * search, 1 / 32 for Kotlin fallback), so lowering Stockfish Full manually
     * to e.g. 2 / 64 is preserved unless [force] is true.
     */
    fun rebase(profiles: List<com.example.chess.EngineProfile>, force: Boolean = false): List<com.example.chess.EngineProfile> =
        profiles.map { profile ->
            when {
                profile.kind == com.example.chess.EngineKind.NATIVE_STOCKFISH_UCI && profile.id == "stockfish_arm64" ->
                    if (force || (profile.threads == 4 && profile.hashMb == 256)) {
                        profile.copy(threads = stockfishThreads, hashMb = stockfishHashMb, moveTimeMs = stockfishMoveTimeMs)
                    } else profile
                profile.kind == com.example.chess.EngineKind.NATIVE_STOCKFISH_UCI ->
                    if (force || (profile.threads == 2 && profile.hashMb == 64)) {
                        profile.copy(threads = liteThreads, hashMb = liteHashMb, moveTimeMs = liteMoveTimeMs)
                    } else profile
                profile.kind == com.example.chess.EngineKind.EXTERNAL_WS ->
                    if (force || (profile.threads == 4 && profile.hashMb == 256)) {
                        profile.copy(threads = stockfishThreads, hashMb = stockfishHashMb)
                    } else profile
                profile.kind == com.example.chess.EngineKind.FAIRY_VARIANT ->
                    if (force || (profile.threads == 2 && profile.hashMb == 64)) {
                        profile.copy(threads = kotlinThreads, hashMb = kotlinHashMb, moveTimeMs = kotlinMoveTimeMs)
                    } else profile
                profile.kind == com.example.chess.EngineKind.WASM_FALLBACK ->
                    if (force || (profile.threads == 1 && profile.hashMb == 32)) {
                        profile.copy(threads = 1, hashMb = liteHashMb)
                    } else profile
                else -> profile
            }
        }

    companion object {
        const val MIN_THREADS = 1
        const val MAX_THREADS = 8

        /** Android's own low-RAM flag: the app must stay small. */
        private const val TIER_LOW_RAM = 0
        /** Roughly 3-4 GB devices (and any device reporting a 192-256 MB heap class). */
        private const val TIER_MID = 1
        /** 6 GB and up. */
        private const val TIER_HIGH = 2

        /**
         * Pure computation so it is unit-testable without an Android device.
         *
         * @param totalRamMb total physical memory, or 0 when unknown
         * @param memoryClassMb the per-app heap class reported by ActivityManager
         * @param lowRamDevice ActivityManager.isLowRamDevice()
         * @param cpuCount available processors
         */
        fun compute(
            totalRamMb: Long,
            memoryClassMb: Int,
            lowRamDevice: Boolean,
            cpuCount: Int
        ): EngineBudget {
            val cores = cpuCount.coerceIn(1, 16)
            // Prefer total RAM; when /proc/meminfo is unreadable fall back to the
            // per-app heap class, which still tracks the device size tier.
            val tier = when {
                lowRamDevice || totalRamMb in 1..2_799 -> TIER_LOW_RAM
                totalRamMb in 2_800..6_500 -> TIER_MID
                totalRamMb > 6_500 -> TIER_HIGH
                memoryClassMb < 192 -> TIER_LOW_RAM
                memoryClassMb < 256 -> TIER_MID
                else -> TIER_HIGH
            }
            // Keep one core for the UI/WebView and one for the search thread itself.
            val searchThreads = when (tier) {
                TIER_LOW_RAM -> 1
                TIER_MID -> {
                    val coresForSearch = cores - 1
                    if (coresForSearch >= 2) 2 else 1
                }
                else -> (cores - 1).coerceIn(MIN_THREADS, MAX_THREADS)
            }.coerceIn(MIN_THREADS, MAX_THREADS)
            val hash = when (tier) {
                TIER_LOW_RAM -> 32
                TIER_MID -> 64
                else -> if (totalRamMb >= 11_000) 256 else 128
            }
            val budget = when (tier) {
                TIER_LOW_RAM -> 1200
                TIER_MID -> 1800
                else -> 2200
            }
            return EngineBudget(
                stockfishThreads = searchThreads,
                stockfishHashMb = hash,
                stockfishMoveTimeMs = budget,
                liteThreads = 1,
                liteHashMb = 32,
                liteMoveTimeMs = budget,
                // The Kotlin searches run on Dispatchers.Default; never ask them for
                // more threads than the device has cores minus one.
                kotlinThreads = (cores - 1).coerceIn(1, 4),
                kotlinHashMb = hash.coerceAtMost(128),
                kotlinMoveTimeMs = (budget * 3 / 4).coerceIn(300, 1600)
            )
        }

        /** Reads the real device limits; safe on every API level this app supports. */
        fun detect(context: Context): EngineBudget {
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memoryClass = activityManager?.memoryClass ?: 192
            val lowRam = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                activityManager?.isLowRamDevice ?: false
            } else false
            val totalRamMb = totalRamMb()
            return compute(
                totalRamMb = totalRamMb,
                memoryClassMb = memoryClass,
                lowRamDevice = lowRam,
                cpuCount = Runtime.getRuntime().availableProcessors()
            )
        }

        fun totalRamMb(): Long = try {
            val text = java.io.File("/proc/meminfo").readText()
            val kb = Regex("MemTotal:\\s*(\\d+)\\s*kB").find(text)?.groupValues?.get(1)?.toLongOrNull()
            if (kb != null) kb / 1024 else 0L
        } catch (_: Exception) {
            0L
        }
    }
}
