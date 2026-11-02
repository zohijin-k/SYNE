package ai.syne.app.ui.screens

import ai.syne.app.Genre
import ai.syne.app.library.AlbumCard
import ai.syne.app.library.CourseLogic
import ai.syne.app.library.TrackRow
import ai.syne.app.library.TripEntity
import ai.syne.app.ui.Brand
import ai.syne.app.ui.Cover
import ai.syne.app.ui.DriveWave
import ai.syne.app.ui.GhostButton
import ai.syne.app.ui.MainViewModel
import ai.syne.app.ui.Route
import ai.syne.app.ui.SectionTitle
import ai.syne.app.ui.TopBar
import ai.syne.app.ui.WaveData
import ai.syne.app.ui.YellowPercent
import ai.syne.app.ui.formatDate
import ai.syne.app.ui.formatDuration
import ai.syne.app.ui.formatDurationLong
import ai.syne.app.ui.formatShortDate
import ai.syne.app.ui.headline
import ai.syne.app.ui.theme.Syne
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.flowOf

private fun kindLabel(kind: String) = if (kind == CourseLogic.KIND_TRAVEL) "TRAVEL ALBUM" else "COURSE ALBUM"
private fun genreLabel(id: String) = Genre.fromId(id)?.label?.uppercase() ?: id.uppercase()

/** 정차 화면 2: 보관함 — 시안 ArchiveScreen (특집 카드 · 장르 필터 · 최근 주행곡) + 코스 앨범 줄 */
@Composable
fun LibraryScreen(vm: MainViewModel) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val rows by vm.trackRows.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().background(Syne.Bg).background(Syne.ShellGlow)
            .padding(horizontal = Syne.ScreenPad, vertical = 40.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GhostButton("←", { vm.pop() })
            Spacer(Modifier.width(20.dp))
            Brand()
        }
        Spacer(Modifier.height(32.dp))
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(64.dp)) {
            // ---------- 왼쪽: .page-heading + .archive-feature + 코스 앨범 ----------
            Column(Modifier.weight(0.9f)) {
                Text("YOUR PERSONAL SOUND COLLECTION", style = Syne.EyebrowText)
                Spacer(Modifier.height(18.dp))
                Text(headline("나의 주행은", "하나의 앨범이 됩니다."), style = Syne.H1)
                Spacer(Modifier.height(14.dp))
                Text("지나온 길을 음악으로 다시 만나보세요.", style = Syne.Small)
                Spacer(Modifier.height(32.dp))
                val feature = albums.firstOrNull()
                if (feature == null) {
                    Text("첫 주행이 끝나면 이곳에 앨범이 생겨요.", style = Syne.Body.copy(color = Syne.Muted))
                } else {
                    FeatureCard(feature) { vm.push(Route.Album(feature.id)) }
                    if (albums.size > 1) {
                        Spacer(Modifier.height(28.dp))
                        Text("COURSE ALBUMS", style = Syne.EyebrowText)
                        Spacer(Modifier.height(14.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(albums.drop(1), key = { it.id }) { a -> AlbumChip(a) { vm.push(Route.Album(a.id)) } }
                        }
                    }
                }
            }
            // ---------- 오른쪽: .filter-row + 최근 주행곡 ----------
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilterChip("ALL", filter == null) { vm.setFilter(null) }
                    Genre.entries.filter { it.available }.forEach { g ->
                        FilterChip(g.label.uppercase(), filter == g.id) { vm.setFilter(g.id) }
                    }
                }
                Spacer(Modifier.height(32.dp))
                SectionTitle("RECENTLY CREATED", "최근 주행곡") {
                    Text("${rows.size} TRACKS", style = Syne.EyebrowText.copy(color = Color(0xFF7287A3)))
                }
                Spacer(Modifier.height(20.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(rows, key = { it.id }) { r -> TrackRowItem(r) { vm.push(Route.Track(r.id)) } }
                }
            }
        }
    }
}

