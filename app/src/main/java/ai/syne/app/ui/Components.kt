package ai.syne.app.ui

import ai.syne.app.ui.theme.Syne
import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
fun Cover(rel: String?, modifier: Modifier = Modifier, targetPx: Int = 512, corner: Dp = 18.dp) {
    val context = LocalContext.current
    val img by produceState<ImageBitmap?>(null, rel, targetPx) {
        value = rel?.let { withContext(Dispatchers.IO) { CoverCache.load(context, it, targetPx) } }
    }
    Box(modifier.clip(RoundedCornerShape(corner)).background(Syne.SurfaceHi)) {
        img?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

/** 상단 바: ← 제목 */
@Composable
fun TopBar(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "←", style = Syne.Title, color = Syne.Dim,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 4.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(title, style = Syne.Title)
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

fun formatDuration(sec: Float): String {
    val s = sec.toInt()
    return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

fun formatDate(ms: Long): String = SimpleDateFormat("M월 d일 a h:mm", Locale.KOREA).format(Date(ms))
