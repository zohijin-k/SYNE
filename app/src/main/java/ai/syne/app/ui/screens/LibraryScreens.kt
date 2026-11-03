package ai.syne.app.ui.screens

import ai.syne.app.Genre
import ai.syne.app.library.ArtState
import ai.syne.app.library.CourseLogic
import ai.syne.app.library.MediaState
import ai.syne.app.library.TripEntity
import ai.syne.app.ui.MainViewModel
import ai.syne.app.ui.Route
import ai.syne.app.ui.TripCover
import ai.syne.app.ui.formatDate
import ai.syne.app.ui.formatDuration
import ai.syne.app.ui.formatDurationKo
import ai.syne.app.ui.formatKm
import ai.syne.app.ui.formatShortDate
import ai.syne.core.art.WaveData
import ai.syne.core.design.AlbumCard
import ai.syne.core.design.ButtonKind
import ai.syne.core.design.ButtonSize
import ai.syne.core.design.Choice
import ai.syne.core.design.FilterChips
import ai.syne.core.design.HairLine
import ai.syne.core.design.Icon
import ai.syne.core.design.MetaRow
import ai.syne.core.design.MiniPlayer
import ai.syne.core.design.NavHeader
import ai.syne.core.design.PlayButton
import ai.syne.core.design.ScoreText
import ai.syne.core.design.StatTile
import ai.syne.core.design.StatusIndicator
import ai.syne.core.design.StatusTone
import ai.syne.core.design.Syne
import ai.syne.core.design.SyneButton
import ai.syne.core.design.SyneIcon
import ai.syne.core.design.SynePalette
import ai.syne.core.design.waveLevels
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.flowOf
import java.io.File

private fun kindLabel(kind: String) = if (kind == CourseLogic.KIND_TRAVEL) "여행 앨범" else "코스 앨범"
private fun genreLabel(id: String) = Genre.fromId(id)?.label ?: id

/** 재생 시간 글자: 0:12 / 0:30 */
private fun clock(progress: Float, total: Int = 30) = "%d:%02d / %d:%02d".format((progress * total).toInt() / 60, (progress * total).toInt() % 60, total / 60, total % 60)

// =====================================================================
//  SCREEN 04 — 보관함
// =====================================================================

/**
 * 차량용 음악 라이브러리.
 *  - 머리줄: ← 홈 · 보관함 · [휴대폰으로 보내기]
 *  - 제목 줄: 보관함 + 장르 필터(홈의 장르 선택과 같은 선택 언어)
 *  - 왼쪽: 선택된 곡(대표) — 큰 커버 + 재생 + 이름·기록 + [기록 보기] [앨범 보기]
 *  - 오른쪽: 4열 앨범 그리드 — 카드 높이 일정, 제목 + 점수 한 줄 / 메타 한 줄. 누르면 왼쪽에 선택된다.
 */
