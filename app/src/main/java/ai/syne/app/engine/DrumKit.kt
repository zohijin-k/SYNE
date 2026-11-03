package ai.syne.app.engine

import ai.syne.app.SyneLog
import android.content.res.AssetManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * 드럼 샘플 3종(kick·snare·hat) + 방향지시등용 오픈햇.
 * assets/drums/{kick,snare,hat,openhat}.wav (CC0 권장, 16bit PCM 또는 32bit float)가 있으면 그것을,
 * 없으면 합성한 샘플을 쓴다. 엔진 시작 시 1회 준비하고 렌더 루프에서는 읽기만 한다.
 * 힙합(붐뱁)은 assets/drums/hiphop/ 를 먼저 보고, 없으면 묵직한 킥·크랙 있는 스네어를 합성한다.
 */
internal class DrumKit(
    val kick: FloatArray,
    val snare: FloatArray,
    val hat: FloatArray,
    val openHat: FloatArray,
    /** 스네어에 겹치는 클랩(힙합). 비어 있으면 겹치지 않는다 */
    val clap: FloatArray = FloatArray(0),
) {

    /** 리버스 심벌(라이저) — 테이프 스톱 뒤 재시작 직전 1박. 길이는 엔진이 박 길이로 만든다. */
    fun reverseCymbal(sampleRate: Int, seconds: Float): FloatArray = synthReverseCymbal(sampleRate, seconds)

    companion object {
        fun load(assets: AssetManager, sampleRate: Int, pack: GenrePack = GenrePack.LOFI): DrumKit {
            val dir = if (pack == GenrePack.HIPHOP) "drums/hiphop" else "drums"
            fun pick(name: String, synth: () -> FloatArray): FloatArray {
                val loaded = runCatching {
                    assets.open("$dir/$name.wav").use { WavReader.read(it.readBytes(), sampleRate) }
                }.getOrNull()
                if (loaded != null) SyneLog.i("drum '$dir/$name' ← assets (${loaded.size} samples)")
                return loaded ?: synth()
            }
            val base = synth(sampleRate, pack)
            return DrumKit(
                kick = pick("kick") { base.kick },
                snare = pick("snare") { base.snare },
                hat = pick("hat") { base.hat },
                openHat = pick("openhat") { base.openHat },
                clap = if (base.clap.isEmpty()) base.clap else pick("clap") { base.clap },
            )
        }

        /** 에셋 없이 합성 드럼만으로 만든 킷(테스트·오프라인 렌더용) */
        fun synth(sampleRate: Int, pack: GenrePack = GenrePack.LOFI) = when (pack) {
            GenrePack.LOFI -> DrumKit(synthKick(sampleRate), synthSnare(sampleRate), synthHat(sampleRate, 0.05f), synthHat(sampleRate, 0.28f))
            GenrePack.HIPHOP -> DrumKit(
                synthBoomBapKick(sampleRate), synthBoomBapSnare(sampleRate), synthHat(sampleRate, 0.04f), synthHat(sampleRate, 0.32f),
                clap = synthClap(sampleRate),
            )
        }

        /** 클랩: 10ms 간격의 노이즈 버스트 3번 + 짧은 꼬리(밴드패스 느낌) */
        private fun synthClap(sr: Int): FloatArray {
            val n = (0.28f * sr).toInt()
            val rnd = Random(31)
            var hp = 0f
            var prev = 0f
            var lp = 0f
            val gap = 0.011f
            return FloatArray(n) { i ->
                val t = i.toFloat() / sr
                val noise = rnd.nextFloat() * 2f - 1f
                hp = 0.82f * (hp + noise - prev)
                prev = noise
                lp += 0.55f * (hp - lp)
                val burst = (0 until 3).sumOf { k ->
                    val tk = t - k * gap
                    if (tk >= 0f && tk < gap) Math.exp(-tk * 180.0) else 0.0
                }.toFloat()
                val tail = if (t >= 2 * gap) exp(-(t - 2 * gap) * 16f) else 0f
                lp * (burst * 0.9f + tail * 0.75f)
            }
        }

        /** 붐뱁 킥: 낮은 몸통(42Hz까지 내려가는 피치) + 길게 남는 저역 + 단단한 클릭, 살짝 포화 */
        private fun synthBoomBapKick(sr: Int): FloatArray {
            val n = (0.6f * sr).toInt()
            var phase = 0.0
            val rnd = Random(3)
            return FloatArray(n) { i ->
                val t = i.toFloat() / sr
                val f = 42f + 140f * exp(-t * 26f)
                phase += f / sr
                val body = sin(2 * PI * phase).toFloat() * exp(-t * 4.6f)
                val punch = sin(2 * PI * phase * 2).toFloat() * exp(-t * 38f) * 0.35f
                val click = if (i < sr / 300) (rnd.nextFloat() * 2f - 1f) * 0.45f * (1f - i * 300f / sr) else 0f
                softClip((body + punch + click) * 1.9f)
            }
        }

        /** 붐뱁 스네어: 밝은 노이즈 크랙 + 200Hz 몸통 + 짧은 잔향 꼬리 */
        private fun synthBoomBapSnare(sr: Int): FloatArray {
            val n = (0.32f * sr).toInt()
            val rnd = Random(19)
            var hp = 0f
            var prev = 0f
            var lp = 0f
            return FloatArray(n) { i ->
                val t = i.toFloat() / sr
                val noise = rnd.nextFloat() * 2f - 1f
                hp = 0.9f * (hp + noise - prev)
                prev = noise
                lp += 0.7f * (hp - lp)
                val crack = lp * (exp(-t * 26f) * 0.95f + exp(-t * 7f) * 0.18f)
                val body = sin(2 * PI * 200.0 * t).toFloat() * exp(-t * 28f) * 0.6f +
                    sin(2 * PI * 330.0 * t).toFloat() * exp(-t * 40f) * 0.25f
                softClip((crack + body) * 1.15f)
            }
        }

        private fun synthReverseCymbal(sr: Int, seconds: Float): FloatArray {
            val n = (seconds * sr).toInt()
            val rnd = Random(23)
            var hp = 0f
            var prev = 0f
            var shimmer = 0.0
            return FloatArray(n) { i ->
                val p = i.toFloat() / n // 0 → 1
                val noise = rnd.nextFloat() * 2f - 1f
                hp = 0.92f * (hp + noise - prev) // 밝은 노이즈(심벌)
                prev = noise
                shimmer += (6_000.0 + 2_000.0 * p) / sr
                val ring = sin(2 * PI * shimmer).toFloat() * 0.15f
                val env = Math.pow(p.toDouble(), 2.6).toFloat() // 거꾸로 된 감쇠 = 점점 커짐
                (hp * 0.85f + ring) * env * 0.55f
            }
        }

        private fun synthKick(sr: Int): FloatArray {
            val n = (0.45f * sr).toInt()
            var phase = 0.0
            return FloatArray(n) { i ->
                val t = i.toFloat() / sr
                val f = 46f + 110f * exp(-t * 30f)
                phase += f / sr
                val body = sin(2 * PI * phase).toFloat() * exp(-t * 7f)
                val click = if (i < sr / 400) (Random.nextFloat() * 2f - 1f) * 0.3f * (1f - i * 400f / sr) else 0f
                softClip((body + click) * 1.4f)
            }
        }

        private fun synthSnare(sr: Int): FloatArray {
            val n = (0.25f * sr).toInt()
            val rnd = Random(7)
            var hp = 0f
            var prev = 0f
            var lp = 0f
            return FloatArray(n) { i ->
                val t = i.toFloat() / sr
                val noise = rnd.nextFloat() * 2f - 1f
                hp = 0.85f * (hp + noise - prev) // 고역 통과
                prev = noise
                lp += 0.45f * (hp - lp) // 너무 날카롭지 않게 (lo-fi)
                val tone = sin(2 * PI * 185.0 * t).toFloat() * exp(-t * 32f) * 0.45f
                (lp * exp(-t * 17f) * 0.9f + tone)
            }
        }

        private fun synthHat(sr: Int, lengthSec: Float): FloatArray {
            val n = (lengthSec * sr).toInt()
            val rnd = Random(11)
            var hp = 0f
            var prev = 0f
            val decay = 4.6f / lengthSec
            return FloatArray(n) { i ->
                val t = i.toFloat() / sr
                val noise = rnd.nextFloat() * 2f - 1f
                hp = 0.6f * (hp + noise - prev)
                prev = noise
                hp * exp(-t * decay) * 0.8f
            }
        }
    }
}

