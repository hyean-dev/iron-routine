package com.hyeandev.pulsewave.model

data class Settings(
    val birthYear: Int = 1992,
    /** null이면 나이로 추정 */
    val hrMaxManual: Int? = null,
    val weeklyGoalMin: Int = 150,
    val sound: Boolean = true,
    val warmup: Boolean = true,
    val hrAddress: String? = null,
    val hrName: String? = null,
) {
    fun age(year: Int): Int = year - birthYear
    fun hrMax(year: Int): Int = hrMaxManual ?: HeartRate.estimatedMax(age(year))
}

data class HrSample(val t: Long, val bpm: Int)

data class SessionLog(
    val startMs: Long,
    val endMs: Long,
    val level: Int,
    val weightKg: Int,
    val workSec: Int,
    val restSec: Int,
    val moves: List<Move>,
    /** 구간별 횟수 (null = 기록 안 함) */
    val reps: List<Int?>,
    val completed: Boolean,
    val rpe: Int,
    val outcome: Outcome?,
    val avgHr: Int?,
    val maxHr: Int?,
    /** 심박 목표 구간(최대심박 60~80%)에 있던 비율 % */
    val targetZonePct: Int?,
    val hcSynced: Boolean,
) {
    val minutes: Int get() = ((endMs - startMs) / 60000).toInt()
    fun repsOf(m: Move): Int = moves.indices.filter { moves[it] == m }.sumOf { reps.getOrNull(it) ?: 0 }
}

/** 진행 중 세션. 시간은 벽시계 기준이라 앱이 꺼졌다 켜져도 이어짐 */
data class Draft(
    val startMs: Long,
    val level: Int,
    val weightKg: Int,
    val warmup: Boolean,
    val reps: List<Int?>,
    val pausedMs: Long = 0,
    val pauseStartMs: Long? = null,
    val skippedMs: Long = 0,
    /** 타이머가 끝났거나 '끝내기'를 눌러 기록 정리 단계로 넘어간 시각 */
    val finishedMs: Long? = null,
) {
    fun elapsedMs(now: Long): Long {
        val end = finishedMs ?: now
        val paused = pausedMs + (pauseStartMs?.let { end - it } ?: 0)
        return (end - startMs - paused + skippedMs).coerceAtLeast(0)
    }
}

data class AppState(
    val settings: Settings,
    val progress: Progress,
    val history: List<SessionLog>,
    val draft: Draft?,
) {
    companion object {
        fun initial() = AppState(Settings(), Progress(), emptyList(), null)
    }
}
