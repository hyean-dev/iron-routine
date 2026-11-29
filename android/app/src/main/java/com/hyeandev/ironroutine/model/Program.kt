package com.hyeandev.ironroutine.model

import kotlin.math.max

/** 운동 동작. perSide = 좌우 각각 같은 횟수. */
enum class ExerciseId(val label: String, val perSide: Boolean, val cue: String) {
    GOBLET_SQUAT("고블릿 스쿼트", false, "뿔을 잡고 가슴 앞에 붙이기. 팔꿈치가 무릎 안쪽을 스칠 만큼 앉기"),
    PRESS("원암 오버헤드 프레스", true, "랙 자세에서 시작. 엉덩이·복부를 조이고 머리 위로 곧게"),
    SWING("투핸드 스윙", false, "무릎이 아니라 엉덩이를 뒤로 뺐다가 튕기기. 가슴 높이까지만"),
    ROW("원암 벤트오버 로우", true, "등은 평평하게. 팔꿈치를 엉덩이 쪽으로 당기기"),
    DEADLIFT("케틀벨 데드리프트", false, "케틀벨은 발 사이. 엉덩이를 뒤로 빼며 잡고 일어서기"),
}

/**
 * 이중 진행(double progression):
 * 모든 세트를 목표 횟수로 성공 → 다음엔 횟수 +repStep. maxReps를 넘으면 무게 올리고 minReps로 리셋.
 */
data class ExerciseSpec(
    val id: ExerciseId,
    val sets: Int,
    val minReps: Int,
    val maxReps: Int,
    val repStep: Int,
    val defaultStartKg: Int,
)

object Program {
    val specs: Map<ExerciseId, ExerciseSpec> = listOf(
        ExerciseSpec(ExerciseId.GOBLET_SQUAT, 5, 5, 8, 1, 16),
        ExerciseSpec(ExerciseId.PRESS, 5, 5, 8, 1, 12),
        ExerciseSpec(ExerciseId.SWING, 5, 10, 20, 2, 16),
        ExerciseSpec(ExerciseId.ROW, 5, 5, 8, 1, 16),
        ExerciseSpec(ExerciseId.DEADLIFT, 5, 5, 8, 1, 20),
    ).associateBy { it.id }

    fun spec(id: ExerciseId): ExerciseSpec = specs.getValue(id)

    fun workout(day: String): List<ExerciseId> = when (day) {
        "A" -> listOf(ExerciseId.GOBLET_SQUAT, ExerciseId.PRESS, ExerciseId.SWING)
        else -> listOf(ExerciseId.GOBLET_SQUAT, ExerciseId.ROW, ExerciseId.DEADLIFT)
    }

    fun other(day: String) = if (day == "A") "B" else "A"
}

/** 껍데기 12kg + 추(2kg×3, 3kg×2, 4kg×2)로 만들 수 있는 무게 */
object Kettlebell {
    const val SHELL_KG = 12
    val PLATES = listOf(4, 4, 3, 3, 2, 2, 2)

    /** 추가 무게 → 가장 적은 개수의 추 조합 */
    private val combos: Map<Int, List<Int>> = buildMap {
        for (mask in 0 until (1 shl PLATES.size)) {
            val picked = PLATES.filterIndexed { i, _ -> mask and (1 shl i) != 0 }
            val sum = picked.sum()
            val prev = this[sum]
            if (prev == null || picked.size < prev.size) put(sum, picked.sortedDescending())
        }
    }

    val weights: List<Int> = combos.keys.map { it + SHELL_KG }.sorted()
    val min: Int get() = weights.first()
    val max: Int get() = weights.last()

    fun platesFor(totalKg: Int): List<Int>? = combos[totalKg - SHELL_KG]

    fun describe(totalKg: Int): String {
        val p = platesFor(totalKg) ?: return "만들 수 없는 무게"
        return if (p.isEmpty()) "추 없이 껍데기만" else "추 " + p.joinToString("+")
    }

