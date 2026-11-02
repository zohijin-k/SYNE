package ai.syne.app.ui.screens

import ai.syne.app.Genre
import ai.syne.app.engine.Section
import ai.syne.app.ui.Brand
import ai.syne.app.ui.DriveWave
import ai.syne.app.ui.Dot
import ai.syne.app.ui.GhostButton
import ai.syne.app.ui.MainViewModel
import ai.syne.app.ui.Route
import ai.syne.app.ui.SectionTitle
import ai.syne.app.ui.headline
import ai.syne.app.ui.theme.Syne
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val DEMO_LABEL = mapOf("A" to "코스 A · 출근길", "B" to "코스 B · 카페 가는 길")

/** 정차 화면 1 — design/src HomeScreen 레이아웃을 가로형 차량 화면에 2단으로. 로고 길게 누르기 = 개발자 메뉴 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(vm: MainViewModel) {
    val genre by vm.genre.collectAsStateWithLifecycle()
    val playing by vm.playing.collectAsStateWithLifecycle()
    val section by vm.songSection.collectAsStateWithLifecycle()
    val demoCourse by vm.demoCourse.collectAsStateWithLifecycle()
    val dest by vm.destination.collectAsStateWithLifecycle()
    val remain by vm.remainSec.collectAsStateWithLifecycle()
    val wave by vm.homeWave.collectAsStateWithLifecycle()

    Column(
        Modifier
            .fillMaxSize()
            .background(Syne.Bg)
            .background(Syne.ShellGlow)
            .padding(horizontal = Syne.ScreenPad, vertical = 40.dp),
    ) {
        // .topbar
        Row(verticalAlignment = Alignment.CenterVertically) {
            Brand(Modifier.clip(RoundedCornerShape(8.dp)).combinedClickable(onClick = {}, onLongClick = { vm.push(Route.Debug) }))
            Spacer(Modifier.weight(1f))
            GhostButton("보관함  ›", { vm.push(Route.Library) })
        }
        Spacer(Modifier.height(36.dp))

        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(64.dp)) {
            // ---------- 왼쪽: .welcome + .hero-art-wrap ----------
            Column(Modifier.weight(1f)) {
                Text(SimpleDateFormat("EEEE, MMMM dd", Locale.US).format(Date()).uppercase(), style = Syne.EyebrowText)
                Spacer(Modifier.height(18.dp))
                Text(headline("오늘의 움직임을", "음악으로 만들어보세요."), style = Syne.H1)
                Spacer(Modifier.height(14.dp))
                Text("당신의 주행은 매번 다른 사운드가 됩니다.", style = Syne.Small)
                Spacer(Modifier.height(36.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(Syne.RadiusL))
                        .background(Brush.linearGradient(listOf(Color(0xFF0B1D36), Color(0xFF0A1425), Color(0xFF101C2E))))
                        .border(1.dp, Syne.Blue.copy(alpha = 0.22f), RoundedCornerShape(Syne.RadiusL)),
                ) {
                    DriveWave(wave, animated = true, modifier = Modifier.fillMaxSize(), centerY = 0.55f, scale = 1.1f)
                    Text(
                        "SOUND / ${genre.label.uppercase()}", style = Syne.EyebrowText.copy(fontSize = 13.sp),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(Syne.Blue2, 10.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("GENERATIVE SOUND ENGINE", style = Syne.EyebrowText.copy(color = Syne.Muted))
                    Spacer(Modifier.weight(1f))
                    Text("V 1.0", style = Syne.EyebrowText.copy(color = Syne.Muted))
                }
            }

            // ---------- 오른쪽: 무드 · 목적지 · 버튼 ----------
            Column(Modifier.weight(0.95f)) {
                SectionTitle("01 / SELECT YOUR MOOD", "오늘의 무드")
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Genre.entries.forEach { g ->
                        MoodCard(g, selected = g == genre, modifier = Modifier.weight(1f)) { vm.selectGenre(g) }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row {
                    Text("GENERATIVE RANGE", style = Syne.EyebrowText.copy(color = Syne.Muted))
                    Spacer(Modifier.weight(1f))
                    Text(genre.bpm, style = Syne.EyebrowText.copy(color = Color(0xFFB6C9E5)))
                }

                Spacer(Modifier.height(Syne.SectionGap))
                // .route-panel (내비 목적지는 읽기 전용: 경로는 내비 앱이 정한다)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Syne.RadiusM))
                        .background(Color(0x8C111D30))
                        .border(1.dp, Syne.Line, RoundedCornerShape(Syne.RadiusM))
                        .padding(Syne.CardPad),
                ) {
                    SectionTitle("02 / YOUR DESTINATION", "어디로 갈까요?")
                    Spacer(Modifier.height(20.dp))
                    Text("목적지", style = Syne.Small.copy(fontSize = 16.sp, color = Syne.Muted))
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF0A1423))
                            .border(1.dp, Color(0x3377A4E1), RoundedCornerShape(18.dp))
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("◉", style = Syne.Body.copy(color = Syne.Blue2))
                        Spacer(Modifier.width(14.dp))
                        Text(
                            dest?.name ?: "내비에서 목적지를 설정하세요",
                            style = Syne.Body.copy(color = if (dest != null) Syne.White else Color(0xFF60728D)),
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Column {
                            Text("예상 주행 시간", style = Syne.Small.copy(fontSize = 16.sp, color = Syne.Muted))
                            Spacer(Modifier.height(6.dp))
                            Text(remain?.let { "◷  약 ${(it + 59) / 60}분" } ?: "◷  —", style = Syne.Body.copy(color = Color(0xFFD9E7FB)))
                        }
                        Spacer(Modifier.weight(1f))
                        Text("⟶  도착에 맞춰 곡이 완성돼요", style = Syne.Small.copy(fontSize = 16.sp, color = Color(0xFF8BA0BC)))
                    }
                }

                Spacer(Modifier.height(28.dp))
                // .primary-btn .create-btn
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(if (playing) Brush.horizontalGradient(listOf(Syne.Panel, Syne.Panel)) else Syne.PrimaryGradient)
                        .border(1.dp, if (playing) Syne.Line else Color.Transparent, RoundedCornerShape(26.dp))
                        .clickable { vm.toggleSong() }
                        .padding(vertical = 26.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (playing) "■  STOP MY SOUND" else "✦  CREATE MY SOUND  ↗", style = Syne.Button.copy(fontSize = 22.sp))
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    when {
                        section == Section.ENDING -> "도착했어요. 곡을 마무리하는 중… 곧 트랙이 완성돼요."
                        playing -> "곡이 흐르고 있어요. 기어를 D로 바꾸면 주행이 곡이 됩니다."
                        else -> "◈  주행 중 조작 없이 오디오로만 경험합니다."
                    },
                    style = Syne.Small.copy(fontSize = 16.sp, color = Color(0xFF74869F)),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )

                Spacer(Modifier.weight(1f))
                // 데모 주행(시연용) — .outline-btn
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "▶  DEMO DRIVE",
                        style = Syne.Button.copy(fontSize = 18.sp, color = if (playing) Syne.Faint else Color(0xFFA8D7FF)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(22.dp))
                            .border(1.dp, Color(0x595099FF), RoundedCornerShape(22.dp))
                            .background(Color(0x122A79E8))
                            .clickable(enabled = !playing) { vm.startDemo() }
                            .padding(horizontal = 26.dp, vertical = 16.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    vm.demoCourses.forEach { c ->
                        val sel = c == demoCourse
                        Text(
                            DEMO_LABEL[c] ?: "코스 $c",
                            style = Syne.Mono.copy(fontSize = 15.sp, color = if (sel) Color(0xFF9DDCFF) else Color(0xFF8799B3)),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .border(1.dp, if (sel) Syne.Blue else Syne.Line, RoundedCornerShape(20.dp))
                                .background(if (sel) Color(0x24287CFF) else Color.Transparent)
                                .clickable(enabled = !playing) { vm.selectDemoCourse(c) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    "지난 주행곡 둘러보기  ›",
                    style = Syne.Small.copy(fontSize = 17.sp, color = Color(0xFF8DA6C7)),
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { vm.push(Route.Library) }.padding(6.dp),
                )
            }
        }
    }
}

/** 시안 .mood-card: 오브 + 이름 + 설명 (선택 = 파란 테두리, 체크도 파랑 — 노랑은 점수 전용) */
@Composable
private fun MoodCard(g: Genre, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Syne.RadiusM)
    val orb = when (g) {
        Genre.LOFI -> listOf(Color(0xFFDFFAFF), Color(0xFF4BBAFF), Color(0xFF1254CF))
        Genre.HIPHOP -> listOf(Color(0xFFE6E0FF), Color(0xFF6F7BFF), Color(0xFF2A2F9E))
        Genre.AMBIENT -> listOf(Color(0xFFE7FFFF), Color(0xFF74E7DC), Color(0xFF237BB5))
    }
    Box(
        modifier
            .height(190.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF121E31), Color(0xFF0C1524))))
            .border(if (selected) 2.dp else 1.dp, if (selected) Color(0xBF4BA4FF) else Syne.Line, shape)
            .clickable(enabled = g.available, onClick = onClick)
            .padding(20.dp),
    ) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .size(72.dp)
                .clip(RoundedCornerShape(36.dp))
                .background(Brush.radialGradient(orb.map { if (g.available) it else it.copy(alpha = 0.35f) } + Color.Transparent)),
        )
        if (selected) {
            Text("✓", style = Syne.Body.copy(color = Syne.Blue2, fontWeight = FontWeight.Bold), modifier = Modifier.align(Alignment.TopStart))
        }
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(
                g.label.uppercase(),
                style = Syne.Body.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = if (g.available) Syne.White else Syne.Faint),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (g.available) g.mood else "준비 중",
                style = Syne.Small.copy(fontSize = 15.sp, color = if (g.available) Color(0xFF8395AF) else Syne.Faint),
            )
        }
    }
}
