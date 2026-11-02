package ai.syne.app.ui.screens

import ai.syne.app.engine.Layer
import ai.syne.app.ui.MainViewModel
import ai.syne.app.ui.theme.Syne
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val LAYER_LABEL = mapOf(
    Layer.PAD to "Pad", Layer.MELODY to "Melody", Layer.BASS to "Bass",
    Layer.DRUMS to "Drums", Layer.KEYS to "Keys", Layer.RICH to "7·9",
)

/**
 * 주행 화면: 고정 레이아웃 · 터치 없음 · 1Hz 정적 갱신.
 * 왼쪽 상단 45% × 35%는 시스템 사각지대 카메라 팝업 자리라 비워 둔다(SPEC P0-8).
 * 보이는 정보: 현재 장르 · 곡 구간 · 활성 레이어.
 */
@Composable
fun DrivingScreen(vm: MainViewModel) {
    val ui by vm.drivingUi.collectAsStateWithLifecycle()

    BoxWithConstraints(Modifier.fillMaxSize().background(Syne.Bg)) {
        val w = maxWidth
        val h = maxHeight

        // 오른쪽 위: 장르 (왼쪽 45% 바깥)
        Column(
            Modifier.align(Alignment.TopEnd).padding(top = 56.dp, end = 72.dp).width(w * 0.45f),
            horizontalAlignment = Alignment.End,
        ) {
            Text("NOW PLAYING", style = Syne.Label)
            Spacer(Modifier.height(8.dp))
            Text(ui.genre, style = Syne.Title)
        }

        // 아래쪽(위 35% 바깥): 구간 크게 + 레이어
        Column(
            Modifier.offset(x = 72.dp, y = h * 0.35f + 56.dp),
        ) {
            Text("지금 이 곡은", style = Syne.Label)
            Spacer(Modifier.height(10.dp))
            Text(ui.section?.label ?: "—", style = Syne.Display.copy(fontSize = 96.sp, color = Syne.Accent))
            Spacer(Modifier.height(56.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Layer.entries.forEach { layer ->
                    val on = layer in ui.layers
                    Box(
                        Modifier
                            .width(132.dp)
                            .border(1.5.dp, if (on) Syne.Fg else Syne.Line, RoundedCornerShape(16.dp))
                            .padding(vertical = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(LAYER_LABEL.getValue(layer), style = Syne.Heading.copy(color = if (on) Syne.Fg else Syne.Faint))
                    }
                }
            }
        }

        Text(
            "SYNE", style = Syne.Wordmark.copy(color = Syne.Faint, fontSize = 18.sp),
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 72.dp, bottom = 48.dp),
        )
    }
}
