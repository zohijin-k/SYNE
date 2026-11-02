package ai.syne.app.cover

import ai.syne.app.engine.SampleRow
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan
import kotlin.random.Random

/**
 * 오프라인 기본 커버. 서버 AI 커버가 없거나 실패해도 항상 이 커버가 있다.
 *
 * - 경로: 1초 샘플의 속도 × 진행 방향을 적분해 '모양'만 재구성(자전거 모델, 조향 → 방향 변화).
 *   실제 좌표는 쓰지 않으므로 커버에는 위치 정보가 없다.
 * - 선 굵기 = 속도, 선 색 = 부드러움(낮음 코랄 → 높음 민트), 배경 톤 = 출발 시간대.
 * - 미니멀: 텍스트 없음, 은은한 글로우·비네팅·필름 그레인.
 */
object CoverRenderer {

    const val SIZE = 1024
    private const val WHEELBASE_M = 2.9
    private const val STEER_RATIO = 15.0

    class Pt(val x: Double, val y: Double, val speedKmh: Float, val smoothness: Int)

    /** 시간대 팔레트: 위·아래 그라데이션 + 경로 뒤 은은한 빛 */
    private class Palette(val top: Int, val bottom: Int, val glow: Int)

    private fun paletteFor(hour: Int): Palette = when (hour) {
        in 5..7 -> Palette(0xFF1B2140.toInt(), 0xFF4A3550.toInt(), 0xFFE7A6A1.toInt()) // 새벽: 남색 → 장밋빛
        in 8..16 -> Palette(0xFF1C2A3A.toInt(), 0xFF3E5468.toInt(), 0xFFBFD9E8.toInt()) // 낮: 슬레이트 블루
        in 17..19 -> Palette(0xFF241A33.toInt(), 0xFF6B3A3A.toInt(), 0xFFF2B36D.toInt()) // 해질녘: 보라 → 노을
        else -> Palette(0xFF07090F.toInt(), 0xFF141B2E.toInt(), 0xFF8EA7E8.toInt()) // 밤: 먹색 → 심야 블루
    }

    /** 1초 샘플 → 정규화 전 경로(m). 정지 구간은 점이 겹치므로 그대로 둔다. */
    fun reconstruct(samples: List<SampleRow>): List<Pt> {
        var x = 0.0
        var y = 0.0
        var heading = Math.PI / 2
        val out = ArrayList<Pt>(samples.size)
        for (s in samples) {
            val v = s.speedKmh / 3.6
            heading -= v / WHEELBASE_M * tan(Math.toRadians(s.steeringDeg / STEER_RATIO)) // dt = 1s
            x += v * cos(heading)
            y += v * sin(heading)
            if (s.speedKmh > 0.5f || out.isEmpty()) out += Pt(x, y, s.speedKmh, s.smoothness)
        }
        return out
    }

    fun render(samples: List<SampleRow>, startHour: Int, seed: Long): Bitmap {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val pal = paletteFor(startHour)
        val size = SIZE.toFloat()

        // 1) 배경
        c.drawRect(0f, 0f, size, size, Paint().apply {
            shader = LinearGradient(0f, 0f, size * 0.3f, size, pal.top, pal.bottom, Shader.TileMode.CLAMP)
        })

        val pts = reconstruct(samples)
        // 2) 정규화: 경로 상자를 가운데 62% 영역에 비율 유지로 맞춘다(화면 y는 아래로 증가 → 뒤집기)
        val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }
        val minY = pts.minOf { it.y }; val maxY = pts.maxOf { it.y }
        val span = max(max(maxX - minX, maxY - minY), 1.0)
        val box = size * 0.62f
        val scale = box / span
        val cx = size / 2f - ((minX + maxX) / 2 * scale).toFloat()
        val cy = size / 2f + ((minY + maxY) / 2 * scale).toFloat()
        fun sx(p: Pt) = cx + (p.x * scale).toFloat()
        fun sy(p: Pt) = cy - (p.y * scale).toFloat()

        // 3) 경로 뒤 은은한 빛
        c.drawCircle(size / 2f, size / 2f, size * 0.42f, Paint().apply {
            shader = RadialGradient(size / 2f, size / 2f, size * 0.42f, withAlpha(pal.glow, 46), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        })

        // 4) 경로: 글로우 → 본선
        if (pts.size >= 2) {
            val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
                maskFilter = BlurMaskFilter(22f, BlurMaskFilter.Blur.NORMAL)
            }
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
            for (pass in 0..1) {
                for (i in 1 until pts.size) {
                    val a = pts[i - 1]; val b = pts[i]
                    val w = widthFor((a.speedKmh + b.speedKmh) / 2f)
                    val col = colorFor((a.smoothness + b.smoothness) / 2)
                    val p = if (pass == 0) glow.apply { strokeWidth = w * 2.4f; color = withAlpha(col, 70) }
                    else line.apply { strokeWidth = w; color = col }
                    c.drawLine(sx(a), sy(a), sx(b), sy(b), p)
                }
            }
            // 출발: 가는 고리, 도착: 채운 점 + 빛
            val s0 = pts.first(); val e = pts.last()
            c.drawCircle(sx(s0), sy(s0), 13f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 3.5f; color = withAlpha(Color.WHITE, 210)
            })
            c.drawCircle(sx(e), sy(e), 30f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(Color.WHITE, 60); maskFilter = BlurMaskFilter(18f, BlurMaskFilter.Blur.NORMAL)
            })
            c.drawCircle(sx(e), sy(e), 11f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }

        // 5) 비네팅
        c.drawRect(0f, 0f, size, size, Paint().apply {
            shader = RadialGradient(size / 2f, size / 2f, size * 0.75f,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, withAlpha(Color.BLACK, 120)),
                floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        })

        // 6) 필름 그레인 (트랙마다 고정된 시드)
        val rnd = Random(seed)
        val grain = Paint()
        repeat(14_000) {
            grain.color = if (rnd.nextBoolean()) withAlpha(Color.WHITE, 6 + rnd.nextInt(10)) else withAlpha(Color.BLACK, 8 + rnd.nextInt(12))
            c.drawPoint(rnd.nextFloat() * size, rnd.nextFloat() * size, grain)
        }
        return bmp
    }

    /** 속도 → 선 굵기 (0~90km/h → 5~30px) */
    private fun widthFor(kmh: Float) = 5f + 25f * min(1f, kmh / 90f)

    /** 부드러움 → 색: 0 코랄 → 60 모래빛 → 100 민트 */
    fun colorFor(smoothness: Int): Int {
        val t = smoothness.coerceIn(0, 100) / 100f
        val coral = 0xFFFF8A7A.toInt(); val sand = 0xFFF2D3A2.toInt(); val mint = 0xFFA6EBDD.toInt()
        return if (t < 0.6f) lerpColor(coral, sand, t / 0.6f) else lerpColor(sand, mint, (t - 0.6f) / 0.4f)
    }

    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) + (((b shr shift) and 0xFF) - ((a shr shift) and 0xFF)) * t).toInt()
        return Color.argb(255, ch(16), ch(8), ch(0))
    }

    private fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
}
