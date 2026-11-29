package com.hyeandev.ironroutine

import com.hyeandev.ironroutine.data.Codec
import com.hyeandev.ironroutine.model.AppState
import com.hyeandev.ironroutine.model.Draft
import com.hyeandev.ironroutine.model.ExerciseId
import com.hyeandev.ironroutine.model.ExerciseLog
import com.hyeandev.ironroutine.model.ExerciseState
import com.hyeandev.ironroutine.model.HeartRateParser
import com.hyeandev.ironroutine.model.Kettlebell
import com.hyeandev.ironroutine.model.Outcome
import com.hyeandev.ironroutine.model.Program
import com.hyeandev.ironroutine.model.Progression
import com.hyeandev.ironroutine.model.SessionLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProgramTest {

    @Test
    fun kettlebellWeights() {
        // 12kg 껍데기 + {2,2,2,3,3,4,4} → 13, 31kg만 불가
        val expected = (12..32).filter { it != 13 && it != 31 }
        assertEquals(expected, Kettlebell.weights)
        // 모든 무게의 추 조합 합이 맞는지
        Kettlebell.weights.forEach { w ->
            assertEquals(w, Kettlebell.SHELL_KG + Kettlebell.platesFor(w)!!.sum())
        }
        assertEquals(listOf(4), Kettlebell.platesFor(16))
        assertEquals(20, Kettlebell.platesFor(32)!!.sum())
        assertNull(Kettlebell.platesFor(13))
        assertEquals(32, Kettlebell.stepUp(29))
        assertEquals(32, Kettlebell.stepUp(32))
        assertEquals(14, Kettlebell.stepUp(12))
        assertEquals(12, Kettlebell.stepDown(14))
        assertEquals(12, Kettlebell.stepDown(12))
    }

    @Test
    fun progressionRepsThenWeight() {
        val spec = Program.spec(ExerciseId.GOBLET_SQUAT)
        var s = ExerciseState(16, 5)
        // 5 → 6 → 7 → 8 회, 다음 성공 시 18kg × 5
        for (target in 6..8) {
            val r = Progression.evaluate(spec, s, List(5) { s.targetReps })
            assertEquals(Outcome.REPS_UP, r.outcome)
            assertEquals(target, r.next.targetReps)
            s = r.next
        }
        val up = Progression.evaluate(spec, s, List(5) { 8 })
        assertEquals(Outcome.WEIGHT_UP, up.outcome)
        assertEquals(ExerciseState(18, 5, 0), up.next)
    }

    @Test
    fun progressionFailAndDeload() {
        val spec = Program.spec(ExerciseId.PRESS)
        var s = ExerciseState(14, 7)
        val miss = listOf(7, 7, 6, 5, 5)
        s = Progression.evaluate(spec, s, miss).also { assertEquals(Outcome.REPEAT, it.outcome) }.next
        s = Progression.evaluate(spec, s, miss).also { assertEquals(Outcome.REPEAT, it.outcome) }.next
        val r = Progression.evaluate(spec, s, miss)
        assertEquals(Outcome.DELOAD, r.outcome)
        assertEquals(ExerciseState(14, 5, 0), r.next) // 횟수부터 리셋

        var t = ExerciseState(14, 5)
        repeat(2) { t = Progression.evaluate(spec, t, listOf(5, 5, 4, 4, 3)).next }
        val r2 = Progression.evaluate(spec, t, listOf(5, 5, 4, 4, 3))
        assertEquals(ExerciseState(12, 5, 0), r2.next) // 무게 내림
    }

    @Test
    fun unfinishedSetsCountAsMiss_allEmptyIsSkip() {
        val spec = Program.spec(ExerciseId.ROW)
        val s = ExerciseState(16, 5)
        assertEquals(Outcome.REPEAT, Progression.evaluate(spec, s, listOf(5, 5, 5, 5, null)).outcome)
        assertEquals(Outcome.SKIPPED, Progression.evaluate(spec, s, List(5) { null }).outcome)
    }

    @Test
    fun swingStepsByTwo() {
        val spec = Program.spec(ExerciseId.SWING)
        val r = Progression.evaluate(spec, ExerciseState(16, 10), List(5) { 10 })
        assertEquals(12, r.next.targetReps)
        val r2 = Progression.evaluate(spec, ExerciseState(16, 20), List(5) { 20 })
        assertEquals(ExerciseState(18, 10, 0), r2.next)
    }

    @Test
    fun heartRateParsing() {
        assertEquals(72, HeartRateParser.parse(byteArrayOf(0x00, 72)))
        assertEquals(180, HeartRateParser.parse(byteArrayOf(0x10, 180.toByte(), 0x00, 0x00)))
        assertEquals(130, HeartRateParser.parse(byteArrayOf(0x01, 130.toByte(), 0x00)))
        assertNull(HeartRateParser.parse(byteArrayOf(0x00)))
        assertNull(HeartRateParser.parse(byteArrayOf(0x00, 0)))
    }

    @Test
    fun codecRoundTrip() {
        val base = AppState.initial()
        val log = SessionLog(
            1000L, 2_000_000L, "A",
            listOf(ExerciseLog(ExerciseId.GOBLET_SQUAT, 16, 5, listOf(5, 5, 5, 4, null), Outcome.REPEAT)),
            120, 160, 210.5, true,
        )
        val s = base.copy(
            nextDay = "B",
            history = listOf(log),
            draft = Draft(5000L, "B", listOf(ExerciseLog(ExerciseId.ROW, 18, 6, listOf(6, null, null, null, null)))),
            states = base.states + (ExerciseId.PRESS to ExerciseState(14, 7, 2)),
            settings = base.settings.copy(hrAddress = "AA:BB:CC:DD:EE:FF", hrName = "Polar H10 1234"),
        )
        assertEquals(s, Codec.decode(Codec.encode(s)))
    }
}
