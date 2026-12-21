package studio.mubilabs.glass.live

import androidx.compose.ui.graphics.Color

/** Active control ink. Glass transmission and the moving spectrum are independent. */
fun glassAccent(dark: Boolean): Color = if (dark) Color(0xFF70B3FF) else Color(0xFF155BD9)
