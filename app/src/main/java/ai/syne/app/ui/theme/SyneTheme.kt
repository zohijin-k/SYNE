package ai.syne.app.ui.theme

import ai.syne.app.R
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * 디자인 토큰 — design/src/styles.css 에서 추출. 화면은 여기 값만 쓴다.
 *
 * 색 역할(고정):
 *  - 파랑(blue/blue2): 브랜드 · 버튼 · 인터랙션
 *  - 노랑(yellow): 부드러움 점수 · 하이라이트 · 완성도 에만
 *  - 주행 화면: 파랑 + 부드러움을 나타내는 노란 파동 한 줄만
 *
 * 폰트: Manrope(워드마크·숫자) + DM Mono(라벨·버튼) 번들(SIL OFL 1.1, assets/licenses).
 *       한글이 대부분인 제목·본문은 시스템 폰트(차량 기본 한글 폰트)로 — 커스텀 폰트에서 한글로 대체될 때
 *       굵기가 전달되지 않아(에뮬레이터 확인) 제목이 얇아지는 문제를 피한다.
 * 크기: 시안은 휴대폰(540px) 기준 → 차량 화면 시거리를 고려해 약 2배로 키움.
 */
object Syne {
    // ---- 색 (styles.css :root) ----
    val Bg = Color(0xFF080D17)          // --bg
    val Panel = Color(0xFF101A2B)       // --panel
    val Panel2 = Color(0xFF0C1524)      // --panel2
    val Line = Color(0x21A0BEE6)        // --line rgba(160,190,230,.13)
    val Muted = Color(0xFF8494AD)       // --muted
    val Eyebrow = Color(0xFF7794BA)     // .eyebrow
    val Sub = Color(0xFF8798B0)         // 보조 문구
    val Blue = Color(0xFF287CFF)        // --blue
    val Blue2 = Color(0xFF54C8FF)       // --blue2
    val Yellow = Color(0xFFF3E64B)      // --yellow
    val White = Color(0xFFEEF4FF)       // --white
    val OnYellow = Color(0xFF10192A)    // .play-toggle color

    // 하위 호환 별칭(기존 화면 코드)
    val Fg = White
    val Dim = Muted
    val Faint = Color(0xFF4A5A72)
    val Surface = Panel
    val SurfaceHi = Color(0xFF16233A)
    val Accent = Blue2

    /** .primary-btn: linear-gradient(100deg,#216eff,#3ba9ff) */
    val PrimaryGradient = Brush.horizontalGradient(listOf(Color(0xFF216EFF), Color(0xFF3BA9FF)))

    /** .app-shell 배경: 오른쪽 위 파란 빛 */
    val ShellGlow = Brush.radialGradient(listOf(Color(0x2B165BB4), Color.Transparent), radius = 1400f)

    // ---- 간격·모양 ----
    val ScreenPad = 56.dp       // .screen padding 26~30 ×2
    val SectionGap = 48.dp      // .section-block 27 ×~2
    val CardPad = 28.dp
    val Gap = 16.dp
    val RadiusL = 32.dp         // .art 18
    val RadiusM = 26.dp         // .mood-card 14 / .route-panel 16
    val RadiusS = 20.dp         // .track-row 13

    // ---- 폰트 ----
    @OptIn(ExperimentalTextApi::class)
    val Manrope = FontFamily(
        listOf(400, 500, 600, 700, 800).map { w ->
            Font(R.font.manrope, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
        },
    )
    val DmMono = FontFamily(Font(R.font.dm_mono_regular, FontWeight.Normal), Font(R.font.dm_mono_medium, FontWeight.Medium))

    // ---- 글자 (시안 크기 ×~2) ----
    private val Ko = FontFamily.Default

    /** 한글 제목이 글자 단위로 끊기지 않게 어절(구) 단위 줄바꿈 (API 33+) */
    private val KoBreak = LineBreak.Heading.copy(wordBreak = LineBreak.WordBreak.Phrase)

    val H1 = TextStyle(fontFamily = Ko, fontWeight = FontWeight.Bold, fontSize = 64.sp, lineHeight = 80.sp, letterSpacing = (-0.055).em, color = White, lineBreak = KoBreak)
    val H2 = TextStyle(fontFamily = Ko, fontWeight = FontWeight.Bold, fontSize = 32.sp, letterSpacing = (-0.04).em, color = White, lineBreak = KoBreak)
    val Body = TextStyle(fontFamily = Ko, fontSize = 22.sp, color = White)
    val Small = TextStyle(fontFamily = Ko, fontSize = 18.sp, color = Sub)
    val EyebrowText = TextStyle(fontFamily = DmMono, fontSize = 16.sp, letterSpacing = 0.14.em, color = Eyebrow)
    val Mono = TextStyle(fontFamily = DmMono, fontSize = 18.sp, letterSpacing = 0.09.em, color = White)
    val Button = TextStyle(fontFamily = DmMono, fontWeight = FontWeight.Medium, fontSize = 20.sp, letterSpacing = 0.09.em, color = Color.White)
    val Score = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 96.sp, letterSpacing = (-0.07).em, color = White)
    val Wordmark = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, letterSpacing = 0.18.em, color = White)

    // 하위 호환 별칭
    val Display = H1
    val Title = H2.copy(fontWeight = FontWeight.SemiBold)
    val Heading = H2.copy(fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
    val Label = Small
    val Numeral = TextStyle(fontFamily = DmMono, fontSize = 40.sp, color = White)
}

@Composable
fun SyneTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Syne.Blue, onPrimary = Color.White, secondary = Syne.Yellow, background = Syne.Bg, surface = Syne.Panel,
            onBackground = Syne.White, onSurface = Syne.White,
        ),
        content = content,
    )
}
