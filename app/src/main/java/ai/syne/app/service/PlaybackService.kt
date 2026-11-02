package ai.syne.app.service

import ai.syne.app.MainActivity
import ai.syne.app.R
import ai.syne.app.SyneLog
import ai.syne.app.syneApp
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * 음악 재생을 소유하는 포그라운드 서비스(mediaPlayback). 화면이 가려져도 음악이 이어진다.
 *
 * 오디오 포커스:
 * - 내비 안내(LOSS_TRANSIENT_CAN_DUCK) → 엔진이 직접 덕킹(setWillPauseWhenDucked로 시스템 자동 덕킹 대신 콜백을 받음)
 * - 통화 등(LOSS_TRANSIENT) → 뮤트(시퀀서 시간은 계속)
 * - 다른 미디어 앱(LOSS) → 정지
 */
class PlaybackService : Service() {

    private lateinit var audioManager: AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var playing = false

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        val engine = syneApp.engine
        SyneLog.d("audio focus change=$change")
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                engine.setDucked(false)
                engine.setMuted(false)
                if (!playing) startEngine()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> engine.setDucked(true)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> engine.setMuted(true)
            AudioManager.AUDIOFOCUS_LOSS -> stopPlayback()
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AudioManager::class.java)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopPlayback()
                return START_NOT_STICKY
            }
            else -> {
                ServiceCompat.startForeground(
                    this, NOTIFICATION_ID, buildNotification(),
                    if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
                )
                syneApp.signals.start()
                requestFocusAndPlay()
            }
        }
        return START_NOT_STICKY
    }

    private fun requestFocusAndPlay() {
        if (playing) return
        val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setWillPauseWhenDucked(true) // 덕킹 콜백을 직접 받아 엔진에서 처리
            .setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener(focusListener)
            .build()
            .also { focusRequest = it }

        when (val result = audioManager.requestAudioFocus(req)) {
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> startEngine()
            AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> SyneLog.i("audio focus delayed — GAIN 시 재생")
            else -> {
                SyneLog.w("audio focus denied ($result)")
                stopPlayback()
            }
        }
    }

    private fun startEngine() {
        playing = true
        syneApp.engine.start(syneApp.signals)
    }

    private fun stopPlayback() {
        playing = false
        syneApp.engine.stop()
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (playing) {
            syneApp.engine.stop()
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "SYNE 재생", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            },
        )
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, PlaybackService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_syne)
            .setContentTitle("SYNE")
            .setContentText("See Your Sound — 주행이 곡이 되는 중")
            .setContentIntent(open)
            .addAction(0, "정지", stop)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "playback"
        private const val NOTIFICATION_ID = 1
        const val ACTION_PLAY = "ai.syne.app.action.PLAY"
        const val ACTION_STOP = "ai.syne.app.action.STOP"

        fun play(context: Context) {
            ContextCompat.startForegroundService(
                context, Intent(context, PlaybackService::class.java).setAction(ACTION_PLAY),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, PlaybackService::class.java).setAction(ACTION_STOP))
        }
    }
}
