package ai.syne.app.engine

/**
 * 장르 팩: 템포·스윙·리듬 섹션(드럼·베이스·keys 리듬)·질감만 장르마다 다르다.
 * 조향 멜로디, 화성(코드 진행·펜타토닉), 곡 구조(SongPlanner), 편성 규칙(Arranger),
 * 운전 반응(급제동 테이프 스톱·정차·과속 '곡이 낡는다')은 모든 장르가 같은 코드를 쓴다.
 * 템포는 장르 안에서 고정(원칙 2) — 속도는 편성에만 반영된다.
 *
 * 스윙 표기: 'swing' = 홀수 16분(엇박)을 16분 길이의 몇 배만큼 늦추는가.
 * MPC식 스윙 %로는 50% + swing × 50% (예: 0.16 → 58%).
 */
internal enum class GenrePack(
    val id: String,
    val bpm: Int,
    val swing: Double,
    /** LP 크랙클 기본량(0~1) */
    val vinyl: Float,
    /** 패드 버스 배율 — 힙합은 리듬 섹션이 앞에 나오도록 패드를 낮춘다 */
    val padScale: Float,
    /** 808 베이스(샘플: 피치 드롭 + 긴 감쇠)를 쓰는가. 아니면 사인 베이스 */
    val bass808: Boolean,
    /** 베이스 버스 배율 — 808은 앞에 나와야 장르가 산다 */
    val bassScale: Float = 1f,
) {
    /** Lo-fi: 84 BPM, 스윙 56%, 사인 베이스, 크랙클 많이 */
    LOFI("lofi", 84, 0.12, vinyl = 1f, padScale = 1f, bass808 = false),

    /** Hip-hop(붐뱁): 89 BPM, 스윙 58%, 808 베이스, 묵직한 킥 + 2·4박 스네어 */
    HIPHOP("hiphop", 89, 0.16, vinyl = 0.45f, padScale = 0.6f, bass808 = true, bassScale = 1.8f),
    ;

    /** MPC식 스윙 % */
    val swingPercent: Int get() = Math.round(50 + swing * 50).toInt()

    fun samplesPerStep(sampleRate: Int): Double = sampleRate * 60.0 / bpm / MusicTheory.STEPS_PER_BEAT

    companion object {
        fun of(genreId: String?): GenrePack = entries.firstOrNull { it.id == genreId } ?: LOFI
    }
}
