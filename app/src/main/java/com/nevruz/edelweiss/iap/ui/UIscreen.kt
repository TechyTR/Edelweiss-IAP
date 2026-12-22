package com.nevruz.edelweiss.iap.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nevruz.edelweiss.iap.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// -----------------------------------------------------------------------------
// 0. FONT AİLESİ (Plus Jakarta Sans)
// -----------------------------------------------------------------------------
val IrisFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold)
)

// -----------------------------------------------------------------------------
// 1. TEMA VE DURUM MODELLERİ
// -----------------------------------------------------------------------------

enum class IrisThemeMode(val title: String, val icon: ImageVector) {
    FROSTED_GLASS("Frosted Glass", Icons.Rounded.AutoAwesome),
    MATERIAL("Material Design", Icons.Rounded.Palette),
    STANDARD("Standard", Icons.Rounded.Contrast),
    DARK_MODE("Karanlık Mod", Icons.Rounded.DarkMode)
}

enum class IrisTab(val label: String, val icon: ImageVector) {
    HOME("Ana Menü", Icons.Rounded.Home),
    CAMERA("Test Kamerası", Icons.Rounded.PhotoCamera)
}

@Immutable
data class IrisUiColors(
    val backgroundTop: Color,
    val backgroundBottom: Color,
    val cardSurface: Color,
    val cardBorder: Color,
    val navSurface: Color,
    val navBorder: Color,
    val glowColor: Color,
    val primaryAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val toggleOnTrack: Color,
    val toggleOffTrack: Color,
    // NEW: Frosted glass specific properties
    val blurOpacity: Float,
    val glassDepth: Float,
    val navFrameDepth: Float
)

/**
 * Seçili temaya göre göz yormayan, ergonomik renk paletini döndürür.
 */
@Composable
fun rememberIrisColors(theme: IrisThemeMode): IrisUiColors {
    return when (theme) {
        IrisThemeMode.FROSTED_GLASS -> IrisUiColors(
            backgroundTop = Color(0xFF1E3A5F),
            backgroundBottom = Color(0xFF0A0D14),
            cardSurface = Color(0xFF121A26).copy(alpha = 0.65f),
            cardBorder = Color(0xFFFFFFFF).copy(alpha = 0.33f),
            // Frosted glass effect: Realistic frosted glass with proper blur simulation
            navSurface = Color(0xFF0F1724).copy(alpha = 0.82f),
            navBorder = Color(0xFFFFFFFF).copy(alpha = 0.38f),
            glowColor = Color(0xFF64B5F6).copy(alpha = 0.55f),
            primaryAccent = Color(0xFF7CC4FA),
            textPrimary = Color(0xFFF3F6FC),
            textSecondary = Color(0xFFB0C4DE),
            toggleOnTrack = Color(0xFF2E7D32).copy(alpha = 0.91f),
            toggleOffTrack = Color(0xFF5D2020).copy(alpha = 0.82f),
            // Frosted glass specific properties for enhanced visual effect
            blurOpacity = 0.45f,
            glassDepth = 0.22f,
            navFrameDepth = 0.18f
        )
        IrisThemeMode.MATERIAL -> IrisUiColors(
            backgroundTop = Color(0xFF242D4C),
            backgroundBottom = Color(0xFF11131C),
            cardSurface = Color(0xFF252836),
            cardBorder = Color(0xFF4A506B).copy(alpha = 0.55f),
            navSurface = Color(0xFF1E212E),
            navBorder = Color(0xFF3E445E).copy(alpha = 0.6f),
            glowColor = Color(0xFFB4A7F5).copy(alpha = 0.45f),
            primaryAccent = Color(0xFFB4A7F5),
            textPrimary = Color(0xFFECEEF8),
            textSecondary = Color(0xFFA0A8C3),
            toggleOnTrack = Color(0xFF388E3C),
            toggleOffTrack = Color(0xFF6B2D2D),
            blurOpacity = 0.25f,
            glassDepth = 0.15f,
            navFrameDepth = 0.1f
        )
        IrisThemeMode.STANDARD -> IrisUiColors(
            backgroundTop = Color(0xFF1A2A4A),
            backgroundBottom = Color(0xFF090909),
            cardSurface = Color(0xFF464646),
            cardBorder = Color(0xFF6B6B6B),
            navSurface = Color(0xFF464646),
            navBorder = Color(0xFF8C8C8C),
            glowColor = Color.White.copy(alpha = 0.28f),
            primaryAccent = Color(0xFF4CAF50),
            textPrimary = Color.White,
            textSecondary = Color(0xFFB8B8B8),
            toggleOnTrack = Color(0xFF1B7A1E),
            toggleOffTrack = Color(0xFF5A1818),
            blurOpacity = 0.15f,
            glassDepth = 0.08f,
            navFrameDepth = 0.05f
        )
        IrisThemeMode.DARK_MODE -> IrisUiColors(
            backgroundTop = Color(0xFF0D0D0D),
            backgroundBottom = Color(0xFF000000),
            cardSurface = Color(0xFF1A1A1A).copy(alpha = 0.85f),
            cardBorder = Color(0xFFFFFFFF).copy(alpha = 0.18f),
            navSurface = Color(0xFF000000).copy(alpha = 0.92f),
            navBorder = Color(0xFFFFFFFF).copy(alpha = 0.22f),
            glowColor = Color(0xFF00E676).copy(alpha = 0.35f),
            primaryAccent = Color(0xFF00E676),
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFFB0B0B0),
            toggleOnTrack = Color(0xFF4CAF50).copy(alpha = 0.75f),
            toggleOffTrack = Color(0xFFF44336).copy(alpha = 0.7f),
            blurOpacity = 0.35f,
            glassDepth = 0.25f,
            navFrameDepth = 0.2f
        )
        )
    }
}

