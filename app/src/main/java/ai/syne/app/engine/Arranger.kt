package ai.syne.app.engine

/**
 * 아래 → 위 순서. 제한속도 초과 시 위에서부터 하나씩 뺀다(KEYS → DRUMS → BASS → MELODY, PAD는 남김).
 * MELODY는 조향 멜로디로, 움직이는 동안(5km/h~) 항상 나오고 속도는 음색만 바꾼다([MelodyTone]).
 * RICH(패드의 7th·9th 화음)는 속도와 무관하게 '부드러운 주행 30초 유지'로만 붙는 보상 레이어.
 */
enum class Layer { PAD, MELODY, BASS, DRUMS, KEYS, RICH }

/** 조향 멜로디 음색: 5~30km/h 부드러운 pluck / 30~55 keys / 55~ 밝은 lead(+옥타브) */
enum class MelodyTone(val label: String) { PLUCK("pluck"), KEYS("keys"), LEAD("lead") }

/** 레이어 집합 ↔ 비트마스크(기록용) */
fun List<Layer>.toMask(): Int = fold(0) { m, l -> m or (1 shl l.ordinal) }

/**
 * 마디 경계마다 호출되어 다음 마디의 편성을 정한다. 오디오 스레드 전용(동기화 없음), 순수 로직.
 *
 * - 속도 구간: 정차 PAD / 저속(5~) +MELODY·BASS·DRUMS / 중속(30~) +KEYS / 고속(55~) 멜로디가 밝은 lead로
 *   (히스테리시스로 경계 떨림 방지)
 * - 템포는 건드리지 않는다. 속도는 레이어 수와 멜로디 음색에만 반영(원칙 2).
 * - 제한속도 초과: 마디마다 최상위 레이어를 하나씩 제거(멜로디는 마지막, PAD는 남김). 복귀도 마디당 하나씩.
 *   초과 중에는 멜로디 음색도 pluck으로 낮춘다(과속을 밝은 소리로 보상하지 않음).
 */
class Arranger {

    /** 0 정차, 1 저속, 2 중속, 3 고속 */
    var level = 0
        private set

    /** 제한속도 초과로 빠진 레이어 수 */
    var removedByLimit = 0
        private set

    /** 이번 마디 멜로디 음색. 정차(level 0)면 null */
    val melodyTone: MelodyTone?
        get() = when {
            level == 0 -> null
            removedByLimit > 0 -> MelodyTone.PLUCK
            level == 1 -> MelodyTone.PLUCK
            level == 2 -> MelodyTone.KEYS
            else -> MelodyTone.LEAD
        }

    /** 멜로디 '선율'이 진행 중인가(들리든 안 들리든). 노트 로그는 이 기준으로 항상 기록한다. */
    val melodyLine: Boolean get() = level >= 1

    /**
     * @param maxLayers 곡 구간(SongPlanner)이 거는 상한. 줄이기만 하고 늘리지는 않는다.
     */
    fun onBar(speedKmh: Float, speedLimitKmh: Int?, parked: Boolean, maxLayers: Int = 5): List<Layer> {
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
        return full.take((full.size - removedByLimit).coerceAtLeast(1)).take(maxLayers.coerceAtLeast(1))
    }

    companion object {
        /** level → level+1 진입 속도 */
        val UP_KMH = floatArrayOf(5f, 30f, 55f)

        /** level+1 → level 이탈 속도 (UP보다 낮게: 히스테리시스) */
        val DOWN_KMH = floatArrayOf(2f, 26f, 50f)

        val LEVEL_LAYERS = listOf(
            listOf(Layer.PAD),
            listOf(Layer.PAD, Layer.MELODY, Layer.BASS, Layer.DRUMS),
            listOf(Layer.PAD, Layer.MELODY, Layer.BASS, Layer.DRUMS, Layer.KEYS),
            listOf(Layer.PAD, Layer.MELODY, Layer.BASS, Layer.DRUMS, Layer.KEYS), // 고속은 레이어 대신 음색이 밝아짐
        )
    }
}
