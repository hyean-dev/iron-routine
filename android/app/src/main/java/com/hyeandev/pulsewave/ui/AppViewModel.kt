package com.hyeandev.pulsewave.ui

import android.app.Application
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hyeandev.pulsewave.BuildConfig
import com.hyeandev.pulsewave.data.Store
import com.hyeandev.pulsewave.data.UpdateChecker
import com.hyeandev.pulsewave.health.HealthWriter
import com.hyeandev.pulsewave.hr.HeartRateMonitor
import com.hyeandev.pulsewave.model.AppState
import com.hyeandev.pulsewave.model.Draft
import com.hyeandev.pulsewave.model.HeartRate
import com.hyeandev.pulsewave.model.HrSample
import com.hyeandev.pulsewave.model.Kettlebell
import com.hyeandev.pulsewave.model.Move
import com.hyeandev.pulsewave.model.Plan
import com.hyeandev.pulsewave.model.Program
import com.hyeandev.pulsewave.model.Progress
import com.hyeandev.pulsewave.model.Progression
import com.hyeandev.pulsewave.model.SegType
import com.hyeandev.pulsewave.model.Segment
import com.hyeandev.pulsewave.model.SessionLog
import com.hyeandev.pulsewave.model.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Year
import java.time.ZoneId
import kotlin.math.roundToInt

class AppViewModel(private val app: Application) : AndroidViewModel(app) {

    private val store = Store(app.filesDir)
    private val _state = MutableStateFlow(store.load())
    val state: StateFlow<AppState> = _state.asStateFlow()

    val hr = HeartRateMonitor(app)
    val health = HealthWriter(app)

    private val hrBuffer = mutableListOf<HrSample>()

    private val _now = MutableStateFlow(System.currentTimeMillis())
    val now: StateFlow<Long> = _now.asStateFlow()

    private val _healthOk = MutableStateFlow(false)
    val healthOk: StateFlow<Boolean> = _healthOk.asStateFlow()

    /** 이번 주 전체 운동 시간(분). 헬스 커넥트 읽기가 되면 걷기 등 다른 앱 기록 포함 */
    private val _weekMinutes = MutableStateFlow<Pair<Int, Boolean>>(0 to false)
    val weekMinutes: StateFlow<Pair<Int, Boolean>> = _weekMinutes.asStateFlow()

    private val _result = MutableStateFlow<SessionLog?>(null)
    val result: StateFlow<SessionLog?> = _result.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _update = MutableStateFlow<UpdateChecker.Release?>(null)
    val update: StateFlow<UpdateChecker.Release?> = _update.asStateFlow()

    private var tone: ToneGenerator? = null
    private var lastSegIndex = -1
    private var lastCountdown = -1