@Composable
private fun FeatureCard(a: AlbumCard, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(380.dp).clip(RoundedCornerShape(Syne.RadiusL)).clickable(onClick = onClick),
    ) {
        Cover(a.coverPath, Modifier.fillMaxSize(), targetPx = 1024, corner = Syne.RadiusL)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xE6080D17), Color(0x66080D17), Color.Transparent))))
        Column(Modifier.padding(start = 36.dp, top = 44.dp)) {
            Text(kindLabel(a.kind), style = Syne.EyebrowText)
            Spacer(Modifier.height(20.dp))
            Text(a.name, style = Syne.H1.copy(fontSize = 48.sp, lineHeight = 58.sp), maxLines = 2, modifier = Modifier.width(560.dp))
            Spacer(Modifier.height(20.dp))
            Text("${a.trackCount} TRACKS · ${formatDurationLong(a.totalSec ?: 0f)}", style = Syne.Mono.copy(color = Color(0xFFA2B6D0)))
            Spacer(Modifier.height(18.dp))
            Text("앨범 보기  ↗", style = Syne.Body.copy(color = Syne.Blue2, fontSize = 20.sp))
        }
    }
}

@Composable
private fun AlbumChip(a: AlbumCard, onClick: () -> Unit) {
    Column(Modifier.width(220.dp).clip(RoundedCornerShape(Syne.RadiusS)).clickable(onClick = onClick)) {
        Cover(a.coverPath, Modifier.size(220.dp), targetPx = 256)
        Spacer(Modifier.height(10.dp))
        Text(a.name, style = Syne.Small.copy(color = Syne.White, fontSize = 17.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (a.trackCount > 1) "Vol.1–${a.trackCount}" else "Vol.1", style = Syne.EyebrowText.copy(fontSize = 13.sp))
    }
}

@Composable
private fun FilterChip(text: String, active: Boolean, onClick: () -> Unit) {
    Text(
        text,
        style = Syne.Mono.copy(fontSize = 16.sp, color = if (active) Color(0xFF9DDCFF) else Color(0xFF8799B3)),
        modifier = Modifier
            .clip(RoundedCornerShape(40.dp))
            .border(1.dp, if (active) Syne.Blue else Syne.Line, RoundedCornerShape(40.dp))
            .background(if (active) Color(0x24287CFF) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
    )
}

/** 시안 .track-row: 썸네일 · 제목 · 날짜·장르 · 부드러움 %(노랑) · › */
@Composable
private fun TrackRowItem(r: TrackRow, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Syne.RadiusS))
            .border(1.dp, Syne.Line, RoundedCornerShape(Syne.RadiusS))
            .background(Color(0xA60F1A2B))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(r.coverPath, Modifier.size(84.dp), targetPx = 128, corner = 16.dp)
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text("${r.albumName} Vol.${r.volume}", style = Syne.Body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text("${formatShortDate(r.startedAt)} · ${genreLabel(r.genre)}", style = Syne.Small.copy(fontSize = 15.sp, color = Color(0xFF8193AD)))
        }
        Text("${r.smoothness.toInt()}", style = Syne.Mono.copy(fontSize = 24.sp, color = Syne.Yellow))
        Text("%", style = Syne.Mono.copy(fontSize = 14.sp, color = Syne.Yellow))
        Spacer(Modifier.width(18.dp))
        Text("›", style = Syne.H2.copy(color = Color(0xFF778BA8), fontWeight = FontWeight.Normal))
    }
}

/** 앨범: 같은 코스의 주행들이 Vol.n으로 */
@Composable
fun AlbumScreen(vm: MainViewModel, albumId: Long) {
    val album by remember(albumId) { vm.album(albumId) }.collectAsState(null)
    val tracks by remember(albumId) { vm.tracks(albumId) }.collectAsState(emptyList())

    Column(
        Modifier.fillMaxSize().background(Syne.Bg).background(Syne.ShellGlow)
            .padding(horizontal = Syne.ScreenPad, vertical = 40.dp),
    ) {
        TopBar("보관함", onBack = { vm.pop() })
        Spacer(Modifier.height(32.dp))
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(64.dp)) {
            Column(Modifier.width(520.dp)) {
                Text(album?.let { kindLabel(it.kind) } ?: "", style = Syne.EyebrowText)
                Spacer(Modifier.height(16.dp))
                Text(album?.name ?: "", style = Syne.H1.copy(fontSize = 52.sp, lineHeight = 60.sp))
                Spacer(Modifier.height(12.dp))
                Text("${tracks.size} TRACKS · ${formatDurationLong(tracks.sumOf { it.songSec.toDouble() }.toFloat())}", style = Syne.Mono.copy(color = Color(0xFFA2B6D0)))
                Spacer(Modifier.height(28.dp))
                Cover(tracks.firstOrNull()?.coverPath, Modifier.fillMaxWidth().aspectRatio(1f), targetPx = 1024, corner = Syne.RadiusL)
            }
            Column(Modifier.weight(1f)) {
                SectionTitle("TRACKS", "같은 길, 매번 다른 곡")
                Spacer(Modifier.height(20.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(tracks, key = { it.id }) { t -> AlbumTrackRow(t) { vm.push(Route.Track(t.id)) } }
                }
            }
        }
    }
}

