package ai.syne.app.library

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** 한 번의 주행 = 한 곡 */
@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long,
    /** REAL / REPLAY */
    val source: String,
    val genre: String,
    val songSec: Float,
    val bars: Int,
    /** 엔딩 4마디까지 마쳤는가 */
    val completed: Boolean,
    val noteCount: Int,
    val avgSmoothness: Float,
    val hardBrakes: Int,
    val maxSpeedKmh: Float,
    /** filesDir 기준 상대 경로 */
    val highlightPath: String?,
)

/** 1초 샘플 */
@Entity(
    tableName = "trip_samples",
    primaryKeys = ["tripId", "t"],
    foreignKeys = [ForeignKey(TripEntity::class, ["id"], ["tripId"], onDelete = ForeignKey.CASCADE)],
)
data class TripSampleEntity(
    val tripId: Long,
    val t: Int,
    val speedKmh: Float,
    val steeringDeg: Float,
    val smoothness: Int,
    /** Layer.ordinal 비트마스크 */
    val layers: Int,
    val section: String,
)

/** 리드 멜로디 노트 로그 (P1 AI 완성곡의 입력) */
@Entity(
    tableName = "trip_notes",
    foreignKeys = [ForeignKey(TripEntity::class, ["id"], ["tripId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("tripId")],
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    /** 곡 시작 기준 초 */
    val t: Float,
    /** MIDI 음높이 */
    val pitch: Int,
    /** 초 */
    val dur: Float,
)