// -----------------------------------------------------------------------------
// 2. ÖZEL MATERIAL ŞEKLİ (Scalloped / Tırtıklı Çiçek Formu - Referans Görsellerden)
// -----------------------------------------------------------------------------

class ScallopedShape(
    private val lobes: Int = 18,
    private val innerRadiusRatio: Float = 0.86f
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val path = Path()
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val outerRadius = minOf(centerX, centerY)
        val innerRadius = outerRadius * innerRadiusRatio
        val totalSteps = lobes * 2

        for (i in 0..totalSteps) {
            val angle = (i * 2.0 * PI / totalSteps) - (PI / 2.0)
            val radius = if (i % 2 == 0) outerRadius else innerRadius
            val x = centerX + (radius * cos(angle)).toFloat()
            val y = centerY + (radius * sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

// -----------------------------------------------------------------------------
// 3. ANA EKRAN (İnteraktif Arka Plan Işığı + Sayfa Geçişleri)
// -----------------------------------------------------------------------------

@Composable
fun IrisAppScreen(
    cameraPreviewContent: @Composable BoxScope.() -> Unit = {
        // Ön kamera bağlanana kadar gösterilecek bilgilendirici placeholder
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A4D0A)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "[Ön kamera akışı burada doğrudan açılır]\nGöz konforu için yumuşak odaklama aktif",
                color = Color.White.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(32.dp)
            )
        }
    }
) {
    var currentTheme by remember { mutableStateOf(IrisThemeMode.FROSTED_GLASS) }
    var currentTab by remember { mutableStateOf(IrisTab.HOME) }

    // Ayar anahtarları (Referans 1.png'deki 4 çubuk)
    var irisTrackingEnabled by remember { mutableStateOf(false) }
    var nightEyeComfortEnabled by remember { mutableStateOf(false) }
    var adaptiveSecurityEnabled by remember { mutableStateOf(true) }
    var hapticFeedbackEnabled by remember { mutableStateOf(true) }

    // Arka plan parmak takip (Glow) koordinatları
    var touchPosition by remember { mutableStateOf(Offset(540f, 350f)) }
    var isTouching by remember { mutableStateOf(false) }

    val smoothGlowX by animateFloatAsState(
        targetValue = touchPosition.x,
        animationSpec = spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f),
        label = "glowX"
    )
    val smoothGlowY by animateFloatAsState(
        targetValue = touchPosition.y,
        animationSpec = spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f),
        label = "glowY"
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (isTouching) 1f else 0.55f,
        animationSpec = tween(400),
        label = "glowAlpha"
    )

    val colors = rememberIrisColors(currentTheme)
    val animatedBgTop by animateColorAsState(colors.backgroundTop, tween(500), label = "bgTop")
    val animatedBgBottom by animateColorAsState(colors.backgroundBottom, tween(500), label = "bgBottom")
    val animatedGlowColor by animateColorAsState(colors.glowColor, tween(500), label = "glowColor")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(animatedBgTop, animatedBgBottom, animatedBgBottom)
                )
            )
            // Ekrana basılı tutup sürüklediğimizde ışığın parmağımızı takip etmesi
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { offset ->
                        touchPosition = offset
                        isTouching = true
                        tryAwaitRelease()
                        isTouching = false
                    }
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        touchPosition = offset
                        isTouching = true
                    },
                    onDragEnd = { isTouching = false },
                    onDragCancel = { isTouching = false },
                    onDrag = { change, _ ->
                        change.consume()
                        touchPosition = change.position
                    }
        // Dinamik Hareketli Parlama Efekti (Canvas - Ekran arka planı)
        if (currentTab == IrisTab.HOME) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = size.minDimension * (if (isTouching) 0.95f else 0.8f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animatedGlowColor.copy(alpha = animatedGlowColor.alpha * glowAlpha),
                            Color.Transparent
                        ),
                        center = Offset(smoothGlowX, smoothGlowY),
                        radius = radius
                    ),
                    radius = radius,
                    center = Offset(smoothGlowX, smoothGlowY)
                )
            }
        }

        // Ana İçerik (Ana Menü <-> Test Kamerası)
        AnimatedContent(
            targetState = currentTab,
            transitionSpec = {
                fadeIn(tween(320)) togetherWith fadeOut(tween(240))
            },
            modifier = Modifier.fillMaxSize(),
            label = "tabTransition"
        ) { tab ->
            when (tab) {
                IrisTab.HOME -> IrisHomeContent(
                    colors = colors,
                    currentTheme = currentTheme,
                    onThemeSelected = { currentTheme = it },
                    irisTrackingEnabled = irisTrackingEnabled,
                    onIrisTrackingChange = { irisTrackingEnabled = it },
                    nightEyeComfortEnabled = nightEyeComfortEnabled,
                    onNightEyeComfortChange = { nightEyeComfortEnabled = it },
                    adaptiveSecurityEnabled = adaptiveSecurityEnabled,
                    onAdaptiveSecurityChange = { adaptiveSecurityEnabled = it },
                    hapticFeedbackEnabled = hapticFeedbackEnabled,
                    onHapticFeedbackChange = { hapticFeedbackEnabled = it }
                )
                IrisTab.CAMERA -> IrisCameraContent(
                    colors = colors,
                    statusText = if (irisTrackingEnabled)
                        "Durum Raporu: İris algılama aktif • Kalite: Yüksek"
                    else
                        "Durum Raporu: Beklemede (İris takibi kapalı)",
                    cameraPreviewContent = cameraPreviewContent
                )
            }
        }

        // Alt Yüzen Navigasyon Çubuğu (Tema Duyarlı + Hareketli Parlama Efekti İçinde)
        IrisFloatingBottomBar(
            currentTab = currentTab,
            currentTheme = currentTheme,
            onTabSelected = { currentTab = it },
            colors = colors,
            glowCenterX = smoothGlowX,
            glowAlpha = glowAlpha,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = if (currentTheme == IrisThemeMode.MATERIAL) 0.dp else 24.dp, vertical = if (currentTheme == IrisThemeMode.MATERIAL) 0.dp else 20.dp)
        )
    }
}

