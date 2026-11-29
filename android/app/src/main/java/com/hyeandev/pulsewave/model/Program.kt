package com.hyeandev.pulsewave.model

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 동작 구성은 Williams & Kraemer(2015) KB-HIIT의 4개 복합 동작
 * (스모 스쿼트·스윙·클린 앤 프레스·스모 데드리프트)을 따르되, 스쿼트는 고블릿으로.
 */
enum class Move(val label: String, val cue: String, val perSide: Boolean) {
    GOBLET_SQUAT("고블릿 스쿼트", "뿔을 잡고 가슴에 붙이기. 팔꿈치가 무릎 안쪽을 스칠 만큼 앉기", false),
    SWING("투핸드 스윙", "엉덩이를 뒤로 뺐다가 튕기기. 가슴 높이까지만", false),
    CLEAN_PRESS("원암 클린 앤 프레스", "좌우 번갈아. 무거우면 천천히, 횟수 적어도 됨", true),
    SUMO_DEADLIFT("스모 데드리프트", "발을 넓게, 케틀벨은 발 사이. 등 펴고 일어서기", false),
}

object Program {
    val moves: List<Move> = listOf(Move.GOBLET_SQUAT, Move.SWING, Move.CLEAN_PRESS, Move.SUMO_DEADLIFT)
    const val WARMUP_SEC = 300
    const val COOLDOWN_SEC = 300

    /** 고강도(타바타) 레벨에 들어가기 전 최소 세션 수 — 운동 안 하던 사람은 2~4주 중강도 먼저(ACE) → 주 3회 × 4주 */
    const val MIN_SESSIONS_BEFORE_HIIT = 12

    val levels: List<Level> = listOf(
        Level(1, "적응 1", 30, 30, 2, 1, 60, "중강도 · 숨차도 말은 할 수 있게"),
        Level(2, "적응 2", 30, 30, 3, 1, 60, "중강도 · 숨차도 말은 할 수 있게"),
        Level(3, "인터벌 1", 40, 20, 3, 1, 60, "중강도~고강도"),
        Level(4, "인터벌 2", 40, 20, 4, 1, 60, "중강도~고강도"),
        Level(5, "타바타", 20, 10, 3, 2, 60, "고강도 · 20초 집중, 10초 휴식"),
    )

    fun level(id: Int): Level = levels.firstOrNull { it.id == id } ?: levels.first()
    val maxLevel: Int get() = levels.last().id
}

data class Level(
    val id: Int,
    val name: String,
    val workSec: Int,
    val restSec: Int,
    val rounds: Int,
    /** 한 바퀴에 4개 동작을 몇 번 도는지 */
    val cyclesPerRound: Int,
    val roundRestSec: Int,
    val intensity: String,
) {
    val intervalsPerRound: Int get() = Program.moves.size * cyclesPerRound
    val totalIntervals: Int get() = intervalsPerRound * rounds
    val format: String get() = "${workSec}초 운동 · ${restSec}초 휴식 × ${intervalsPerRound}구간 × ${rounds}바퀴"
    fun moveAt(interval: Int): Move = Program.moves[interval % Program.moves.size]
    fun roundOf(interval: Int): Int = interval / intervalsPerRound
}

enum class SegType { WARMUP, WORK, REST, ROUND_REST, COOLDOWN }

data class Segment(
    val type: SegType,
    val startSec: Int,
    val durSec: Int,
    /** WORK 구간 번호 (REST면 방금 끝난 WORK 번호) */
    val interval: Int = -1,
    val round: Int = 0,
) {
    val endSec: Int get() = startSec + durSec
}

object Plan {
    fun build(level: Level, warmup: Boolean = true, cooldown: Boolean = true): List<Segment> {
        val out = mutableListOf<Segment>()
        var t = 0
        fun add(type: SegType, dur: Int, interval: Int = -1, round: Int = 0) {
            if (dur <= 0) return
            out += Segment(type, t, dur, interval, round)
            t += dur
        }
        if (warmup) add(SegType.WARMUP, Program.WARMUP_SEC)
        for (i in 0 until level.totalIntervals) {
            val round = level.roundOf(i)
            add(SegType.WORK, level.workSec, i, round)
            val lastInRound = (i + 1) % level.intervalsPerRound == 0
            val lastOverall = i == level.totalIntervals - 1
            when {
                lastOverall -> Unit
                lastInRound -> add(SegType.ROUND_REST, level.roundRestSec, i, round)
                else -> add(SegType.REST, level.restSec, i, round)
            }
        }
        if (cooldown) add(SegType.COOLDOWN, Program.COOLDOWN_SEC)
        return out
    }

    fun totalSec(plan: List<Segment>): Int = plan.lastOrNull()?.endSec ?: 0

    /** elapsedMs 시점의 구간 번호. 끝났으면 plan.size */
    fun indexAt(plan: List<Segment>, elapsedMs: Long): Int {
        val s = elapsedMs / 1000.0
        val idx = plan.indexOfFirst { s < it.endSec }
        return if (idx < 0) plan.size else idx
    }
}

