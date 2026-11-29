package com.hyeandev.ironroutine.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyeandev.ironroutine.BuildConfig
import com.hyeandev.ironroutine.hr.HeartRateMonitor
import com.hyeandev.ironroutine.model.AppState
import com.hyeandev.ironroutine.model.Draft
import com.hyeandev.ironroutine.model.ExerciseId
import com.hyeandev.ironroutine.model.Kettlebell
import com.hyeandev.ironroutine.model.Outcome
import com.hyeandev.ironroutine.model.Program
import com.hyeandev.ironroutine.model.Progression
import com.hyeandev.ironroutine.model.SessionLog
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val dateFmt = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)
private val dateTimeFmt = DateTimeFormatter.ofPattern("M/d (E) HH:mm", Locale.KOREAN)

private fun fmt(ms: Long, f: DateTimeFormatter) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(f)

private fun setsLine(id: ExerciseId, target: Int): String {
    val spec = Program.spec(id)
    return "${spec.sets}세트 × ${target}회" + if (id.perSide) " (좌우 각)" else ""
}

// ─────────────────────────── 오늘 ───────────────────────────

@Composable
fun HomeScreen(
    st: AppState,
    hr: HeartRateMonitor.State,
    healthOk: Boolean,
    weekCount: Int,
    hasUpdate: Boolean,
    onStart: () -> Unit,
    onSwapDay: () -> Unit,
    onConnectHr: () -> Unit,
    onDisconnectHr: () -> Unit,
    onHealth: () -> Unit,
    onUpdate: () -> Unit,
    padding: PaddingValues,
) {
    val day = st.nextDay
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Eyebrow("IRON ROUTINE")
                    Text(fmt(System.currentTimeMillis(), dateFmt), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("이번 주", color = Palette.Dim, fontSize = 12.sp)
                    Text(
                        "$weekCount / 3회",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (weekCount >= 3) Palette.Kb else Palette.Chalk,
                    )
                }
            }
        }
        if (hasUpdate) {
            item {
                Surface(shape = RoundedCornerShape(12.dp), color = Palette.Rest, onClick = onUpdate) {
                    Text("새 버전이 있어 — 눌러서 받기", Modifier.fillMaxWidth().padding(14.dp), fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Eyebrow("다음 운동")
                        Text("운동 $day", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Kb)
                    }
                    TextButton(onClick = onSwapDay) { Text("${Program.other(day)}로 바꾸기", color = Palette.Dim) }
                }
                Spacer(Modifier.height(10.dp))
                Program.workout(day).forEach { id ->
                    val s = st.stateOf(id)
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(id.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Text(setsLine(id, s.targetReps), color = Palette.Dim, fontSize = 13.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${s.weightKg}kg", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(Kettlebell.describe(s.weightKg), color = Palette.Dim, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("운동 시작", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            }
        }
        item { HrPanel(hr, onConnectHr, onDisconnectHr) }
        item {
            Panel {
                Eyebrow("헬스 커넥트")
                Spacer(Modifier.height(6.dp))
                if (healthOk) {
                    Text("연결됨 · 운동이 끝나면 자동으로 기록돼 (삼성헬스·구글 헬스로 전달)", fontSize = 14.sp)
                } else {
                    Text("연결하면 운동·심박·칼로리가 삼성헬스와 구글 헬스에도 남아", fontSize = 14.sp, color = Palette.Dim)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onHealth) { Text("헬스 커넥트 연결") }
                }
            }
        }
        st.history.firstOrNull()?.let { last ->
            item {
                Panel {
                    Eyebrow("지난 운동")
                    Spacer(Modifier.height(6.dp))
                    SessionSummary(last)
                }
            }
        }
    }
}

@Composable
fun HrPanel(hr: HeartRateMonitor.State, onConnect: () -> Unit, onDisconnect: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Eyebrow("심박계 · 폴라 H10")
                Spacer(Modifier.height(4.dp))
                Text(hrStatusText(hr), fontSize = 14.sp, color = Palette.Dim)
                hr.name?.let { Text(it, fontSize = 12.sp, color = Palette.Dim) }
            }
            if (hr.bpm != null) {
                Text("♥ ${hr.bpm}", color = Palette.Heart, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(8.dp))
        val busy = hr.status in listOf(
            HeartRateMonitor.Status.CONNECTED, HeartRateMonitor.Status.CONNECTING,
            HeartRateMonitor.Status.SCANNING, HeartRateMonitor.Status.RECONNECTING,
        )
        if (busy) OutlinedButton(onClick = onDisconnect) { Text("연결 끊기") }
        else OutlinedButton(onClick = onConnect) { Text("연결") }
    }
}

