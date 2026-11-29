package com.hyeandev.ironroutine.model

data class Settings(
    val restSuccessSec: Int = 90,
    val restFailSec: Int = 180,
    val bodyWeightKg: Double = 100.0,
    val heightCm: Int = 178,
    val birthYear: Int = 1992,
    val hrAddress: String? = null,
    val hrName: String? = null,
)

data class ExerciseLog(
    val id: ExerciseId,
    val weightKg: Int,
    val targetReps: Int,
    val reps: List<Int?>,
    val outcome: Outcome? = null,
)

data class HrSample(val t: Long, val bpm: Int)

data class SessionLog(
    val startMs: Long,
    val endMs: Long,
    val day: String,
    val exercises: List<ExerciseLog>,
    val avgHr: Int?,
    val maxHr: Int?,
    val activeKcal: Double?,
    val hcSynced: Boolean,
)

/** 진행 중인 운동 (앱이 꺼져도 이어서 할 수 있게 저장) */
data class Draft(
    val startMs: Long,
    val day: String,
    val exercises: List<ExerciseLog>,
)

data class AppState(
    val settings: Settings,
    val states: Map<ExerciseId, ExerciseState>,
    val nextDay: String,
    val history: List<SessionLog>,
    val draft: Draft?,
) {
    fun stateOf(id: ExerciseId): ExerciseState = states[id] ?: ExerciseState.initial(Program.spec(id))

    companion object {
        fun initial() = AppState(
            settings = Settings(),
            states = Program.specs.mapValues { ExerciseState.initial(it.value) },
            nextDay = "A",
            history = emptyList(),
            draft = null,
        )
    }
}
