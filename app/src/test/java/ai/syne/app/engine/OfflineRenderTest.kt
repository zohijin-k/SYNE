package ai.syne.app.engine

import ai.syne.app.signals.Gear
import ai.syne.app.signals.TurnSignal
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * 엔진 전체(Renderer)를 시뮬레이션 주행으로 오프라인 렌더해 '귀로 들려야 하는' 반응을 수치로 확인한다.
 * 결과 WAV는 app/build/syne-audio/ 에 남겨 직접 들어볼 수 있다.
 */
class OfflineRenderTest {
    private val sr = 48_000
    private val block = Renderer.BLOCK

    private class Frame(val speed: Float, val brake: Boolean, val gear: Gear = Gear.DRIVE, val limit: Int? = null, val turn: TurnSignal = TurnSignal.OFF)

    /** 마지막 render에서 곡이 끝난(finished) 샘플 위치 */
    private var finishedAt = -1

    private fun render(name: String, seconds: Float, drive: (Float) -> Frame, vinyl: Float = 1f): FloatArray {
        finishedAt = -1
        val r = Renderer(sr, DrumKit.synth(sr), object : RendererSink {
            override fun onBar(info: BarInfo) {}
            override fun onFx(fx: FxState) {}
            override fun onSecond(sample: SecondSample, layersMask: Int, section: Section) {}
            override fun onMelodyNote(tSec: Float, midi: Int, durSec: Float) {}
        }).also { it.vinyl = vinyl }
        val frames = (seconds * sr).toInt() / block
        val out = FloatArray(frames * block * 2)
        val buf = FloatArray(block * 2)
        val dt = block.toFloat() / sr
        for (f in 0 until frames) {
            val t = f * dt
            val q = (t * 10).toInt() / 10f // 신호는 10Hz 계단
            val fr = drive(q)
            r.updateControls(fr.speed, 0f, fr.brake, fr.turn, fr.gear, fr.limit, null, dt)
            r.render(buf, block)
            System.arraycopy(buf, 0, out, f * block * 2, block * 2)
            if (r.finished && finishedAt < 0) finishedAt = (f + 1) * block
        }
        writeWav(File("build/syne-audio/$name.wav"), out)
        return out
    }

    /** 구간 RMS(dB) */
    private fun rmsDb(x: FloatArray, fromSec: Float, toSec: Float): Double {
        val a = (fromSec * sr).toInt() * 2; val b = (toSec * sr).toInt() * 2
        var s = 0.0
        for (i in a until b) s += x[i] * x[i]
        return 20 * log10(sqrt(s / (b - a)) + 1e-9)
    }

    /** 밝기: 700Hz 위(RC 고역통과 4단, 24dB/oct) 에너지가 전체에서 차지하는 비율(dB) */
    private fun brightDb(x: FloatArray, fromSec: Float, toSec: Float): Double {
        val a = (fromSec * sr).toInt() * 2; val b = (toSec * sr).toInt() * 2
        val rc = 1.0 / (2 * Math.PI * 700); val dt = 1.0 / sr; val al = rc / (rc + dt)
        val h = DoubleArray(4); val p = DoubleArray(4)
        var eHi = 0.0; var eAll = 0.0; var i = a
        while (i < b) {
            var v = (x[i] + x[i + 1]) * 0.5
            eAll += v * v
            for (st in 0 until 4) { val y = al * (h[st] + v - p[st]); p[st] = v; h[st] = y; v = y }
            eHi += v * v; i += 2
        }
        return 10 * log10(eHi / (eAll + 1e-12) + 1e-12)
    }

    /** 저역(킥·베이스) 에너지: 150Hz 1차 저역통과 후 RMS(dB) */
    private fun lfDb(x: FloatArray, fromSec: Float, toSec: Float): Double {
        val a = (fromSec * sr).toInt() * 2; val b = (toSec * sr).toInt() * 2
        val c = (1 - Math.exp(-2 * Math.PI * 150 / sr)).toFloat()
        var z = 0f; var s = 0.0; var i = a
        while (i < b) { z += c * ((x[i] + x[i + 1]) * 0.5f - z); s += z * z; i += 2 }
        return 20 * log10(sqrt(s / ((b - a) / 2)) + 1e-9)
    }

    private fun cruiseThen(at: Float, after: (Float) -> Frame): (Float) -> Frame = { t ->
        when {
            t < 3f -> Frame(0f, true, Gear.PARK)
            t < 5f -> Frame(0f, true)
            t < 12f -> Frame(((t - 5f) / 7f * 50f).coerceAtMost(50f), false)
            t < at -> Frame(50f, false)
            else -> after(t - at)
        }
    }

