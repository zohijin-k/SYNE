package ai.syne.app.engine

/** 아래 → 위 순서. 제한속도 초과 시 위에서부터 하나씩 뺀다. */
enum class Layer { PAD, BASS, DRUMS, KEYS, LEAD }

/**
 * 마디 경계마다 호출되어 다음 마디의 편성을 정한다. 오디오 스레드 전용(동기화 없음), 순수 로직.
 *
 * - 속도 구간: 정차 PAD / 저속 +BASS·DRUMS / 중속 +KEYS / 고속 +LEAD (히스테리시스로 경계 떨림 방지)
 * - 템포는 건드리지 않는다. 속도는 레이어 수에만 반영(원칙 2).
 * - 제한속도 초과: 마디마다 최상위 레이어를 하나씩 제거(PAD는 남김). 복귀도 마디당 하나씩.
 */
class Arranger {

    /** 0 정차, 1 저속, 2 중속, 3 고속 */
    var level = 0
        private set

    /** 제한속도 초과로 빠진 레이어 수 */
    var removedByLimit = 0
        private set

    fun onBar(speedKmh: Float, speedLimitKmh: Int?, parked: Boolean): List<Layer> {
        if (parked) {
            level = 0
        } else {
            while (level < 3 && speedKmh >= UP_KMH[level]) level++
            while (level > 0 && speedKmh < DOWN_KMH[level - 1]) level--
        }
        val full = LEVEL_LAYERS[level]
        val over = !parked && speedLimitKmh != null && speedLimitKmh > 0 && speedKmh > speedLimitKmh
        removedByLimit = if (over) {
            (removedByLimit + 1).coerceAtMost(full.size - 1)
        } else {
            (removedByLimit - 1).coerceAtLeast(0)
        }
        // 초과에서 복귀하며 레벨이 내려간 경우에도 PAD는 항상 남는다
        return full.take((full.size - removedByLimit).coerceAtLeast(1))
    }

    companion object {
        /** level → level+1 진입 속도 */
        val UP_KMH = floatArrayOf(5f, 30f, 55f)

        /** level+1 → level 이탈 속도 (UP보다 낮게: 히스테리시스) */
        val DOWN_KMH = floatArrayOf(2f, 26f, 50f)

        val LEVEL_LAYERS = listOf(
            listOf(Layer.PAD),
            listOf(Layer.PAD, Layer.BASS, Layer.DRUMS),
            listOf(Layer.PAD, Layer.BASS, Layer.DRUMS, Layer.KEYS),
            listOf(Layer.PAD, Layer.BASS, Layer.DRUMS, Layer.KEYS, Layer.LEAD),
        )
    }
}

/** 브레이크를 holdSec 이상 연속으로 밟으면 한 번만 true. 떼면 재무장. */
class BrakeHoldDetector(private val holdSec: Float = 0.5f) {
    private var heldSec = 0f
    private var fired = false

    fun update(pressed: Boolean, dtSec: Float): Boolean {
        if (!pressed) {
            heldSec = 0f
            fired = false
            return false
        }
        heldSec += dtSec
        if (!fired && heldSec >= holdSec) {
            fired = true
            return true
        }
        return false
    }
}