@Composable
private fun AlbumTrackRow(t: TripEntity, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Syne.RadiusS))
            .border(1.dp, Syne.Line, RoundedCornerShape(Syne.RadiusS))
            .background(Color(0xA60F1A2B))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(t.coverPath, Modifier.size(84.dp), targetPx = 128, corner = 16.dp)
        Spacer(Modifier.width(20.dp))
        Text("Vol.${t.volume}", style = Syne.H2.copy(fontSize = 28.sp), modifier = Modifier.width(130.dp))
        Column(Modifier.weight(1f)) {
            Text(formatDate(t.startedAt), style = Syne.Body)
            Spacer(Modifier.height(4.dp))
            Text("${formatDuration(t.songSec)} · ${genreLabel(t.genre)}", style = Syne.Small.copy(fontSize = 15.sp))
        }
        Text("${t.avgSmoothness.toInt()}", style = Syne.Mono.copy(fontSize = 24.sp, color = Syne.Yellow))
        Text("%", style = Syne.Mono.copy(fontSize = 14.sp, color = Syne.Yellow))
        Spacer(Modifier.width(18.dp))
        Text("›", style = Syne.H2.copy(color = Color(0xFF778BA8), fontWeight = FontWeight.Normal))
    }
}

/** 도착 후 트랙 상세 — 시안 ReportScreen. 같은 파동이 천천히 흐르고, 커버 크게, Smooth %는 노랑으로 크게. */
@Composable
fun TrackScreen(vm: MainViewModel, tripId: Long) {
    val trip by remember(tripId) { vm.track(tripId) }.collectAsState(null)
    val album by remember(trip?.albumId) { trip?.albumId?.let { vm.album(it) } ?: flowOf(null) }.collectAsState(null)
    val highlightOf by vm.highlightOf.collectAsStateWithLifecycle()
    val wave by produceState(WaveData.Calm, tripId) { value = vm.trackWave(tripId) }
    val t = trip ?: return
    val playingThis = highlightOf == t.id
    val smooth = t.avgSmoothness.toInt()

    Box(Modifier.fillMaxSize().background(Syne.Bg)) {
        DriveWave(wave, animated = true, modifier = Modifier.fillMaxSize().alpha(0.55f), centerY = 0.7f, scale = 1.3f)
        Row(
            Modifier.fillMaxSize().padding(horizontal = Syne.ScreenPad, vertical = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // ---------- 커버 크게 (.report-art): 화면 폭의 절반 ----------
            Box(Modifier.weight(1f).aspectRatio(1f)) {
                Cover(t.coverPath, Modifier.fillMaxSize(), targetPx = 1024, corner = Syne.RadiusL)
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(28.dp)) {
                    Text("SYNE ORIGINAL", style = Syne.EyebrowText.copy(color = Color(0xFFD0E5FF)))
                    Spacer(Modifier.weight(1f))
                    Text("VOL.${t.volume} / 2026", style = Syne.EyebrowText.copy(color = Color(0xFFD0E5FF)))
                }
            }
            // ---------- 리포트 ----------
            Column(Modifier.weight(1f).fillMaxHeight()) {
                TopBar(album?.name ?: "보관함", onBack = { vm.stopHighlight(); vm.pop() })
                Spacer(Modifier.height(32.dp))
                Text("YOUR DRIVE, TRANSFORMED", style = Syne.EyebrowText)
                Spacer(Modifier.height(16.dp))
                Text(headline("오늘의 주행이", "작품이 되었습니다."), style = Syne.H1.copy(fontSize = 56.sp, lineHeight = 70.sp))
                Spacer(Modifier.height(10.dp))
                Text("${formatDate(t.startedAt)} · ${album?.name ?: ""} Vol.${t.volume}", style = Syne.Small)

                Spacer(Modifier.height(32.dp))
                // .score-card — Smooth % (노랑)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Syne.RadiusM))
                        .background(Brush.linearGradient(listOf(Color(0x2E1E5597), Color(0xB30D1829))))
                        .border(1.dp, Syne.Line, RoundedCornerShape(Syne.RadiusM))
                        .padding(horizontal = 32.dp, vertical = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("SMOOTH DRIVE", style = Syne.EyebrowText)
                        YellowPercent(smooth)
                        Text("부드러운 흐름이 하모니를 만들었어요.", style = Syne.Small.copy(fontSize = 16.sp))
                    }
                    ScoreRing(smooth)
                }

                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Stat("주행 거리", "%.1f".format(t.routeDistanceM / 1000f), "km", Modifier.weight(1f))
                    Stat("곡 길이", formatDuration(t.songSec), "", Modifier.weight(1f))
                    Stat("완성도", if (t.completed) "완결" else "중단", "", Modifier.weight(1f), valueColor = if (t.completed) Syne.Yellow else Syne.Muted)
                    Stat("급제동", "${t.hardBrakes}", "회", Modifier.weight(1f))
                }

                Spacer(Modifier.weight(1f))
                // .highlight-card (노랑)
                val ready = t.highlightPath != null
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Syne.RadiusS))
                        .border(1.dp, Syne.Yellow.copy(alpha = 0.19f), RoundedCornerShape(Syne.RadiusS))
                        .background(Syne.Panel2.copy(alpha = 0.94f))
                        .background(Syne.Yellow.copy(alpha = 0.035f))
                        .padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(Syne.Yellow.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                        Text("≋", style = Syne.H2.copy(color = Syne.Yellow))
                    }
                    Spacer(Modifier.width(20.dp))
                    Column(Modifier.weight(1f)) {
                        Text("30 SEC HIGHLIGHT", style = Syne.EyebrowText)
                        Spacer(Modifier.height(6.dp))
                        Text("${album?.name ?: ""} Vol.${t.volume}", style = Syne.Body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (ready) "도착 직전 30초를 담았어요." else "하이라이트를 만드는 중…", style = Syne.Small.copy(fontSize = 15.sp))
                    }
                    Box(
                        Modifier.size(72.dp).clip(RoundedCornerShape(36.dp))
                            .background(if (ready) Syne.Yellow else Syne.Panel)
                            .clickable(enabled = ready) { vm.toggleHighlight(t) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (playingThis) "■" else "▶", style = Syne.H2.copy(color = if (ready) Syne.OnYellow else Syne.Faint, fontSize = 26.sp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, unit: String, modifier: Modifier, valueColor: Color = Syne.White) {
    Column(
        modifier.clip(RoundedCornerShape(Syne.RadiusS)).border(1.dp, Syne.Line, RoundedCornerShape(Syne.RadiusS))
            .background(Color(0xF00F1A2B)).padding(horizontal = 22.dp, vertical = 18.dp),
    ) {
        Text(label, style = Syne.Small.copy(fontSize = 15.sp, color = Color(0xFF8295AF)))
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = Syne.H2.copy(fontSize = 34.sp, color = valueColor))
            if (unit.isNotEmpty()) {
                Spacer(Modifier.width(6.dp))
                Text(unit, style = Syne.Small.copy(fontSize = 16.sp), modifier = Modifier.padding(bottom = 4.dp))
            }
        }
    }
}

/** 시안 .score-ring (노랑) */
@Composable
private fun ScoreRing(value: Int) {
    Canvas(Modifier.size(150.dp)) {
        val stroke = 14.dp.toPx()
        val inset = stroke / 2
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawArc(Color(0xFF263A55), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
        drawArc(Syne.Yellow, -90f, 360f * value.coerceIn(0, 100) / 100f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}
