package com.hyeandev.ironroutine.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyeandev.ironroutine.hr.HeartRateMonitor

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Palette.Panel,
        border = BorderStroke(1.dp, Palette.Line),
    ) {
        Column(Modifier.padding(18.dp), content = content)
    }
}

@Composable
fun Eyebrow(text: String) {
    Text(text, color = Palette.Dim, fontSize = 12.sp, letterSpacing = 2.sp)
}

/** 세트 동그라미. reps == null 이면 아직 안 함. */
@Composable
fun SetCircle(reps: Int?, target: Int, onClick: () -> Unit) {
    val (bg, fg, border) = when {
        reps == null -> Triple(Color.Transparent, Palette.Dim, Palette.Line)
        reps >= target -> Triple(Palette.Kb, Color.Black, Palette.Kb)
        else -> Triple(Palette.Fail, Color.White, Palette.Fail)
    }
    Box(
        modifier = Modifier
            .size(54.dp)
            .clip(CircleShape)
            .background(bg)
            .border(2.dp, border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = (reps ?: target).toString(),
            color = fg,
            fontSize = 20.sp,
            fontWeight = if (reps == null) FontWeight.Normal else FontWeight.Bold,
        )
    }
}

@Composable
fun Stepper(value: String, onMinus: () -> Unit, onPlus: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SmallBtn("−", onMinus)
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.widthIn(min = 64.dp), textAlign = TextAlign.Center)
        SmallBtn("+", onPlus)
    }
}

@Composable
fun SmallBtn(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.size(width = 44.dp, height = 36.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        border = BorderStroke(1.dp, Palette.Line),
    ) { Text(label, fontSize = 18.sp, color = Palette.Chalk) }
}

fun hrStatusText(s: HeartRateMonitor.State): String = when (s.status) {
    HeartRateMonitor.Status.IDLE -> "연결 안 됨"
    HeartRateMonitor.Status.SCANNING -> "심박계 찾는 중… (H10을 가슴에 차고 젖은 상태로)"
    HeartRateMonitor.Status.CONNECTING -> "연결 중…"
    HeartRateMonitor.Status.RECONNECTING -> "다시 연결 중…"
    HeartRateMonitor.Status.CONNECTED -> if (s.bpm == null) "연결됨 · 심박 기다리는 중" else "연결됨"
    HeartRateMonitor.Status.BT_OFF -> "블루투스가 꺼져 있어"
    HeartRateMonitor.Status.NOT_FOUND -> "심박계를 못 찾았어"
    HeartRateMonitor.Status.NO_BT -> "블루투스를 쓸 수 없는 기기"
}

fun mmss(totalSec: Long): String {
    val s = totalSec.coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