    @Test fun `급제동은 1초 안에 테이프 스톱으로 거의 무음이 된다`() {
        val x = render("hard_brake", 28f, cruiseThen(18f) { t ->
            Frame((50f - 22f * t).coerceAtLeast(10f), true) // 약 6 m/s²
        })
        val before = rmsDb(x, 15f, 17.5f)
        val gap = (0..30).minOf { rmsDb(x, 18f + it * 0.05f, 18.25f + it * 0.05f) } // 18~19.75초 사이 가장 조용한 0.25초
        val back = rmsDb(x, 23f, 26f) // 리버스 심벌 → 다음 마디 첫 박 스핀업 이후
        println("hard brake: before=%.1f dB, quietest=%.1f dB, after restart=%.1f dB".format(before, gap, back))
        assertTrue("before=$before gap=$gap", gap < before - 25)
        assertTrue("back=$back gap=$gap", back > gap + 25)
    }

    @Test fun `과속은 즉시 먹먹해지고 제한속도 아래로 오면 다시 맑아진다`() {
        val x = render("over_limit_measure", 34f, vinyl = 0f, drive = cruiseThen(18f) { t ->
            when {
                t < 8f -> Frame(62f, false, limit = 50)
                else -> Frame(45f, false, limit = 50)
            }
        })
        val clear = brightDb(x, 15f, 17.5f)
        val muffled = brightDb(x, 19.2f, 25.5f)
        val reopened = brightDb(x, 30f, 33.5f)
        println("over limit: >700Hz share clear=%.1f muffled=%.1f reopened=%.1f dB".format(clear, muffled, reopened))
        assertTrue("clear=$clear muffled=$muffled", muffled < clear - 10)
        assertTrue("reopened=$reopened muffled=$muffled", reopened > muffled + 6)
    }

    @Test fun `신호 정차 순간 비트가 사라지고 출발하면 돌아온다`() {
        val x = render("signal_stop", 40f, cruiseThen(16f) { t ->
            when {
                t < 8f -> Frame((50f * (1 - t / 8f)).coerceAtLeast(0f), true) // 일반 감속 정차
                t < 16f -> Frame(0f, true)
                else -> Frame(((t - 16f) * 6f).coerceAtMost(40f), false)
            }
        })
        val moving = lfDb(x, 13f, 16f)
        val stopped = lfDb(x, 26f, 31f)
        val again = lfDb(x, 34f, 39f)
        println("signal stop: LF(kick·bass) dB moving=%.1f stopped=%.1f again=%.1f".format(moving, stopped, again))
        assertTrue("moving=$moving stopped=$stopped", stopped < moving - 10)
        assertTrue("again=$again stopped=$stopped", again > stopped + 10)
    }

    @Test fun `과속은 낡은 테이프처럼 - 들어보기용 WAV`() {
        render("over_limit_worn", 34f, cruiseThen(18f) { t ->
            if (t < 8f) Frame(62f, false, limit = 50) else Frame(45f, false, limit = 50)
        })
    }

    @Test fun `파일로 들어보기 - 방향지시등 좌우와 엔딩 꼬리`() {
        render("turn_signal", 20f, cruiseThen(12f) { t ->
            Frame(50f, false, turn = if (t < 4f) TurnSignal.LEFT else TurnSignal.RIGHT)
        })
        val x = render("ending_tail", 44f, cruiseThen(14f) { t ->
            if (t < 6f) Frame((50f * (1 - t / 6f)).coerceAtLeast(0f), true) else Frame(0f, true, Gear.PARK)
        })
        assertTrue("곡이 끝나야 함", finishedAt > 0)
        // 끝나기 직전 0.5초는 크랙클까지 포함해 완전 무음
        val from = (finishedAt - (0.5f * sr).toInt()) * 2
        val maxAbs = (from until finishedAt * 2).maxOf { abs(x[it]) }
        println("ending: finished at %.2fs, max |x| in last 0.5s = %.6f".format(finishedAt.toFloat() / sr, maxAbs))
        assertTrue("maxAbs=$maxAbs", maxAbs == 0f)
    }

    private fun writeWav(f: File, pcm: FloatArray) {
        f.parentFile?.mkdirs()
        val data = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (v in pcm) data.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + pcm.size * 2); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(2); putInt(sr); putInt(sr * 4); putShort(4); putShort(16)
            put("data".toByteArray()); putInt(pcm.size * 2)
        }
        f.outputStream().use { it.write(h.array()); it.write(data.array()) }
    }
}
