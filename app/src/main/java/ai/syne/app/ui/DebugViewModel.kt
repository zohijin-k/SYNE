package ai.syne.app.ui

import ai.syne.app.signals.SignalHub
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope

/**
 * P0-1 단계: 신호 계층 확인용. 이후 포그라운드 서비스(service/)가 SignalHub를 소유하게 옮긴다.
 */
class DebugViewModel(app: Application) : AndroidViewModel(app) {

    val signals = SignalHub(app, viewModelScope)

    /** 권한 요청 결과 이후 호출. 중복 호출 무시. */
    fun start() = signals.start()

    fun setMode(mode: SignalHub.Mode) = signals.setMode(mode)

    override fun onCleared() {
        signals.stop()
    }
}
