package de.kango99w.orbitadmin

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** App-only appearance; never changes Android system colors or third-party pages. */
enum class OrbitAppearanceMode(val title: String, val description: String) {
    SYSTEM("跟随系统", "随设备明暗变化，支持系统动态配色"),
    DAY("日光 · 薄荷", "柔和薄荷色与清晰的邮件视图"),
    NIGHT("深海", "深蓝底色与清晰的文字对比"),
    SOFT("柔和护眼", "低饱和暖色阅读配色（不替代系统护眼功能）");

    companion object {
        fun parse(value: String?): OrbitAppearanceMode =
            entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

private val daylight = lightColorScheme(
    primary=Color(0xFF28685C), onPrimary=Color.White,
    primaryContainer=Color(0xFFD5F3E8), onPrimaryContainer=Color(0xFF174C41),
    secondary=Color(0xFF65578A), onSecondary=Color.White,
    secondaryContainer=Color(0xFFECE3FA), onSecondaryContainer=Color(0xFF443368),
    tertiary=Color(0xFF8D4F60), onTertiary=Color.White,
    tertiaryContainer=Color(0xFFFFE3E9), onTertiaryContainer=Color(0xFF693745),
    background=Color(0xFFF5F8F6), onBackground=Color(0xFF24352F), surface=Color(0xFFFFFFFF),
    surfaceVariant=Color(0xFFE8EFEA), onSurface=Color(0xFF24352F),
    onSurfaceVariant=Color(0xFF4E655C),
    outline=Color(0xFF74897E), error=Color(0xFFB3261E)
)
private val midnight = darkColorScheme(
    primary=Color(0xFFA8C8FA), onPrimary=Color(0xFF123458),
    primaryContainer=Color(0xFF24476C), onPrimaryContainer=Color(0xFFD2E5FF),
    secondary=Color(0xFFB2C7DC), onSecondary=Color(0xFF20364A),
    tertiary=Color(0xFFF3B6D3), onTertiary=Color(0xFF51283F),
    secondaryContainer=Color(0xFF344B60), onSecondaryContainer=Color(0xFFDAE9FA),
    tertiaryContainer=Color(0xFF563B52), onTertiaryContainer=Color(0xFFFFD9EE),
    background=Color(0xFF101923), onBackground=Color(0xFFE7EEF6), surface=Color(0xFF18232F),
    surfaceVariant=Color(0xFF243342), onSurface=Color(0xFFE7EEF6),
    onSurfaceVariant=Color(0xFFC4D0DD),
    outline=Color(0xFF8898AA), error=Color(0xFFFFB4A9)
)
private val soft = lightColorScheme(
    primary=Color(0xFF77613F), onPrimary=Color(0xFFFFFEFA),
    primaryContainer=Color(0xFFEDE1C9), onPrimaryContainer=Color(0xFF44361F),
    secondary=Color(0xFF6A7160), onSecondary=Color(0xFFFFFEFA),
    tertiary=Color(0xFF8E544C), onTertiary=Color(0xFFFFFEFA),
    secondaryContainer=Color(0xFFE1E6D4), onSecondaryContainer=Color(0xFF3B4934),
    tertiaryContainer=Color(0xFFF7DDD9), onTertiaryContainer=Color(0xFF6C4540),
    background=Color(0xFFF8F5EC), onBackground=Color(0xFF302E29), surface=Color(0xFFFFFBF2),
    surfaceVariant=Color(0xFFF0EADB), onSurface=Color(0xFF302E29),
    onSurfaceVariant=Color(0xFF59574F),
    outline=Color(0xFF928C7D), error=Color(0xFFAD433D)
)

@Composable
fun OrbitMailTheme(mode: OrbitAppearanceMode, content: @Composable () -> Unit) {
    val context=LocalContext.current
    val systemDark=isSystemInDarkTheme()
    val colorScheme=when (mode) {
        OrbitAppearanceMode.SYSTEM -> if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if(systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else if(systemDark) midnight else daylight
        OrbitAppearanceMode.DAY -> daylight
        OrbitAppearanceMode.NIGHT -> midnight
        OrbitAppearanceMode.SOFT -> soft
    }
    MaterialTheme(
        colorScheme=colorScheme,
        shapes=Shapes(
            small=RoundedCornerShape(12.dp),
            medium=RoundedCornerShape(18.dp),
            large=RoundedCornerShape(24.dp)
        ),
        content=content
    )
}
