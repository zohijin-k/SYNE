package ai.syne.app.engine

import ai.syne.app.SyneLog
import ai.syne.app.signals.VehicleSignals
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Process
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class EngineState(
    val playing: Boolean = false,
    val bar: Int = 0,
    val chord: String = "",
    val layers: List<Layer> = emptyList(),
    val sweeping: Boolean = false,
    val removedByLimit: Int = 0,
    val ducked: Boolean = false,
    val muted: Boolean = false,
    val sampleRate: Int = 0,
)

/**
 * AudioTrack 기반 실시간 합성 엔진(Lo-fi 팩).
 * 전용 오디오 스레드가 블록(1024프레임)마다 차량 신호의 최신값(StateFlow.value)을 읽어 렌더한다.
 * 신호 수집 코루틴이 따로 없어 신호 갱신 빈도와 무관하게 CPU가 일정하다.
 *
 * 상태(state)는 마디 경계에서만 갱신된다(약 0.35Hz) → UI가 자주 다시 그릴 일이 없다.
 */
class SoundEngine(context: Context) {

    private val assets = context.applicationContext.assets
    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()

    @Volatile private var signals: VehicleSignals? = null
    @Volatile private var stopRequested = false
    @Volatile private var ducked = false
    @Volatile private var muted = false
    private var thread: Thread? = null

    @Synchronized
    fun start(signals: VehicleSignals) {
        this.signals = signals
        if (thread?.isAlive == true && !stopRequested) return
        thread?.join(500) // 페이드아웃 중인 이전 스레드 정리
        stopRequested = false
        thread = Thread(::runLoop, "SYNE-audio").also { it.start() }
    }

    /** 짧게 페이드아웃한 뒤 오디오 스레드가 스스로 종료한다. 호출 스레드를 막지 않는다. */
    @Synchronized
    fun stop() {
        stopRequested = true
    }

    /** 내비 안내 등 일시적 포커스 손실(덕킹 허용) */
    fun setDucked(value: Boolean) {
        ducked = value
        _state.update { it.copy(ducked = value) }
    }

    /** 통화 등 일시적 포커스 손실(덕킹 불가) — 시간은 계속 흐르고 소리만 끈다 */
    fun setMuted(value: Boolean) {
        muted = value
        _state.update { it.copy(muted = value) }
    }

    private fun runLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val sr = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC).takeIf { it in 22_050..96_000 } ?: 48_000
        val block = Renderer.BLOCK
        val track = try {
            buildTrack(sr, block)
        } catch (t: Throwable) {
            SyneLog.e("AudioTrack init failed", t)
            return
        }

        val renderer = Renderer(sr, DrumKit.load(assets, sr)) { info ->
            _state.update {
                it.copy(
                    bar = info.bar,
                    chord = info.chord,
                    layers = info.layers,
                    sweeping = info.sweeping,
                    removedByLimit = info.removedByLimit,
                )
            }
        }
        val out = FloatArray(block * 2)
        val dt = block.toFloat() / sr
        SyneLog.i("SoundEngine start: ${sr}Hz, block=$block, ${MusicTheory.BPM}BPM, step=${"%.1f".format(MusicTheory.samplesPerStep(sr))} samples")
        _state.update { it.copy(playing = true, sampleRate = sr) }

        try {
            track.play()
            while (true) {
                signals?.let { s ->
                    renderer.updateControls(
                        speedKmh = s.speedKmh.value,
                        steeringDeg = s.steeringDeg.value,
                        brakePressed = s.brakePressed.value,
                        turnSignal = s.turnSignal.value,
                        gear = s.gear.value,
                        speedLimitKmh = s.speedLimitKmh.value,
                        dtSec = dt,
                    )
                }
                renderer.masterTarget = when {
                    stopRequested || muted -> 0f
                    ducked -> DUCK_GAIN
                    else -> 1f
                }
                renderer.render(out, block)
                val written = track.write(out, 0, out.size, AudioTrack.WRITE_BLOCKING)
                if (written < 0) {
                    SyneLog.e("AudioTrack write error $written")
                    break
                }
                if (stopRequested && renderer.masterGain < 1e-3f) break
            }
        } catch (t: Throwable) {
            SyneLog.e("audio loop crashed", t)
        } finally {
            runCatching { track.stop() }
            track.release()
            _state.value = EngineState(ducked = ducked, muted = muted)
            SyneLog.i("SoundEngine stopped")
        }
    }

    private fun buildTrack(sr: Int, block: Int): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
        val bytes = maxOf(minBuf, block * 2 * 4 * 3) // 3블록 ≈ 64ms
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sr)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build(),
            )
            .setBufferSizeInBytes(bytes)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private companion object {
        const val DUCK_GAIN = 0.22f
    }
}
