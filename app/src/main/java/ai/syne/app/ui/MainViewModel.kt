package ai.syne.app.ui

import ai.syne.app.Genre
import ai.syne.app.SyneLog
import ai.syne.app.engine.Section
import ai.syne.app.library.AlbumCard
import ai.syne.app.library.AlbumEntity
import ai.syne.app.library.TrackRow
import ai.syne.app.library.TripEntity
import ai.syne.app.service.PlaybackService
import ai.syne.app.signals.Gear
import ai.syne.app.signals.ReplaySignals
import ai.syne.app.signals.SignalHub
import ai.syne.app.syneApp
import android.app.Application
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface Route {
    data object Home : Route
    data object Library : Route
    data class Album(val id: Long) : Route
    data class Track(val id: Long) : Route
    data object Debug : Route
}

/** 주행 화면에 보이는 것은 이것뿐: 파동(정지 그래픽) + '코스 앨범 Vol.n · 장르' 한 줄. 4초마다 갱신 */
data class DrivingUi(val albumLine: String, val wave: WaveData)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val syne = app.syneApp
    private val trips = syne.trips

    // ---------- 내비게이션 (정차 중에만 의미 있음) ----------
    private val stack = MutableStateFlow<List<Route>>(listOf(Route.Home))
    val route: StateFlow<Route> = stack.map { it.last() }.stateIn(viewModelScope, SharingStarted.Eagerly, Route.Home)

    fun push(r: Route) {
        stack.value = stack.value + r
    }

    fun pop(): Boolean {
        if (stack.value.size <= 1) return false
        stack.value = stack.value.dropLast(1)
        return true
    }

    // ---------- 주행 여부: P 이외 기어면 주행 화면 강제 ----------
    val driving: StateFlow<Boolean> = syne.signals.gear
        .map { it != Gear.PARK && it != Gear.UNKNOWN }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** 지금 만들고 있는 코스 앨범(예측) — 곡 시작 위치·내비 목적지로 계산, 좌표는 화면에 나가지 않음 */
    val courseLine: StateFlow<String?> = combine(
        syne.engine.state.map { it.playing }.distinctUntilChanged(), syne.signals.position, syne.signals.destination,
    ) { p, pos, dest -> Triple(p, pos, dest) }
        .mapLatest { (p, pos, dest) -> if (p) trips.predictCourse(pos, dest) else null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** 주행 화면 상태: 4초에 한 번만 스냅샷(원칙 1·5). 애니메이션·전환 효과 없음 */
    val drivingUi: StateFlow<DrivingUi> = driving.flatMapLatest { d ->
        if (!d) flowOf(snapshot()) else flow {
            while (true) {
                emit(snapshot())
                delay(4_000)
            }
        }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(3_000), snapshot())

    private fun snapshot(): DrivingUi {
        val e = syne.engine.state.value
        val genre = syne.genre.value.label
        val line = courseLine.value?.let { "$it · $genre" } ?: genre
        val wave = if (e.playing) WaveData(e.layers.size.coerceAtLeast(1), e.smoothness, e.recentNotes) else WaveData.Calm
        return DrivingUi(line, wave)
    }

    // ---------- 장르 · 재생 ----------
    val genre: StateFlow<Genre> = syne.genre
    fun selectGenre(g: Genre) = syne.selectGenre(g)

    val playing: StateFlow<Boolean> = syne.engine.state.map { it.playing }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** 실차 출발: Replay로 두었으면 실차(AUTO: 실패 시 Replay 자동 전환)로 되돌린 뒤 재생 */
    fun toggleSong() {
        val ctx = getApplication<Application>()
        if (playing.value) {
            PlaybackService.stop(ctx)
            return
        }
        if (syne.signals.mode.value == SignalHub.Mode.REPLAY) syne.signals.setMode(SignalHub.Mode.AUTO)
        PlaybackService.play(ctx)
    }

    // ---------- 데모 주행(시연용): 개발자 메뉴 없이 홈에서 한 번에 ----------
    val demoCourses: List<String> = ReplaySignals.COURSES.keys.toList()
    val demoCourse: StateFlow<String> = syne.signals.replayCourse

    fun selectDemoCourse(course: String) {
        // 재생 중이 아닐 때 고르기만 한다(Replay 중이면 허브가 처음부터 다시 재생)
        if (!playing.value) syne.signals.setReplayCourse(course)
    }

    /** 데모 주행 시작: Replay 모드로 바꾸고 선택한 코스를 처음(P)부터 재생하면서 곡을 시작 */
    fun startDemo() {
        if (playing.value) return
        val hub = syne.signals
        if (hub.mode.value == SignalHub.Mode.REPLAY) hub.setReplayCourse(hub.replayCourse.value) // 처음부터
        else hub.setMode(SignalHub.Mode.REPLAY)
        SyneLog.i("데모 주행 시작: 코스 ${hub.replayCourse.value}")
        PlaybackService.play(getApplication())
    }

    // ---------- 보관함 ----------
    val albums: StateFlow<List<AlbumCard>> = trips.albumCards()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 장르별 자동 플레이리스트 곡 수 */
    val playlistCount: StateFlow<Int> = genre.flatMapLatest { trips.playlistCount(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** 보관함 장르 필터(null = ALL) */
    private val _filter = MutableStateFlow<String?>(null)
    val filter: StateFlow<String?> = _filter.asStateFlow()
    fun setFilter(genreId: String?) { _filter.value = genreId }

    val trackRows: StateFlow<List<TrackRow>> = _filter.flatMapLatest { trips.trackRows(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 내비 목적지(홈 '어디로 갈까요?' 패널, 읽기 전용) */
    val destination = syne.signals.destination
    val remainSec = syne.signals.remainSec

    /** 홈 히어로 파동: 최근 트랙의 파동(없으면 잔잔한 기본) */
    val homeWave: StateFlow<WaveData> = trackRows.mapLatest { rows ->
        rows.firstOrNull()?.let { trips.trackWave(it.id) } ?: WaveData.Calm
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WaveData.Calm)

    suspend fun trackWave(id: Long): WaveData = trips.trackWave(id) ?: WaveData.Calm

    fun album(id: Long): Flow<AlbumEntity?> = trips.album(id)
    fun tracks(albumId: Long): Flow<List<TripEntity>> = trips.tracks(albumId)
    fun track(id: Long): Flow<TripEntity?> = trips.track(id)

    // ---------- 하이라이트 재생 ----------
    private var player: MediaPlayer? = null
    private val _highlightOf = MutableStateFlow<Long?>(null)
    val highlightOf: StateFlow<Long?> = _highlightOf.asStateFlow()

    fun toggleHighlight(trip: TripEntity) {
        if (_highlightOf.value == trip.id) {
            stopHighlight()
            return
        }
        stopHighlight()
        val f = trips.file(trip.highlightPath) ?: return
        player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
            )
            setDataSource(f.absolutePath)
            setOnCompletionListener { stopHighlight() }
            prepare()
            start()
        }
        _highlightOf.value = trip.id
    }

    fun stopHighlight() {
        player?.runCatching { stop(); release() }
        player = null
        _highlightOf.value = null
    }

    /** 지금 곡의 구간(홈에서 '엔딩 연주 중' 안내용) */
    val songSection: StateFlow<Section?> = syne.engine.state.map { if (it.playing) it.section else null }
        .distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(3_000), null)

    init {
        // 주행이 시작되면 하이라이트 재생은 멈춘다
        viewModelScope.launch {
            driving.collect { if (it) stopHighlight() }
        }
        // 도착(엔딩 완결) → 방금 만든 트랙 상세로 바로 이동. 뒤로 가면 그 앨범 → 홈.
        viewModelScope.launch {
            syne.arrivals.collect { tripId ->
                val albumId = trips.track(tripId).first()?.albumId
                stack.value = buildList {
                    add(Route.Home)
                    if (albumId != null) add(Route.Album(albumId))
                    add(Route.Track(tripId))
                }
            }
        }
        SyneLog.d("MainViewModel ready")
    }

    override fun onCleared() {
        stopHighlight()
    }
}
