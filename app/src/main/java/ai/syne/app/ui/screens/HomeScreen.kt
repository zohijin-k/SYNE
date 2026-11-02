package ai.syne.app.ui.screens

import ai.syne.app.Genre
import ai.syne.app.ui.MainViewModel
import ai.syne.app.ui.Route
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** 정차 화면 1: 장르 선택 → 출발 준비. 로고 길게 누르기 = 개발자 메뉴 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(vm: MainViewModel) {
    val genre by vm.genre.collectAsStateWithLifecycle()
    val playing by vm.playing.collectAsStateWithLifecycle()
    val count by vm.playlistCount.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().background(Syne.Bg).padding(horizontal = 64.dp, vertical = 48.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "SYNE", style = Syne.Wordmark,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .combinedClickable(onClick = {}, onLongClick = { vm.push(Route.Debug) })
                    .padding(4.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                "보관함  ›", style = Syne.Heading.copy(color = Syne.Dim),
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { vm.push(Route.Library) }.padding(12.dp),
            )
        }

        Spacer(Modifier.weight(1f))
        Text("See Your Sound.", style = Syne.Display)
        Spacer(Modifier.height(10.dp))
        Text("달리는 동안 듣고, 도착하면 봅니다.", style = Syne.Body.copy(color = Syne.Dim))

        Spacer(Modifier.height(56.dp))
        Text("오늘의 장르", style = Syne.Label)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Genre.entries.forEach { g ->
                GenreCard(g, selected = g == genre, playlistCount = if (g == genre) count else null) { vm.selectGenre(g) }
            }
        }

        Spacer(Modifier.height(48.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(40.dp))
                    .background(if (playing) Syne.SurfaceHi else Syne.Accent)
                    .clickable { vm.toggleSong() }
                    .padding(horizontal = 44.dp, vertical = 22.dp),
            ) {
                Text(
                    if (playing) "곡 멈추기" else "출발 준비",
                    style = Syne.Heading.copy(color = if (playing) Syne.Fg else Syne.Bg),
                )
            }
            Spacer(Modifier.width(28.dp))
            Text(
                if (playing) "곡이 흐르고 있어요. 기어를 D로 바꾸면 주행이 곡이 됩니다." else "준비하면 패드가 깔리고, D로 출발하면 곡이 시작돼요.",
                style = Syne.Body.copy(color = Syne.Dim),
            )
        }
        Spacer(Modifier.weight(1.2f))
    }
}

@Composable
private fun GenreCard(g: Genre, selected: Boolean, playlistCount: Int?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .size(width = 260.dp, height = 150.dp)
            .clip(shape)
            .background(Syne.Surface)
            .border(1.5.dp, if (selected) Syne.Accent else Color.Transparent, shape)
            .clickable(enabled = g.available, onClick = onClick)
            .padding(24.dp),
    ) {
        Text(g.label, style = Syne.Heading.copy(color = if (g.available) Syne.Fg else Syne.Faint, fontSize = 28.sp))
        Spacer(Modifier.weight(1f))
        Text(g.mood, style = Syne.Label.copy(color = if (g.available) Syne.Dim else Syne.Faint))
        if (playlistCount != null) {
            Spacer(Modifier.height(4.dp))
            Text("플레이리스트 ${playlistCount}곡", style = Syne.Label.copy(color = Syne.Accent))
        }
    }
}