// -----------------------------------------------------------------------------
// 4. ANA MENÜ İÇERİĞİ (Referans 1.png)
// -----------------------------------------------------------------------------
        // Başlık Alanı (Sabit ama temaya göre renk değiştiren arka plan)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            colors.primaryAccent.copy(alpha = 0.28f),
                            colors.backgroundTop.copy(alpha = 0.45f),
                            Color.Transparent
                        )
                    )
                )
                .padding(vertical = 22.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Iris - 1.0",
                    fontFamily = IrisFontFamily,
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Light,
                    color = colors.textPrimary,
                    letterSpacing = 2.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Developed by Nevruz / Weiss2X",
                    fontFamily = IrisFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Normal,
                    color = colors.textSecondary,
                    letterSpacing = 0.5.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        // 1. Kart: Tema Seçici Çubuk (Frosted Glass, Material Design, Standard)
        IrisThemeSelectorCard(
            currentTheme = currentTheme,
            onThemeSelected = onThemeSelected,
            colors = colors
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 2. Kart: İris Takibi (Camgöbeği / Cyan ikon)
        IrisToggleCard(
            title = "Gerçek Zamanlı İris Takibi",
            subtitle = "Ön kamera ile mikro göz hareketlerini analiz eder",
            icon = Icons.Rounded.Visibility,
            iconTint = Color(0xFF00E5FF),
            checked = irisTrackingEnabled,
            onCheckedChange = onIrisTrackingChange,
            colors = colors,
            isExpandedHeight = true
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 3. Kart: Gece Göz Konforu (Kehribar / Altın ikon)
        IrisToggleCard(
            title = "Göz Konforu Filtresi",
            subtitle = "Düşük ışıkta kontrastı yumuşatır",
            icon = Icons.Rounded.NightlightRound,
            iconTint = Color(0xFFFFB74D),
            checked = nightEyeComfortEnabled,
            onCheckedChange = onNightEyeComfortChange,
            colors = colors
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 4. Kart: Uyarlanabilir Kimlik Güvenliği (Zümrüt Yeşili ikon)
        IrisToggleCard(
            title = "Uyarlanabilir Güvenlik",
            subtitle = "Kimlik belleği doğrulamasını aktif tutar",
            icon = Icons.Rounded.Security,
            iconTint = Color(0xFF4CAF50),
            checked = adaptiveSecurityEnabled,
            onCheckedChange = onAdaptiveSecurityChange,
            colors = colors
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 5. Kart: Dokunsal Geri Bildirim (Mor / Violet ikon)
        IrisToggleCard(
            title = "Dokunsal Geri Bildirim",
            subtitle = "Geçişlerde hafif titreşim verir",
            icon = Icons.Rounded.Vibration,
            iconTint = Color(0xFFCE93D8),
            checked = hapticFeedbackEnabled,
            onCheckedChange = onHapticFeedbackChange,
            colors = colors
        )
    }
}

/**
 * 3 farklı temayı (Frosted Glass, Material Design, Standard) animasyonlu seçtiren kart.
 */
@Composable
private fun IrisThemeSelectorCard(
    currentTheme: IrisThemeMode,
    onThemeSelected: (IrisThemeMode) -> Unit,
    colors: IrisUiColors
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = colors.cardSurface,
        border = BorderStroke(1.dp, colors.cardBorder)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Style,
                    contentDescription = null,
                    tint = colors.primaryAccent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Arayüz Teması",
                    fontFamily = IrisFontFamily,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IrisThemeMode.entries.forEach { mode ->
                    val isSelected = mode == currentTheme
                    val bgColor by animateColorAsState(
                        if (isSelected) colors.primaryAccent.copy(alpha = 0.25f)
                        else Color.Black.copy(alpha = 0.2f),
                        tween(300),
                        label = "themeChipBg"
                    )
                    val borderColor by animateColorAsState(
                        if (isSelected) colors.primaryAccent else Color.Transparent,
                        tween(300),
                        label = "themeChipBorder"
                    )

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onThemeSelected(mode) },
                        shape = RoundedCornerShape(16.dp),
                        color = bgColor,
                        border = BorderStroke(1.dp, borderColor)
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = mode.icon,
                                contentDescription = mode.title,
                                tint = if (isSelected) colors.primaryAccent else colors.textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = mode.title.substringBefore(" "),
                                fontFamily = IrisFontFamily,
                                color = if (isSelected) colors.textPrimary else colors.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Yumuşak yay animasyonlu özel Switch içeren kart bileşeni.
 */
@Composable
private fun IrisToggleCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    colors: IrisUiColors,
    isExpandedHeight: Boolean = false
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.toggleOnTrack else colors.toggleOffTrack,
        animationSpec = tween(300),
        label = "trackColor"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 24.dp else 4.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.7f),
        label = "thumbOffset"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) },
        shape = RoundedCornerShape(24.dp),
        color = colors.cardSurface,
        border = BorderStroke(1.dp, colors.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = if (isExpandedHeight) 24.dp else 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(iconTint.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = title,
                        fontFamily = IrisFontFamily,
                        color = colors.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = subtitle,
                        fontFamily = IrisFontFamily,
                        color = colors.textSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Özel Ergonomik Anahtar (Referans 1.png stilinde büyük dairesel başlık)
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(34.dp)
                    .clip(CircleShape)
                    .background(trackColor),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = thumbOffset)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 5. TEST KAMERASI EKRANI (Referans 2.png)
// -----------------------------------------------------------------------------

@Composable
private fun IrisCameraContent(
    colors: IrisUiColors,
    statusText: String,
    cameraPreviewContent: @Composable BoxScope.() -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Tam ekran ön kamera görüntüsü
        cameraPreviewContent()

        // Üst Durum Raporu Kartı
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .align(Alignment.TopCenter),
            shape = RoundedCornerShape(24.dp),
            color = colors.cardSurface.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, colors.cardBorder)
        ) {
            Text(
                text = statusText,
                color = colors.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp)
            )
        }
    }
}