@Composable
fun LibraryScreen(vm: MainViewModel) {
    val rows by vm.trackRows.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val selectedId by vm.selectedTrack.collectAsStateWithLifecycle()
    val export by vm.export.collectAsStateWithLifecycle()
    val d = Syne.dims
    val t = Syne.type
    val ctx = LocalContext.current

    Column(Modifier.fillMaxSize().background(SynePalette.Bg).padding(horizontal = d.margin, vertical = 40.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SyneButton("홈", { vm.stopHighlight(); vm.goHome() }, kind = ButtonKind.Secondary, size = ButtonSize.Compact, icon = SyneIcon.Home)
            Spacer(Modifier.weight(1f))
            when (val e = export) {
                is MainViewModel.ExportState.Done -> Text("${e.count}곡을 ${e.where}에 저장했어요", style = t.meta, modifier = Modifier.padding(end = d.gapM))
                is MainViewModel.ExportState.Failed -> Text("내보내기 실패 · ${e.reason}", style = t.meta.copy(color = SynePalette.Error), modifier = Modifier.padding(end = d.gapM))
                else -> {}
            }
            SyneButton(
                if (export is MainViewModel.ExportState.Working) "내보내는 중…" else "휴대폰으로 보내기",
                vm::exportToPhone, kind = ButtonKind.Secondary, size = ButtonSize.Compact, icon = SyneIcon.Phone,
                enabled = export !is MainViewModel.ExportState.Working,
            )
        }
        Spacer(Modifier.height(d.gapM))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("보관함", style = t.display.copy(fontSize = t.display.fontSize * 0.8f, lineHeight = t.display.lineHeight * 0.8f))
            Spacer(Modifier.width(d.gapM))
            Text("${rows.size}곡", style = t.title.copy(color = SynePalette.TextTertiary))
            Spacer(Modifier.weight(1f))
            FilterChips(
                listOf(Choice(null, "전체")) + Genre.entries.map { Choice(it.id, it.label) },
                selected = filter, onSelect = vm::setFilter,
            )
        }
        Spacer(Modifier.height(d.gapL))

        if (rows.isEmpty()) {
            Text(if (filter == null) "첫 주행이 끝나면 이곳에 앨범이 생겨요." else "이 장르로 만든 곡이 아직 없어요.", style = t.body)
            return@Column
        }
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(d.gapXL)) {
            // ---------- 왼쪽: 선택된 곡 ----------
            val sel = rows.firstOrNull { it.id == selectedId } ?: rows.first()
            val trip by remember(sel.id) { vm.track(sel.id) }.collectAsState(null)
            val highlightOf by vm.highlightOf.collectAsStateWithLifecycle()
            Column(Modifier.width(500.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                    TripCover(sel.coverPath, Modifier.fillMaxSize(), targetPx = 1024, corner = d.radiusM, placeholder = "앨범 아트 없음")
                    val ready = trip?.highlightPath?.let { File(ctx.filesDir, it).exists() } == true
                    Box(Modifier.align(Alignment.BottomEnd).padding(d.gapM)) {
                        PlayButton(highlightOf == sel.id, ready, { trip?.let(vm::toggleHighlight) })
                    }
                }
                Spacer(Modifier.height(d.gapM))
                Text("Vol.${sel.volume} · ${genreLabel(sel.genre)}", style = t.title, maxLines = 1)
                Text(sel.albumName, style = t.heading.copy(color = SynePalette.TextSecondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(d.gapXS))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MetaRow(SyneIcon.Calendar, formatShortDate(sel.startedAt))
                    Spacer(Modifier.width(d.gapM))
                    MetaRow(SyneIcon.Clock, formatDuration(sel.songSec))
                    Spacer(Modifier.width(d.gapM))
                    Icon(SyneIcon.Smooth, SynePalette.TextSecondary, size = d.icon * 0.7f)
                    Spacer(Modifier.width(d.gapXS))
                    ScoreText(sel.smoothness.toInt(), t.meta.copy(color = SynePalette.Text))
                }
                Spacer(Modifier.height(d.gapM))
                Row(horizontalArrangement = Arrangement.spacedBy(d.gapS)) {
                    SyneButton("기록 보기", { vm.stopHighlight(); vm.push(Route.Track(sel.id)) }, Modifier.weight(1f), kind = ButtonKind.Secondary, size = ButtonSize.Compact)
                    SyneButton("앨범 보기", { vm.stopHighlight(); vm.push(Route.Album(sel.albumId)) }, Modifier.weight(1f), kind = ButtonKind.Secondary, size = ButtonSize.Compact)
                }
            }
            // ---------- 오른쪽: 그리드 ----------
            LazyVerticalGrid(
                GridCells.Fixed(4),
                horizontalArrangement = Arrangement.spacedBy(d.gapM),
                verticalArrangement = Arrangement.spacedBy(d.gapL),
                contentPadding = PaddingValues(bottom = d.gapXL),
            ) {
                items(rows, key = { it.id }) { r ->
                    AlbumCard(
                        cover = r.coverPath?.let { File(ctx.filesDir, it) },
                        title = "Vol.${r.volume}",
                        meta = "${genreLabel(r.genre)} · ${r.albumName.substringAfterLast("→ ").trim()}",
                        score = r.smoothness.toInt(),
                        selected = r.id == sel.id,
                        onClick = { vm.select(r.id) },
                    )
                }
            }
        }
    }
}

// =====================================================================
//  앨범(코스) 상세
// =====================================================================

