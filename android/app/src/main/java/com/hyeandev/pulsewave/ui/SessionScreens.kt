package com.hyeandev.pulsewave.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyeandev.pulsewave.hr.HeartRateMonitor
import com.hyeandev.pulsewave.model.Draft
import com.hyeandev.pulsewave.model.HeartRate
import com.hyeandev.pulsewave.model.Level
import com.hyeandev.pulsewave.model.Move
import com.hyeandev.pulsewave.model.Plan
import com.hyeandev.pulsewave.model.Program
import com.hyeandev.pulsewave.model.Rpe
import com.hyeandev.pulsewave.model.SegType
import com.hyeandev.pulsewave.model.Segment

fun zoneColor(z: HeartRate.Zone): Color = when (z) {
    HeartRate.Zone.LOW -> Palette.Rest
    HeartRate.Zone.TARGET -> Palette.Ok
    HeartRate.Zone.HIGH -> Palette.Fail
}

@Composable
fun HrPill(hr: HeartRateMonitor.State, hrMax: Int, onConnect: () -> Unit, dark: Boolean = false) {
    val bpm = hr.bpm
    val zone = bpm?.let { HeartRate.zone(it, hrMax) }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (dark) Color.Black.copy(alpha = 0.7f) else Palette.Panel,
        onClick = { if (hr.status != HeartRateMonitor.Status.CONNECTED) onConnect() },
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (bpm != null) "♥ $bpm" else "♥ --", fontSize = 22.sp, fontWeight = FontWeight.Bold,
                color = if (bpm != null) Palette.Heart else Palette.Dim)
            if (bpm != null && zone != null) {
                Spacer(Modifier.width(8.dp))
                Box(Modifier.clip(RoundedCornerShape(6.dp)).background(zoneColor(zone)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Text("${HeartRate.pct(bpm, hrMax)}% ${zone.label}", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ─────────────────────────── 세션 진행 ───────────────────────────

@Composable
fun SessionScreen(
    draft: Draft,
    now: Long,
    hr: HeartRateMonitor.State,
    hrMax: Int,
    suggestion: (Move, Int) -> Int?,
    onRep: (Int, Int?) -> Unit,
    onPause: () -> Unit,
    onSkip: () -> Unit,
    onFinish: () -> Unit,
    onConnectHr: () -> Unit,
) {
    val level = Program.level(draft.level)
    val plan = remember(draft.level, draft.warmup) { Plan.build(level, warmup = draft.warmup) }
    val el = draft.elapsedMs(now)
    val idx = Plan.indexAt(plan, el).coerceAtMost(plan.size - 1)
    val seg = plan[idx]
    val remain = ((seg.endSec * 1000L - el + 999) / 1000).coerceAtLeast(0)
    val paused = draft.pauseStartMs != null
    var confirmFinish by remember { mutableStateOf(false) }

    val (bg, fg) = when (seg.type) {
        SegType.WORK -> Palette.Kb to Color.Black
        SegType.REST, SegType.ROUND_REST -> Palette.Rest to Color.White
        else -> Palette.Bg to Palette.Chalk
    }

    Column(Modifier.fillMaxSize().background(bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(level.name + " · ${draft.weightKg}kg", color = fg, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("${mmss(el / 1000)} / ${mmss(Plan.totalSec(plan).toLong())}", color = fg.copy(alpha = 0.7f), fontSize = 13.sp)
            }
            HrPill(hr, hrMax, onConnectHr, dark = seg.type != SegType.WARMUP && seg.type != SegType.COOLDOWN)
        }

        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val (title, sub) = segmentText(seg, level, plan, idx)
            Text(title, color = fg, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(
                if (paused) "일시정지" else remain.toString(),
                color = fg,
                fontSize = if (paused) 56.sp else 120.sp,
                fontWeight = FontWeight.Black,
            )
            if (seg.type == SegType.WORK) {
                val m = level.moveAt(seg.interval)
                Text(m.label, color = fg, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                Text(m.cue, color = fg.copy(alpha = 0.75f), fontSize = 14.sp, textAlign = TextAlign.Center)
            } else {
                Text(sub, color = fg.copy(alpha = 0.85f), fontSize = 16.sp, textAlign = TextAlign.Center)
            }

            // 휴식 중: 방금 끝난 구간 횟수 입력
            if ((seg.type == SegType.REST || seg.type == SegType.ROUND_REST) && seg.interval >= 0) {
                Spacer(Modifier.height(20.dp))
                val m = level.moveAt(seg.interval)
                val cur = draft.reps.getOrNull(seg.interval)
                val sug = suggestion(m, level.workSec)
                RepInput(m.label, cur, sug, light = true) { onRep(seg.interval, it) }
            }
        }

        // 구간 진행 점
        IntervalDots(level, draft.reps, if (seg.type == SegType.WORK) seg.interval else -1, fg)

        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) { Text(if (paused) "계속" else "일시정지", color = fg) }
            OutlinedButton(onClick = onSkip, modifier = Modifier.weight(1f)) { Text("건너뛰기", color = fg) }
            OutlinedButton(onClick = { confirmFinish = true }, modifier = Modifier.weight(1f)) { Text("끝내기", color = fg) }
        }
    }

    if (confirmFinish) {
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text("여기서 끝낼까?") },
            text = { Text("기록 정리 화면으로 넘어가. 마지막 운동 구간 전에 끝내면 '중도 종료'로 처리돼.") },
            confirmButton = { TextButton(onClick = { confirmFinish = false; onFinish() }) { Text("끝내기") } },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("계속하기") } },
        )
    }
}

