package com.nevruz.edelweiss.iap.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.nevruz.edelweiss.iap.R

val IrisFontFamily = FontFamily(
    Font(R.font.plusjakartasans_regular, FontWeight.Normal),
    Font(R.font.plusjakartasans_medium, FontWeight.Medium),
    Font(R.font.plusjakartasans_bold, FontWeight.Bold),
    Font(R.font.plusjakartasans_bolditalic, FontWeight.Bold, FontStyle.Italic)
)

val IrisTypography = Typography(defaultFontFamily = IrisFontFamily)
