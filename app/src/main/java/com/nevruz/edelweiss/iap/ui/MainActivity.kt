package com.nevruz.edelweiss.iap.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import com.nevruz.edelweiss.iap.ui.screens.IapPrototypeScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF63E6A4),
                    background = Color(0xFF07110D),
                    surface = Color(0xFF101A15)
                )
            ) {
                IapPrototypeScreen()
            }
        }
    }
}