// -----------------------------------------------------------------------------
// 6. ALT YÜZEN NAVİGASYON ÇUBUĞU (Kapsül + Scalloped / Tırtıklı Şekil)
// -----------------------------------------------------------------------------
// 6. ALT YÜZEN NAVİGASYON ÇUBUĞU (Kapsül + Scalloped / Tırtıklı Şekil + Klasik M3)
// -----------------------------------------------------------------------------

@Composable
private fun IrisFloatingBottomBar(
    currentTab: IrisTab,
    currentTheme: IrisThemeMode,
    onTabSelected: (IrisTab) -> Unit,
    colors: IrisUiColors,
    glowCenterX: Float,
    glowAlpha: Float,
    modifier: Modifier = Modifier
) {
    // Material Design seçiliyse klasik M3 NavigationBar görünümü
    if (currentTheme == IrisThemeMode.MATERIAL) {
        NavigationBar(
            modifier = modifier.fillMaxWidth(),
            containerColor = colors.navSurface,
            tonalElevation = 8.dp
        ) {
            IrisTab.entries.forEach { tab ->
                val selected = currentTab == tab
                NavigationBarItem(
                    selected = selected,
                    onClick = { onTabSelected(tab) },
                    icon = {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label
                        )
                    },
                    label = {
                        Text(
                            text = tab.label,
                            fontFamily = IrisFontFamily,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = colors.primaryAccent,
                        selectedTextColor = colors.textPrimary,
                        indicatorColor = colors.primaryAccent.copy(alpha = 0.22f),
                        unselectedIconColor = colors.textSecondary,
                        unselectedTextColor = colors.textSecondary
                    )
                )
            }
        }
        return
    }

    // Frosted Glass & Standard & Dark Mode için Fotoğraf Çubuğu Tasarımı
    // Tüm temalar için tutarlı, fotoğraf çerçevesi stili
    val frameCornerSize = 16.dp
    val frameThickness = if (currentTheme == IrisThemeMode.FROSTED_GLASS) 2.dp else 
                          if (currentTheme == IrisThemeMode.STANDARD) 3.dp else 1.dp

    // Fotoğraf çerçevesi gölgesi efekti
    val frameShadow = if (currentTheme == IrisThemeMode.FROSTED_GLASS) {
        ElevationShader(
            elevation = 4.dp,
            ambientColor = Color(0x00000000),
            directionalColor = Color(0x22000000)
        )
    } else {
        Shadow(
            shape = RoundedCornerShape(frameCornerSize),
            color = Color(0x15000000),
            offset = Offset(0, 2),
            blur = 4.dp
        )
    }

    // Çerçeve rengi: Tema rengine göre ayarlanmış metal/cam rengi
    val frameColor = when (currentTheme) {
        IrisThemeMode.FROSTED_GLASS -> Color(0xFFFFFFFF).copy(alpha = colors.navFrameDepth)
        IrisThemeMode.STANDARD -> Color(0xFF464646).copy(alpha = 0.6f)
        IrisThemeMode.DARK_MODE -> Color(0xFF000000).copy(alpha = 0.9f)
        else -> Color(0xFF1E212E)
    }

    val homeWeight by animateFloatAsState(
        targetValue = if (currentTab == IrisTab.HOME) 1f else 0.001f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.78f),
        label = "homeWeight"
    )
    val cameraWeight by animateFloatAsState(
        targetValue = if (currentTab == IrisTab.CAMERA) 1f else 0.001f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.78f),
        label = "cameraWeight"
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (currentTab == IrisTab.HOME) {
            ActivePillButton(
                tab = IrisTab.HOME,
                colors = colors,
                glowCenterX = glowCenterX,
                glowAlpha = glowAlpha,
                onClick = { onTabSelected(IrisTab.HOME) },
                modifier = Modifier.weight(homeWeight.coerceAtLeast(0.01f))
            )
            // Kamera butonu: Fotoğraf çerçevesi stili ile scalloped buton
            Box(
                modifier = Modifier
                    .size(56.dp, 56.dp)
                    .background(
                        frameShadow,
                        shape = RoundedCornerShape(frameCornerSize)
                    )
                    .clip(RoundedCornerShape(frameCornerSize))
                    .onClick { onTabSelected(IrisTab.CAMERA) }
                    .pointerEnter {
                        // Mini efekt: çerçeve büyümüş gibi görünür
                    }
                    .pointerExit {
                        // Reset efekt
                    }
            ) {
                Icon(
                    imageVector = IrisTab.CAMERA.icon,
                    contentDescription = "Test Kamerası",
                    tint = when (currentTheme) {
                        IrisThemeMode.FROSTED_GLASS -> colors.primaryAccent
                        IrisThemeMode.STANDARD -> Color.White
                        IrisThemeMode.DARK_MODE -> Color(0xFFFFFFFF)
                        else -> colors.textPrimary
                    },
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        } else {
            // Sol: Ana menü butonu - fotoğraf çerçevesi stili
            Box(
                modifier = Modifier
                    .size(56.dp, 56.dp)
                    .background(
                        frameShadow,
                        shape = RoundedCornerShape(frameCornerSize)
                    )
                    .clip(RoundedCornerShape(frameCornerSize))
                    .onClick { onTabSelected(IrisTab.HOME) }
            ) {
                Icon(
                    imageVector = IrisTab.HOME.icon,
                    contentDescription = "Ana Menü",
                    tint = when (currentTheme) {
                        IrisThemeMode.FROSTED_GLASS -> colors.primaryAccent
                        IrisThemeMode.STANDARD -> Color.White
                        IrisThemeMode.DARK_MODE -> Color(0xFFFFFFFF)
                        else -> colors.textPrimary
                    },
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            // Kamera butonu: Fotoğraf çerçevesi stili ile scalloped buton
            Box(
                modifier = Modifier
                    .size(56.dp, 56.dp)
                    .background(
                        frameShadow,
                        shape = RoundedCornerShape(frameCornerSize)
                    )
                    .clip(RoundedCornerShape(frameCornerSize))
                    .onClick { onTabSelected(IrisTab.CAMERA) }
            ) {
                ScallopedIconButton(
                    icon = IrisTab.CAMERA.icon,
                    colors = colors,
                    glowCenterX = glowCenterX,
                    glowAlpha = glowAlpha,
                    onClick = { onTabSelected(IrisTab.CAMERA) }
                )
            }
        }
    }

    // Alt çerçeve decalarasyonu: Realistic fotoğraf çerçevesi efekti
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(80.dp)
            .background(
                // Çerçeve dış görünümü
                ShapeDecoration(
                    shape = RoundedCornerShape(20.dp),
                    color = frameColor
                ),
                // Çerçeve iç görünümü (cam yüzeyi simülasyonu)
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFFFFFFF).copy(alpha = colors.blurOpacity),
                        Color(0xFFFFFFFF).copy(alpha = colors.blurOpacity * 0.6f),
                        Color.Transparent
                    ),
                    start = Offset(0, -frameThickness),
                    end = Offset(0, frameThickness)
                )
            )
            .shadow(frameShadow)
    )
}
                onClick = { onTabSelected(IrisTab.CAMERA) },
                modifier = Modifier.weight(cameraWeight.coerceAtLeast(0.01f))
            )
        }
    }
}

