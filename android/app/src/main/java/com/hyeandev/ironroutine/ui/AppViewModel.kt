package com.hyeandev.ironroutine.ui

import android.app.Application
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hyeandev.ironroutine.BuildConfig
import com.hyeandev.ironroutine.data.Store
import com.hyeandev.ironroutine.data.UpdateChecker
import com.hyeandev.ironroutine.health.HealthWriter
import com.hyeandev.ironroutine.hr.HeartRateMonitor
import com.hyeandev.ironroutine.model.AppState
import com.hyeandev.ironroutine.model.Calories
import com.hyeandev.ironroutine.model.Draft
import com.hyeandev.ironroutine.model.ExerciseId
import com.hyeandev.ironroutine.model.ExerciseLog
import com.hyeandev.ironroutine.model.ExerciseState
import com.hyeandev.ironroutine.model.HrSample
import com.hyeandev.ironroutine.model.Kettlebell
import com.hyeandev.ironroutine.model.Program
import com.hyeandev.ironroutine.model.Progression
import com.hyeandev.ironroutine.model.SessionLog
import com.hyeandev.ironroutine.model.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.Year

data class Rest(val endMs: Long, val totalSec: Int)

class AppViewModel(private val app: Application) : AndroidViewModel(app) {

    private val store = Store(app.filesDir)
    private val _state = MutableStateFlow(store.load())
    val state: StateFlow<AppState> = _state.asStateFlow()

    val hr = HeartRateMonitor(app)
    val health = HealthWriter(app)

    private val hrBuffer = mutableListOf<HrSample>()

    private val _now = MutableStateFlow(System.currentTimeMillis())
    val now: StateFlow<Long> = _now.asStateFlow()

    private val _rest = MutableStateFlow<Rest?>(null)
    val rest: StateFlow<Rest?> = _rest.asStateFlow()

    private val _healthGranted = MutableStateFlow(false)
    val healthGranted: StateFlow<Boolean> = _healthGranted.asStateFlow()

    private val _result = MutableStateFlow<SessionLog?>(null)
    val result: StateFlow<SessionLog?> = _result.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _update = MutableStateFlow<UpdateChecker.Release?>(null)
    val update: StateFlow<UpdateChecker.Release?> = _update.asStateFlow()

    private var tone: ToneGenerator? = null

