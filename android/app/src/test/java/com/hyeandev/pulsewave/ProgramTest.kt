package com.hyeandev.pulsewave

import com.hyeandev.pulsewave.data.Codec
import com.hyeandev.pulsewave.model.AppState
import com.hyeandev.pulsewave.model.Draft
import com.hyeandev.pulsewave.model.HeartRate
import com.hyeandev.pulsewave.model.Kettlebell
import com.hyeandev.pulsewave.model.Move
import com.hyeandev.pulsewave.model.Outcome
import com.hyeandev.pulsewave.model.Plan
import com.hyeandev.pulsewave.model.Program
import com.hyeandev.pulsewave.model.Progress
import com.hyeandev.pulsewave.model.Progression
import com.hyeandev.pulsewave.model.SegType
import com.hyeandev.pulsewave.model.SessionLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgramTest {

    @Test
    fun kettlebellWeights() {
        assertEquals((12..32).filter { it != 13 && it != 31 }, Kettlebell.weights)
        Kettlebell.weights.forEach { w -> assertEquals(w, Kettlebell.SHELL_KG + Kettlebell.platesFor(w)!!.sum()) }
        assertNull(Kettlebell.platesFor(13))
        assertEquals(14, Kettlebell.stepUp(12))
        assertEquals(32, Kettlebell.stepUp(29))
        assertEquals(32, Kettlebell.stepUp(32))
    }

    @Test
    fun planLevel1() {
        val l = Program.level(1) // 30:30 × 4구간 × 2바퀴, 바퀴 사이 60초
        val plan = Plan.build(l, warmup = true, cooldown = true)
        val work = plan.filter { it.type == SegType.WORK }
        assertEquals(8, work.size)
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 7), work.map { it.interval })
        assertEquals(1, plan.count { it.type == SegType.ROUND_REST })
        assertEquals(6, plan.count { it.type == SegType.REST })
        // 5분 + 8×30 + 6×30 + 60 + 5분
        assertEquals(300 + 240 + 180 + 60 + 300, Plan.totalSec(plan))
        assertEquals(Move.SWING, l.moveAt(5))
        assertEquals(0, Plan.indexAt(plan, 0))
        assertEquals(1, Plan.indexAt(plan, 300_000)) // 첫 운동
        assertEquals(plan.size, Plan.indexAt(plan, Plan.totalSec(plan) * 1000L))
    }

    @Test
    fun planTabata() {
        val l = Program.level(5) // 20:10, 4동작 × 2번 = 8구간/바퀴, 3바퀴
        assertEquals(24, l.totalIntervals)
        val plan = Plan.build(l, warmup = false, cooldown = false)
        // 운동 24×20 + 휴식 (24-3)×10 + 바퀴휴식 2×60 = 480+210+120
        assertEquals(810, Plan.totalSec(plan))
        assertEquals(Move.GOBLET_SQUAT, l.moveAt(4))
    }

    @Test
    fun progressionUpDownGate() {
        var p = Progress(level = 1, weightKg = 12)
        p = Progression.evaluate(p, 5, true).also { assertEquals(Outcome.STAY, it.outcome) }.next
        p = Progression.evaluate(p, 6, true).also { assertEquals(Outcome.LEVEL_UP, it.outcome) }.next
        assertEquals(2, p.level)
        // 중간(7~8)은 연속 기록 초기화
        p = Progression.evaluate(p, 5, true).next
        p = Progression.evaluate(p, 8, true).next
        assertEquals(0, p.easyStreak)
        // 힘듦 2번 → 레벨 다운
        p = Progression.evaluate(p, 9, true).next
        p = Progression.evaluate(p, 6, false).also { assertEquals(Outcome.LEVEL_DOWN, it.outcome) }.next
        assertEquals(1, p.level)

        // 레벨 4 → 5는 누적 12세션 전엔 대기
        var q = Progress(level = 4, weightKg = 14, sessions = 5)
        q = Progression.evaluate(q, 4, true).next
        val gate = Progression.evaluate(q, 4, true)
        assertEquals(Outcome.WAIT_GATE, gate.outcome)
        assertEquals(4, gate.next.level)
        val after = Progression.evaluate(Progress(level = 4, weightKg = 14, easyStreak = 1, sessions = 11), 4, true)
        assertEquals(Outcome.LEVEL_UP, after.outcome)

        // 레벨 5에서 쉬움 2번 → 무게 +2kg, 레벨 3
        val w = Progression.evaluate(Progress(level = 5, weightKg = 14, easyStreak = 1, sessions = 20), 5, true)
        assertEquals(Outcome.WEIGHT_UP, w.outcome)
        assertEquals(Progress(3, 16, 0, 0, 21), w.next)
    }

    @Test
    fun heartRate() {
        assertEquals(72, HeartRate.parse(byteArrayOf(0x00, 72)))
        assertEquals(130, HeartRate.parse(byteArrayOf(0x01, 130.toByte(), 0x00)))
        assertNull(HeartRate.parse(byteArrayOf(0x00)))
        assertEquals(184, HeartRate.estimatedMax(34))
        assertEquals(HeartRate.Zone.TARGET, HeartRate.zone(130, 184))
        assertEquals(HeartRate.Zone.LOW, HeartRate.zone(100, 184))
        assertEquals(HeartRate.Zone.HIGH, HeartRate.zone(160, 184))
    }

    @Test
    fun draftElapsed() {
        val d = Draft(startMs = 1000, level = 1, weightKg = 12, warmup = true, reps = emptyList(), pausedMs = 5000, pauseStartMs = 20_000, skippedMs = 3000)
        // now 30000: 29000 경과 − 5000 − 10000(진행 중 일시정지) + 3000
        assertEquals(17_000, d.elapsedMs(30_000))
        assertTrue(d.copy(finishedMs = 25_000).elapsedMs(99_999) == 17_000L)
    }

    @Test
    fun codecRoundTrip() {
        val base = AppState.initial()
        val log = SessionLog(
            1000L, 2_000_000L, 2, 14, 30, 30,
            List(12) { Program.moves[it % 4] }, List(12) { if (it == 3) null else 10 + it },
            true, 6, Outcome.LEVEL_UP, 128, 165, 72, true,
        )
        val s = base.copy(
            progress = Progress(3, 14, 1, 0, 7),
            history = listOf(log),
            draft = Draft(5000L, 3, 14, false, listOf(12, null, 9), 100, null, 2000, 99_000),
            settings = base.settings.copy(hrMaxManual = 182, hrAddress = "AA:BB:CC:DD:EE:FF", hrName = "Polar H10", sound = false),
        )
        assertEquals(s, Codec.decode(Codec.encode(s)))
        assertEquals(10 + 14 + 18, log.repsOf(Move.GOBLET_SQUAT))
    }
}