@Composable
private fun ActivePillButton(
    tab: IrisTab,
    colors: IrisUiColors,
    glowCenterX: Float,
    glowAlpha: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(64.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = colors.navSurface,
        border = BorderStroke(1.5.dp, colors.navBorder)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Navigasyon çubuğunun içinde parmağı takip eden parlama
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.glowColor.copy(alpha = (colors.glowColor.alpha * glowAlpha).coerceIn(0f, 0.7f)),
                            Color.Transparent
                        ),
                        center = Offset((glowCenterX % size.width).coerceIn(0f, size.width), size.height / 2f),
                        radius = size.width * 0.75f
                    ),
                    radius = size.width * 0.75f,
                    center = Offset((glowCenterX % size.width).coerceIn(0f, size.width), size.height / 2f)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (tab == IrisTab.HOME) {
                    Icon(tab.icon, contentDescription = tab.label, tint = colors.textPrimary, modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(tab.label, fontFamily = IrisFontFamily, color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                } else {
                    Text(tab.label, fontFamily = IrisFontFamily, color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Spacer(modifier = Modifier.width(12.dp))
                    Icon(tab.icon, contentDescription = tab.label, tint = colors.textPrimary, modifier = Modifier.size(28.dp))
                }
            }
        }
    }
}

@Composable
private fun ScallopedIconButton(
    icon: ImageVector,
    colors: IrisUiColors,
    glowCenterX: Float,
    glowAlpha: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scallopedShape = remember { ScallopedShape(lobes = 18, innerRadiusRatio = 0.87f) }
    Surface(
        modifier = modifier
            .size(66.dp)
            .clip(scallopedShape)
            .clickable(onClick = onClick),
        shape = scallopedShape,
        color = colors.navSurface,
        border = BorderStroke(1.5.dp, colors.navBorder)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.glowColor.copy(alpha = (colors.glowColor.alpha * glowAlpha).coerceIn(0f, 0.7f)),
                            Color.Transparent
                        ),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = size.maxDimension * 0.9f
                    ),
                    radius = size.maxDimension * 0.9f,
                    center = Offset(size.width / 2f, size.height / 2f)
                )
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.textPrimary,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}
