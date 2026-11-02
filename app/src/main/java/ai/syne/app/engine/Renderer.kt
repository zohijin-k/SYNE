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
    val section: Section,
    val navBased: Boolean,
    val sweeping: Boolean,
    val removedByLimit: Int,
    val chord: String,
    val smoothness: Int,
    val hardBrakes: Int,
    val settling: Boolean,
    val melodyTone: MelodyTone?,
)

/** 렌더러가 밖으로 내보내는 기록. 모두 오디오 스레드에서 호출된다. */
internal interface RendererSink {
    fun onBar(info: BarInfo)
    fun onSecond(sample: SecondSample, layersMask: Int, section: Section)
    /** 조향 멜로디 노트. 들리지 않는 마디(제한속도 초과로 제거 등)에도 선율은 기록한다. */
    fun onMelodyNote(tSec: Float, midi: Int, durSec: Float)
}

/**
 * 시퀀서 + 믹서 + 주행 분석. 오디오 스레드 하나에서만 쓴다(동기화 없음).
 * 16분음표 경계를 샘플 단위로 맞추고, 편성 변경은 마디 경계(onBar)에서만 일어난다.
 * 예외: '잦아듦'(정지 직전 페이드)은 마디 중간에도 줄어들 수 있지만, 다시 커지는 건 마디 경계에서만.
 */
