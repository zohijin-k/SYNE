package ai.syne.app.ui

import ai.syne.app.ui.theme.Syne
import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 커버 썸네일 캐시(디코딩 크기별) */
private object CoverCache {
    private val cache = LruCache<String, ImageBitmap>(32)

    fun load(context: Context, rel: String, targetPx: Int): ImageBitmap? {
        val key = "$rel@$targetPx"
        cache.get(key)?.let { return it }
        val f = File(context.filesDir, rel).takeIf { it.exists() } ?: return null
        var sample = 1
        while (1024 / (sample * 2) >= targetPx) sample *= 2
        val bmp = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        return bmp.asImageBitmap().also { cache.put(key, it) }
    }
}

@Composable
fun Cover(rel: String?, modifier: Modifier = Modifier, targetPx: Int = 512, corner: Dp = Syne.RadiusS) {
    val context = LocalContext.current
    val img by produceState<ImageBitmap?>(null, rel, targetPx) {
        value = rel?.let { withContext(Dispatchers.IO) { CoverCache.load(context, it, targetPx) } }
    }
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(Syne.Panel2)
            .border(1.dp, Syne.Blue.copy(alpha = 0.22f), RoundedCornerShape(corner)),
    ) {
        img?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

/** 시안 .brand: 막대 3개 + SYNE. (브랜드 = 파랑) */
@Composable
fun Brand(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(18.dp, 34.dp, 24.dp).forEachIndexed { i, h ->
                Box(Modifier.width(8.dp).height(h).clip(RoundedCornerShape(4.dp)).background(if (i == 1) Syne.Blue else Syne.Blue2))
            }
        }
        Text(
            buildAnnotatedString {
                append("SYNE")
                withStyle(SpanStyle(color = Syne.Blue2)) { append(".") }
            },
            style = Syne.Wordmark,
        )
    }
}

/** 시안 .eyebrow + h2 */
@Composable
fun SectionTitle(eyebrow: String, title: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(eyebrow, style = Syne.EyebrowText)
            Spacer(Modifier.height(10.dp))
            Text(title, style = Syne.H2)
        }
        action()
    }
}

/** 시안 h1: 두 번째 줄 강조(파랑) */
fun headline(first: String, accent: String): AnnotatedString = buildAnnotatedString {
    append(first)
    append("\n")
    withStyle(SpanStyle(color = Syne.Blue2)) { append(accent) }
}

/** 시안 .icon-btn / .back-btn */
@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text,
        style = Syne.Mono.copy(color = Syne.Sub),
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .border(1.dp, Syne.Line, RoundedCornerShape(22.dp))
            .background(Syne.White.copy(alpha = 0.025f))
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp),
    )
}

/** 상단 바: ← 텍스트 (시안 .back-btn) */
@Composable
fun TopBar(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GhostButton("←  $title", onBack)
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

/** 노랑 점수: 숫자 흰색 + % 노랑 (시안 .score-value) */
@Composable
fun YellowPercent(value: Int, sizeScale: Float = 1f) {
    Text(
        buildAnnotatedString {
            append("$value")
            withStyle(SpanStyle(color = Syne.Yellow, fontSize = Syne.Score.fontSize * 0.4f * sizeScale)) { append("%") }
        },
        style = Syne.Score.copy(fontSize = Syne.Score.fontSize * sizeScale),
    )
}

@Composable
fun Dot(color: androidx.compose.ui.graphics.Color, size: Dp = 10.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size)).background(color))
}

fun formatDuration(sec: Float): String {
    val s = sec.toInt()
    return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

fun formatDurationLong(sec: Float): String {
    val s = sec.toInt()
    return if (s >= 3600) String.format(Locale.US, "%dH %02dM", s / 3600, s % 3600 / 60)
    else String.format(Locale.US, "%dM %02dS", s / 60, s % 60)
}

fun formatDate(ms: Long): String = SimpleDateFormat("M월 d일 a h:mm", Locale.KOREA).format(Date(ms))
fun formatShortDate(ms: Long): String = SimpleDateFormat("MM.dd · HH:mm", Locale.KOREA).format(Date(ms))