private fun segmentText(seg: Segment, level: Level, plan: List<Segment>, idx: Int): Pair<String, String> {
    val nextWork = plan.drop(idx + 1).firstOrNull { it.type == SegType.WORK }
    val nextLabel = nextWork?.let { "다음: " + level.moveAt(it.interval).label } ?: ""
    val roundInfo = "${seg.round + 1}/${level.rounds}바퀴"
    return when (seg.type) {
        SegType.WARMUP -> "준비운동" to "동적 스트레칭 4분 + 가벼운 스윙 1분\n$nextLabel"
        SegType.WORK -> "운동 · $roundInfo · ${seg.interval % level.intervalsPerRound + 1}/${level.intervalsPerRound}" to ""
        SegType.REST -> "휴식" to nextLabel
        SegType.ROUND_REST -> "바퀴 사이 휴식" to "${seg.round + 2}/${level.rounds}바퀴 준비 · $nextLabel"
        SegType.COOLDOWN -> "정리운동" to "정적 스트레칭 + 깊은 호흡"
    }
}

@Composable
fun RepInput(label: String, value: Int?, suggestion: Int?, light: Boolean, onChange: (Int?) -> Unit) {
    val fg = if (light) Color.White else Palette.Chalk
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("방금 $label 몇 회?", color = fg, fontSize = 15.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundBtn("−", fg) { onChange(((value ?: suggestion ?: 1) - 1).coerceAtLeast(0)) }
            Text(
                value?.toString() ?: suggestion?.toString() ?: "–",
                color = if (value != null) fg else fg.copy(alpha = 0.4f),
                fontSize = 48.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.width(110.dp),
                textAlign = TextAlign.Center,
            )
            RoundBtn("+", fg) { onChange((value ?: suggestion ?: -1) + 1) }
        }
        if (value == null && suggestion != null) {
            TextButton(onClick = { onChange(suggestion) }) { Text("지난번처럼 ${suggestion}회 ✓", color = fg) }
        }
    }
}

