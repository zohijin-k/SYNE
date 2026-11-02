package ai.syne.app.library

import ai.syne.app.SyneLog
import ai.syne.app.engine.TripResult
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

class TripRepository(private val context: Context, private val db: SyneDatabase) {

    /** 한 곡 결과를 DB + 하이라이트 WAV로 저장하고, DB에서 다시 읽어 요약을 로그로 남긴다. */
    suspend fun save(result: TripResult): Long = withContext(Dispatchers.IO) {
        val wavRel = "highlights/trip_${result.startedAtMs}.wav"
        val wavFile = File(context.filesDir, wavRel)
        val wavOk = runCatching { writeWav(wavFile, result.highlightPcm, result.sampleRate, channels = 2) }
            .onFailure { SyneLog.e("highlight write failed", it) }
            .isSuccess

        val id = db.trips().insertFull(
            trip = TripEntity(
                startedAt = result.startedAtMs,
                endedAt = result.endedAtMs,
                source = result.source,
                genre = "lofi",
                songSec = result.songSec,
                bars = result.bars,
                completed = result.completed,
                noteCount = result.notes.size,
                avgSmoothness = result.avgSmoothness,
                hardBrakes = result.hardBrakes,
                maxSpeedKmh = result.maxSpeedKmh,
                highlightPath = if (wavOk) wavRel else null,
            ),
            samples = result.samples.map {
                TripSampleEntity(0, it.t, it.speedKmh, it.steeringDeg, it.smoothness, it.layersMask, it.section.name)
            },
            notes = result.notes.map { NoteEntity(tripId = 0, t = it.t, pitch = it.pitch, dur = it.dur) },
        )
        logSummary(id)
        id
    }

    /** DB에 실제로 들어간 값으로 요약 */
    suspend fun logSummary(id: Long) {
        val dao = db.trips()
        val t = dao.trip(id) ?: return
        val notes = dao.noteCount(id)
        val samples = dao.sampleCount(id)
        val sec = t.songSec.toInt()
        val wav = t.highlightPath?.let { File(context.filesDir, it) }
        val wavSec = wav?.takeIf { it.exists() }?.let { f ->
            val rate = java.io.RandomAccessFile(f, "r").use { raf ->
                raf.seek(24)
                Integer.reverseBytes(raf.readInt()) // WAV 헤더의 샘플레이트(LE)
            }
            (f.length() - 44) / (2.0 * 2 * rate)
        }
        SyneLog.i(
            String.format(
                Locale.US,
                "TRIP #%d 저장 [%s%s] 곡 길이 %d:%02d (%d마디) · 노트 %d개 · 평균 부드러움 %.0f · 급제동 %d회 · " +
                    "최고 %.0fkm/h · 1초 샘플 %d줄 · 하이라이트 %s",
                t.id, t.source, if (t.completed) ", 완결" else ", 중단", sec / 60, sec % 60, t.bars, notes,
                t.avgSmoothness, t.hardBrakes, t.maxSpeedKmh, samples,
                if (wavSec != null) "${t.highlightPath} (${"%.1f".format(wavSec)}s)" else "없음",
            ),
        )
    }

    private fun writeWav(file: File, pcm: ShortArray, sampleRate: Int, channels: Int) {
        file.parentFile?.mkdirs()
        val dataBytes = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + dataBytes); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(channels.toShort())
            putInt(sampleRate); putInt(sampleRate * channels * 2); putShort((channels * 2).toShort()); putShort(16)
            put("data".toByteArray()); putInt(dataBytes)
        }
        val body = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        body.asShortBuffer().put(pcm)
        FileOutputStream(file).use {
            it.write(header.array())
            it.write(body.array())
        }
    }
}
