package ai.syne.app.library

import ai.syne.app.SyneLog
import ai.syne.app.cover.CoverRenderer
import ai.syne.app.engine.TripResult
import ai.syne.app.signals.GeoFix
import android.content.Context
import android.graphics.Bitmap
import android.os.Process
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Locale

class TripRepository(private val context: Context, private val db: SyneDatabase) {

    private companion object {
        const val REVEAL_GRACE_MS = 1_500L
    }

    private val dao get() = db.trips()

    /**
     * 한 곡 결과 저장: 커버 PNG → DB(코스 분류·앨범·Vol.n) → [onInserted] → 하이라이트 AAC → DB 갱신.
     * 도착하자마자 트랙 화면을 열 수 있게, 오래 걸리는 AAC 인코딩(에뮬레이터 약 12초)은 DB 저장 뒤에 한다.
     * 저장 후 DB에서 다시 읽어 요약을 로그로 남긴다(좌표는 로그에도 남기지 않는다).
     */
    suspend fun save(result: TripResult, onInserted: (tripId: Long) -> Unit = {}): Long = withContext(Dispatchers.IO) {
        val stamp = result.startedAtMs

        val coverRel = "covers/trip_$stamp.png"
        val coverOk = runCatching {
            val hour = Calendar.getInstance().apply { timeInMillis = stamp }.get(Calendar.HOUR_OF_DAY)
            val bmp = CoverRenderer.render(result.samples, hour, seed = stamp)
            File(context.filesDir, coverRel).apply { parentFile?.mkdirs() }.outputStream().use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bmp.recycle()
        }.onFailure { SyneLog.e("cover render failed", it) }.isSuccess

        val id = db.withTransaction {
            val course = assignAlbum(result)
            val tripId = dao.insertTrip(
                TripEntity(
                    startedAt = result.startedAtMs,
                    endedAt = result.endedAtMs,
                    source = result.source,
                    genre = result.genre,
                    songSec = result.songSec,
                    bars = result.bars,
                    completed = result.completed,
                    noteCount = result.notes.size,
                    avgSmoothness = result.avgSmoothness,
                    hardBrakes = result.hardBrakes,
                    maxSpeedKmh = result.maxSpeedKmh,
                    highlightPath = null, // 아래에서 인코딩 후 채운다
                    albumId = course.albumId,
                    volume = course.volume,
                    routeDistanceM = course.routeDistanceM,
                    coverPath = if (coverOk) coverRel else null,
                ),
            )
            dao.insertSamples(
                result.samples.map {
                    TripSampleEntity(tripId, it.t, it.speedKmh, it.steeringDeg, it.smoothness, it.layersMask, it.section.name)
                },
            )
            dao.insertNotes(result.notes.map { NoteEntity(tripId = tripId, t = it.t, pitch = it.pitch, dur = it.dur) })
            dao.insertTags(
                listOf(
                    TagEntity(tripId, "genre:${result.genre}"),
                    TagEntity(tripId, "kind:${course.kind.lowercase()}"),
                    TagEntity(tripId, "source:${result.source.lowercase()}"),
                ),
            )
            tripId
        }
        onInserted(id)

        // 도착 화면(커버·제목)이 먼저 그려지도록 잠깐 양보한 뒤, 낮은 우선순위로 인코딩
        delay(REVEAL_GRACE_MS)
        val hlRel = "highlights/trip_$stamp.m4a"
        runCatching {
            val prev = Process.getThreadPriority(Process.myTid())
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            try {
                AacEncoder.encode(result.highlightPcm, result.sampleRate, channels = 2, out = File(context.filesDir, hlRel))
            } finally {
                Process.setThreadPriority(prev)
            }
            dao.updateHighlight(id, hlRel)
        }.onFailure { SyneLog.e("highlight AAC encode failed", it) }

        logSummary(id)
        id
    }

    private class CourseAssignment(val albumId: Long, val volume: Int, val kind: String, val routeDistanceM: Int)

    /** 출발·도착을 반경 300m 장소로 묶고, (출발 장소 → 도착 장소) 코스의 앨범과 다음 Vol 번호를 정한다. */
    private suspend fun assignAlbum(r: TripResult): CourseAssignment {
        val start = r.startFix
        val end = r.endFix ?: r.destination?.let { GeoFix(it.lat, it.lon, it.name, r.endedAtMs) }
        if (start == null || end == null) {
            val album = dao.albumByKey(CourseLogic.KEY_UNKNOWN)
                ?: dao.album(dao.insertAlbum(AlbumEntity(0, CourseLogic.KEY_UNKNOWN, CourseLogic.KIND_COURSE, "위치 정보 없는 주행", null, null, System.currentTimeMillis())))!!
            return CourseAssignment(album.id, dao.tripCountInAlbum(album.id) + 1, album.kind, r.destination?.routeDistanceM ?: 0)
        }

        val startPlace = matchOrCreatePlace(start.lat, start.lon, start.label ?: "출발지")
        // 도착 장소 이름은 내비 목적지 이름 우선
        val endName = r.destination?.name ?: end.label ?: "도착지"
        val endPlace = matchOrCreatePlace(end.lat, end.lon, endName)

        val straight = CourseLogic.distanceM(start.lat, start.lon, end.lat, end.lon)
        val routeM = r.destination?.routeDistanceM?.takeIf { it > 0 } ?: straight.toInt()
        val kind = if (CourseLogic.isTravel(r.destination?.routeDistanceM, straight)) CourseLogic.KIND_TRAVEL else CourseLogic.KIND_COURSE
        val key = CourseLogic.courseKey(kind, startPlace.id, endPlace.id)
        val album = dao.albumByKey(key) ?: run {
            val name = CourseLogic.albumName(kind, startPlace.name, endPlace.name)
            dao.album(dao.insertAlbum(AlbumEntity(0, key, kind, name, startPlace.id, endPlace.id, System.currentTimeMillis())))!!
        }
        return CourseAssignment(album.id, dao.tripCountInAlbum(album.id) + 1, kind, routeM)
    }

