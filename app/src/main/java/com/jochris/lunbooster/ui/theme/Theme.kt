package com.jochris.lunbooster.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.jochris.lunbooster.data.model.DarkModeOption
import com.jochris.lunbooster.data.model.ThemePalette

val LunChamferSmallShape = RoundedCornerShape(10.dp)
val LunChamferMediumShape = RoundedCornerShape(14.dp)
val LunChamferLargeShape = RoundedCornerShape(18.dp)

val LunBoosterShapes = Shapes(
    extraSmall = LunChamferSmallShape,
    small = RoundedCornerShape(10.dp),
    medium = LunChamferMediumShape,
    large = LunChamferLargeShape,
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun LunBoosterTheme(
    palette: ThemePalette = ThemePalette.LAVENDER_MINT,
    darkModeOption: DarkModeOption = DarkModeOption.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (darkModeOption) {
        DarkModeOption.SYSTEM -> isSystemInDarkTheme()
        DarkModeOption.LIGHT -> false
        DarkModeOption.DARK -> true
    }

    val colorScheme = remember(palette, isDark) {
        colorSchemeFor(palette, isDark)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LunBoosterTypography,
        shapes = LunBoosterShapes,
        content = content
    )
}