    /** 최소 step kg 이상 올린 가장 가까운 무게 (최대면 그대로) */
    fun stepUp(kg: Int, step: Int = 2): Int = weights.firstOrNull { it >= kg + step } ?: max(kg, max)
    fun stepDown(kg: Int, step: Int = 2): Int = weights.lastOrNull { it <= kg - step } ?: min
    fun next(kg: Int): Int = weights.firstOrNull { it > kg } ?: kg
    fun prev(kg: Int): Int = weights.lastOrNull { it < kg } ?: kg
    fun snap(kg: Int): Int = weights.minByOrNull { kotlin.math.abs(it - kg) } ?: kg
}

data class ExerciseState(val weightKg: Int, val targetReps: Int, val failStreak: Int = 0) {
    companion object {
        fun initial(spec: ExerciseSpec) = ExerciseState(spec.defaultStartKg, spec.minReps, 0)
    }
}

enum class Outcome { REPS_UP, WEIGHT_UP, MAXED, REPEAT, DELOAD, SKIPPED }

data class ProgressResult(val next: ExerciseState, val outcome: Outcome)

object Progression {
    const val FAILS_BEFORE_DELOAD = 3

    /** reps: 세트별 기록(null = 안 함). current: 오늘 실제로 든 무게와 목표 횟수. */
    fun evaluate(spec: ExerciseSpec, current: ExerciseState, reps: List<Int?>): ProgressResult {
        if (reps.all { it == null }) return ProgressResult(current, Outcome.SKIPPED)

        val success = reps.size >= spec.sets && reps.all { it != null && it >= current.targetReps }
        if (success) {
            val nextReps = current.targetReps + spec.repStep
            if (nextReps <= spec.maxReps) {
                return ProgressResult(current.copy(targetReps = nextReps, failStreak = 0), Outcome.REPS_UP)
            }
            val up = Kettlebell.stepUp(current.weightKg)
            return if (up > current.weightKg) {
                ProgressResult(ExerciseState(up, spec.minReps, 0), Outcome.WEIGHT_UP)
            } else {
                ProgressResult(current.copy(failStreak = 0), Outcome.MAXED)
            }
        }

        val streak = current.failStreak + 1
        if (streak < FAILS_BEFORE_DELOAD) {
            return ProgressResult(current.copy(failStreak = streak), Outcome.REPEAT)
        }
        // 3번 연속 미달: 횟수가 올라가 있었으면 횟수부터 리셋, 이미 최소 횟수면 무게를 내림
        val next = if (current.targetReps > spec.minReps) {
            ExerciseState(current.weightKg, spec.minReps, 0)
        } else {
            ExerciseState(Kettlebell.stepDown(current.weightKg), spec.minReps, 0)
        }
        return ProgressResult(next, Outcome.DELOAD)
    }
}

object HeartRateParser {
    /** BLE Heart Rate Measurement(0x2A37) 파싱 */
    fun parse(v: ByteArray): Int? {
        if (v.size < 2) return null
        val flags = v[0].toInt()
        val bpm = if (flags and 0x01 == 0) {
            v[1].toInt() and 0xFF
        } else {
            if (v.size < 3) return null
            (v[1].toInt() and 0xFF) or ((v[2].toInt() and 0xFF) shl 8)
        }
        return bpm.takeIf { it in 25..250 }
    }
}

object Calories {
    /**
     * 심박 기반 추정(Keytel 2005, 남성) − 기초대사(Mifflin-St Jeor) = 활동 칼로리 추정.
     * 추정치일 뿐, 측정값 아님.
     */
    fun activeKcal(avgHr: Double, weightKg: Double, heightCm: Int, age: Int, minutes: Double): Double {
        val totalPerMin = (-55.0969 + 0.6309 * avgHr + 0.1988 * weightKg + 0.2017 * age) / 4.184
        val bmrPerMin = (10 * weightKg + 6.25 * heightCm - 5 * age + 5) / 1440.0
        return max(0.0, (totalPerMin - bmrPerMin) * minutes)
    }
}
