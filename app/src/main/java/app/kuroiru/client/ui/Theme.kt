package app.kuroiru.client.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Kuroiru's own near-black, pale-cyan link colour and countdown green. */
val Ink = Color(0xFF151515)
val Panel = Color(0xFF202020)
val PanelHigh = Color(0xFF2B2B2B)
val Paper = Color(0xFFF4F4F4)
val Muted = Color(0xFFA3A3A3)
val Mist = Color(0xFFBBDBDF)
val Leaf = Color(0xFFA1D797)
val Rose = Color(0xFFFF8F86)

val Sun = Color(0xFFFFD91A)
val Shade = Color(0xD9151515)
val Ready = Color(0xFF187A18)
val SeenBar = Color(0xFF5F7BA3)
val AiredBar = Color(0xFFB9B455)

private val Colors = darkColorScheme(
    primary = Mist, onPrimary = Color(0xFF10282B), primaryContainer = Color(0xFF28393C), onPrimaryContainer = Mist,
    secondary = Leaf, onSecondary = Color(0xFF12260E), secondaryContainer = Color(0xFF2A3A3C), onSecondaryContainer = Paper,
    tertiary = Leaf, background = Ink, onBackground = Paper, surface = Ink, onSurface = Paper,
    surfaceVariant = Panel, onSurfaceVariant = Muted, surfaceContainer = Color(0xFF1B1B1B), surfaceContainerLow = Panel,
    surfaceContainerHigh = Panel, surfaceContainerHighest = PanelHigh, outline = Color(0xFF4A4A4A), outlineVariant = Color(0xFF333333), error = Rose,
)

private val Type = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    // Tabular figures keep countdowns from jittering.
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
)

@Composable
fun KuroiruTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = Colors,
    typography = Type,
    shapes = Shapes(small = RoundedCornerShape(4.dp), medium = RoundedCornerShape(6.dp), large = RoundedCornerShape(10.dp)),
    content = content,
)