/** 최소 WAV 파서: PCM 16bit / IEEE float 32bit, 모노·스테레오(모노로 합침), 선형 리샘플 */
internal object WavReader {
    fun read(bytes: ByteArray, targetRate: Int): FloatArray? {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bytes.size < 44 || String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
        var pos = 12
        var format = 0
        var channels = 0
        var rate = 0
        var bits = 0
        var dataOff = -1
        var dataLen = 0
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            val size = bb.getInt(pos + 4)
            val body = pos + 8
            when (id) {
                "fmt " -> {
                    format = bb.getShort(body).toInt()
                    channels = bb.getShort(body + 2).toInt()
                    rate = bb.getInt(body + 4)
                    bits = bb.getShort(body + 14).toInt()
                }
                "data" -> {
                    dataOff = body
                    dataLen = minOf(size, bytes.size - body)
                }
            }
            pos = body + size + (size and 1)
        }
        if (dataOff < 0 || channels <= 0 || rate <= 0) return null
        val pcm16 = format == 1 && bits == 16
        val float32 = format == 3 && bits == 32
        if (!pcm16 && !float32) return null
        val frameBytes = channels * bits / 8
        val frames = dataLen / frameBytes
        val mono = FloatArray(frames) { f ->
            var sum = 0f
            for (c in 0 until channels) {
                val at = dataOff + f * frameBytes + c * bits / 8
                sum += if (pcm16) bb.getShort(at) / 32768f else bb.getFloat(at)
            }
            sum / channels
        }
        if (rate == targetRate) return mono
        val ratio = rate.toDouble() / targetRate
        val outLen = (frames / ratio).toInt()
        return FloatArray(outLen) { i ->
            val x = i * ratio
            val i0 = x.toInt().coerceAtMost(frames - 1)
            val i1 = (i0 + 1).coerceAtMost(frames - 1)
            val fr = (x - i0).toFloat()
            mono[i0] + (mono[i1] - mono[i0]) * fr
        }
    }
}
