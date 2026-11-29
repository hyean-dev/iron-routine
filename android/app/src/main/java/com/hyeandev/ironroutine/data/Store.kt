package com.hyeandev.ironroutine.data

import com.hyeandev.ironroutine.model.AppState
import com.hyeandev.ironroutine.model.Draft
import com.hyeandev.ironroutine.model.ExerciseId
import com.hyeandev.ironroutine.model.ExerciseLog
import com.hyeandev.ironroutine.model.ExerciseState
import com.hyeandev.ironroutine.model.HrSample
import com.hyeandev.ironroutine.model.Outcome
import com.hyeandev.ironroutine.model.Program
import com.hyeandev.ironroutine.model.SessionLog
import com.hyeandev.ironroutine.model.Settings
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
            if (p.size == 2) HrSample(p[0].toLongOrNull() ?: return@mapNotNull null, p[1].toIntOrNull() ?: return@mapNotNull null) else null
        }
    }

    fun moveHr(from: String, to: String) {
        val src = File(hrDir, "$from.csv")
        if (src.exists()) src.renameTo(File(hrDir, "$to.csv"))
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
        put("v", 1)
        put("settings", JSONObject().apply {
            put("restSuccessSec", s.settings.restSuccessSec)
            put("restFailSec", s.settings.restFailSec)
            put("bodyWeightKg", s.settings.bodyWeightKg)
            put("heightCm", s.settings.heightCm)
            put("birthYear", s.settings.birthYear)
            s.settings.hrAddress?.let { put("hrAddress", it) }
            s.settings.hrName?.let { put("hrName", it) }
        })
        put("nextDay", s.nextDay)
        put("states", JSONObject().apply {
            s.states.forEach { (k, v) ->
                put(k.name, JSONObject().put("w", v.weightKg).put("r", v.targetReps).put("f", v.failStreak))
            }
        })
        put("history", JSONArray().apply { s.history.forEach { put(sessionToJson(it)) } })
        s.draft?.let { d ->
            put("draft", JSONObject().apply {
                put("startMs", d.startMs)
                put("day", d.day)
                put("exercises", exercisesToJson(d.exercises))
            })
        }
    }.toString()

    fun decode(text: String): AppState {
        val o = JSONObject(text)
        val so = o.optJSONObject("settings") ?: JSONObject()
        val def = Settings()
        val settings = Settings(
            restSuccessSec = so.optInt("restSuccessSec", def.restSuccessSec),
            restFailSec = so.optInt("restFailSec", def.restFailSec),
            bodyWeightKg = so.optDouble("bodyWeightKg", def.bodyWeightKg),
            heightCm = so.optInt("heightCm", def.heightCm),
            birthYear = so.optInt("birthYear", def.birthYear),
            hrAddress = so.optString("hrAddress", "").ifEmpty { null },
            hrName = so.optString("hrName", "").ifEmpty { null },
        )
        val sto = o.optJSONObject("states") ?: JSONObject()
        val states = Program.specs.mapValues { (id, spec) ->
            val e = sto.optJSONObject(id.name)
            if (e == null) ExerciseState.initial(spec)
            else ExerciseState(e.optInt("w", spec.defaultStartKg), e.optInt("r", spec.minReps), e.optInt("f", 0))
        }
        val ha = o.optJSONArray("history") ?: JSONArray()
        val history = (0 until ha.length()).mapNotNull { i -> runCatching { sessionFromJson(ha.getJSONObject(i)) }.getOrNull() }
        val draft = o.optJSONObject("draft")?.let { d ->
            Draft(d.getLong("startMs"), d.getString("day"), exercisesFromJson(d.getJSONArray("exercises")))
        }
        return AppState(settings, states, o.optString("nextDay", "A"), history, draft)
    }

    private fun sessionToJson(s: SessionLog) = JSONObject().apply {
        put("startMs", s.startMs)
        put("endMs", s.endMs)
        put("day", s.day)
        put("exercises", exercisesToJson(s.exercises))
        s.avgHr?.let { put("avgHr", it) }
        s.maxHr?.let { put("maxHr", it) }
        s.activeKcal?.let { put("activeKcal", it) }
        put("hcSynced", s.hcSynced)
    }

    private fun sessionFromJson(o: JSONObject) = SessionLog(
        startMs = o.getLong("startMs"),
        endMs = o.getLong("endMs"),
        day = o.getString("day"),
        exercises = exercisesFromJson(o.getJSONArray("exercises")),
        avgHr = if (o.has("avgHr")) o.getInt("avgHr") else null,
        maxHr = if (o.has("maxHr")) o.getInt("maxHr") else null,
        activeKcal = if (o.has("activeKcal")) o.getDouble("activeKcal") else null,
        hcSynced = o.optBoolean("hcSynced", false),
    )

    private fun exercisesToJson(list: List<ExerciseLog>) = JSONArray().apply {
        list.forEach { e ->
            put(JSONObject().apply {
                put("id", e.id.name)
                put("w", e.weightKg)
                put("t", e.targetReps)
                put("reps", JSONArray().apply { e.reps.forEach { put(it ?: -1) } })
                e.outcome?.let { put("outcome", it.name) }
            })
        }
    }

    private fun exercisesFromJson(a: JSONArray): List<ExerciseLog> = (0 until a.length()).mapNotNull { i ->
        val e = a.getJSONObject(i)
        val id = runCatching { ExerciseId.valueOf(e.getString("id")) }.getOrNull() ?: return@mapNotNull null
        val ra = e.getJSONArray("reps")
        ExerciseLog(
            id = id,
            weightKg = e.getInt("w"),
            targetReps = e.getInt("t"),
            reps = (0 until ra.length()).map { j -> ra.getInt(j).takeIf { it >= 0 } },
            outcome = e.optString("outcome", "").ifEmpty { null }?.let { runCatching { Outcome.valueOf(it) }.getOrNull() },
        )
    }
}
