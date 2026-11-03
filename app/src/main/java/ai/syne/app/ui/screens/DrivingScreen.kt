package ai.syne.app.ui.screens

import ai.syne.app.ui.MainViewModel
import ai.syne.core.art.SignatureObject
import ai.syne.core.design.Icon
import ai.syne.core.design.StatusIndicator
import ai.syne.core.design.Syne
import ai.syne.core.design.SyneIcon
import ai.syne.core.design.SynePalette
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * SCREEN 02 — 주행 중 음악 생성. 음악 플레이어가 아니라 '주행이 곡이 되는 중'을 보여 주는 화면.
 * 운전자 주의 분산 기준(CLAUDE.md 원칙 1)이 디자인보다 우선:
 *  - 버튼·목록·재생 조작 없음(주행 중 터치 없음). 4초마다 한 번 다시 그리는 정지 그래픽, 깜빡임·회전 없음.
 *  - 글자 묶음은 왼쪽 아래 하나: 코스 → 도착 예정(가장 크게) → 생성 상태(단계 기반, 가짜 % 없음) → 부드러움.
 *  - 왼쪽 상단 45%×35%(사각지대 카메라 팝업 자리)는 비운다. 속도는 계기판에 있으므로 띄우지 않는다.
 *  - 오른쪽: 시그니처 오브젝트(지금 곡의 편성·조향·부드러움으로 그린 정지 그래픽).
 */
@Composable
fun DrivingScreen(vm: MainViewModel) {
    val ui by vm.drivingUi.collectAsStateWithLifecycle()
    val d = Syne.dims
    val t = Syne.type

    BoxWithConstraints(Modifier.fillMaxSize().background(SynePalette.Bg)) {
        // 글자 묶음(왼쪽 아래)과 겹치지 않게 오른쪽 위로 비켜 둔다
        SignatureObject(ui.orbit, animated = false, modifier = Modifier.fillMaxSize(), centerX = 0.7f, centerY = 0.43f, scale = 1.0f)

        Column(Modifier.align(Alignment.BottomStart).padding(start = d.margin, bottom = 64.dp).width(maxWidth * 0.46f)) {
            // 코스(목적지)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(SyneIcon.Car, SynePalette.TextSecondary)
                Spacer(Modifier.width(d.gapS))
                Text(ui.course ?: "SYNE", style = t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(d.gapXS))
            Text(listOfNotNull(ui.volume, ui.genre).joinToString("  ·  "), style = t.body)

            // 도착 예정(가장 크게)
            Spacer(Modifier.height(d.gapXL))
            if (ui.arriveAt != null) {
                Text("도착 예정", style = t.label)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(ui.arriveAt!!, style = t.numericL)
                    Spacer(Modifier.width(d.gapM))
                    ui.remain?.let { Text(it, style = t.title.copy(color = SynePalette.Text.copy(alpha = 0.72f)), modifier = Modifier.padding(bottom = 14.dp)) }
                }
            } else {
                Text("내비 경로가 없어도 곡은 계속 만들어져요", style = t.body)
            }

            // 생성 상태(단계) — 차콜 면 위에 묶어 '음악' 정보로 구분, 대비를 높인다
            Spacer(Modifier.height(d.gapL))
            Column(Modifier.clip(RoundedCornerShape(d.radiusM)).background(SynePalette.Surface).padding(horizontal = d.gapL, vertical = d.gapM)) {
                StatusIndicator(ui.status, ui.statusTitle, style = t.title)
                Spacer(Modifier.height(d.gapXS))
                Text(ui.statusDetail, style = t.body.copy(color = SynePalette.Text.copy(alpha = 0.82f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            // 부드러움: 금빛 5칸 + 말(색과 칸 수만으로 판단하지 않게)
            Spacer(Modifier.height(d.gapL))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("부드러움", style = t.label.copy(color = SynePalette.Text.copy(alpha = 0.8f)))
                Spacer(Modifier.width(d.gapM))
                val filled = ((ui.smoothness + 10) / 20).coerceIn(0, 5)
                Row(horizontalArrangement = Arrangement.spacedBy(d.gapXS)) {
                    repeat(5) { i ->
                        Box(Modifier.width(44.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(if (i < filled) SynePalette.Gold else SynePalette.LineStrong))
                    }
                }
                Spacer(Modifier.width(d.gapM))
                Text(
                    when { ui.smoothness >= 90 -> "아주 좋음"; ui.smoothness >= 75 -> "좋음"; ui.smoothness >= 55 -> "보통"; else -> "거칠어요" },
                    style = t.heading.copy(color = SynePalette.Gold),
                )
            }
        }
    }
}