// ─────────────────────────── 운동 중 ───────────────────────────

@Composable
fun WorkoutScreen(
    draft: Draft,
    hr: HeartRateMonitor.State,
    now: Long,
    rest: Rest?,
    onTap: (Int, Int) -> Unit,
    onWeight: (Int, Boolean) -> Unit,
    onFinish: () -> Unit,
    onDiscard: () -> Unit,
    onAddRest: () -> Unit,
    onSkipRest: () -> Unit,
    onConnectHr: () -> Unit,
) {
    var confirmFinish by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        // 상단 바
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("운동 ${draft.day}", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Kb)
                Text(mmss((now - draft.startMs) / 1000), color = Palette.Dim, fontSize = 14.sp)
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Palette.Panel,
                onClick = { if (hr.status != HeartRateMonitor.Status.CONNECTED) onConnectHr() },
            ) {
                Text(
                    if (hr.bpm != null) "♥ ${hr.bpm}" else "♥ --",
                    Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    color = if (hr.bpm != null) Palette.Heart else Palette.Dim,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { confirmFinish = true }, shape = RoundedCornerShape(10.dp)) { Text("완료") }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(draft.exercises) { i, ex ->
                Panel {
                    Text(ex.id.label, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(ex.id.cue, color = Palette.Dim, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Stepper("${ex.weightKg}kg", { onWeight(i, false) }, { onWeight(i, true) })
                        Spacer(Modifier.width(10.dp))
                        Text(Kettlebell.describe(ex.weightKg), color = Palette.Dim, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("목표 " + setsLine(ex.id, ex.targetReps), fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        ex.reps.forEachIndexed { j, r -> SetCircle(r, ex.targetReps) { onTap(i, j) } }
                    }
                }
            }
            item {
                Text(
                    "동그라미를 누르면 목표 횟수로 기록 → 한 번 더 누를 때마다 1회씩 줄어. 기록하면 휴식 타이머가 시작돼.",
                    color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(4.dp),
                )
            }
            item {
                TextButton(onClick = { confirmDiscard = true }) { Text("이 운동 기록 버리기", color = Palette.Fail) }
            }
        }

        if (rest != null) {
            val left = ((rest.endMs - now) / 1000.0).let { kotlin.math.ceil(it).toLong() }
            Surface(color = Palette.Rest, contentColor = Color.White) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("휴식", fontSize = 16.sp, modifier = Modifier.padding(end = 10.dp))
                        Text(mmss(left), fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = onAddRest) { Text("+30초", color = Color.White) }
                        TextButton(onClick = onSkipRest) { Text("건너뛰기", color = Color.White) }
                    }
                    LinearProgressIndicator(
                        progress = { (left.toFloat() / rest.totalSec).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = Color.White,
                        trackColor = Color.White.copy(alpha = 0.25f),
                    )
                }
            }
        }
    }

    if (confirmFinish) {
        val missing = draft.exercises.sumOf { e -> e.reps.count { it == null } }
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text("운동 끝낼까?") },
            text = {
                Text(if (missing > 0) "기록 안 한 세트가 ${missing}개 있어. 안 한 세트는 미달로 처리돼." else "기록을 저장하고 다음 목표를 계산할게.")
            },
            confirmButton = { TextButton(onClick = { confirmFinish = false; onFinish() }) { Text("끝내기") } },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("계속하기") } },
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("기록을 버릴까?") },
            text = { Text("오늘 운동 기록이 저장되지 않고, 다음 목표도 그대로야.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onDiscard() }) { Text("버리기", color = Palette.Fail) } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("취소") } },
        )
    }
}

// ─────────────────────────── 결과 ───────────────────────────

