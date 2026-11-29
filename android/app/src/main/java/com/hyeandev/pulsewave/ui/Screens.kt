package com.hyeandev.pulsewave.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.hyeandev.pulsewave.BuildConfig
import com.hyeandev.pulsewave.hr.HeartRateMonitor
import com.hyeandev.pulsewave.model.AppState
import com.hyeandev.pulsewave.model.Kettlebell
import com.hyeandev.pulsewave.model.Outcome
import com.hyeandev.pulsewave.model.Plan
import com.hyeandev.pulsewave.model.Program
import com.hyeandev.pulsewave.model.Progression
import com.hyeandev.pulsewave.model.Rpe
import com.hyeandev.pulsewave.model.SessionLog
import com.hyeandev.pulsewave.model.Settings
import java.time.Instant
import java.time.Year
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateFmt = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)
private val dateTimeFmt = DateTimeFormatter.ofPattern("M/d (E) HH:mm", Locale.KOREAN)
private fun fmt(ms: Long, f: DateTimeFormatter) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(f)

// ─────────────────────────── 오늘 ───────────────────────────

@Composable
fun HomeScreen(
    st: AppState,
    hr: HeartRateMonitor.State,
    healthOk: Boolean,
    week: Pair<Int, Boolean>,
    hasUpdate: Boolean,
    onStart: () -> Unit,
    onWeight: (Boolean) -> Unit,
    onConnectHr: () -> Unit,
    onDisconnectHr: () -> Unit,
    onHealth: () -> Unit,
    onUpdate: () -> Unit,
    padding: PaddingValues,
) {
    val p = st.progress
    val level = Program.level(p.level)
    val minutes = Plan.totalSec(Plan.build(level, warmup = st.settings.warmup)) / 60
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Eyebrow("PULSE WAVE")
            Text(fmt(System.currentTimeMillis(), dateFmt), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        }
        if (hasUpdate) {
            item {
                Surface(shape = RoundedCornerShape(12.dp), color = Palette.Rest, onClick = onUpdate) {
                    Text("새 버전이 있어 — 눌러서 받기", Modifier.fillMaxWidth().padding(14.dp), fontWeight = FontWeight.Bold)
                }
            }
        }
        item { WeekPanel(week.first, st.settings.weeklyGoalMin, week.second) }
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Eyebrow("오늘 세션 · 레벨 ${level.id}/${Program.maxLevel}")
                        Text(level.name, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Kb)
                    }
                    Text("약 ${minutes}분", color = Palette.Dim)
                }
                Text(level.format, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                Text(level.intensity, color = Palette.Dim, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Program.moves.forEachIndexed { i, m ->
                    Text("${i + 1}. ${m.label}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 3.dp))
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Stepper("${p.weightKg}kg", { onWeight(false) }, { onWeight(true) })
                    Spacer(Modifier.width(10.dp))
                    Text(Kettlebell.describe(p.weightKg), color = Palette.Dim, fontSize = 13.sp)
                }
                Text("한 세션은 무게 하나로. 휴식이 짧아서 추를 바꿀 시간이 없어.", color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("시작", fontSize = 19.sp, fontWeight = FontWeight.Bold) }
                Text(levelHint(st), color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
        item { HrPanel(hr, onConnectHr, onDisconnectHr) }
        if (!healthOk) {
            item {
                Panel {
                    Eyebrow("헬스 커넥트")
                    Spacer(Modifier.height(6.dp))
                    Text("연결하면 운동·심박이 삼성헬스와 구글 헬스에 남고, 걷기까지 합친 주간 운동 시간을 볼 수 있어", fontSize = 14.sp, color = Palette.Dim)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onHealth) { Text("헬스 커넥트 연결") }
                }
            }
        }
        st.history.firstOrNull()?.let { last ->
            item {
                Panel {
                    Eyebrow("지난 세션")
                    Spacer(Modifier.height(6.dp))
                    SessionSummary(last)
                }
            }
        }
    }
}

private fun levelHint(st: AppState): String {
    val p = st.progress
    if (p.level >= Program.maxLevel) return "체감 강도 6 이하로 ${Progression.STREAK}번 연속이면 무게 +2kg"
    val gate = p.level + 1 == Program.maxLevel && p.sessions < Program.MIN_SESSIONS_BEFORE_HIIT
    return if (gate) "타바타는 누적 ${Program.MIN_SESSIONS_BEFORE_HIIT}세션부터 (지금 ${p.sessions}세션)"
    else "체감 강도 6 이하로 끝까지 ${Progression.STREAK}번 연속이면 다음 레벨 (${p.easyStreak}/${Progression.STREAK})"
}

@Composable
fun WeekPanel(minutes: Int, goal: Int, includesOthers: Boolean) {
    Panel {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Eyebrow("이번 주 운동 시간")
                Text(if (includesOthers) "걷기 등 헬스 커넥트 기록 포함" else "이 앱 기록만", color = Palette.Dim, fontSize = 12.sp)
            }
            Text("$minutes", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = if (minutes >= goal) Palette.Kb else Palette.Chalk)
            Text(" / ${goal}분", color = Palette.Dim, modifier = Modifier.padding(bottom = 4.dp))
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { (minutes.toFloat() / goal).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp),
            color = Palette.Kb,
            trackColor = Palette.Line,
        )
        Text("케틀벨 안 하는 날은 걷기로 채우기", color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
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
            if (hr.bpm != null) Text("♥ ${hr.bpm}", color = Palette.Heart, fontSize = 26.sp, fontWeight = FontWeight.Bold)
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

// ─────────────────────────── 결과 ───────────────────────────

@Composable
fun ResultScreen(log: SessionLog, st: AppState, onDone: () -> Unit) {
    val next = st.progress
    val nextLevel = Program.level(next.level)
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Eyebrow("${Program.level(log.level).name} · ${log.weightKg}kg")
            Text(if (log.completed) "완주!" else "수고했어", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Kb)
        }
        item {
            Panel {
                val msg = when (log.outcome) {
                    Outcome.LEVEL_UP -> "다음 세션부터 레벨 업 → ${nextLevel.name}"
                    Outcome.WEIGHT_UP -> "무게 올림 → ${next.weightKg}kg (${Kettlebell.describe(next.weightKg)}), ${nextLevel.name}부터"
                    Outcome.LEVEL_DOWN -> "2번 연속 힘들었어 → ${nextLevel.name}로 한 단계 낮춤"
                    Outcome.WAIT_GATE -> "준비는 됐는데, 타바타는 누적 ${Program.MIN_SESSIONS_BEFORE_HIIT}세션부터 (지금 ${next.sessions})"
                    Outcome.MAXED -> "최대 무게·최고 레벨 유지"
                    Outcome.STAY, null -> "다음에도 ${nextLevel.name} (쉬움 연속 ${next.easyStreak}/${Progression.STREAK})"
                }
                Text(msg, fontWeight = FontWeight.Bold, color = if (log.outcome == Outcome.LEVEL_UP || log.outcome == Outcome.WEIGHT_UP) Palette.Kb else Palette.Chalk)
            }
        }
        item {
            Panel {
                StatRow("시간", mmss((log.endMs - log.startMs) / 1000))
                StatRow("체감 강도", "${log.rpe}/10 · ${Rpe.label(log.rpe)}")
                log.avgHr?.let { StatRow("평균 심박", "$it bpm") }
                log.maxHr?.let { StatRow("최고 심박", "$it bpm") }
                log.targetZonePct?.let { StatRow("목표 구간(60~80%)", "$it%") }
                StatRow("헬스 커넥트", if (log.hcSynced) "기록 완료" else "아직 안 보냄")
            }
        }
        item {
            Panel {
                Eyebrow("동작별 총 횟수")
                Program.moves.forEach { m -> StatRow(m.label, "${log.repsOf(m)}회") }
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
    Text("${fmt(s.startMs, dateTimeFmt)} · ${Program.level(s.level).name} · ${s.weightKg}kg · ${s.minutes}분", fontWeight = FontWeight.SemiBold)
    val line = listOfNotNull(
        s.avgHr?.let { "평균 ♥$it" },
        s.maxHr?.let { "최고 ♥$it" },
        s.targetZonePct?.let { "목표구간 $it%" },
        "체감 ${s.rpe}",
        if (!s.completed) "중도 종료" else null,
    ).joinToString(" · ")
    Text(line, color = Palette.Heart, fontSize = 13.sp)
    Text(Program.moves.joinToString("  ") { "${it.label.take(5)} ${s.repsOf(it)}" }, color = Palette.Dim, fontSize = 12.sp)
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
            Text("아직 기록이 없어. 첫 세션을 시작해봐!", color = Palette.Dim)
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
            Text("총 ${st.history.size}세션", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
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
            text = { Text("앱 기록만 지워져. 레벨과 헬스 커넥트에 보낸 기록은 그대로야.") },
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
    onLevel: (Int) -> Unit,
    onWeight: (Boolean) -> Unit,
    onSettings: (Settings.() -> Settings) -> Unit,
    onScanHr: () -> Unit,
    onForgetHr: () -> Unit,
    onHealth: () -> Unit,
    onCheckUpdate: () -> Unit,
    padding: PaddingValues,
) {
    val set = st.settings
    val year = Year.now().value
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
                Eyebrow("프로그램 · 주 3회 + 걷기")
                Spacer(Modifier.height(6.dp))
                Program.levels.forEach { l ->
                    val cur = l.id == st.progress.level
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text("${l.id}. ${l.name}", modifier = Modifier.width(96.dp), fontWeight = if (cur) FontWeight.Bold else FontWeight.Normal, color = if (cur) Palette.Kb else Palette.Chalk, fontSize = 14.sp)
                        Text("${l.workSec}:${l.restSec} × ${l.intervalsPerRound}구간 × ${l.rounds}바퀴", color = if (cur) Palette.Kb else Palette.Dim, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "세션이 끝나면 체감 강도(1~10)를 고르고, 6 이하로 끝까지 2번 연속이면 레벨 업, 9 이상이나 중도 종료가 2번 연속이면 한 단계 내려가. 타바타(레벨 5)는 누적 12세션부터. 레벨 5까지 쉬워지면 무게 +2kg 하고 레벨 3부터 다시.",
                    color = Palette.Dim, fontSize = 13.sp,
                )
                SettingRow("현재 레벨") { Stepper("${st.progress.level}", { onLevel(-1) }, { onLevel(1) }) }
                SettingRow("케틀벨 무게") { Stepper("${st.progress.weightKg}kg", { onWeight(false) }, { onWeight(true) }) }
                SettingRow("준비·정리운동 5분씩") { Toggle(set.warmup) { onSettings { copy(warmup = it) } } }
                SettingRow("구간 전환 소리") { Toggle(set.sound) { onSettings { copy(sound = it) } } }
            }
        }
        item {
            Panel {
                Eyebrow("심박 기준")
                val auto = set.hrMaxManual == null
                SettingRow("최대심박") {
                    Stepper("${set.hrMax(year)}", { onSettings { copy(hrMaxManual = hrMax(year) - 1) } }, { onSettings { copy(hrMaxManual = hrMax(year) + 1) } })
                }
                Text(
                    if (auto) "나이로 추정한 값(208 − 0.7×나이). 알고 있는 값이 있으면 바꿔줘."
                    else "직접 입력한 값",
                    color = Palette.Dim, fontSize = 12.sp,
                )
                if (!auto) TextButton(onClick = { onSettings { copy(hrMaxManual = null) } }) { Text("나이 추정값으로 되돌리기") }
                SettingRow("출생연도") { Stepper("${set.birthYear}", { onSettings { copy(birthYear = birthYear - 1) } }, { onSettings { copy(birthYear = birthYear + 1) } }) }
                Text("목표 구간 = 최대심박의 60~80% (${set.hrMax(year) * 60 / 100}~${set.hrMax(year) * 80 / 100} bpm)", color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        item {
            Panel {
                Eyebrow("주간 운동 시간 목표")
                SettingRow("목표") { Stepper("${set.weeklyGoalMin}분", { onSettings { copy(weeklyGoalMin = (weeklyGoalMin - 10).coerceAtLeast(30)) } }, { onSettings { copy(weeklyGoalMin = weeklyGoalMin + 10) } }) }
                Text("150분에서 시작해 200~300분까지 늘리는 걸 권장(ACSM).", color = Palette.Dim, fontSize = 12.sp)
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
                Text(if (healthOk) "연결됨 (운동 세션·심박 쓰기, 운동 세션 읽기)" else "연결 안 됨", fontSize = 14.sp)
                OutlinedButton(onClick = onHealth, modifier = Modifier.padding(top = 8.dp)) { Text(if (healthOk) "권한 다시 확인" else "연결하기") }
                Text("삼성헬스: 삼성헬스 › 설정 › 헬스 커넥트에서 권한을 주고, 삼성 계정 동기화도 켜야 보여.", color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        item {
            Panel {
                Eyebrow("앱")
                Spacer(Modifier.height(6.dp))
                Text("Pulse Wave v${BuildConfig.VERSION_NAME}", fontSize = 14.sp)
                OutlinedButton(onClick = onCheckUpdate, modifier = Modifier.padding(top = 8.dp)) { Text("업데이트 확인") }
            }
        }
    }
}

@Composable
private fun Toggle(value: Boolean, onChange: (Boolean) -> Unit) {
    Switch(
        checked = value,
        onCheckedChange = onChange,
        colors = SwitchDefaults.colors(checkedTrackColor = Palette.Kb, checkedThumbColor = Color.Black),
    )
}

@Composable
private fun SettingRow(label: String, control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), fontSize = 14.sp)
        control()
    }
}
