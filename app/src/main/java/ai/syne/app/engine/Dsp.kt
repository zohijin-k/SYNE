package ai.syne.app.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tan

/*
 * 오디오 스레드용 DSP 부품. 렌더 루프 안에서는 객체 할당·박싱·Math.sin 호출을 하지 않는다.
 */

internal object Wavetable {
    const val SIZE = 2048
    val SINE = FloatArray(SIZE + 1) { sin(2.0 * PI * it / SIZE).toFloat() }

    /** phase 0..1 */
    fun sine(phase: Float): Float {
        val x = phase * SIZE
        val i = x.toInt()
        val f = x - i
        val a = SINE[i]
        return a + (SINE[i + 1] - a) * f
    }
}

internal fun wrap01(x: Float): Float = x - kotlin.math.floor(x)

/** 대역 제한 톱니파 보정 */
internal fun polyBlep(t: Float, dt: Float): Float = when {
    t < dt -> {
        val x = t / dt
        x + x - x * x - 1f
    }
    t > 1f - dt -> {
        val x = (t - 1f) / dt
        x * x + x + x + 1f
    }
    else -> 0f
}

/** 부드러운 포화. |x|가 커져도 ±1 근처로 수렴. */
internal fun softClip(x: Float): Float {
    val c = x.coerceIn(-3f, 3f)
    return c * (27f + c * c) / (27f + 9f * c * c)
}

internal class Pan(var l: Float = 0.707f, var r: Float = 0.707f) {
    /** pan -1..1, 등전력 */
    fun set(pan: Float) {
        val a = (pan.coerceIn(-1f, 1f) + 1f) * (PI.toFloat() / 4f)
        l = cos(a)
        r = sin(a)
    }
}

/** 1차 저역통과(버스 색깔용) */
internal class OnePoleLp(sampleRate: Int, cutoffHz: Float) {
    private val a = (1.0 - exp(-2.0 * PI * cutoffHz / sampleRate)).toFloat()
    private var zl = 0f
    private var zr = 0f

    fun process(l: FloatArray, r: FloatArray, len: Int) {
        var sl = zl
        var sr = zr
        for (i in 0 until len) {
            sl += a * (l[i] - sl)
            sr += a * (r[i] - sr)
            l[i] = sl
            r[i] = sr
        }
        zl = sl
        zr = sr
    }
}

/** TPT 상태변수 필터(저역통과). 급제동 스윕용. 계수는 블록 단위로만 갱신. */
internal class SvfLowpass(private val sampleRate: Int) {
    private var a1 = 0f
    private var a2 = 0f
    private var a3 = 0f
    private var ic1l = 0f
    private var ic2l = 0f
    private var ic1r = 0f
    private var ic2r = 0f

    fun setCutoff(hz: Float, q: Float = 1.2f) {
        val fc = hz.coerceIn(20f, sampleRate * 0.45f)
        val g = tan(PI * fc / sampleRate).toFloat()
        val k = 1f / q
        a1 = 1f / (1f + g * (g + k))
        a2 = g * a1
        a3 = g * a2
    }

    fun reset() {
        ic1l = 0f; ic2l = 0f; ic1r = 0f; ic2r = 0f
    }

    fun process(l: FloatArray, r: FloatArray, off: Int, len: Int) {
        for (i in off until off + len) {
            val v3l = l[i] - ic2l
            val v1l = a1 * ic1l + a2 * v3l
            val v2l = ic2l + a2 * ic1l + a3 * v3l
            ic1l = 2f * v1l - ic1l
            ic2l = 2f * v2l - ic2l
            l[i] = v2l

            val v3r = r[i] - ic2r
            val v1r = a1 * ic1r + a2 * v3r
            val v2r = ic2r + a2 * ic1r + a3 * v3r
            ic1r = 2f * v1r - ic1r
            ic2r = 2f * v2r - ic2r
            r[i] = v2r
        }
    }
}

/** 음색 정의 */
internal class Patch(
    val wave: Int,
    val attackSec: Float,
    val decaySec: Float,
    val sustain: Float,
    val releaseSec: Float,
    val detuneCents: Float = 0f,
    /** EP(FM) 전용: 변조 지수와 그 감쇠 시간 */
    val fmIndex: Float = 0f,
    val fmDecaySec: Float = 0.3f,
) {
    companion object {
        const val SINE = 0
        const val TRIANGLE = 1
        const val SAW2 = 2 // 디튠된 톱니파 2개
        const val EP = 3 // 2-op FM 일렉트릭 피아노
    }
}