    private suspend fun matchOrCreatePlace(lat: Double, lon: Double, name: String): PlaceEntity {
        val near = CourseLogic.nearestPlace(dao.places(), lat, lon)
        return if (near != null) {
            CourseLogic.merge(near, lat, lon).also { dao.updatePlace(it) }
        } else {
            val id = dao.insertPlace(PlaceEntity(lat = lat, lon = lon, name = name, visits = 1))
            dao.place(id)!!
        }
    }

    /** DB에 실제로 들어간 값으로 요약 */
    suspend fun logSummary(id: Long) {
        val t = dao.trip(id) ?: return
        val album = t.albumId?.let { dao.album(it) }
        val notes = dao.noteCount(id)
        val samples = dao.sampleCount(id)
        val sec = t.songSec.toInt()
        val hl = t.highlightPath?.let { File(context.filesDir, it) }?.takeIf { it.exists() }
        val cover = t.coverPath?.let { File(context.filesDir, it) }?.takeIf { it.exists() }
        SyneLog.i(
            String.format(
                Locale.US,
                "TRIP #%d 저장 → 앨범 '%s' Vol.%d [%s] · 곡 %d:%02d (%d마디%s) · 노트 %d · 부드러움 %.0f · 급제동 %d · " +
                    "거리 %.1fkm · 샘플 %d · 커버 %s · 하이라이트 %s",
                t.id, album?.name ?: "-", t.volume, album?.kind ?: "-", sec / 60, sec % 60, t.bars,
                if (t.completed) ", 완결" else ", 중단", notes, t.avgSmoothness, t.hardBrakes, t.routeDistanceM / 1000.0, samples,
                cover?.let { "${it.name} (${it.length() / 1024}KB)" } ?: "없음",
                hl?.let { "${it.name} (${it.length() / 1024}KB)" } ?: "없음",
            ),
        )
    }

    /**
     * 주행 중 화면에 보여 줄 '지금 만들고 있는 앨범' 이름(읽기 전용 예측).
     * 출발 위치와 내비 목적지로 같은 코스를 찾고, 있으면 다음 Vol 번호를 붙인다. 좌표는 밖으로 나가지 않는다.
     */
    suspend fun predictCourse(start: GeoFix?, dest: ai.syne.app.signals.DestinationRef?): String? = withContext(Dispatchers.IO) {
        if (start == null) return@withContext null
        val places = dao.places()
        val sp = CourseLogic.nearestPlace(places, start.lat, start.lon)
        val startName = sp?.name ?: start.label ?: "새 출발지"
        if (dest == null) return@withContext "${startName}에서 출발"
        val ep = CourseLogic.nearestPlace(places, dest.lat, dest.lon)
        val endName = ep?.name ?: dest.name ?: "목적지"
        val straight = CourseLogic.distanceM(start.lat, start.lon, dest.lat, dest.lon)
        val kind = if (CourseLogic.isTravel(dest.routeDistanceM, straight)) CourseLogic.KIND_TRAVEL else CourseLogic.KIND_COURSE
        val album = if (sp != null && ep != null) dao.albumByKey(CourseLogic.courseKey(kind, sp.id, ep.id)) else null
        val vol = (album?.let { dao.tripCountInAlbum(it.id) } ?: 0) + 1
        "${album?.name ?: CourseLogic.albumName(kind, startName, endName)} Vol.$vol"
    }

    /** 트랙의 파동: 멜로디 노트 굴곡 + 가장 많았던 레이어 수 + 평균 부드러움 */
    suspend fun trackWave(id: Long): ai.syne.app.ui.WaveData? = withContext(Dispatchers.IO) {
        val t = dao.trip(id) ?: return@withContext null
        val pitches = dao.notePitches(id)
        val step = (pitches.size / 12).coerceAtLeast(1)
        val notes = pitches.filterIndexed { i, _ -> i % step == 0 }.take(12)
        val lines = dao.layerMasks(id).maxOfOrNull { Integer.bitCount(it) } ?: 4
        ai.syne.app.ui.WaveData(lines, t.avgSmoothness.toInt(), notes)
    }

    fun trackRows(genre: String?) = dao.trackRows(genre)

    // ---- 화면용 ----
    fun albumCards() = dao.albumCards()
    fun album(id: Long) = dao.albumFlow(id)
    fun tracks(albumId: Long) = dao.tracksInAlbum(albumId)
    fun track(id: Long) = dao.tripFlow(id)
    fun playlist(genre: String) = dao.playlistByTag("genre:$genre")
    fun playlistCount(genre: String) = dao.countByTag("genre:$genre")

    fun file(rel: String?): File? = rel?.let { File(context.filesDir, it) }?.takeIf { it.exists() }
}