internal class Renderer(
    private val sr: Int,
    private val kit: DrumKit,
    private val sink: RendererSink,
) {
    companion object {
        const val BLOCK = 1024

        private const val B_PAD = 0
        private const val B_BASS = 1
        private const val B_DRUMS = 2
        private const val B_KEYS = 3
        private const val B_MELODY = 4
        private const val B_RICH = 5
        private const val B_ACCENT = 6 // 방향지시등 하이햇. 편성과 무관
        private const val NB = 7

        private val BUS_LEVEL = floatArrayOf(0.22f, 0.40f, 0.55f, 0.20f, 0.17f, 0.13f, 0.38f)

        /** 잦아듦: 정지까지 남은 비율 f(1→0)에서 각 레이어가 사라지는 구간 [lo, hi]. 위 레이어부터 먼저. */
        private val SETTLE_LO = floatArrayOf(0f, 0.00f, 0.25f, 0.50f, 0.75f, 0f, 0f)
        private val SETTLE_HI = floatArrayOf(0f, 0.45f, 0.65f, 0.85f, 1.00f, 0f, 0f)
        private const val SETTLE_BARS = 2f

        private const val SWEEP_FROM_HZ = 12_000f
        private const val SWEEP_TO_HZ = 250f
        private const val SWING = 0.12
    }

    // ---------------- 제어 입력 ----------------
    private var speed = 0f
    private var steering = 0f
    private var turn = TurnSignal.OFF
    private var gear = Gear.UNKNOWN
    private var limit: Int? = null
    private var remainSec: Int? = null

    val drive = DriveState()
    val planner = SongPlanner()

    /** 0 무음 ~ 1. SoundEngine이 덕킹·뮤트·정지 페이드에 쓴다. */
    var masterTarget = 1f
    var masterGain = 0f
        private set

    /** 엔딩까지 끝나 곡이 완결되었는가 */
    var ended = false
        private set

    // ---------------- 시간 ----------------
    private val samplesPerStep = MusicTheory.samplesPerStep(sr)
    private val samplesPerBar = samplesPerStep * MusicTheory.STEPS_PER_BAR
    private val barSec = (samplesPerBar / sr).toFloat()
    var clock = 0L
        private set
    private var nextStepAt = 0.0
    private var step = -1L
    var bar = -1
        private set
    private var barStart = 0L
    private val swingSamples = (samplesPerStep * SWING).toInt()

    // ---------------- 편성 ----------------
    private val arranger = Arranger()
    var layers: List<Layer> = listOf(Layer.PAD)
        private set
    private var chord = MusicTheory.PROGRESSION[0]
    private var dropArmed = false
    private var sweeping = false
    private var cut = false
    private var settleLatched = 1f

    /** 잦아듦 진행 중인가(디버그용) */
    val settling: Boolean get() = settleLatched < 0.999f

    // ---------------- 음색 ----------------
    private val padPatch = Patch(Patch.SAW2, attackSec = 0.6f, decaySec = 1.5f, sustain = 0.8f, releaseSec = 1.4f, detuneCents = 9f)
    private val richPatch = Patch(Patch.SAW2, attackSec = 1.2f, decaySec = 2.0f, sustain = 0.85f, releaseSec = 1.8f, detuneCents = 14f)
    private val bassPatch = Patch(Patch.SINE, attackSec = 0.005f, decaySec = 0.35f, sustain = 0.6f, releaseSec = 0.08f)
    private val keysPatch = Patch(Patch.EP, attackSec = 0.003f, decaySec = 0.6f, sustain = 0.15f, releaseSec = 0.25f, fmIndex = 1.6f, fmDecaySec = 0.18f)
    // 조향 멜로디 음색 3종 (속도 구간별)
    private val pluckPatch = Patch(Patch.EP, attackSec = 0.002f, decaySec = 0.22f, sustain = 0f, releaseSec = 0.12f, fmIndex = 2.2f, fmDecaySec = 0.04f)
    private val melodyKeysPatch = Patch(Patch.EP, attackSec = 0.003f, decaySec = 0.5f, sustain = 0.25f, releaseSec = 0.25f, fmIndex = 1.1f, fmDecaySec = 0.3f)
    private val leadPatch = Patch(Patch.SAW2, attackSec = 0.012f, decaySec = 0.3f, sustain = 0.55f, releaseSec = 0.2f, detuneCents = 7f)

    /** 이번 마디 멜로디 음색 */
    var melodyTone: MelodyTone? = null
        private set

    private val padVoices = Array(10) { SynthVoice(sr) }
    private val richVoices = Array(8) { SynthVoice(sr) }
    private val bassVoices = Array(4) { SynthVoice(sr) }
    private val keysVoices = Array(16) { SynthVoice(sr) }
    private val melodyVoices = Array(10) { SynthVoice(sr) }
    private val drumVoices = Array(12) { SampleVoice() }
    private val accentVoices = Array(8) { SampleVoice() }

    // ---------------- 버스·마스터 ----------------
    private val busL = Array(NB) { FloatArray(BLOCK) }
    private val busR = Array(NB) { FloatArray(BLOCK) }
    private val busGain = FloatArray(NB)
    private val busBase = FloatArray(NB).also { it[B_PAD] = 1f; it[B_ACCENT] = 1f }
    private val busLp = arrayOf<OnePoleLp?>(
        OnePoleLp(sr, 1_100f), OnePoleLp(sr, 1_400f), null, OnePoleLp(sr, 3_200f), OnePoleLp(sr, 3_800f),
        OnePoleLp(sr, 2_400f), null,
    )
    private val busK = (1.0 - exp(-1.0 / (0.12 * sr))).toFloat() // 레이어 페이드 ~120ms
    private val masterK = (1.0 - exp(-1.0 / (0.08 * sr))).toFloat()
    private val mixL = FloatArray(BLOCK)
    private val mixR = FloatArray(BLOCK)
    private val sweepFilter = SvfLowpass(sr)
    private val warmth = OnePoleLp(sr, 9_000f)

    fun updateControls(
        speedKmh: Float,
        steeringDeg: Float,
        brakePressed: Boolean,
        turnSignal: TurnSignal,
        gear: Gear,
        speedLimitKmh: Int?,
        remainSec: Int?,
        dtSec: Float,
    ) {
        speed = speedKmh
        steering = steeringDeg
        turn = turnSignal
        this.gear = gear
        limit = speedLimitKmh
        this.remainSec = remainSec
        val driving = gear != Gear.PARK && gear != Gear.UNKNOWN

        val hard = drive.update(speedKmh, steeringDeg, brakePressed, driving, dtSec) { s ->
            sink.onSecond(s, layers.toMask(), planner.section)
        }
        if (hard && !dropArmed) {
            dropArmed = true
            SyneLog.d("HARD BRAKE #${drive.hardBrakeCount} (decel ${"%.1f".format(drive.decelMs2)} m/s²) → sweep on bar ${bar + 1}")
        }

        // 잦아듦: 정지 직전 2마디 동안 위 레이어부터 페이드. 줄어드는 쪽만 즉시 반영.
        val settleNow = if (!driving) 1f else (drive.timeToStopSec / (SETTLE_BARS * barSec)).coerceIn(0f, 1f)
        if (settleNow < settleLatched) {
            if (settleLatched >= 0.999f) {
                SyneLog.d("SETTLE start: 정지까지 약 ${"%.1f".format(drive.timeToStopSec)}s (bar $bar, ${"%.0f".format(speedKmh)}km/h)")
            }
            settleLatched = settleNow
        }
    }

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

        mixL.fill(0f, 0, n)
        mixR.fill(0f, 0, n)
        for (b in 0 until NB) {
            val t = busTarget(b)
            var g = busGain[b]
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

        if (sweeping) {
            var k = 0
            while (k < n) {
                val len = minOf(32, n - k)
                val progress = ((blockStart + k - barStart) / samplesPerBar).toFloat().coerceIn(0f, 1f)
                sweepFilter.setCutoff(SWEEP_FROM_HZ * (SWEEP_TO_HZ / SWEEP_FROM_HZ).pow(progress))
                sweepFilter.process(mixL, mixR, k, len)
                k += len
            }
        }
        warmth.process(mixL, mixR, n)

        // 엔딩 마지막 마디: 마디 길이에 걸쳐 끝까지 페이드
        val endFade = planner.section == Section.ENDING && planner.endingBar == SongPlanner.ENDING_BARS - 1
        var mg = masterGain
        val mt = masterTarget
        for (k in 0 until n) {
            mg += (mt - mg) * masterK
            val f = if (endFade) {
                (1f - ((blockStart + k - barStart) / samplesPerBar).toFloat()).coerceIn(0f, 1f).let { it * it }
            } else 1f
            out[2 * k] = softClip(mixL[k] * mg * f)
            out[2 * k + 1] = softClip(mixR[k] * mg * f)
        }
        masterGain = mg
    }

    private fun busTarget(b: Int): Float {
        var t = busBase[b]
        if (t == 0f) return 0f
        if (cut && b != B_PAD && b != B_RICH) return 0f
        if ((b == B_MELODY || b in B_BASS..B_KEYS) && settleLatched < 1f) {
            val x = ((settleLatched - SETTLE_LO[b]) / (SETTLE_HI[b] - SETTLE_LO[b])).coerceIn(0f, 1f)
            t *= x * x * (3f - 2f * x)
        }
        return t
    }

    private fun renderVoices(off: Int, len: Int) {
        for (v in padVoices) v.render(busL[B_PAD], busR[B_PAD], off, len)
        for (v in richVoices) v.render(busL[B_RICH], busR[B_RICH], off, len)
        for (v in bassVoices) v.render(busL[B_BASS], busR[B_BASS], off, len)
        for (v in drumVoices) v.render(busL[B_DRUMS], busR[B_DRUMS], off, len)
        for (v in keysVoices) v.render(busL[B_KEYS], busR[B_KEYS], off, len)
        for (v in melodyVoices) v.render(busL[B_MELODY], busR[B_MELODY], off, len)
        for (v in accentVoices) v.render(busL[B_ACCENT], busR[B_ACCENT], off, len)
    }

    private fun busHasVoices(b: Int): Boolean = when (b) {
        B_PAD -> padVoices.any { it.active }
        B_RICH -> richVoices.any { it.active }
        B_BASS -> bassVoices.any { it.active }
        B_DRUMS -> drumVoices.any { it.active }
        B_KEYS -> keysVoices.any { it.active }
        B_MELODY -> melodyVoices.any { it.active }
        else -> accentVoices.any { it.active }
    }

    // ------------------------------------------------------------------
    // 시퀀서
    // ------------------------------------------------------------------

    private fun onBar() {
        bar++
        barStart = clock
        cut = false
        val section = planner.onBar(bar, (clock.toDouble() / sr).toFloat(), remainSec, gear)
        if (section == Section.END) {
            ended = true
            return
        }

        val wasSweeping = sweeping
        sweeping = dropArmed && section != Section.ENDING
        dropArmed = false
        if (sweeping) sweepFilter.reset() else if (wasSweeping) SyneLog.d("bar $bar: drop")

        // 잦아듦은 마디 경계에서만 다시 열린다
        settleLatched = if (gear == Gear.PARK || gear == Gear.UNKNOWN) 1f
        else (drive.timeToStopSec / (SETTLE_BARS * barSec)).coerceIn(0f, 1f)

        val prev = layers
        val prevTone = melodyTone
        if (section == Section.ENDING) {
            chord = MusicTheory.PROGRESSION[MusicTheory.ENDING_CHORDS[planner.endingBar]]
            layers = buildList {
                add(Layer.PAD); add(Layer.MELODY); add(Layer.BASS); add(Layer.KEYS)
                if (drive.richEligible) add(Layer.RICH)
            }
            settleLatched = 1f
        } else {
            chord = MusicTheory.PROGRESSION[bar % MusicTheory.PROGRESSION.size]
            val base = arranger.onBar(speed, limit, parked = gear == Gear.PARK, maxLayers = planner.maxLayers())
            val rich = drive.richEligible && arranger.removedByLimit == 0
            layers = if (rich) base + Layer.RICH else base
        }
        melodyTone = if (section == Section.ENDING) MelodyTone.KEYS else arranger.melodyTone
        busBase[B_PAD] = 1f
        busBase[B_BASS] = if (Layer.BASS in layers) 1f else 0f
        busBase[B_DRUMS] = if (Layer.DRUMS in layers || section == Section.ENDING) 1f else 0f
        busBase[B_KEYS] = if (Layer.KEYS in layers) 1f else 0f
        busBase[B_MELODY] = if (Layer.MELODY in layers) 1f else 0f
        busBase[B_RICH] = if (Layer.RICH in layers) 1f else 0f
        busBase[B_ACCENT] = 1f

        // 패드(3화음)와 풍성함(7th·9th)은 마디마다 새로 깐다
        val lastEndingBar = section == Section.ENDING && planner.endingBar == SongPlanner.ENDING_BARS - 1
        val gate = if (lastEndingBar) (samplesPerBar * 0.9).toInt() else samplesPerBar.toInt()
        chord.triad.forEachIndexed { idx, midi ->
            alloc(padVoices).noteOn(midi.toFloat(), 0.55f, -0.3f + 0.3f * idx, 0, gate, padPatch, clock)
        }
        if (Layer.RICH in layers) {
            chord.ext.forEachIndexed { idx, midi ->
                alloc(richVoices).noteOn(midi.toFloat(), 0.5f, if (idx == 0) -0.5f else 0.5f, 0, gate, richPatch, clock)
            }
        }

        if (prev != layers || prevTone != melodyTone || sweeping || bar == 0 || section != lastLoggedSection) {
            SyneLog.d(
                "bar $bar [${section.label}${if (planner.navBased) "·nav" else ""}] ${chord.name} layers=$layers " +
                    "melody=${melodyTone?.label ?: "-"} " +
                    "speed=${"%.0f".format(speed)} limit=$limit removed=${arranger.removedByLimit} " +
                    "smooth=${drive.smoothness}${if (sweeping) " SWEEP" else ""}",
            )
            lastLoggedSection = section
        }
        sink.onBar(
            BarInfo(
                bar = bar, layers = layers, section = section, navBased = planner.navBased, sweeping = sweeping,
                removedByLimit = arranger.removedByLimit, chord = chord.name, smoothness = drive.smoothness,
                hardBrakes = drive.hardBrakeCount, settling = settling, melodyTone = melodyTone,
            ),
        )
    }

    private var lastLoggedSection: Section? = null

    private fun onStep() {
        step++
        val s = (step % MusicTheory.STEPS_PER_BAR).toInt()
        if (s == 0) onBar()
        if (ended) return
        if (planner.section == Section.ENDING) {
            endingStep(s)
            return
        }

        // 급제동 스윕 마디의 마지막 박: 패드·풍성함만 남기고 끊는다
        if (sweeping && s == 12) cut = true
        if (cut) return

        val swing = if (s % 2 == 1) swingSamples else 0
        val stepLen = samplesPerStep.toInt()
        val climax = planner.section == Section.CLIMAX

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
                15 -> drum(kit.snare, 0.15f, delay = swing)
            }
            if (s % 2 == 0) drum(kit.hat, if (s % 4 == 0) 0.55f else 0.38f, pan = 0.15f)
            else if (climax) drum(kit.hat, 0.22f, pan = -0.15f, delay = swing) // 클라이맥스: 16분 하이햇
        }

        if (turn != TurnSignal.OFF) {
            val pan = if (turn == TurnSignal.LEFT) -0.6f else 0.6f
            if (s % 2 == 1) accent(kit.hat, 0.42f, pan, swing)
            if (s % 4 == 2) accent(kit.openHat, 0.55f, pan, 0)
        }

        if (Layer.KEYS in layers && (s == 2 || s == 7 || s == 10 || (climax && s == 14))) {
            chord.keys.forEachIndexed { idx, midi ->
                alloc(keysVoices).noteOn(
                    midi = midi.toFloat(),
                    velocity = if (s == 10) 0.42f else 0.5f,
                    panPos = -0.2f + 0.13f * idx,
                    delaySamples = swing + idx * 90,
                    gateSamples = stepLen * 2,
                    p = keysPatch,
                    now = clock,
                )
            }
        }

        // 조향 멜로디: 움직이는 동안 선율은 항상 진행(기록), 소리는 MELODY 레이어가 있을 때만
        if (arranger.melodyLine) {
            val audible = Layer.MELODY in layers
            val motif = MusicTheory.LEAD_MOTIF[bar % MusicTheory.LEAD_MOTIF.size]
            val offset = MusicTheory.steeringToDegreeOffset(steering)
            val idx = MusicTheory.LEAD_STEPS.indexOf(s)
            if (idx >= 0) melody(motif[idx] + offset, swing, stepLen * 2, audible = audible)
            if (climax) {
                val e = MusicTheory.LEAD_CLIMAX_EXTRA_STEPS.indexOf(s)
                if (e >= 0) melody(motif[MusicTheory.LEAD_CLIMAX_EXTRA_FROM[e]] + 2 + offset, swing, stepLen, vel = 0.45f, audible = audible)
            }
        }
    }

    /** 엔딩 4마디: F – G – Am – Am. 리드가 A4로 내려앉고 마지막 마디는 울림만 남기며 페이드. */
    private fun endingStep(s: Int) {
        val eb = planner.endingBar
        val stepLen = samplesPerStep.toInt()
        if (s == 0 && eb < 3) {
            bass(chord.bassMidi, 0.85f, stepLen * 15)
            chord.keys.forEachIndexed { idx, midi ->
                alloc(keysVoices).noteOn(midi.toFloat(), 0.45f, -0.2f + 0.13f * idx, idx * 140, stepLen * 12, keysPatch, clock)
            }
        }
        when {
            eb == 0 && (s == 0 || s == 8) -> drum(kit.kick, 0.7f)
            eb == 0 && s == 12 -> drum(kit.snare, 0.5f)
            (eb == 1 || eb == 2) && s == 0 -> drum(kit.kick, 0.8f)
        }
        if (eb < MusicTheory.ENDING_LEAD_STEPS.size) {
            val i = MusicTheory.ENDING_LEAD_STEPS[eb].indexOf(s)
            if (i >= 0) {
                val last = eb == MusicTheory.ENDING_LEAD_STEPS.size - 1
                melody(MusicTheory.ENDING_LEAD_DEGREES[eb][i], 0, if (last) stepLen * 24 else stepLen * 3, vel = 0.55f, steer = false)
            }
        }
    }

    private fun melody(degree: Int, delay: Int, gate: Int, vel: Float = 0.6f, steer: Boolean = true, audible: Boolean = true) {
        val d = degree.coerceIn(MusicTheory.LEAD_MIN_DEGREE, MusicTheory.LEAD_MAX_DEGREE)
        val midi = MusicTheory.pentatonicMidi(d)
        sink.onMelodyNote(((clock + delay).toDouble() / sr).toFloat(), midi, gate.toFloat() / sr)
        if (!audible) return
        val pan = if (steer) MusicTheory.steeringToPan(steering) else 0f
        when (melodyTone ?: MelodyTone.PLUCK) {
            MelodyTone.PLUCK ->
                alloc(melodyVoices).noteOn(midi.toFloat(), vel * 0.95f, pan, delay, gate, pluckPatch, clock)
            MelodyTone.KEYS ->
                alloc(melodyVoices).noteOn(midi.toFloat(), vel, pan, delay, gate, melodyKeysPatch, clock)
            MelodyTone.LEAD -> { // 밝은 lead: 한 옥타브 위 + 원음 살짝
                alloc(melodyVoices).noteOn((midi + 12).toFloat(), vel * 0.55f, pan, delay, gate, leadPatch, clock)
                alloc(melodyVoices).noteOn(midi.toFloat(), vel * 0.35f, pan, delay, gate, leadPatch, clock)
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