    init {
        if (_state.value.draft != null) hrBuffer.addAll(store.loadHr(Store.DRAFT_HR))

        viewModelScope.launch {
            hr.samples.collect { bpm ->
                if (_state.value.draft != null) {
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
                val r = _rest.value
                if (r != null && t >= r.endMs) {
                    _rest.value = null
                    alertRestDone()
                }
                delay(250)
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

    fun toast(msg: String) { _message.value = msg }
    fun clearMessage() { _message.value = null }

    // ───────── 운동 진행 ─────────

    fun setNextDay(day: String) = commit(_state.value.copy(nextDay = day))

    fun startWorkout() {
        val s = _state.value
        if (s.draft != null) return
        val day = s.nextDay
        val exercises = Program.workout(day).map { id ->
            val st = s.stateOf(id)
            ExerciseLog(id, st.weightKg, st.targetReps, List(Program.spec(id).sets) { null })
        }
        hrBuffer.clear()
        store.deleteHr(Store.DRAFT_HR)
        commit(s.copy(draft = Draft(System.currentTimeMillis(), day, exercises)))
        if (hr.state.value.status != HeartRateMonitor.Status.CONNECTED && s.settings.hrAddress != null) {
            connectHr()
        }
    }

    /** 세트 동그라미 탭: 빈칸 → 목표 횟수 → 하나씩 줄임 → 0 → 빈칸 */
    fun tapSet(exIndex: Int, setIndex: Int) {
        val s = _state.value
        val d = s.draft ?: return
        val ex = d.exercises[exIndex]
        val cur = ex.reps[setIndex]
        val next: Int? = when {
            cur == null -> ex.targetReps
            cur > 0 -> cur - 1
            else -> null
        }
        val reps = ex.reps.toMutableList().also { it[setIndex] = next }
        val exercises = d.exercises.toMutableList().also { it[exIndex] = ex.copy(reps = reps) }
        commit(s.copy(draft = d.copy(exercises = exercises)))
        persistDraftHr()

        if (next != null) {
            val ok = next >= ex.targetReps
            val sec = if (ok) s.settings.restSuccessSec else s.settings.restFailSec
            _rest.value = Rest(System.currentTimeMillis() + sec * 1000L, sec)
        } else {
            _rest.value = null
        }
    }

    fun changeWeight(exIndex: Int, up: Boolean) {
        val s = _state.value
        val d = s.draft ?: return
        val ex = d.exercises[exIndex]
        val w = if (up) Kettlebell.next(ex.weightKg) else Kettlebell.prev(ex.weightKg)
        val exercises = d.exercises.toMutableList().also { it[exIndex] = ex.copy(weightKg = w) }
        commit(s.copy(draft = d.copy(exercises = exercises)))
    }

    fun addRest(sec: Int) {
        val r = _rest.value ?: return
        _rest.value = r.copy(endMs = r.endMs + sec * 1000L, totalSec = r.totalSec + sec)
    }

    fun skipRest() { _rest.value = null }

    fun discardWorkout() {
        val s = _state.value
        _rest.value = null
        hrBuffer.clear()
        store.deleteHr(Store.DRAFT_HR)
        commit(s.copy(draft = null))
    }

    fun finishWorkout() {
        val s = _state.value
        val d = s.draft ?: return
        val end = System.currentTimeMillis()
        _rest.value = null

        val newStates = s.states.toMutableMap()
        val logs = d.exercises.map { ex ->
            val spec = Program.spec(ex.id)
            val planned = s.stateOf(ex.id)
            val changed = planned.weightKg != ex.weightKg
            val current = ExerciseState(ex.weightKg, ex.targetReps, if (changed) 0 else planned.failStreak)
            val r = Progression.evaluate(spec, current, ex.reps)
            newStates[ex.id] = r.next
            ex.copy(outcome = r.outcome)
        }

        val samples = hrBuffer.filter { it.t in d.startMs..end }
        val avg = samples.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()
        val max = samples.maxOfOrNull { it.bpm }
        val minutes = (end - d.startMs) / 60000.0
        val age = Year.now().value - s.settings.birthYear
        val kcal = avg?.let {
            Calories.activeKcal(it, s.settings.bodyWeightKg, s.settings.heightCm, age, minutes)
        }

        val log = SessionLog(d.startMs, end, d.day, logs, avg?.toInt(), max, kcal, hcSynced = false)
        store.saveHr(d.startMs.toString(), samples)
        store.deleteHr(Store.DRAFT_HR)
        hrBuffer.clear()

        commit(
            s.copy(
                states = newStates,
                history = listOf(log) + s.history,
                nextDay = Program.other(d.day),
                draft = null,
            )
        )
        _result.value = log
        sync(log)
    }

    fun dismissResult() { _result.value = null }

    fun deleteSession(startMs: Long) {
        val s = _state.value
        store.deleteHr(startMs.toString())
        commit(s.copy(history = s.history.filterNot { it.startMs == startMs }))
    }

    /** 설정 화면에서 현재 무게·목표 횟수 직접 조정 */
    fun adjustState(id: ExerciseId, weightUp: Boolean? = null, repsDelta: Int = 0) {
        val s = _state.value
        val spec = Program.spec(id)
        val cur = s.stateOf(id)
        val w = when (weightUp) {
            true -> Kettlebell.next(cur.weightKg)
            false -> Kettlebell.prev(cur.weightKg)
            null -> cur.weightKg
        }
        val r = (cur.targetReps + repsDelta * spec.repStep).coerceIn(spec.minReps, spec.maxReps)
        commit(s.copy(states = s.states + (id to ExerciseState(w, r, 0))))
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
            val ok = health.granted()
            _healthGranted.value = ok
            if (ok) syncPending()
        }
    }

    private fun syncPending() {
        _state.value.history.filter { !it.hcSynced }.take(20).forEach { sync(it, quiet = true) }
    }

    fun sync(log: SessionLog, quiet: Boolean = false) {
        viewModelScope.launch {
            if (!health.granted()) {
                _healthGranted.value = false
                if (!quiet) toast("헬스 커넥트가 연결 안 돼 있어서 앱에만 저장했어")
                return@launch
            }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    health.write(log, store.loadHr(log.startMs.toString()), summary(log))
                }.onFailure { it.printStackTrace() }.isSuccess
            }
            if (ok) {
                val s = _state.value
                commit(s.copy(history = s.history.map { if (it.startMs == log.startMs) it.copy(hcSynced = true) else it }))
                if (_result.value?.startMs == log.startMs) _result.value = _result.value?.copy(hcSynced = true)
                if (!quiet) toast("헬스 커넥트에 기록했어")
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

    // ───────── 기타 ─────────

    fun weekCount(): Int {
        val monday = LocalDate.now().with(java.time.DayOfWeek.MONDAY)
        val startMs = monday.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        return _state.value.history.count { it.startMs >= startMs }
    }

    private fun alertRestDone() {
        runCatching {
            val v: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
                app.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                app.getSystemService(Vibrator::class.java)
            }
            v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 350, 150, 350), -1))
        }
        runCatching {
            val t = tone ?: ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90).also { tone = it }
            t.startTone(ToneGenerator.TONE_PROP_BEEP2, 500)
        }
    }

    override fun onCleared() {
        tone?.release()
        hr.disconnect()
        super.onCleared()
    }

    companion object {
        fun summary(log: SessionLog): String = log.exercises.joinToString("\n") { e ->
            val side = if (e.id.perSide) "(좌우 각)" else ""
            "${e.id.label} ${e.weightKg}kg$side " + e.reps.joinToString("/") { it?.toString() ?: "-" }
        }
    }
}