@Composable
private fun RoundBtn(label: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(56.dp).clip(CircleShape).border(2.dp, color.copy(alpha = 0.6f), CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = color, fontSize = 28.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun IntervalDots(level: Level, reps: List<Int?>, current: Int, fg: Color) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (r in 0 until level.rounds) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${r + 1}", color = fg.copy(alpha = 0.6f), fontSize = 11.sp, modifier = Modifier.width(14.dp))
                for (k in 0 until level.intervalsPerRound) {
                    val i = r * level.intervalsPerRound + k
                    val v = reps.getOrNull(i)
                    val bgc = when {
                        i == current -> fg
                        v != null -> fg.copy(alpha = 0.55f)
                        else -> fg.copy(alpha = 0.15f)
                    }
                    Box(Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(5.dp)).background(bgc), contentAlignment = Alignment.Center) {
                        if (v != null) Text("$v", fontSize = 11.sp, color = if (i == current) Palette.Bg else Palette.Bg, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// ─────────────────────────── 기록 정리 ───────────────────────────

@Composable
fun ReviewScreen(
    draft: Draft,
    suggestion: (Move, Int) -> Int?,
    onRep: (Int, Int?) -> Unit,
    onSave: (Int) -> Unit,
    onResume: () -> Unit,
    onDiscard: () -> Unit,
) {
    val level = Program.level(draft.level)
    var rpe by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Eyebrow("기록 정리")
            Text("${level.name} · ${draft.weightKg}kg", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Kb)
            Text("시간 ${mmss(draft.elapsedMs(draft.finishedMs ?: 0) / 1000)}", color = Palette.Dim)
        }
        item {
            Panel {
                Eyebrow("구간별 횟수 · 칸을 눌러 고치기")
                Spacer(Modifier.height(8.dp))
                Program.moves.forEach { m ->
                    Text(m.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                        (0 until level.totalIntervals).filter { level.moveAt(it) == m }.forEach { i ->
                            val v = draft.reps.getOrNull(i)
                            Box(
                                Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                                    .background(if (v != null) Palette.Kb else Color.Transparent)
                                    .border(1.dp, if (v != null) Palette.Kb else Palette.Line, RoundedCornerShape(10.dp))
                                    .clickable { editing = i },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(v?.toString() ?: "–", color = if (v != null) Color.Black else Palette.Dim, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        item {
            Panel {
                Eyebrow("오늘 전체 체감 강도 (1~10)")
                Spacer(Modifier.height(8.dp))
                for (row in listOf(1..5, 6..10)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                        row.forEach { v ->
                            val sel = rpe == v
                            Box(
                                Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) Palette.Kb else Palette.Bg)
                                    .border(1.dp, if (sel) Palette.Kb else Palette.Line, RoundedCornerShape(10.dp))
                                    .clickable { rpe = v },
                                contentAlignment = Alignment.Center,
                            ) { Text("$v", color = if (sel) Color.Black else Palette.Chalk, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                        }
                    }
                }
                Text(rpe?.let { "$it · ${Rpe.label(it)}" } ?: "1~4 쉬움 · 5~6 적당함 · 7~8 힘듦 · 9~10 매우 힘듦",
                    color = if (rpe != null) Palette.Chalk else Palette.Dim, fontSize = 13.sp)
            }
        }
        item {
            Button(
                onClick = { rpe?.let(onSave) },
                enabled = rpe != null,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(12.dp),
            ) { Text(if (rpe == null) "체감 강도를 골라줘" else "저장", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onResume) { Text("이어서 하기") }
                TextButton(onClick = { confirmDiscard = true }) { Text("기록 버리기", color = Palette.Fail) }
            }
        }
    }

    editing?.let { i ->
        val m = level.moveAt(i)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("${level.roundOf(i) + 1}바퀴 · ${m.label}") },
            text = { RepInput(m.label, draft.reps.getOrNull(i), suggestion(m, level.workSec), light = false) { onRep(i, it) } },
            confirmButton = { TextButton(onClick = { editing = null }) { Text("확인") } },
            dismissButton = { TextButton(onClick = { onRep(i, null); editing = null }) { Text("비우기") } },
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("기록을 버릴까?") },
            text = { Text("오늘 기록이 저장되지 않고 레벨도 그대로야.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onDiscard() }) { Text("버리기", color = Palette.Fail) } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("취소") } },
        )
    }
}

