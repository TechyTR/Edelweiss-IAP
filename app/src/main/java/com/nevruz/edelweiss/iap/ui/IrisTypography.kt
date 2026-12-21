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

private fun androidx.compose.ui.text.TextStyle.withIrisFont() =
    copy(fontFamily = IrisFontFamily)

private val BaseIrisTypography = Typography()

// Material 3 Typography does not expose a defaultFontFamily constructor argument.
// Apply the bundled family to every semantic text style instead.
val IrisTypography = Typography(
    displayLarge = BaseIrisTypography.displayLarge.withIrisFont(),
    displayMedium = BaseIrisTypography.displayMedium.withIrisFont(),
    displaySmall = BaseIrisTypography.displaySmall.withIrisFont(),
    headlineLarge = BaseIrisTypography.headlineLarge.withIrisFont(),
    headlineMedium = BaseIrisTypography.headlineMedium.withIrisFont(),
    headlineSmall = BaseIrisTypography.headlineSmall.withIrisFont(),
    titleLarge = BaseIrisTypography.titleLarge.withIrisFont(),
    titleMedium = BaseIrisTypography.titleMedium.withIrisFont(),
    titleSmall = BaseIrisTypography.titleSmall.withIrisFont(),
    bodyLarge = BaseIrisTypography.bodyLarge.withIrisFont(),
    bodyMedium = BaseIrisTypography.bodyMedium.withIrisFont(),
    bodySmall = BaseIrisTypography.bodySmall.withIrisFont(),
    labelLarge = BaseIrisTypography.labelLarge.withIrisFont(),
    labelMedium = BaseIrisTypography.labelMedium.withIrisFont(),
    labelSmall = BaseIrisTypography.labelSmall.withIrisFont()
)
