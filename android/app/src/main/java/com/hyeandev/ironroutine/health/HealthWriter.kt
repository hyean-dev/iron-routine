package com.hyeandev.ironroutine.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import com.hyeandev.ironroutine.model.HrSample
import com.hyeandev.ironroutine.model.SessionLog
import java.time.Instant
import java.time.ZoneId

/**
 * 헬스 커넥트에 운동 세션·심박·추정 활동 칼로리를 쓴다.
 * 삼성헬스·구글 핏 등은 헬스 커넥트에서 이 기록을 가져간다.
 * clientRecordId를 고정해서 다시 보내도 중복으로 쌓이지 않는다.
 */
class HealthWriter(private val context: Context) {

    val permissions: Set<String> = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
    )

    fun sdkStatus(): Int = HealthConnectClient.getSdkStatus(context)

    suspend fun granted(): Boolean {
        if (sdkStatus() != HealthConnectClient.SDK_AVAILABLE) return false
        return runCatching {
            HealthConnectClient.getOrCreate(context).permissionController
                .getGrantedPermissions().containsAll(permissions)
        }.getOrDefault(false)
    }

    suspend fun write(s: SessionLog, hr: List<HrSample>, summary: String) {
        val client = HealthConnectClient.getOrCreate(context)
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(s.startMs)
        val end = Instant.ofEpochMilli(s.endMs)
        val phone = Device(type = Device.TYPE_PHONE)
        val strap = Device(type = Device.TYPE_CHEST_STRAP, manufacturer = "Polar", model = "H10")
        val records = mutableListOf<Record>()

        records += ExerciseSessionRecord(
            startTime = start,
            startZoneOffset = zone.rules.getOffset(start),
            endTime = end,
            endZoneOffset = zone.rules.getOffset(end),
            metadata = Metadata.activelyRecorded(
                device = phone,
                clientRecordId = "ironroutine-${s.startMs}-session",
                clientRecordVersion = 1,
            ),
            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
            title = "케틀벨 ${s.day}",
            notes = summary,
        )

        val samples = hr.filter { it.t >= s.startMs && it.t < s.endMs && it.bpm in 1..300 }
            .sortedBy { it.t }
            .distinctBy { it.t }
        samples.chunked(500).forEachIndexed { i, chunk ->
            val cs = Instant.ofEpochMilli(chunk.first().t)
            val ce = Instant.ofEpochMilli(minOf(chunk.last().t + 1000, s.endMs).coerceAtLeast(chunk.last().t + 1))
            records += HeartRateRecord(
                startTime = cs,
                startZoneOffset = zone.rules.getOffset(cs),
                endTime = ce,
                endZoneOffset = zone.rules.getOffset(ce),
                samples = chunk.map { HeartRateRecord.Sample(Instant.ofEpochMilli(it.t), it.bpm.toLong()) },
                metadata = Metadata.activelyRecorded(
                    device = strap,
                    clientRecordId = "ironroutine-${s.startMs}-hr-$i",
                    clientRecordVersion = 1,
                ),
            )
        }

        val kcal = s.activeKcal
        if (kcal != null && kcal > 0) {
            records += ActiveCaloriesBurnedRecord(
                startTime = start,
                startZoneOffset = zone.rules.getOffset(start),
                endTime = end,
                endZoneOffset = zone.rules.getOffset(end),
                energy = Energy.kilocalories(kcal),
                metadata = Metadata.activelyRecorded(
                    device = phone,
                    clientRecordId = "ironroutine-${s.startMs}-kcal",
                    clientRecordVersion = 1,
                ),
            )
        }

        client.insertRecords(records)
    }

    companion object {
        const val PROVIDER_PACKAGE = "com.google.android.apps.healthdata"
    }
}