/** 단음 신시사이저 보이스. 게이트 길이가 지나면 스스로 release. */
internal class SynthVoice(private val sampleRate: Int) {
    var active = false
        private set
    var age = 0L
        private set

    private lateinit var patch: Patch
    private var phase = 0f
    private var phase2 = 0f
    private var modPhase = 0f
    private var inc = 0f
    private var inc2 = 0f
    private var vel = 0f
    private val pan = Pan()
    private var delay = 0
    private var gate = 0

    private var stage = 0 // 1 attack, 2 decay/sustain, 3 release
    private var level = 0f
    private var attackInc = 0f
    private var decayCoef = 0f
    private var releaseCoef = 0f
    private var fm = 0f
    private var fmCoef = 0f

    fun noteOn(midi: Float, velocity: Float, panPos: Float, delaySamples: Int, gateSamples: Int, p: Patch, now: Long) {
        patch = p
        val hz = MusicTheory.midiToHz(midi)
        inc = hz / sampleRate
        inc2 = inc * Math.pow(2.0, p.detuneCents / 1200.0).toFloat()
        vel = velocity
        pan.set(panPos)
        delay = delaySamples
        gate = gateSamples
        phase = 0f
        phase2 = 0.37f
        modPhase = 0f
        level = 0f
        stage = 1
        attackInc = 1f / (p.attackSec * sampleRate).coerceAtLeast(1f)
        decayCoef = exp(-1.0 / (p.decaySec * sampleRate).coerceAtLeast(1f)).toFloat()
        releaseCoef = exp(-1.0 / (p.releaseSec * sampleRate).coerceAtLeast(1f)).toFloat()
        fm = p.fmIndex
        fmCoef = exp(-1.0 / (p.fmDecaySec * sampleRate).coerceAtLeast(1f)).toFloat()
        active = true
        age = now
    }

    fun release() {
        if (active) stage = 3
    }

    fun render(outL: FloatArray, outR: FloatArray, off: Int, len: Int) {
        if (!active) return
        val p = patch
        val sustain = p.sustain
        var i = off
        val end = off + len
        while (i < end) {
            if (delay > 0) {
                delay--
                i++
                continue
            }
            if (gate > 0) {
                gate--
                if (gate == 0 && stage < 3) stage = 3
            }
            when (stage) {
                1 -> {
                    level += attackInc
                    if (level >= 1f) {
                        level = 1f
                        stage = 2
                    }
                }
                2 -> level = sustain + (level - sustain) * decayCoef
                3 -> {
                    level *= releaseCoef
                    if (level < 1e-4f) {
                        active = false
                        return
                    }
                }
            }

            val s = when (p.wave) {
                Patch.SINE -> Wavetable.sine(phase)
                Patch.TRIANGLE -> 4f * kotlin.math.abs(phase - 0.5f) - 1f
                Patch.SAW2 -> {
                    val a = 2f * phase - 1f - polyBlep(phase, inc)
                    val b = 2f * phase2 - 1f - polyBlep(phase2, inc2)
                    (a + b) * 0.5f
                }
                else -> { // EP: 반송파 = 사인, 변조파 1:1, 지수는 지수감쇠
                    val m = Wavetable.sine(modPhase) * fm
                    fm *= fmCoef
                    Wavetable.sine(wrap01(phase + m * 0.16f))
                }
            }
            phase += inc
            if (phase >= 1f) phase -= 1f
            phase2 += inc2
            if (phase2 >= 1f) phase2 -= 1f
            modPhase += inc
            if (modPhase >= 1f) modPhase -= 1f

            val v = s * level * vel
            outL[i] += v * pan.l
            outR[i] += v * pan.r
            i++
        }
    }
}

/** 샘플(드럼) 재생 보이스 */
internal class SampleVoice {
    var active = false
        private set
    var age = 0L
        private set
    private var data: FloatArray = FloatArray(0)
    private var pos = 0
    private var gain = 0f
    private var delay = 0
    private val pan = Pan()

    fun trigger(sample: FloatArray, velocity: Float, panPos: Float, delaySamples: Int, now: Long) {
        data = sample
        pos = 0
        gain = velocity
        delay = delaySamples
        pan.set(panPos)
        active = true
        age = now
    }

    fun render(outL: FloatArray, outR: FloatArray, off: Int, len: Int) {
        if (!active) return
        var i = off
        val end = off + len
        while (i < end) {
            if (delay > 0) {
                delay--
                i++
                continue
            }
            if (pos >= data.size) {
                active = false
                return
            }
            val v = data[pos++] * gain
            outL[i] += v * pan.l
            outR[i] += v * pan.r
            i++
        }
    }
}
