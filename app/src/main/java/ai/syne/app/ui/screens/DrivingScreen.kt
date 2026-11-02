package ai.syne.app.ui.screens

import ai.syne.app.ui.DriveWave
import ai.syne.app.ui.MainViewModel
import ai.syne.app.ui.theme.Syne
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * 주행 화면 — 운전자 주의 분산 기준이 시안보다 우선.
 * - 배경: 주행 데이터로 그린 파동 정지 그래픽 1개(줄 수=활성 레이어, 노란 줄 밝기=부드러움, 굴곡=최근 멜로디).
 *   4초마다 다시 그리되 애니메이션·전환 효과 없음.
 * - 글자는 오른쪽 아래 한 줄('코스 앨범 Vol.n · 장르', 44sp)뿐. 속도·거리·시간·점수·버튼·진행바 없음.
 * - 왼쪽 상단 45%×35%는 사각지대 카메라 팝업 자리라 정보 없이 비워 둔다(파동은 화면 아래쪽 60% 높이에).
 * - 곡 구간 단어(인트로·전개 등)는 쓰지 않는다.
 */
@Composable
fun DrivingScreen(vm: MainViewModel) {
    val ui by vm.drivingUi.collectAsStateWithLifecycle()

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Syne.Bg)
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x33102A55)))),
    ) {
        DriveWave(ui.wave, animated = false, modifier = Modifier.fillMaxSize(), centerY = 0.62f, scale = 1.6f)
        Text(
            ui.albumLine,
            style = Syne.H2.copy(fontSize = 44.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
            color = Syne.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 72.dp, bottom = 64.dp)
                .widthIn(max = maxWidth * 0.8f),
        )
    }
}
