package ai.syne.app.engine

import ai.syne.app.SyneLog
import ai.syne.app.signals.Gear
import ai.syne.app.signals.TurnSignal
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.pow

/** 마디가 바뀔 때 오디오 스레드가 내보내는 정보 */
data class BarInfo(
    val bar: Int,
    val layers: List<Layer>,
    val sweeping: Boolean,
    val removedByLimit: Int,
    val chord: String,
)

/**
 * 시퀀서 + 믹서. 오디오 스레드 하나에서만 쓴다(동기화 없음).
 * 16분음표 경계를 샘플 단위로 정확히 맞추고, 편성 변경은 마디 경계(onBar)에서만 일어난다.
 */
internal class Renderer(
    private val sr: Int,
    private val kit: DrumKit,
    private val onBarInfo: (BarInfo) -> Unit,
) {
    companion object {
        const val BLOCK = 1024

        private const val B_PAD = 0
        private const val B_BASS = 1
        private const val B_DRUMS = 2
        private const val B_KEYS = 3
        private const val B_LEAD = 4
        private const val B_ACCENT = 5 // 방향지시등 하이햇. 편성과 무관하게 항상 열려 있음
        private const val NB = 6

        private val BUS_LEVEL = floatArrayOf(0.20f, 0.40f, 0.55f, 0.20f, 0.17f, 0.38f)

        private const val SWEEP_FROM_HZ = 12_000f
        private const val SWEEP_TO_HZ = 250f
        private const val SWING = 0.12 // 홀수 16분 지연 비율
    }

    // ---------------- 제어 입력 ----------------
    private var speed = 0f
    private var steering = 0f
    private var turn = TurnSignal.OFF
    private var gear = Gear.UNKNOWN
    private var limit: Int? = null
    private val brakeDetector = BrakeHoldDetector(0.5f)

    /** 0 무음 ~ 1. SoundEngine이 덕킹·뮤트·정지 페이드에 쓴다. */
    var masterTarget = 1f
    var masterGain = 0f
        private set

    // ---------------- 시간 ----------------
    private val samplesPerStep = MusicTheory.samplesPerStep(sr)
    private val samplesPerBar = samplesPerStep * MusicTheory.STEPS_PER_BAR
    private var clock = 0L
    private var nextStepAt = 0.0
    private var step = -1L
    private var bar = -1
    private var stepInBar = 0
    private val swingSamples = (samplesPerStep * SWING).toInt()

    // ---------------- 편성 ----------------
    private val arranger = Arranger()
    private var layers: List<Layer> = listOf(Layer.PAD)
    private var dropArmed = false
    private var sweeping = false
    private var sweepStart = 0L

    // ---------------- 음색 ----------------
    private val padPatch = Patch(Patch.SAW2, attackSec = 0.6f, decaySec = 1.5f, sustain = 0.8f, releaseSec = 1.4f, detuneCents = 9f)
    private val bassPatch = Patch(Patch.SINE, attackSec = 0.005f, decaySec = 0.35f, sustain = 0.6f, releaseSec = 0.08f)
    private val keysPatch = Patch(Patch.EP, attackSec = 0.003f, decaySec = 0.6f, sustain = 0.15f, releaseSec = 0.25f, fmIndex = 1.6f, fmDecaySec = 0.18f)
    private val leadPatch = Patch(Patch.TRIANGLE, attackSec = 0.008f, decaySec = 0.25f, sustain = 0.45f, releaseSec = 0.18f)

    private val padVoices = Array(12) { SynthVoice(sr) }
    private val bassVoices = Array(4) { SynthVoice(sr) }
    private val keysVoices = Array(16) { SynthVoice(sr) }
    private val leadVoices = Array(4) { SynthVoice(sr) }
    private val drumVoices = Array(12) { SampleVoice() }
    private val accentVoices = Array(8) { SampleVoice() }

    // ---------------- 버스·마스터 ----------------
    private val busL = Array(NB) { FloatArray(BLOCK) }
    private val busR = Array(NB) { FloatArray(BLOCK) }
    private val busGain = FloatArray(NB)
    private val busTarget = FloatArray(NB).also { it[B_PAD] = 1f; it[B_ACCENT] = 1f }
    private val busLp = arrayOf<OnePoleLp?>(
        OnePoleLp(sr, 1_100f), OnePoleLp(sr, 1_400f), null, OnePoleLp(sr, 3_200f), OnePoleLp(sr, 3_800f), null,
    )
    private val busK = (1.0 - exp(-1.0 / (0.12 * sr))).toFloat() // 레이어 페이드 ~120ms
    private val masterK = (1.0 - exp(-1.0 / (0.08 * sr))).toFloat()
    private val mixL = FloatArray(BLOCK)
    private val mixR = FloatArray(BLOCK)
    private val sweepFilter = SvfLowpass(sr)
    private val warmth = OnePoleLp(sr, 9_000f) // lo-fi 고역 정리

    fun updateControls(
        speedKmh: Float,
        steeringDeg: Float,
        brakePressed: Boolean,
        turnSignal: TurnSignal,
        gear: Gear,
        speedLimitKmh: Int?,
        dtSec: Float,
    ) {
        speed = speedKmh
        steering = steeringDeg
        turn = turnSignal
        this.gear = gear
        limit = speedLimitKmh
        if (brakeDetector.update(brakePressed, dtSec) && !dropArmed) {
            dropArmed = true
            SyneLog.d("brake hold ≥0.5s → sweep armed for bar ${bar + 1}")
        }
    }

    fun stepDurationSec(): Float = (samplesPerStep / sr).toFloat()

    /** 인터리브 스테레오 float(L,R,L,R…)로 n프레임 렌더 */
    fun render(out: FloatArray, n: Int) {
        require(n <= BLOCK)
        for (b in 0 until NB) {
            busL[b].fill(0f, 0, n)
            busR[b].fill(0f, 0, n)
        }
        val blockStart = clock
        var i = 0
        while (i < n) {
            val until = ceil(nextStepAt - clock).toInt()
            if (until <= 0) {
                onStep()
                nextStepAt += samplesPerStep
                continue
            }
            val len = minOf(n - i, until)
            renderVoices(i, len)
            i += len
            clock += len
        }

        // 버스 → 믹스
        mixL.fill(0f, 0, n)
        mixR.fill(0f, 0, n)
        for (b in 0 until NB) {
            var g = busGain[b]
            val t = busTarget[b]
            if (g < 1e-4f && t == 0f && !busHasVoices(b)) {
                busGain[b] = 0f
                continue
            }
            val l = busL[b]
            val r = busR[b]
            busLp[b]?.process(l, r, n)
            val level = BUS_LEVEL[b]
            for (k in 0 until n) {
                g += (t - g) * busK
                val a = g * level
                mixL[k] += l[k] * a
                mixR[k] += r[k] * a
            }
            busGain[b] = g
        }

        // 급제동 스윕: 32샘플마다 컷오프 갱신 (지수 곡선)
        if (sweeping) {
            var k = 0
            while (k < n) {
                val len = minOf(32, n - k)
                val progress = ((blockStart + k - sweepStart) / samplesPerBar).toFloat().coerceIn(0f, 1f)
                sweepFilter.setCutoff(SWEEP_FROM_HZ * (SWEEP_TO_HZ / SWEEP_FROM_HZ).pow(progress))
                sweepFilter.process(mixL, mixR, k, len)
                k += len
            }
        }
        warmth.process(mixL, mixR, n)

        var mg = masterGain
        val mt = masterTarget
        for (k in 0 until n) {
            mg += (mt - mg) * masterK
            out[2 * k] = softClip(mixL[k] * mg)
            out[2 * k + 1] = softClip(mixR[k] * mg)
        }
        masterGain = mg
    }

    private fun renderVoices(off: Int, len: Int) {
        for (v in padVoices) v.render(busL[B_PAD], busR[B_PAD], off, len)
        for (v in bassVoices) v.render(busL[B_BASS], busR[B_BASS], off, len)
        for (v in drumVoices) v.render(busL[B_DRUMS], busR[B_DRUMS], off, len)
        for (v in keysVoices) v.render(busL[B_KEYS], busR[B_KEYS], off, len)
        for (v in leadVoices) v.render(busL[B_LEAD], busR[B_LEAD], off, len)
        for (v in accentVoices) v.render(busL[B_ACCENT], busR[B_ACCENT], off, len)
    }

    private fun busHasVoices(b: Int): Boolean = when (b) {
        B_PAD -> padVoices.any { it.active }
        B_BASS -> bassVoices.any { it.active }
        B_DRUMS -> drumVoices.any { it.active }
        B_KEYS -> keysVoices.any { it.active }
        B_LEAD -> leadVoices.any { it.active }
        else -> accentVoices.any { it.active }
    }

    // ------------------------------------------------------------------
    // 시퀀서
    // ------------------------------------------------------------------

    private fun onBar() {
        bar++
        val wasSweeping = sweeping
        sweeping = dropArmed
        dropArmed = false
        if (sweeping) {
            sweepStart = clock
            sweepFilter.reset()
        } else if (wasSweeping) {
            SyneLog.d("bar $bar: drop")
        }

        val prev = layers
        layers = arranger.onBar(speed, limit, parked = gear == Gear.PARK)
        busTarget[B_PAD] = 1f
        busTarget[B_BASS] = if (Layer.BASS in layers) 1f else 0f
        busTarget[B_DRUMS] = if (Layer.DRUMS in layers) 1f else 0f
        busTarget[B_KEYS] = if (Layer.KEYS in layers) 1f else 0f
        busTarget[B_LEAD] = if (Layer.LEAD in layers) 1f else 0f
        busTarget[B_ACCENT] = 1f

        val chord = MusicTheory.PROGRESSION[bar % MusicTheory.PROGRESSION.size]
        val gate = samplesPerBar.toInt()
        chord.notes.forEachIndexed { idx, midi ->
            val pan = -0.3f + 0.2f * idx
            alloc(padVoices).noteOn(midi.toFloat(), 0.5f, pan, 0, gate, padPatch, clock)
        }

        if (prev != layers || sweeping) {
            SyneLog.d(
                "bar $bar ${chord.name} layers=$layers speed=${"%.0f".format(speed)} " +
                    "limit=$limit removed=${arranger.removedByLimit}${if (sweeping) " SWEEP" else ""}",
            )
        }
        onBarInfo(BarInfo(bar, layers, sweeping, arranger.removedByLimit, chord.name))
    }

    private fun onStep() {
        step++
        stepInBar = (step % MusicTheory.STEPS_PER_BAR).toInt()
        val s = stepInBar
        if (s == 0) onBar()

        // 스윕 마디의 마지막 박: 패드만 남기고 끊는다
        if (sweeping && s == 12) {
            for (b in B_BASS..B_ACCENT) busTarget[b] = 0f
        }
        if (sweeping && s >= 12) return

        val chord = MusicTheory.PROGRESSION[bar % MusicTheory.PROGRESSION.size]
        val swing = if (s % 2 == 1) swingSamples else 0
        val stepLen = samplesPerStep.toInt()

        if (Layer.BASS in layers) {
            val root = chord.bassMidi
            when (s) {
                0 -> bass(root, 0.95f, stepLen * 5)
                7 -> bass(root, 0.65f, stepLen * 2, swing)
                10 -> bass(root + 7, 0.8f, stepLen * 3)
                14 -> bass(root + 12, 0.5f, stepLen)
            }
        }

        if (Layer.DRUMS in layers) {
            when (s) {
                0 -> drum(kit.kick, 0.95f)
                7 -> drum(kit.kick, 0.6f, delay = swing)
                10 -> drum(kit.kick, 0.85f)
                4, 12 -> drum(kit.snare, 0.85f)
                15 -> drum(kit.snare, 0.15f, delay = swing) // 고스트
            }
            if (s % 2 == 0) drum(kit.hat, if (s % 4 == 0) 0.55f else 0.38f, pan = 0.15f)
        }

        // 방향지시등: 16분 하이햇 + 오프비트 오픈햇 액센트, 깜빡이 방향으로 패닝
        if (turn != TurnSignal.OFF) {
            val pan = if (turn == TurnSignal.LEFT) -0.6f else 0.6f
            if (s % 2 == 1) accent(kit.hat, 0.42f, pan, swing)
            if (s % 4 == 2) accent(kit.openHat, 0.55f, pan, 0)
        }

        if (Layer.KEYS in layers && (s == 2 || s == 7 || s == 10)) {
            chord.notes.forEachIndexed { idx, midi ->
                alloc(keysVoices).noteOn(
                    midi = midi.toFloat(),
                    velocity = if (s == 10) 0.42f else 0.5f,
                    panPos = -0.2f + 0.13f * idx,
                    delaySamples = swing + idx * 90, // 살짝 긁는 느낌
                    gateSamples = stepLen * 2,
                    p = keysPatch,
                    now = clock,
                )
            }
        }

        if (Layer.LEAD in layers) {
            val idx = MusicTheory.LEAD_STEPS.indexOf(s)
            if (idx >= 0) {
                val motif = MusicTheory.LEAD_MOTIF[bar % MusicTheory.LEAD_MOTIF.size]
                val degree = (motif[idx] + MusicTheory.steeringToDegreeOffset(steering))
                    .coerceIn(MusicTheory.LEAD_MIN_DEGREE, MusicTheory.LEAD_MAX_DEGREE)
                alloc(leadVoices).noteOn(
                    midi = MusicTheory.pentatonicMidi(degree).toFloat(),
                    velocity = 0.6f,
                    panPos = MusicTheory.steeringToPan(steering),
                    delaySamples = swing,
                    gateSamples = stepLen * 2,
                    p = leadPatch,
                    now = clock,
                )
            }
        }
    }

    private fun bass(midi: Int, vel: Float, gate: Int, delay: Int = 0) {
        alloc(bassVoices).noteOn(midi.toFloat(), vel, 0f, delay, gate, bassPatch, clock)
    }

    private fun drum(sample: FloatArray, vel: Float, pan: Float = 0f, delay: Int = 0) {
        alloc(drumVoices).trigger(sample, vel, pan, delay, clock)
    }

    private fun accent(sample: FloatArray, vel: Float, pan: Float, delay: Int) {
        alloc(accentVoices).trigger(sample, vel, pan, delay, clock)
    }

    private fun alloc(pool: Array<SynthVoice>): SynthVoice {
        var oldest = pool[0]
        for (v in pool) {
            if (!v.active) return v
            if (v.age < oldest.age) oldest = v
        }
        return oldest
    }

    private fun alloc(pool: Array<SampleVoice>): SampleVoice {
        var oldest = pool[0]
        for (v in pool) {
            if (!v.active) return v
            if (v.age < oldest.age) oldest = v
        }
        return oldest
    }
}
