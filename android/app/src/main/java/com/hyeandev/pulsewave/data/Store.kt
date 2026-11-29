package com.hyeandev.pulsewave.data

import com.hyeandev.pulsewave.model.AppState
import com.hyeandev.pulsewave.model.Draft
import com.hyeandev.pulsewave.model.HrSample
import com.hyeandev.pulsewave.model.Move
import com.hyeandev.pulsewave.model.Outcome
import com.hyeandev.pulsewave.model.Progress
import com.hyeandev.pulsewave.model.SessionLog
import com.hyeandev.pulsewave.model.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 앱 내부 저장소에 JSON으로 보관. 심박 샘플은 세션별 CSV 파일로 따로. */
class Store(private val dir: File) {
    private val stateFile = File(dir, "state.json")
    private val hrDir = File(dir, "hr").apply { mkdirs() }

    fun load(): AppState = try {
        if (stateFile.exists()) Codec.decode(stateFile.readText()) else AppState.initial()
    } catch (e: Exception) {
        runCatching { stateFile.copyTo(File(dir, "state.corrupt.${System.currentTimeMillis()}.json"), true) }
        AppState.initial()
    }

    @Synchronized
    fun save(s: AppState) {
        val tmp = File(dir, "state.json.tmp")
        tmp.writeText(Codec.encode(s))
        if (!tmp.renameTo(stateFile)) {
            stateFile.writeText(tmp.readText())
            tmp.delete()
        }
    }

    @Synchronized
    fun saveHr(key: String, samples: List<HrSample>) {
        File(hrDir, "$key.csv").writeText(samples.joinToString("\n") { "${it.t},${it.bpm}" })
    }

    fun loadHr(key: String): List<HrSample> {
        val f = File(hrDir, "$key.csv")
        if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull { line ->
            val p = line.split(',')
            val t = p.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            val b = p.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
            HrSample(t, b)
        }
    }

    fun deleteHr(key: String) {
        File(hrDir, "$key.csv").delete()
    }

    companion object {
        const val DRAFT_HR = "draft"
    }
}

object Codec {
    fun encode(s: AppState): String = JSONObject().apply {
        put("v", 2)
        put("settings", JSONObject().apply {
            put("birthYear", s.settings.birthYear)
            s.settings.hrMaxManual?.let { put("hrMaxManual", it) }
            put("weeklyGoalMin", s.settings.weeklyGoalMin)
            put("sound", s.settings.sound)
            put("warmup", s.settings.warmup)
            s.settings.hrAddress?.let { put("hrAddress", it) }
            s.settings.hrName?.let { put("hrName", it) }
        })
        put("progress", JSONObject().apply {
            put("level", s.progress.level)
            put("weightKg", s.progress.weightKg)
            put("easy", s.progress.easyStreak)
            put("hard", s.progress.hardStreak)
            put("sessions", s.progress.sessions)
        })
        put("history", JSONArray().apply { s.history.forEach { put(sessionToJson(it)) } })
        s.draft?.let { d ->
            put("draft", JSONObject().apply {
                put("startMs", d.startMs)
                put("level", d.level)
                put("weightKg", d.weightKg)
                put("warmup", d.warmup)
                put("reps", repsToJson(d.reps))
                put("pausedMs", d.pausedMs)
                d.pauseStartMs?.let { put("pauseStartMs", it) }
                put("skippedMs", d.skippedMs)
                d.finishedMs?.let { put("finishedMs", it) }
            })
        }
    }.toString()

    fun decode(text: String): AppState {
        val o = JSONObject(text)
        val def = Settings()
        val so = o.optJSONObject("settings") ?: JSONObject()
        val settings = Settings(
            birthYear = so.optInt("birthYear", def.birthYear),
            hrMaxManual = if (so.has("hrMaxManual")) so.getInt("hrMaxManual") else null,
            weeklyGoalMin = so.optInt("weeklyGoalMin", def.weeklyGoalMin),
            sound = so.optBoolean("sound", def.sound),
            warmup = so.optBoolean("warmup", def.warmup),
            hrAddress = so.optString("hrAddress", "").ifEmpty { null },
            hrName = so.optString("hrName", "").ifEmpty { null },
        )
        val po = o.optJSONObject("progress") ?: JSONObject()
        val dp = Progress()
        val progress = Progress(
            level = po.optInt("level", dp.level),
            weightKg = po.optInt("weightKg", dp.weightKg),
            easyStreak = po.optInt("easy", 0),
            hardStreak = po.optInt("hard", 0),
            sessions = po.optInt("sessions", 0),
        )
        val ha = o.optJSONArray("history") ?: JSONArray()
        val history = (0 until ha.length()).mapNotNull { i -> runCatching { sessionFromJson(ha.getJSONObject(i)) }.getOrNull() }
        val draft = o.optJSONObject("draft")?.let { d ->
            Draft(
                startMs = d.getLong("startMs"),
                level = d.getInt("level"),
                weightKg = d.getInt("weightKg"),
                warmup = d.optBoolean("warmup", true),
                reps = repsFromJson(d.getJSONArray("reps")),
                pausedMs = d.optLong("pausedMs", 0),
                pauseStartMs = if (d.has("pauseStartMs")) d.getLong("pauseStartMs") else null,
                skippedMs = d.optLong("skippedMs", 0),
                finishedMs = if (d.has("finishedMs")) d.getLong("finishedMs") else null,
            )
        }
        return AppState(settings, progress, history, draft)
    }

    private fun repsToJson(r: List<Int?>) = JSONArray().apply { r.forEach { put(it ?: -1) } }
    private fun repsFromJson(a: JSONArray) = (0 until a.length()).map { a.getInt(it).takeIf { v -> v >= 0 } }

    private fun sessionToJson(s: SessionLog) = JSONObject().apply {
        put("startMs", s.startMs)
        put("endMs", s.endMs)
        put("level", s.level)
        put("weightKg", s.weightKg)
        put("workSec", s.workSec)
        put("restSec", s.restSec)
        put("moves", JSONArray().apply { s.moves.forEach { put(it.name) } })
        put("reps", repsToJson(s.reps))
        put("completed", s.completed)
        put("rpe", s.rpe)
        s.outcome?.let { put("outcome", it.name) }
        s.avgHr?.let { put("avgHr", it) }
        s.maxHr?.let { put("maxHr", it) }
        s.targetZonePct?.let { put("zonePct", it) }
        put("hcSynced", s.hcSynced)
    }

    private fun sessionFromJson(o: JSONObject): SessionLog {
        val ma = o.getJSONArray("moves")
        return SessionLog(
            startMs = o.getLong("startMs"),
            endMs = o.getLong("endMs"),
            level = o.getInt("level"),
            weightKg = o.getInt("weightKg"),
            workSec = o.getInt("workSec"),
            restSec = o.getInt("restSec"),
            moves = (0 until ma.length()).map { Move.valueOf(ma.getString(it)) },
            reps = repsFromJson(o.getJSONArray("reps")),
            completed = o.optBoolean("completed", true),
            rpe = o.optInt("rpe", 5),
            outcome = o.optString("outcome", "").ifEmpty { null }?.let { runCatching { Outcome.valueOf(it) }.getOrNull() },
            avgHr = if (o.has("avgHr")) o.getInt("avgHr") else null,
            maxHr = if (o.has("maxHr")) o.getInt("maxHr") else null,
            targetZonePct = if (o.has("zonePct")) o.getInt("zonePct") else null,
            hcSynced = o.optBoolean("hcSynced", false),
        )
    }
}
