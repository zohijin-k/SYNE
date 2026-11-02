package ai.syne.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** 다크 · 미니멀 · 포인트 컬러 1개(앰버) */
object Syne {
    val Bg = Color(0xFF0C0D10)
    val Surface = Color(0xFF15171C)
    val SurfaceHi = Color(0xFF1D2027)
    val Line = Color(0xFF2A2E36)
    val Fg = Color(0xFFEEEEF0)
    val Dim = Color(0xFF8C919A)
    val Faint = Color(0xFF4A4F58)
    val Accent = Color(0xFFF2B36D)

    val Display = TextStyle(fontSize = 64.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp, color = Fg)
    val Title = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.5).sp, color = Fg)
    val Heading = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Medium, color = Fg)
    val Body = TextStyle(fontSize = 20.sp, color = Fg)
    val Label = TextStyle(fontSize = 16.sp, letterSpacing = 0.5.sp, color = Dim)
    val Numeral = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum", color = Fg)
    val Wordmark = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Medium, letterSpacing = 8.sp, color = Fg, fontFamily = FontFamily.SansSerif)
}

@Composable
fun SyneTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Syne.Accent, onPrimary = Syne.Bg, background = Syne.Bg, surface = Syne.Surface,
            onBackground = Syne.Fg, onSurface = Syne.Fg,
        ),
        content = content,
    )
}