/** 껍데기 12kg + 추(2kg×3, 3kg×2, 4kg×2)로 만들 수 있는 무게 */
object Kettlebell {
    const val SHELL_KG = 12
    val PLATES = listOf(4, 4, 3, 3, 2, 2, 2)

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

    fun stepUp(kg: Int, step: Int = 2): Int = weights.firstOrNull { it >= kg + step } ?: max(kg, max)
    fun next(kg: Int): Int = weights.firstOrNull { it > kg } ?: kg
    fun prev(kg: Int): Int = weights.lastOrNull { it < kg } ?: kg
}

/** 진행 상태: 레벨·무게와 연속 '쉬움/힘듦' 횟수 */
data class Progress(
    val level: Int = 1,
    val weightKg: Int = 12,
    val easyStreak: Int = 0,
    val hardStreak: Int = 0,
    val sessions: Int = 0,
)

enum class Outcome { LEVEL_UP, WEIGHT_UP, LEVEL_DOWN, STAY, WAIT_GATE, MAXED }

data class ProgressResult(val next: Progress, val outcome: Outcome)

/**
 * 운동 후 체감 강도(RPE, 0~10)로 다음 레벨을 정한다. (규칙은 앱 설계상의 판단)
 * - 6 이하(적당함 이하) + 끝까지 완주 2번 연속 → 레벨 업
 * - 마지막 레벨에서 2번 연속 쉬움 → 무게 +2kg, 레벨 3으로
 * - 9 이상(매우 힘듦) 또는 중도 종료 2번 연속 → 레벨 다운
 * - 타바타(레벨 5)는 누적 12세션 전에는 못 올라감
 */
object Progression {
    const val EASY_MAX_RPE = 6
    const val HARD_MIN_RPE = 9
    const val STREAK = 2

    fun evaluate(p: Progress, rpe: Int, completed: Boolean): ProgressResult {
        val sessions = p.sessions + 1
        val easy = completed && rpe <= EASY_MAX_RPE
        val hard = !completed || rpe >= HARD_MIN_RPE

        if (easy) {
            val streak = p.easyStreak + 1
            if (streak < STREAK) return ProgressResult(p.copy(easyStreak = streak, hardStreak = 0, sessions = sessions), Outcome.STAY)
            if (p.level < Program.maxLevel) {
                val target = p.level + 1
                if (target == Program.maxLevel && sessions < Program.MIN_SESSIONS_BEFORE_HIIT) {
                    return ProgressResult(p.copy(easyStreak = streak, hardStreak = 0, sessions = sessions), Outcome.WAIT_GATE)
                }
                return ProgressResult(Progress(target, p.weightKg, 0, 0, sessions), Outcome.LEVEL_UP)
            }
            val up = Kettlebell.stepUp(p.weightKg)
            return if (up > p.weightKg) {
                ProgressResult(Progress(3, up, 0, 0, sessions), Outcome.WEIGHT_UP)
            } else {
                ProgressResult(p.copy(easyStreak = 0, hardStreak = 0, sessions = sessions), Outcome.MAXED)
            }
        }
        if (hard) {
            val streak = p.hardStreak + 1
            if (streak >= STREAK && p.level > 1) {
                return ProgressResult(Progress(p.level - 1, p.weightKg, 0, 0, sessions), Outcome.LEVEL_DOWN)
            }
            return ProgressResult(p.copy(easyStreak = 0, hardStreak = streak, sessions = sessions), Outcome.STAY)
        }
        return ProgressResult(p.copy(easyStreak = 0, hardStreak = 0, sessions = sessions), Outcome.STAY)
    }
}

object HeartRate {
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

    /** 추정 최대심박 (Tanaka: 208 − 0.7×나이). 설정에서 직접 입력하면 그 값을 씀 */
    fun estimatedMax(age: Int): Int = (208 - 0.7 * age).roundToInt()

    enum class Zone(val label: String) { LOW("가벼움"), TARGET("목표"), HIGH("높음") }

    /** 목표 구간: 최대심박의 60~80% (Govindasamy 2024에서 쓴 범위) */
    fun zone(bpm: Int, hrMax: Int): Zone {
        val pct = bpm * 100.0 / hrMax
        return when {
            pct < 60 -> Zone.LOW
            pct <= 80 -> Zone.TARGET
            else -> Zone.HIGH
        }
    }

    fun pct(bpm: Int, hrMax: Int): Int = (bpm * 100.0 / hrMax).roundToInt()
}

/** 세션 체감 강도 1~10. 레벨 규칙(6 이하 쉬움, 9 이상 힘듦)과 맞춘 표현 */
object Rpe {
    fun label(v: Int): String = when (v) {
        1, 2 -> "아주 쉬움"
        3, 4 -> "쉬움"
        5, 6 -> "적당함 · 숨차도 말은 됨"
        7, 8 -> "힘듦 · 말하기 어려움"
        9 -> "매우 힘듦"
        else -> "한계"
    }
}
