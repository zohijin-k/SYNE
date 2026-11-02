package ai.syne.app.signals

import ai.syne.app.SyneLog
import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * assets의 녹화 주행(JSON, 10Hz)을 실시간으로 재생한다. 시연·개발용.
 * 경과 시간 기준으로 프레임을 고르므로 지연이 생겨도 재생 속도가 밀리지 않는다.
 *
 * 1회용: start() → stop().
 */
class ReplaySignals(
    context: Context,
    parentScope: CoroutineScope,
    private val assetName: String = DEFAULT_ASSET,
    private val loop: Boolean = true,
) : VehicleSignals {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]))

    private val _source = MutableStateFlow(SignalSource.REPLAY)
    private val _speed = MutableStateFlow(0f)
    private val _steering = MutableStateFlow(0f)
    private val _brake = MutableStateFlow(false)
    private val _turn = MutableStateFlow(TurnSignal.OFF)
    private val _gear = MutableStateFlow(Gear.PARK)
    private val _remain = MutableStateFlow<Int?>(null)
    private val _limit = MutableStateFlow<Int?>(null)
    private val _channels = MutableStateFlow(Channel.entries.associateWith { ChannelState.PENDING })
    private val _positionSec = MutableStateFlow(0f)

    override val source: StateFlow<SignalSource> = _source.asStateFlow()
    override val speedKmh: StateFlow<Float> = _speed.asStateFlow()
    override val steeringDeg: StateFlow<Float> = _steering.asStateFlow()
    override val brakePressed: StateFlow<Boolean> = _brake.asStateFlow()
    override val turnSignal: StateFlow<TurnSignal> = _turn.asStateFlow()
    override val gear: StateFlow<Gear> = _gear.asStateFlow()
    override val remainSec: StateFlow<Int?> = _remain.asStateFlow()
    override val speedLimitKmh: StateFlow<Int?> = _limit.asStateFlow()
    override val channels: StateFlow<Map<Channel, ChannelState>> = _channels.asStateFlow()

    /** 재생 위치(초). 디버그 표시용. */
    val positionSec: StateFlow<Float> = _positionSec.asStateFlow()

    private var started = false

    override fun start() {
        check(!started) { "ReplaySignals is single-use" }
        started = true
        scope.launch(Dispatchers.Default) {
            val trip = try {
                withContext(Dispatchers.IO) {
                    ReplayTrip.parse(appContext.assets.open(assetName).bufferedReader().use { it.readText() })
                }
            } catch (t: Throwable) {
                SyneLog.e("Replay load failed: $assetName", t)
                _channels.value = Channel.entries.associateWith { ChannelState.FAILED }
                return@launch
            }
            SyneLog.i("Replay start: ${trip.name}, ${trip.frames.size} frames, ${trip.durationSec}s")
            _channels.value = Channel.entries.associateWith { ChannelState.LIVE }
            do {
                playOnce(trip)
                if (loop) {
                    delay(LOOP_PAUSE_MS) // 도착(P) 상태를 잠시 유지한 뒤 다시 출발
                }
            } while (loop && isActive)
        }
    }

    override fun stop() {
        scope.cancel()
    }

    private suspend fun playOnce(trip: ReplayTrip) {
        val frames = trip.frames
        if (frames.isEmpty()) return
        val frameMs = (1000L / trip.hz).coerceAtLeast(10L)
        val startMs = SystemClock.elapsedRealtime()
        var idx = 0
        while (scope.isActive) {
            val elapsedSec = (SystemClock.elapsedRealtime() - startMs) / 1000f
            while (idx + 1 < frames.size && frames[idx + 1].t <= elapsedSec) idx++
            emit(frames[idx])
            _positionSec.value = elapsedSec.coerceAtMost(trip.durationSec)
            if (idx == frames.lastIndex) return
            delay(frameMs)
        }
    }

    private fun emit(f: ReplayFrame) {
        // StateFlow는 같은 값이면 통지하지 않으므로 그대로 대입해도 불필요한 재구성이 없다.
        _speed.value = f.speedKmh
        _steering.value = f.steeringDeg
        _brake.value = f.brake
        _turn.value = f.turn
        _gear.value = f.gear
        _remain.value = f.remainSec
        _limit.value = f.speedLimitKmh
    }

    companion object {
        const val DEFAULT_ASSET = "trip_demo.json"
        private const val LOOP_PAUSE_MS = 5_000L
    }
}

data class ReplayFrame(
    val t: Float,
    val speedKmh: Float,
    val steeringDeg: Float,
    val brake: Boolean,
    val turn: TurnSignal,
    val gear: Gear,
    val remainSec: Int?,
    val speedLimitKmh: Int?,
    /** 출발점 기준 로컬 좌표(m). 실제 위경도가 아니며 커버용 경로 형태에만 쓴다. */
    val xM: Float,
    val yM: Float,
)

data class ReplayTrip(
    val name: String,
    val hz: Int,
    val durationSec: Float,
    val frames: List<ReplayFrame>,
) {
    companion object {
        /**
         * 형식: { "hz":10, "fields":["t","speedKmh",...], "frames":[[...], ...] }
         * 필드 순서는 "fields"로 찾으므로 열 추가·재배치에 안전하다. 없는 필드는 기본값.
         */
        fun parse(json: String): ReplayTrip {
            val root = JSONObject(json)
            val fields = root.getJSONArray("fields").let { arr -> List(arr.length()) { arr.getString(it) } }
            val col = fields.withIndex().associate { (i, name) -> name to i }
            val rows = root.getJSONArray("frames")

            fun JSONArray.num(name: String, default: Double = 0.0): Double =
                col[name]?.let { if (isNull(it)) null else optDouble(it, default) } ?: default

            fun JSONArray.intOrNull(name: String): Int? =
                col[name]?.let { if (isNull(it)) null else optInt(it) }

            fun JSONArray.str(name: String): String? =
                col[name]?.let { if (isNull(it)) null else optString(it) }

            val frames = List(rows.length()) { i ->
                val r = rows.getJSONArray(i)
                ReplayFrame(
                    t = r.num("t").toFloat(),
                    speedKmh = r.num("speedKmh").toFloat().coerceAtLeast(0f),
                    steeringDeg = r.num("steeringDeg").toFloat(),
                    brake = r.num("brake") != 0.0,
                    turn = when (r.str("turn")) {
                        "LEFT" -> TurnSignal.LEFT
                        "RIGHT" -> TurnSignal.RIGHT
                        else -> TurnSignal.OFF
                    },
                    gear = when (r.str("gear")) {
                        "P" -> Gear.PARK
                        "R" -> Gear.REVERSE
                        "N" -> Gear.NEUTRAL
                        "D" -> Gear.DRIVE
                        else -> Gear.UNKNOWN
                    },
                    remainSec = r.intOrNull("remainSec"),
                    speedLimitKmh = r.intOrNull("speedLimitKmh"),
                    xM = r.num("xM").toFloat(),
                    yM = r.num("yM").toFloat(),
                )
            }
            return ReplayTrip(
                name = root.optString("name", "replay"),
                hz = root.optInt("hz", 10).coerceAtLeast(1),
                durationSec = root.optDouble("durationSec", frames.lastOrNull()?.t?.toDouble() ?: 0.0).toFloat(),
                frames = frames,
            )
        }
    }
}
