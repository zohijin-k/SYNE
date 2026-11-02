package ai.syne.app

import ai.syne.app.engine.SoundEngine
import ai.syne.app.library.SyneDatabase
import ai.syne.app.library.TripRepository
import ai.syne.app.signals.SignalHub
import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 프로세스 수명 동안 하나만 있는 것들. 화면(Activity)과 재생(PlaybackService)이 같은 인스턴스를 본다.
 * 화면이 꺼져도 서비스가 살아 있는 한 신호·음악은 계속된다.
 */
class SyneApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val signals: SignalHub by lazy { SignalHub(this, appScope) }
    val db: SyneDatabase by lazy { SyneDatabase.create(this) }
    val trips: TripRepository by lazy { TripRepository(this, db) }
    val engine: SoundEngine by lazy {
        SoundEngine(this).also { e ->
            // 곡이 끝나면(완결·중단 모두) 서비스 수명과 무관하게 저장
            e.onSongFinished = { result -> appScope.launch { trips.save(result) } }
        }
    }
}

val android.content.Context.syneApp: SyneApp get() = applicationContext as SyneApp