@Composable
fun AlbumScreen(vm: MainViewModel, albumId: Long) {
    val album by remember(albumId) { vm.album(albumId) }.collectAsState(null)
    val tracks by remember(albumId) { vm.tracks(albumId) }.collectAsState(emptyList())
    val d = Syne.dims
    val t = Syne.type

    Column(Modifier.fillMaxSize().background(SynePalette.Bg).padding(horizontal = d.margin, vertical = 40.dp)) {
        NavHeader("보관함", { vm.pop() })
        Spacer(Modifier.height(d.gapL))
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(d.gapXL)) {
            Column(Modifier.width(460.dp)) {
                TripCover(tracks.firstOrNull()?.coverPath, Modifier.fillMaxWidth().aspectRatio(1f), targetPx = 1024, corner = d.radiusM)
                Spacer(Modifier.height(d.gapM))
                Text(album?.let { kindLabel(it.kind) } ?: "", style = t.label)
                Text(album?.name ?: "", style = t.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(d.gapXS))
                Text("${tracks.size}곡 · ${formatDurationKo(tracks.sumOf { it.songSec.toDouble() }.toFloat())}", style = t.meta)
            }
            Column(Modifier.weight(1f)) {
                Text("같은 길, 매번 다른 곡", style = t.title)
                Spacer(Modifier.height(d.gapM))
                HairLine()
                LazyColumn(contentPadding = PaddingValues(bottom = d.gapXL)) {
                    items(tracks, key = { it.id }) { tr -> AlbumTrackLine(tr) { vm.push(Route.Track(tr.id)) } }
                }
            }
        }
    }
}

