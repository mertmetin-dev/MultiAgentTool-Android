package com.multiagenttool.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.multiagenttool.android.state.StatusLook

private val LightColors = lightColorScheme(
    primary = Color(0xFF4F46E5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = Color(0xFF0D9488),
    background = Color(0xFFF8FAFC),
    surface = Color.White,
    surfaceVariant = Color(0xFFF1F5F9),
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF818CF8),
    onPrimary = Color(0xFF1E1B4B),
    primaryContainer = Color(0xFF312E81),
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFF2DD4BF),
    background = Color(0xFF0F172A),
    surface = Color(0xFF1E293B),
    surfaceVariant = Color(0xFF273449),
    onBackground = Color(0xFFF8FAFC),
    onSurface = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155)
)

object BoardPalette {
    fun listColor(name: String?): Color? = when (name) {
        "blue" -> Color(0xFF3B82F6)
        "teal" -> Color(0xFF14B8A6)
        "green" -> Color(0xFF22C55E)
        "amber" -> Color(0xFFF59E0B)
        "rose" -> Color(0xFFF43F5E)
        "purple" -> Color(0xFFA855F7)
        else -> null
    }

    fun statusColor(look: StatusLook): Color = when (look) {
        StatusLook.RUNNING -> Color(0xFF2563EB)
        StatusLook.WAITING -> Color(0xFFD97706)
        StatusLook.FINISHED -> Color(0xFF16A34A)
        StatusLook.FAILED -> Color(0xFFDC2626)
        StatusLook.STOPPED -> Color(0xFF64748B)
        StatusLook.QUEUED -> Color(0xFF7C3AED)
    }

    fun parseHexColor(hex: String?, fallback: Color = Color(0xFF6366F1)): Color {
        val cleaned = hex?.trim()?.removePrefix("#") ?: return fallback
        return try {
            when (cleaned.length) {
                6 -> Color(("FF$cleaned").toLong(16))
                8 -> Color(cleaned.toLong(16))
                else -> fallback
            }
        } catch (_: Exception) {
            fallback
        }
    }
}

@Composable
fun MultiAgentToolTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