@Composable
fun ResultScreen(log: SessionLog, st: AppState, onDone: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Eyebrow("운동 ${log.day} 완료")
            Text("수고했어", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Kb)
        }
        item {
            Panel {
                StatRow("시간", mmss((log.endMs - log.startMs) / 1000))
                log.avgHr?.let { StatRow("평균 심박", "$it bpm") }
                log.maxHr?.let { StatRow("최고 심박", "$it bpm") }
                log.activeKcal?.let { StatRow("활동 칼로리(추정)", "${it.roundToInt()} kcal") }
                StatRow("헬스 커넥트", if (log.hcSynced) "기록 완료" else "아직 안 보냄")
            }
        }
        items(log.exercises) { e ->
            val next = st.stateOf(e.id)
            Panel {
                Text(e.id.label, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("${e.weightKg}kg · " + e.reps.joinToString(" / ") { it?.toString() ?: "-" }, color = Palette.Dim)
                Spacer(Modifier.height(6.dp))
                val msg = when (e.outcome) {
                    Outcome.REPS_UP -> "성공 → 다음엔 ${next.weightKg}kg × ${next.targetReps}회"
                    Outcome.WEIGHT_UP -> "성공 → 무게 올림! 다음엔 ${next.weightKg}kg × ${next.targetReps}회 (${Kettlebell.describe(next.weightKg)})"
                    Outcome.MAXED -> "성공 · 이미 최대 무게(32kg)"
                    Outcome.REPEAT -> "목표 미달 → 같은 목표로 다시 (${next.failStreak}/${Progression.FAILS_BEFORE_DELOAD})"
                    Outcome.DELOAD -> "3번 연속 미달 → ${next.weightKg}kg × ${next.targetReps}회로 낮춤"
                    Outcome.SKIPPED, null -> "건너뜀 · 목표 그대로"
                }
                val good = e.outcome == Outcome.REPS_UP || e.outcome == Outcome.WEIGHT_UP || e.outcome == Outcome.MAXED
                Text(msg, color = if (good) Palette.Kb else Palette.Chalk, fontWeight = FontWeight.SemiBold)
            }
        }
        item {
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(12.dp)) {
                Text("확인", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, color = Palette.Dim, modifier = Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

// ─────────────────────────── 기록 ───────────────────────────

@Composable
fun SessionSummary(s: SessionLog) {
    Text(
        "${fmt(s.startMs, dateTimeFmt)} · 운동 ${s.day} · ${(s.endMs - s.startMs) / 60000}분",
        fontWeight = FontWeight.SemiBold,
    )
    val hrLine = listOfNotNull(
        s.avgHr?.let { "평균 ♥$it" },
        s.maxHr?.let { "최고 ♥$it" },
        s.activeKcal?.let { "약 ${it.roundToInt()}kcal" },
    ).joinToString(" · ")
    if (hrLine.isNotEmpty()) Text(hrLine, color = Palette.Heart, fontSize = 13.sp)
    Spacer(Modifier.height(4.dp))
    s.exercises.forEach { e ->
        Text(
            "${e.id.label} ${e.weightKg}kg  " + e.reps.joinToString("/") { it?.toString() ?: "-" },
            color = Palette.Dim, fontSize = 13.sp,
        )
    }
}

@Composable
fun HistoryScreen(
    st: AppState,
    healthOk: Boolean,
    onResync: (SessionLog) -> Unit,
    onDelete: (Long) -> Unit,
    padding: PaddingValues,
) {
    var toDelete by remember { mutableStateOf<SessionLog?>(null) }
    if (st.history.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            Text("아직 기록이 없어. 첫 운동을 시작해봐!", color = Palette.Dim)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Eyebrow("기록")
            Text("총 ${st.history.size}회", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        }
        items(st.history, key = { it.startMs }) { s ->
            Panel {
                SessionSummary(s)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (s.hcSynced) {
                        Text("헬스 커넥트 ✓", color = Palette.Ok, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    } else {
                        Box(Modifier.weight(1f)) {
                            TextButton(onClick = { onResync(s) }, enabled = healthOk) { Text("헬스 커넥트로 보내기") }
                        }
                    }
                    TextButton(onClick = { toDelete = s }) { Text("삭제", color = Palette.Dim) }
                }
            }
        }
    }
    toDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("이 기록을 지울까?") },
            text = { Text("앱 기록만 지워져. 이미 정해진 다음 목표와 헬스 커넥트에 보낸 기록은 그대로야.") },
            confirmButton = { TextButton(onClick = { onDelete(s.startMs); toDelete = null }) { Text("삭제", color = Palette.Fail) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("취소") } },
        )
    }
}

// ─────────────────────────── 설정 ───────────────────────────