@Composable
private fun AlbumTrackLine(tr: TripEntity, onClick: () -> Unit) {
    val d = Syne.dims
    val t = Syne.type
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val bg by animateColorAsState(if (pressed) SynePalette.Surface2 else Color.Transparent, tween(160), label = "row")
    Column {
        Row(
            Modifier.fillMaxWidth().height(d.touchL + d.gapL).background(bg).clickable(src, indication = null, onClick = onClick).padding(horizontal = d.gapXS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TripCover(tr.coverPath, Modifier.size(d.touchL), targetPx = 256)
            Spacer(Modifier.width(d.gapM))
            Text("Vol.${tr.volume}", style = t.heading, modifier = Modifier.width(120.dp))
            Column(Modifier.weight(1f)) {
                Text(formatDate(tr.startedAt), style = t.heading.copy(color = SynePalette.Text), maxLines = 1)
                Text("${genreLabel(tr.genre)} · ${formatDuration(tr.songSec)}", style = t.meta)
            }
            ScoreText(tr.avgSmoothness.toInt(), t.heading)
            Spacer(Modifier.width(d.gapXS))
        }
        HairLine()
    }
}

// =====================================================================
//  SCREEN 03 — 주행 완료 / 앨범 결과
// =====================================================================

/**
 * 시각 우선순위: ① 앨범 아트 ② 앨범 이름 ③ 재생 ④ 주행 기록 ⑤ 보관함.
 *  - 머리줄: ✓ 주행 완료(방금 도착) 또는 ← 보관함 · [홈] [보관함]
 *  - 왼쪽: 앨범 아트(정사각) — 아직 없으면 '그리는 중', AI 생성 중/실패도 실제 상태로 표시
 *  - 오른쪽: 앨범 이름 → 코스·날짜 → 기록 2×2(1초 기록에서 계산한 실제 값)
 *  - 아래: 미니 플레이어(하이라이트 30초) — 저장 중·실패·없음 상태를 구분
 */
@Composable
fun TrackScreen(vm: MainViewModel, tripId: Long, fresh: Boolean = false) {
    val trip by remember(tripId) { vm.track(tripId) }.collectAsState(null)
    val album by remember(trip?.albumId) { trip?.albumId?.let { vm.album(it) } ?: flowOf(null) }.collectAsState(null)
    val highlightOf by vm.highlightOf.collectAsStateWithLifecycle()
    val progress by vm.highlightProgress.collectAsStateWithLifecycle()
    val wave by produceState(WaveData.Calm, tripId) { value = vm.trackWave(tripId) }
    val meters by produceState<Int?>(null, tripId) { value = vm.drivenMeters(tripId) }
    val tr = trip ?: return
    val hl by remember(tr.id, tr.highlightPath) { vm.highlightState(tr) }.collectAsState(MediaState.NONE)
    val art by remember(tr.id) { vm.artState(tr.id) }.collectAsState(ArtState.LOCAL)
    val levels = remember(wave) { waveLevels(wave.notes, bars = 80) }
    val playingThis = highlightOf == tr.id
    val d = Syne.dims
    val t = Syne.type

    BoxWithConstraints(Modifier.fillMaxSize().background(SynePalette.Bg).padding(horizontal = d.margin, vertical = 40.dp)) {
        Column(Modifier.fillMaxSize()) {
            // ---------- 머리줄 ----------
            Row(Modifier.height(d.touch), verticalAlignment = Alignment.CenterVertically) {
                if (fresh) StatusIndicator(StatusTone.Done, "주행 완료", style = t.title)
                else NavHeader("보관함", { vm.stopHighlight(); vm.pop() }, Modifier.width(420.dp))
                Spacer(Modifier.weight(1f))
                SyneButton("홈", { vm.stopHighlight(); vm.goHome() }, kind = ButtonKind.Secondary, size = ButtonSize.Compact, icon = SyneIcon.Home)
                Spacer(Modifier.width(d.gapS))
                SyneButton("보관함", { vm.stopHighlight(); vm.openLibrary(tr.id) }, kind = ButtonKind.Secondary, size = ButtonSize.Compact, icon = SyneIcon.Archive)
            }
            Spacer(Modifier.height(d.gapL))

            // ---------- 본문 ----------
            val coverSize = (this@BoxWithConstraints.maxHeight - d.touch - d.gapL - d.gapL - 136.dp - 40.dp).coerceAtMost(this@BoxWithConstraints.maxWidth * 0.5f)
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(d.gapXL)) {
                Box(Modifier.size(coverSize)) {
                    TripCover(tr.coverPath, Modifier.fillMaxSize(), targetPx = 1024, corner = d.radiusM, placeholder = "앨범 아트를 그리는 중")
                    val badge = when {
                        art == ArtState.AI_PENDING -> "AI 아트 생성 중 · 기본 아트 표시"
                        art == ArtState.AI_FAILED -> "AI 생성 실패 · 기기에서 그린 아트"
                        art == ArtState.AI_DONE -> "AI 생성 아트"
                        else -> null
                    }
                    badge?.let {
                        Text(
                            it, style = t.meta.copy(color = SynePalette.Text),
                            modifier = Modifier.align(Alignment.TopStart).padding(d.gapS).clip(RoundedCornerShape(d.radiusS))
                                .background(SynePalette.Scrim).padding(horizontal = d.gapS, vertical = d.gapXS),
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(if (fresh) "이번 주행이 앨범이 되었어요" else formatDate(tr.startedAt), style = t.label)
                    Spacer(Modifier.height(d.gapXS))
                    Text("Vol.${tr.volume} · ${genreLabel(tr.genre)}", style = t.display.copy(fontSize = t.display.fontSize * 0.85f, lineHeight = t.display.lineHeight * 0.85f), maxLines = 1)
                    Spacer(Modifier.height(d.gapXS))
                    Text(album?.name ?: "", style = t.title.copy(color = SynePalette.TextSecondary), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(d.gapXS))
                    if (fresh) Text(formatDate(tr.startedAt), style = t.meta)

                    Spacer(Modifier.height(d.gapL))
                    Row(horizontalArrangement = Arrangement.spacedBy(d.gapS)) {
                        StatTile(SyneIcon.Distance, "주행 거리", meters?.let { formatKm(it) } ?: "–", "km", Modifier.weight(1f))
                        StatTile(SyneIcon.Clock, "주행 시간", formatDuration(tr.songSec), "", Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(d.gapS))
                    Row(horizontalArrangement = Arrangement.spacedBy(d.gapS)) {
                        StatTile(SyneIcon.Smooth, "부드러움", "${tr.avgSmoothness.toInt()}", "%", Modifier.weight(1f), accent = true)
                        StatTile(SyneIcon.Brake, "급제동", "${tr.hardBrakes}", "회", Modifier.weight(1f))
                    }
                }
            }

            // ---------- 아래: 미니 플레이어 ----------
            Spacer(Modifier.height(d.gapL))
            MiniPlayer(
                cover = null,
                title = "하이라이트 · 도착 직전 30초",
                subtitle = "${album?.name ?: ""} Vol.${tr.volume}",
                levels = levels,
                progress = progress,
                timeText = if (playingThis) clock(progress) else "0:30",
                playing = playingThis,
                enabled = hl == MediaState.READY,
                onToggle = { vm.toggleHighlight(tr) },
                disabledText = when (hl) {
                    MediaState.PENDING -> "음악을 저장하는 중"
                    MediaState.FAILED -> "하이라이트를 만들지 못했어요"
                    else -> "하이라이트 없음"
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
