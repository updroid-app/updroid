package app.updroid

import android.content.Context
import android.content.res.Resources
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * The colors of the screens and the progress card: the phone's own wallpaper
 * colors (Material You) where it has them, UpDroid's green where it doesn't.
 */
internal class Palette private constructor(
    dark: Boolean,
    /** For Material's own components. */
    val scheme: ColorScheme,
    /** The buttons' fill: too dark for text or thin lines on a dark background. */
    val button: Color,
    val onButton: Color,
    /** The progress card's outline and the frame around the screen. */
    val line: Color,
) {
    val bg = scheme.surfaceContainer
    val surface = scheme.surfaceBright
    val fg = scheme.onSurface
    val muted = scheme.onSurfaceVariant
    val iconBg = scheme.primaryContainer
    val iconFg = scheme.onPrimaryContainer

    // "Done" and "Needs you" keep their meaning whatever the wallpaper.
    val good = Color(if (dark) 0xFF6DD58C else 0xFF146C2E)
    val warn = Color(if (dark) 0xFFFFB4AB else 0xFFB3261E)

    companion object {
        fun of(c: Context, dark: Boolean): Palette =
            if (hasWallpaperColors(c) && !Phone.hidesWallpaperColors()) wallpaper(c, dark) else green(dark)

        /**
         * Every phone has values for these system colors, but without wallpaper colors
         * they're Android's built-in blue-gray. Wallpaper colors are laid over the
         * built-in ones, which [Resources.getSystem] still returns: a difference means
         * the phone has them.
         */
        private fun hasWallpaperColors(c: Context): Boolean {
            val id = android.R.color.system_accent1_500
            return c.getColor(id) != Resources.getSystem().getColor(id, null)
        }

        private fun wallpaper(c: Context, dark: Boolean): Palette {
            val s = if (dark) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c)
            // Material's dark theme makes buttons pastel; a mid tone with white text
            // looks like the green button. The 500 tone alone measured 4.47:1 under white
            // on a Pixel, just short of 4.5, so it leans a little toward the darker 600.
            return if (dark) {
                val button = lerp(Color(c.getColor(android.R.color.system_accent1_500)),
                    Color(c.getColor(android.R.color.system_accent1_600)), 0.25f)
                Palette(true, s, button, Color.White, s.primary)
            } else {
                Palette(false, s, s.primary, s.onPrimary, s.primary)
            }
        }

        private fun green(dark: Boolean): Palette {
            val button = Color(0xFF1A7F37)
            return if (dark) {
                val line = Color(0xFF7CCB92)
                Palette(true, darkColorScheme(
                    primary = line, onPrimary = Color(0xFF0B4A1E),
                    primaryContainer = Color(0xFF0F5223), onPrimaryContainer = Color(0xFFB8F1C6),
                    background = Color(0xFF121412), onBackground = Color(0xFFE3E3E6),
                    surface = Color(0xFF121412), onSurface = Color(0xFFE3E3E6),
                    onSurfaceVariant = Color(0xFFA9ACB4),
                    surfaceContainer = Color(0xFF121412), surfaceBright = Color(0xFF1E1F23),
                ), button, Color.White, line)
            } else {
                Palette(false, lightColorScheme(
                    primary = button, onPrimary = Color.White,
                    primaryContainer = Color(0xFFD0ECD6), onPrimaryContainer = Color(0xFF0B4A1E),
                    background = Color(0xFFF7F9F6), onBackground = Color(0xFF1B1B1F),
                    surface = Color(0xFFF7F9F6), onSurface = Color(0xFF1B1B1F),
                    onSurfaceVariant = Color(0xFF5F6368),
                    surfaceContainer = Color(0xFFF7F9F6), surfaceBright = Color.White,
                ), button, Color.White, button)
            }
        }
    }
}
