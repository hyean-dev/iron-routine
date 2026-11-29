package com.hyeandev.pulsewave.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.hyeandev.pulsewave.model.HrSample
import com.hyeandev.pulsewave.model.SessionLog
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * 헬스 커넥트: 운동 세션·심박 쓰기 + 이번 주 전체 운동 시간(걷기 등 다른 앱 기록 포함) 읽기.
 * 칼로리는 쓰지 않음 — 스윙 같은 동작은 심박으로 환산하면 과대평가될 수 있어서(Hulsey 2012).
 * clientRecordId를 고정해서 다시 보내도 중복으로 쌓이지 않는다.
 */
class HealthWriter(private val context: Context) {

    val permissions: Set<String> = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
    )

    private val writePermissions = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
    )

    fun sdkStatus(): Int = HealthConnectClient.getSdkStatus(context)

    private suspend fun grantedSet(): Set<String> {
        if (sdkStatus() != HealthConnectClient.SDK_AVAILABLE) return emptySet()
        return runCatching {
            HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions()
        }.getOrDefault(emptySet())
    }

    suspend fun canWrite(): Boolean = grantedSet().containsAll(writePermissions)

    suspend fun canRead(): Boolean = grantedSet().contains(HealthPermission.getReadPermission(ExerciseSessionRecord::class))

    /** 기간 안의 모든 운동 세션 시간 합계(분). 읽기 권한 없으면 null */
    suspend fun exerciseMinutes(from: Instant, to: Instant): Int? {
        if (!canRead()) return null
        return runCatching {
            val res = HealthConnectClient.getOrCreate(context).readRecords(
                ReadRecordsRequest(ExerciseSessionRecord::class, TimeRangeFilter.between(from, to))
            )
            res.records.sumOf { r ->
                val s = maxOf(r.startTime, from)
                val e = minOf(r.endTime, to)
                Duration.between(s, e).toMinutes().coerceAtLeast(0)
            }.toInt()
        }.getOrNull()
    }

    suspend fun write(s: SessionLog, hr: List<HrSample>, title: String, summary: String) {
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
                clientRecordId = "pulsewave-${s.startMs}-session",
                clientRecordVersion = 1,
            ),
            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING,
            title = title,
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
                    clientRecordId = "pulsewave-${s.startMs}-hr-$i",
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
