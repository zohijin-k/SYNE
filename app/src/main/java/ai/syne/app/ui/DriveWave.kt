package ai.syne.app.ui

import ai.syne.app.ui.theme.Syne
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** 파동을 그리는 데 쓰는 주행 데이터 */
data class WaveData(
    /** 파동 줄 수 = 활성 레이어 수(1~6) */
    val lines: Int,
    /** 노란 줄 밝기 = 부드러움(0~100) */
    val smoothness: Int,
    /** 파동 굴곡 = 최근 멜로디 노트(MIDI) */
    val notes: List<Int>,
) {
    companion object {
        /** 기록이 없을 때의 잔잔한 기본 파동 */
        val Calm = WaveData(4, 90, listOf(64, 67, 62, 69, 64, 60, 67, 64))
    }
}

/**
 * 콘셉트 이미지의 '빛 파동'을 주행 데이터로 그린다.
 * - animated=false: 정지 그래픽(주행 화면). 데이터가 바뀔 때만 다시 그려진다(4초 주기, 전환 효과 없음).
 * - animated=true: 정차 화면·트랙 상세에서 천천히 흐른다(24초에 한 바퀴, 15fps).
 */
@Composable
fun DriveWave(data: WaveData, animated: Boolean, modifier: Modifier = Modifier, centerY: Float = 0.6f, scale: Float = 1f) {
    // 천천히 흐르는 애니메이션은 15fps로 충분하다(24초에 한 바퀴). 매 프레임 그리지 않아 GPU·CPU 부담을 줄인다.
    val phase = if (animated) {
        val p by produceState(0f) {
            val start = System.nanoTime()
            while (true) {
                value = (((System.nanoTime() - start) / 1e9) / 24.0 % 1.0).toFloat()
                delay(66)
            }
        }
        p
    } else 0f
    val points = remember(data.notes) { toControlPoints(data.notes) }
    Canvas(modifier) { drawWave(data, points, phase, centerY, scale) }
}

private fun toControlPoints(notes: List<Int>): FloatArray {
    val src = (if (notes.size >= 4) notes.takeLast(12) else WaveData.Calm.notes)
    return FloatArray(src.size) { ((src[it] - 66f) / 10f).coerceIn(-1f, 1f) }
}

/** 순환 Catmull-Rom: t(0..1) 위치의 값 */
private fun sampleCurve(p: FloatArray, t: Float): Float {
    val n = p.size
    val x = ((t % 1f) + 1f) % 1f * n
    val i = x.toInt()
    val f = x - i
    val p0 = p[(i - 1 + n) % n]; val p1 = p[i % n]; val p2 = p[(i + 1) % n]; val p3 = p[(i + 2) % n]
    val f2 = f * f; val f3 = f2 * f
    return 0.5f * (2 * p1 + (-p0 + p2) * f + (2 * p0 - 5 * p1 + 4 * p2 - p3) * f2 + (-p0 + 3 * p1 - 3 * p2 + p3) * f3)
}

private fun DrawScope.drawWave(data: WaveData, pts: FloatArray, phase: Float, centerY: Float, scale: Float) {
    val w = size.width
    val h = size.height
    val lines = data.lines.coerceIn(1, 6)
    val mid = (lines - 1) / 2f
    val yellowIndex = if (lines >= 2) lines / 2 else -1
    val amp = h * 0.16f * scale
    val segs = 140

    for (i in 0 until lines) {
        val d = i - mid
        val a = amp * (1f - 0.1f * abs(d))
        val off = d * h * 0.035f * scale
        val ph = phase + i * 0.045f
        val path = Path()
        for (s in 0..segs) {
            val u = s / segs.toFloat()
            val x = u * w
            val y = h * centerY + off +
                a * sampleCurve(pts, u * 0.9f + ph) +
                h * 0.012f * scale * sin(2 * PI.toFloat() * (2.5f * u + i * 0.21f + phase * 3f))
            if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val yellow = i == yellowIndex
        val base = when {
            yellow -> Syne.Yellow
            i % 2 == 0 -> Syne.Blue
            else -> Syne.Blue2
        }
        val bright = if (yellow) 0.25f + 0.75f * (data.smoothness.coerceIn(0, 100) / 100f) else 0.85f - 0.08f * abs(d)
        // 빛 번짐: 넓고 흐린 선 → 중간 → 가늘고 밝은 선
        glow(path, base, bright, scale)
        if (yellow) sparkles(pts, phase, a, h * centerY + off, base, bright, i)
    }
}

private fun DrawScope.glow(path: Path, c: Color, bright: Float, scale: Float) {
    drawPath(path, c.copy(alpha = 0.07f * bright), style = Stroke(width = 34f * scale, cap = StrokeCap.Round))
    drawPath(path, c.copy(alpha = 0.18f * bright), style = Stroke(width = 12f * scale, cap = StrokeCap.Round))
    drawPath(path, c.copy(alpha = 0.95f * bright), style = Stroke(width = 3f * scale, cap = StrokeCap.Round))
}

private fun DrawScope.sparkles(pts: FloatArray, phase: Float, a: Float, cy: Float, c: Color, bright: Float, i: Int) {
    val rnd = Random(7)
    repeat(46) {
        val u = rnd.nextFloat()
        val x = u * size.width
        val y = cy + a * sampleCurve(pts, u * 0.9f + phase + i * 0.045f) + (rnd.nextFloat() - 0.5f) * size.height * 0.06f
        drawCircle(c.copy(alpha = (0.2f + 0.6f * rnd.nextFloat()) * bright), radius = 1.5f + rnd.nextFloat() * 2.5f, center = Offset(x, y))
    }
}