    init {
        _state.value.draft?.let { d ->
            hrBuffer.addAll(store.loadHr(Store.DRAFT_HR))
            lastSegIndex = Plan.indexAt(planOf(d), d.elapsedMs(System.currentTimeMillis()))
        }

        viewModelScope.launch {
            hr.samples.collect { bpm ->
                val d = _state.value.draft
                if (d != null && d.finishedMs == null && d.pauseStartMs == null) {
                    hrBuffer.add(HrSample(System.currentTimeMillis(), bpm))
                    if (hrBuffer.size % 20 == 0) persistDraftHr()
                }
            }
        }
        viewModelScope.launch {
            hr.state.collect { s ->
                val st = _state.value.settings
                if (s.status == HeartRateMonitor.Status.CONNECTED && s.address != null && s.address != st.hrAddress) {
                    updateSettings { copy(hrAddress = s.address, hrName = s.name ?: hrName) }
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                val t = System.currentTimeMillis()
                _now.value = t
                tick(t)
                delay(200)
            }
        }
        refreshHealth()
        viewModelScope.launch {
            val rel = UpdateChecker.latest()
            if (rel != null && rel.code > BuildConfig.VERSION_CODE) _update.value = rel
        }
    }

    // ───────── 공통 ─────────

    private fun commit(s: AppState) {
        _state.value = s
        viewModelScope.launch(Dispatchers.IO) { store.save(s) }
    }

    fun updateSettings(f: Settings.() -> Settings) {
        val s = _state.value
        commit(s.copy(settings = s.settings.f()))
    }

    fun updateProgress(f: Progress.() -> Progress) {
        val s = _state.value
        commit(s.copy(progress = s.progress.f()))
    }

    fun changeWeight(up: Boolean) = updateProgress {
        copy(weightKg = if (up) Kettlebell.next(weightKg) else Kettlebell.prev(weightKg))
    }

    fun changeLevel(delta: Int) = updateProgress {
        copy(level = (level + delta).coerceIn(1, Program.maxLevel), easyStreak = 0, hardStreak = 0)
    }

    fun toast(msg: String) { _message.value = msg }
    fun clearMessage() { _message.value = null }

    fun hrMax(): Int = _state.value.settings.hrMax(Year.now().value)

    fun planOf(d: Draft): List<Segment> = Plan.build(Program.level(d.level), warmup = d.warmup)

    // ───────── 세션 ─────────

    fun startSession() {
        val s = _state.value
        if (s.draft != null) return
        val level = Program.level(s.progress.level)
        val d = Draft(
            startMs = System.currentTimeMillis(),
            level = level.id,
            weightKg = s.progress.weightKg,
            warmup = s.settings.warmup,
            reps = List(level.totalIntervals) { null },
        )
        hrBuffer.clear()
        store.deleteHr(Store.DRAFT_HR)
        lastSegIndex = -1
        lastCountdown = -1
        commit(s.copy(draft = d))
        if (hr.state.value.status != HeartRateMonitor.Status.CONNECTED && s.settings.hrAddress != null) connectHr()
    }

    private fun updateDraft(f: Draft.() -> Draft) {
        val s = _state.value
        val d = s.draft ?: return
        commit(s.copy(draft = d.f()))
    }

    fun togglePause() {
        val t = System.currentTimeMillis()
        updateDraft {
            if (pauseStartMs == null) copy(pauseStartMs = t)
            else copy(pausedMs = pausedMs + (t - pauseStartMs), pauseStartMs = null)
        }
    }

    /** 지금 구간을 건너뛰고 다음 구간으로 */
    fun skipSegment() {
        val s = _state.value
        val d = s.draft ?: return
        val t = System.currentTimeMillis()
        val plan = planOf(d)
        val el = d.elapsedMs(t)
        val idx = Plan.indexAt(plan, el)
        if (idx >= plan.size) return
        val remain = plan[idx].endSec * 1000L - el
        updateDraft { copy(skippedMs = skippedMs + remain) }
    }

    fun setRep(interval: Int, value: Int?) = updateDraft {
        copy(reps = reps.toMutableList().also { if (interval in it.indices) it[interval] = value?.coerceIn(0, 99) })
    }

    /** 기록 정리 단계로 (타이머 정지) */
    fun finishTimer() {
        val t = System.currentTimeMillis()
        updateDraft {
            val paused = pauseStartMs?.let { pausedMs + (t - it) } ?: pausedMs
            copy(finishedMs = t, pausedMs = paused, pauseStartMs = null)
        }
        persistDraftHr()
    }

    /** 실수로 끝냈을 때 이어서 하기 */
    fun resumeTimer() {
        val t = System.currentTimeMillis()
        updateDraft {
            val f = finishedMs ?: return@updateDraft this
            copy(finishedMs = null, pausedMs = pausedMs + (t - f))
        }
    }

    fun discardSession() {
        hrBuffer.clear()
        store.deleteHr(Store.DRAFT_HR)
        commit(_state.value.copy(draft = null))
    }

    fun saveSession(rpe: Int) {
        val s = _state.value
        val d = s.draft ?: return
        val end = d.finishedMs ?: System.currentTimeMillis()
        val level = Program.level(d.level)
        val plan = planOf(d)
        val lastWorkEnd = plan.lastOrNull { it.type == SegType.WORK }?.endSec ?: 0
        val completed = d.elapsedMs(end) >= lastWorkEnd * 1000L

        val r = Progression.evaluate(s.progress.copy(level = d.level, weightKg = d.weightKg), rpe, completed)

        val samples = hrBuffer.filter { it.t in d.startMs..end }
        val hrMax = hrMax()
        val log = SessionLog(
            startMs = d.startMs,
            endMs = end,
            level = level.id,
            weightKg = d.weightKg,
            workSec = level.workSec,
            restSec = level.restSec,
            moves = (0 until level.totalIntervals).map(level::moveAt),
            reps = d.reps,
            completed = completed,
            rpe = rpe,
            outcome = r.outcome,
            avgHr = samples.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.roundToInt(),
            maxHr = samples.maxOfOrNull { it.bpm },
            targetZonePct = samples.takeIf { it.isNotEmpty() }?.let { list ->
                list.count { HeartRate.zone(it.bpm, hrMax) == HeartRate.Zone.TARGET } * 100 / list.size
            },
            hcSynced = false,
        )
        store.saveHr(d.startMs.toString(), samples)
        store.deleteHr(Store.DRAFT_HR)
        hrBuffer.clear()
        commit(s.copy(progress = r.next, history = listOf(log) + s.history, draft = null))
        _result.value = log
        sync(log)
        refreshWeek()
    }

    fun dismissResult() { _result.value = null }

    fun deleteSession(startMs: Long) {
        val s = _state.value
        store.deleteHr(startMs.toString())
        commit(s.copy(history = s.history.filterNot { it.startMs == startMs }))
        refreshWeek()
    }

    /** 같은 동작·같은 운동 시간으로 했던 지난 기록(구간 평균) — 횟수 입력 기본값 */
    fun lastRepsFor(move: Move, workSec: Int): Int? {
        val prev = _state.value.history.firstOrNull { it.workSec == workSec && it.moves.contains(move) } ?: return null
        val vals = prev.moves.indices.filter { prev.moves[it] == move }.mapNotNull { prev.reps.getOrNull(it) }
        return vals.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    }

    // ───────── 타이머 소리 ─────────

    private fun tick(t: Long) {
        val d = _state.value.draft ?: return
        if (d.finishedMs != null || d.pauseStartMs != null) return
        val plan = planOf(d)
        val el = d.elapsedMs(t)
        val idx = Plan.indexAt(plan, el)

        if (idx != lastSegIndex) {
            val first = lastSegIndex == -1 && idx == 0
            lastSegIndex = idx
            lastCountdown = -1
            if (idx >= plan.size) {
                cue(Cue.FINISH)
                finishTimer()
                return
            }
            if (!first || plan[idx].type == SegType.WORK) {
                when (plan[idx].type) {
                    SegType.WORK -> cue(Cue.GO)
                    SegType.REST, SegType.ROUND_REST -> cue(Cue.REST)
                    SegType.COOLDOWN -> cue(Cue.FINISH)
                    SegType.WARMUP -> Unit
                }
            }
        }
        if (idx < plan.size) {
            val remain = ((plan[idx].endSec * 1000L - el + 999) / 1000).toInt()
            val nextIsWork = plan.getOrNull(idx + 1)?.type == SegType.WORK
            val isWork = plan[idx].type == SegType.WORK
            if ((nextIsWork || isWork) && remain in 1..3 && remain != lastCountdown) {
                lastCountdown = remain
                cue(Cue.TICK)
            }
        }
    }

    private enum class Cue { GO, REST, TICK, FINISH }

    private fun cue(c: Cue) {
        if (_state.value.settings.sound) {
            runCatching {
                val tg = tone ?: ToneGenerator(AudioManager.STREAM_MUSIC, 100).also { tone = it }
                when (c) {
                    Cue.GO -> tg.startTone(ToneGenerator.TONE_CDMA_HIGH_L, 450)
                    Cue.REST -> tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 350)
                    Cue.TICK -> tg.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
                    Cue.FINISH -> tg.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700)
                }
            }
        }
        if (c != Cue.TICK) vibrate(if (c == Cue.GO) longArrayOf(0, 450) else longArrayOf(0, 150, 100, 150))
    }

    private fun vibrate(pattern: LongArray) {
        runCatching {
            val v: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
                app.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                app.getSystemService(Vibrator::class.java)
            }
            v?.vibrate(VibrationEffect.createWaveform(pattern, -1))
        }
    }

    // ───────── 심박계 ─────────

    fun connectHr() = hr.connect(_state.value.settings.hrAddress)
    fun scanHr() = hr.scan()
    fun disconnectHr() = hr.disconnect()
    fun forgetHr() {
        hr.disconnect()
        updateSettings { copy(hrAddress = null, hrName = null) }
    }

    private fun persistDraftHr() {
        val copy = hrBuffer.toList()
        viewModelScope.launch(Dispatchers.IO) { store.saveHr(Store.DRAFT_HR, copy) }
    }

    // ───────── 헬스 커넥트 ─────────

    fun refreshHealth() {
        viewModelScope.launch {
            val ok = health.canWrite()
            _healthOk.value = ok
            if (ok) _state.value.history.filter { !it.hcSynced }.take(20).forEach { sync(it, quiet = true) }
            refreshWeek()
        }
    }

    fun refreshWeek() {
        viewModelScope.launch {
            val zone = ZoneId.systemDefault()
            val monday = LocalDate.now().with(DayOfWeek.MONDAY).atStartOfDay(zone).toInstant()
            val nowI = java.time.Instant.now()
            val fromHc = health.exerciseMinutes(monday, nowI)
            val local = _state.value.history.filter { it.startMs >= monday.toEpochMilli() }.sumOf { it.minutes }
            _weekMinutes.value = if (fromHc != null) maxOf(fromHc, local) to true else local to false
        }
    }

    fun sync(log: SessionLog, quiet: Boolean = false) {
        viewModelScope.launch {
            if (!health.canWrite()) {
                _healthOk.value = false
                if (!quiet) toast("헬스 커넥트가 연결 안 돼 있어서 앱에만 저장했어")
                return@launch
            }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    health.write(log, store.loadHr(log.startMs.toString()), title(log), summary(log))
                }.onFailure { it.printStackTrace() }.isSuccess
            }
            if (ok) {
                val s = _state.value
                commit(s.copy(history = s.history.map { if (it.startMs == log.startMs) it.copy(hcSynced = true) else it }))
                if (_result.value?.startMs == log.startMs) _result.value = _result.value?.copy(hcSynced = true)
                if (!quiet) toast("헬스 커넥트에 기록했어")
                refreshWeek()
            } else if (!quiet) {
                toast("헬스 커넥트 기록 실패 — 기록 화면에서 다시 보낼 수 있어")
            }
        }
    }

    // ───────── 업데이트 ─────────

    fun checkUpdate() {
        viewModelScope.launch {
            val rel = UpdateChecker.latest()
            when {
                rel == null -> toast("업데이트 확인 실패")
                rel.code > BuildConfig.VERSION_CODE -> _update.value = rel
                else -> toast("최신 버전이야 (v${BuildConfig.VERSION_NAME})")
            }
        }
    }

    fun dismissUpdate() { _update.value = null }

    override fun onCleared() {
        tone?.release()
        hr.disconnect()
        super.onCleared()
    }

    companion object {
        fun title(log: SessionLog) = "Pulse Wave · ${Program.level(log.level).name}"

        fun summary(log: SessionLog): String {
            val head = "${log.weightKg}kg · ${log.workSec}초/${log.restSec}초 · 체감 ${log.rpe}/10"
            val lines = Program.moves.map { m -> "${m.label} ${log.repsOf(m)}회" }
            return (listOf(head) + lines).joinToString("\n")
        }
    }
}