@Composable
fun SettingsScreen(
    st: AppState,
    hr: HeartRateMonitor.State,
    healthOk: Boolean,
    onAdjust: (ExerciseId, Boolean?, Int) -> Unit,
    onSettings: (com.hyeandev.ironroutine.model.Settings.() -> com.hyeandev.ironroutine.model.Settings) -> Unit,
    onScanHr: () -> Unit,
    onForgetHr: () -> Unit,
    onHealth: () -> Unit,
    onCheckUpdate: () -> Unit,
    padding: PaddingValues,
) {
    val set = st.settings
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Eyebrow("설정")
            Text("프로그램과 기기", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        }
        item {
            Panel {
                Eyebrow("프로그램")
                Spacer(Modifier.height(6.dp))
                Text("주 3회, A와 B를 번갈아. 예) 월 A · 수 B · 금 A", fontSize = 14.sp)
                Text("A: 고블릿 스쿼트 · 원암 프레스 · 스윙", color = Palette.Dim, fontSize = 13.sp)
                Text("B: 고블릿 스쿼트 · 원암 로우 · 데드리프트", color = Palette.Dim, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "모든 세트를 목표 횟수로 성공하면 다음엔 1회씩(스윙은 2회) 늘리고, 최대 횟수(8회, 스윙 20회)를 넘으면 무게를 2kg 올려 5회부터 다시. 3번 연속 미달이면 목표를 낮춰.",
                    color = Palette.Dim, fontSize = 13.sp,
                )
            }
        }
        item {
            Panel {
                Eyebrow("현재 무게 · 목표 횟수")
                Spacer(Modifier.height(4.dp))
                Program.specs.keys.forEach { id ->
                    val s = st.stateOf(id)
                    Text(id.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Stepper("${s.weightKg}kg", { onAdjust(id, false, 0) }, { onAdjust(id, true, 0) })
                        Spacer(Modifier.width(12.dp))
                        Stepper("${s.targetReps}회", { onAdjust(id, null, -1) }, { onAdjust(id, null, 1) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("만들 수 있는 무게: ${Kettlebell.weights.joinToString(", ")}kg", color = Palette.Dim, fontSize = 12.sp)
            }
        }
        item {
            Panel {
                Eyebrow("휴식 타이머")
                SettingRow("성공한 세트 뒤") { Stepper(mmss(set.restSuccessSec.toLong()), { onSettings { copy(restSuccessSec = (restSuccessSec - 15).coerceAtLeast(15)) } }, { onSettings { copy(restSuccessSec = restSuccessSec + 15) } }) }
                SettingRow("미달 세트 뒤") { Stepper(mmss(set.restFailSec.toLong()), { onSettings { copy(restFailSec = (restFailSec - 15).coerceAtLeast(15)) } }, { onSettings { copy(restFailSec = restFailSec + 15) } }) }
            }
        }
        item {
            Panel {
                Eyebrow("칼로리 추정용 신체 정보")
                SettingRow("체중") { Stepper("${set.bodyWeightKg.roundToInt()}kg", { onSettings { copy(bodyWeightKg = (bodyWeightKg - 1).coerceAtLeast(40.0)) } }, { onSettings { copy(bodyWeightKg = bodyWeightKg + 1) } }) }
                SettingRow("키") { Stepper("${set.heightCm}cm", { onSettings { copy(heightCm = heightCm - 1) } }, { onSettings { copy(heightCm = heightCm + 1) } }) }
                SettingRow("출생연도") { Stepper("${set.birthYear}", { onSettings { copy(birthYear = birthYear - 1) } }, { onSettings { copy(birthYear = birthYear + 1) } }) }
                Text("심박 기반 공식(Keytel)으로 계산한 추정치야.", color = Palette.Dim, fontSize = 12.sp)
            }
        }
        item {
            Panel {
                Eyebrow("심박계")
                Spacer(Modifier.height(6.dp))
                Text(set.hrName?.let { "저장된 기기: $it" } ?: "저장된 기기 없음", fontSize = 14.sp)
                Text(hrStatusText(hr), color = Palette.Dim, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(onClick = onScanHr) { Text("새로 찾기") }
                    if (set.hrAddress != null) OutlinedButton(onClick = onForgetHr) { Text("기기 잊기") }
                }
            }
        }
        item {
            Panel {
                Eyebrow("헬스 커넥트")
                Spacer(Modifier.height(6.dp))
                Text(if (healthOk) "연결됨 (운동 세션 · 심박 · 활동 칼로리 쓰기)" else "연결 안 됨", fontSize = 14.sp)
                if (!healthOk) {
                    OutlinedButton(onClick = onHealth, modifier = Modifier.padding(top = 8.dp)) { Text("연결하기") }
                }
                Text("삼성헬스: 삼성헬스 앱 › 설정 › 헬스 커넥트에서 데이터 동기화를 켜야 보여.", color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        item {
            Panel {
                Eyebrow("앱")
                Spacer(Modifier.height(6.dp))
                Text("버전 v${BuildConfig.VERSION_NAME}", fontSize = 14.sp)
                OutlinedButton(onClick = onCheckUpdate, modifier = Modifier.padding(top = 8.dp)) { Text("업데이트 확인") }
            }
        }
    }
}

@Composable
private fun SettingRow(label: String, control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), fontSize = 14.sp)
        control()
    }
}

