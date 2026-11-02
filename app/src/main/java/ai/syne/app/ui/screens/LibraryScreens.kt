package ai.syne.app.ui.screens

import ai.syne.app.library.AlbumCard
import ai.syne.app.library.CourseLogic
import ai.syne.app.library.TripEntity
import ai.syne.app.ui.Cover
import ai.syne.app.ui.MainViewModel
import ai.syne.app.ui.Route
import ai.syne.app.ui.TopBar
import ai.syne.app.ui.formatDate
import ai.syne.app.ui.formatDuration
import ai.syne.app.ui.theme.Syne
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private fun kindLabel(kind: String) = if (kind == CourseLogic.KIND_TRAVEL) "여행 앨범" else "코스 앨범"

/** 정차 화면 2: 보관함 — 코스 앨범 그리드 */
@Composable
fun LibraryScreen(vm: MainViewModel) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val genre by vm.genre.collectAsStateWithLifecycle()
    val count by vm.playlistCount.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().background(Syne.Bg).padding(horizontal = 64.dp, vertical = 40.dp)) {
        TopBar("보관함", onBack = { vm.pop() }) {
            Text("${genre.label} 플레이리스트 · ${count}곡", style = Syne.Label.copy(color = Syne.Accent, fontSize = 18.sp))
        }
        Spacer(Modifier.height(36.dp))
        if (albums.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("첫 주행이 끝나면 이곳에 앨범이 생겨요.", style = Syne.Body.copy(color = Syne.Dim))
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(240.dp),
                horizontalArrangement = Arrangement.spacedBy(32.dp),
                verticalArrangement = Arrangement.spacedBy(40.dp),
                contentPadding = PaddingValues(bottom = 40.dp),
            ) {
                items(albums, key = { it.id }) { a -> AlbumTile(a) { vm.push(Route.Album(a.id)) } }
            }
        }
    }
}

@Composable
private fun AlbumTile(a: AlbumCard, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick)) {
        Cover(a.coverPath, Modifier.fillMaxWidth().aspectRatio(1f), targetPx = 512)
        Spacer(Modifier.height(14.dp))
        Text(a.name, style = Syne.Heading.copy(fontSize = 21.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text("${kindLabel(a.kind)} · Vol.1–${a.trackCount}".takeIf { a.trackCount > 1 } ?: "${kindLabel(a.kind)} · Vol.1", style = Syne.Label)
    }
}

/** 앨범: 같은 코스의 주행들이 Vol.n으로 */
@Composable
fun AlbumScreen(vm: MainViewModel, albumId: Long) {
    val album by remember(albumId) { vm.album(albumId) }.collectAsState(null)
    val tracks by remember(albumId) { vm.tracks(albumId) }.collectAsState(emptyList())

    Column(Modifier.fillMaxSize().background(Syne.Bg).padding(horizontal = 64.dp, vertical = 40.dp)) {
        TopBar(album?.name ?: "", onBack = { vm.pop() })
        Spacer(Modifier.height(36.dp))
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(360.dp)) {
                Cover(tracks.firstOrNull()?.coverPath, Modifier.size(360.dp), targetPx = 512, corner = 24.dp)
                Spacer(Modifier.height(20.dp))
                Text(album?.let { kindLabel(it.kind) } ?: "", style = Syne.Label)
                Spacer(Modifier.height(6.dp))
                Text("${tracks.size}개의 트랙", style = Syne.Body)
            }
            Spacer(Modifier.width(56.dp))
            LazyColumn(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(tracks, key = { it.id }) { t -> TrackRow(t) { vm.push(Route.Track(t.id)) } }
            }
        }
    }
}

@Composable
private fun TrackRow(t: TripEntity, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Syne.Surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 28.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(t.coverPath, Modifier.size(72.dp), targetPx = 128, corner = 12.dp)
        Spacer(Modifier.width(24.dp))
        Text("Vol.${t.volume}", style = Syne.Heading.copy(fontSize = 26.sp), modifier = Modifier.width(110.dp))
        Column(Modifier.weight(1f)) {
            Text(formatDate(t.startedAt), style = Syne.Body)
            Text(if (t.completed) "완결" else "중단", style = Syne.Label)
        }
        Text(formatDuration(t.songSec), style = Syne.Body.copy(color = Syne.Dim, fontFeatureSettings = "tnum"))
    }
}

/** 트랙 상세: 커버 크게 · 하이라이트 재생 · 곡 길이/부드러움/완성도 */
@Composable
fun TrackScreen(vm: MainViewModel, tripId: Long) {
    val trip by remember(tripId) { vm.track(tripId) }.collectAsState(null)
    val album by remember(trip?.albumId) { trip?.albumId?.let { vm.album(it) } ?: kotlinx.coroutines.flow.flowOf(null) }.collectAsState(null)
    val highlightOf by vm.highlightOf.collectAsStateWithLifecycle()
    val t = trip ?: return
    val playingThis = highlightOf == t.id

    Column(Modifier.fillMaxSize().background(Syne.Bg).padding(horizontal = 64.dp, vertical = 40.dp)) {
        TopBar(album?.name ?: "", onBack = { vm.stopHighlight(); vm.pop() })
        Spacer(Modifier.height(32.dp))
        Row(Modifier.fillMaxSize()) {
            Cover(t.coverPath, Modifier.fillMaxHeight().aspectRatio(1f), targetPx = 1024, corner = 28.dp)
            Spacer(Modifier.width(64.dp))
            Column(Modifier.fillMaxHeight()) {
                Text("Vol.${t.volume}", style = Syne.Display)
                Spacer(Modifier.height(8.dp))
                Text(formatDate(t.startedAt), style = Syne.Body.copy(color = Syne.Dim))
                Spacer(Modifier.height(48.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(56.dp)) {
                    Stat("곡 길이", formatDuration(t.songSec))
                    Stat("부드러움", "${t.avgSmoothness.toInt()}")
                    Stat("완성도", if (t.completed) "완결" else "중단")
                }
                Spacer(Modifier.weight(1f))
                val ready = t.highlightPath != null
                Box(
                    Modifier
                        .clip(RoundedCornerShape(40.dp))
                        .background(if (playingThis || !ready) Syne.SurfaceHi else Syne.Accent)
                        .clickable(enabled = ready) { vm.toggleHighlight(t) }
                        .padding(horizontal = 40.dp, vertical = 20.dp),
                ) {
                    Text(
                        when {
                            !ready -> "하이라이트 만드는 중…"
                            playingThis -> "■  멈추기"
                            else -> "▶  하이라이트 30초"
                        },
                        style = Syne.Heading.copy(color = if (playingThis || !ready) Syne.Dim else Syne.Bg),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text("마지막 30초 · 피날레 포함", style = Syne.Label)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(label, style = Syne.Label)
        Spacer(Modifier.height(6.dp))
        Text(value, style = Syne.Numeral)
    }
}
