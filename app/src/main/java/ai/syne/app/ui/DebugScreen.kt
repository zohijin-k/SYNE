package ai.syne.app.ui

import ai.syne.app.signals.Channel
import ai.syne.app.signals.ChannelState
import ai.syne.app.signals.Gear
import ai.syne.app.signals.SignalHub
import ai.syne.app.signals.SignalSource
import ai.syne.app.signals.TurnSignal
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale

/**
 * 신호 디버그 화면.
 * 원칙 1(주행 중 화면 요소가 움직이지 않음)에 맞춰 고정 크기 칸 안에서 숫자만 바뀐다.
 * 신호원 전환은 기어 P에서만 가능.
 */
@Composable
fun DebugScreen(vm: DebugViewModel) {
    val s = vm.signals
    val source by s.source.collectAsStateWithLifecycle()
    val mode by s.mode.collectAsStateWithLifecycle()
    val speed by s.speedKmh.collectAsStateWithLifecycle()
    val steering by s.steeringDeg.collectAsStateWithLifecycle()
    val brake by s.brakePressed.collectAsStateWithLifecycle()
    val turn by s.turnSignal.collectAsStateWithLifecycle()
    val gear by s.gear.collectAsStateWithLifecycle()
    val remain by s.remainSec.collectAsStateWithLifecycle()
    val limit by s.speedLimitKmh.collectAsStateWithLifecycle()
    val channels by s.channels.collectAsStateWithLifecycle()
    val replayPos by s.replayPositionSec.collectAsStateWithLifecycle()

    val parked = gear == Gear.PARK || source == SignalSource.NONE
    val overLimit = limit?.let { speed > it } == true

    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .padding(32.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("SYNE · signals", color = Fg, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(24.dp))
            Text(
                text = when (source) {
                    SignalSource.REAL -> "REAL"
                    SignalSource.REPLAY -> "REPLAY " + (replayPos?.let { fmt("%5.1fs", it) } ?: "")
                    SignalSource.NONE -> "—"
                },
                style = Mono,
                color = if (source == SignalSource.REAL) Live else Accent,
                fontSize = 22.sp,
                modifier = Modifier.width(220.dp),
            )
            Spacer(Modifier.weight(1f))
            SignalHub.Mode.entries.forEach { m ->
                FilterChip(
                    selected = mode == m,
                    onClick = { vm.setMode(m) },
                    enabled = parked,
                    label = { Text(m.name, fontSize = 18.sp) },
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        }
        if (!parked) {
            Text("신호원 전환은 기어 P에서만", color = Dim, fontSize = 14.sp, modifier = Modifier.height(20.dp))
        } else {
            Spacer(Modifier.height(20.dp))
        }

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Tile("속도", fmt("%5.1f", speed), "km/h", Modifier.weight(1f), if (overLimit) Warn else Fg)
            Tile("조향", fmt("%+6.1f", steering), "deg", Modifier.weight(1f))
            Tile("기어", gear.label(), "", Modifier.weight(1f), if (gear == Gear.PARK) Accent else Fg)
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Tile("브레이크", if (brake) "ON" else "off", "", Modifier.weight(1f), if (brake) Warn else Dim)
            Tile("방향지시등", turn.label(), "", Modifier.weight(1f), if (turn != TurnSignal.OFF) Accent else Dim)
            Tile("남은 시간", remain?.let { fmt("%d:%02d", it / 60, it % 60) } ?: "—", "", Modifier.weight(1f))
            Tile("제한속도", limit?.toString() ?: "—", "km/h", Modifier.weight(1f), if (overLimit) Warn else Fg)
        }

        Spacer(Modifier.height(24.dp))
        Text("채널", color = Dim, fontSize = 16.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Channel.entries.forEach { ch ->
                ChannelBadge(ch, channels[ch], Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Tile(title: String, value: String, unit: String, modifier: Modifier, color: Color = Fg) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Card)
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .height(112.dp),
    ) {
        Text(title, color = Dim, fontSize = 16.sp)
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = Mono, color = color, fontSize = 44.sp, maxLines = 1)
            if (unit.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(unit, color = Dim, fontSize = 16.sp, modifier = Modifier.padding(bottom = 8.dp))
            }
        }
    }
}

@Composable
private fun ChannelBadge(channel: Channel, state: ChannelState?, modifier: Modifier) {
    val color = when (state) {
        ChannelState.LIVE -> Live
        ChannelState.PENDING -> Accent
        ChannelState.UNSUPPORTED -> Dim
        ChannelState.FAILED -> Warn
        null -> Dim
    }
    Row(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Card)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(color))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(channel.name, color = Fg, fontSize = 14.sp)
            Text(state?.name ?: "—", color = color, fontSize = 13.sp, style = Mono)
        }
    }
}

private fun Gear.label() = when (this) {
    Gear.PARK -> "P"
    Gear.REVERSE -> "R"
    Gear.NEUTRAL -> "N"
    Gear.DRIVE -> "D"
    Gear.UNKNOWN -> "?"
}

private fun TurnSignal.label() = when (this) {
    TurnSignal.OFF -> "off"
    TurnSignal.LEFT -> "◀ L"
    TurnSignal.RIGHT -> "R ▶"
}

private fun fmt(pattern: String, vararg args: Any) = String.format(Locale.US, pattern, *args)

private val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")
private val Bg = Color(0xFF0E0F12)
private val Card = Color(0xFF1A1C21)
private val Fg = Color(0xFFECEDEF)
private val Dim = Color(0xFF8A8F98)
private val Accent = Color(0xFF7AA2FF)
private val Live = Color(0xFF5BD69B)
private val Warn = Color(0xFFFF7A6B)

@Composable
fun SyneTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = androidx.compose.material3.darkColorScheme(), content = content)
}
