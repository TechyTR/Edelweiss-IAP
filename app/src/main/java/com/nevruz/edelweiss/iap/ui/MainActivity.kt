package com.nevruz.edelweiss.iap.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import com.nevruz.edelweiss.iap.ui.screens.IapPrototypeScreen

private data class Palette(val primary: Color, val background: Color, val surface: Color)
private fun palette(name: String) = when (name) {
    "Material" -> Palette(Color(0xFFB8C7FF), Color(0xFF101114), Color(0xFF1B1C20))
    "Emerald" -> Palette(Color(0xFF63E6A4), Color(0xFF07110D), Color(0xFF101A15))
    else -> Palette(Color(0xFFB8C7FF), Color.Black, Color(0xFF0B0B0D))
}
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("iris_privacy_settings", MODE_PRIVATE)
        setContent {
            var theme by remember { mutableStateOf(prefs.getString("theme", "AMOLED") ?: "AMOLED") }
            val p = palette(theme)
            MaterialTheme(colorScheme = darkColorScheme(primary=p.primary, background=p.background, surface=p.surface)) {
                IapPrototypeScreen(theme, onThemeChange = {
                    theme = it
                    prefs.edit().putString("theme", it).apply()
                })
            }
        }
    }
}