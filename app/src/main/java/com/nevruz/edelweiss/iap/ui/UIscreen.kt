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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import com.nevruz.edelweiss.iap.ui.liquidglass.GlassBarItem
import com.nevruz.edelweiss.iap.ui.liquidglass.GlassShell
// Liquid Glass is enabled only on Android 16 (API 36) and newer.
import com.nevruz.edelweiss.iap.ui.liquidglass.isGlassBlurSupported

// -----------------------------------------------------------------------------
// 1. TEMA VE DURUM MODELLERİ
// -----------------------------------------------------------------------------

enum class IrisThemeMode(val title: String, val icon: ImageVector) {
    FROSTED_GLASS("Frosted Glass", Icons.Rounded.AutoAwesome),
    MATERIAL("Material Design", Icons.Rounded.Palette),
    STANDARD("Standard", Icons.Rounded.Contrast)
}

enum class IrisTab(val label: String, val icon: ImageVector) {
    HOME("Ana Menü", Icons.Rounded.Home),
    CAMERA("Test", Icons.Rounded.PhotoCamera),
    IRIS_ID("Iris ID", Icons.Rounded.Visibility),
    ABOUT("Hakkında", Icons.Rounded.Info)
}

@Immutable
data class IrisUiColors(
    val backgroundTop: Color,
    val backgroundBottom: Color,
    val cardSurface: Color,
    val cardBorder: Color,
    val glowColor: Color,
    val primaryAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val toggleOnTrack: Color,
    val toggleOffTrack: Color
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
            cardSurface = Color.White.copy(alpha = 0.08f),
            cardBorder = Color.White.copy(alpha = 0.18f),
            glowColor = Color(0xFF64B5F6).copy(alpha = 0.42f),
            primaryAccent = Color(0xFF7CC4FA),
            textPrimary = Color(0xFFF3F6FC),
            textSecondary = Color(0xFFB0C4DE),
            toggleOnTrack = Color(0xFF2E7D32).copy(alpha = 0.85f),
            toggleOffTrack = Color(0xFF5D2020).copy(alpha = 0.75f)
        )
        IrisThemeMode.MATERIAL -> IrisUiColors(
            backgroundTop = Color(0xFF242D4C),
            backgroundBottom = Color(0xFF11131C),
            cardSurface = Color(0xFF252836),
            cardBorder = Color(0xFF4A506B).copy(alpha = 0.5f),
            glowColor = Color(0xFFB4A7F5).copy(alpha = 0.38f),
            primaryAccent = Color(0xFFB4A7F5),
            textPrimary = Color(0xFFECEEF8),
            textSecondary = Color(0xFFA0A8C3),
            toggleOnTrack = Color(0xFF388E3C),
            toggleOffTrack = Color(0xFF6B2D2D)
        )
        IrisThemeMode.STANDARD -> IrisUiColors(
            backgroundTop = Color(0xFF141414),
            backgroundBottom = Color(0xFF090909),
            cardSurface = Color(0xFF2A2A2A),
            cardBorder = Color(0xFF444444),
            glowColor = Color.White.copy(alpha = 0.18f),
            primaryAccent = Color(0xFF4CAF50),
            textPrimary = Color.White,
            textSecondary = Color(0xFFB0B0B0),
            toggleOnTrack = Color(0xFF1B7A1E),
            toggleOffTrack = Color(0xFF5A1818)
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
    initialTheme: IrisThemeMode = IrisThemeMode.FROSTED_GLASS,
    onThemeSelected: (IrisThemeMode) -> Unit = {},
    onOpenCamera: () -> Unit = {},
    onOpenIrisId: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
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
    var currentTheme by remember { mutableStateOf(initialTheme) }
    var currentTab by remember { mutableStateOf(IrisTab.HOME) }

    LaunchedEffect(initialTheme) {
        currentTheme = initialTheme
    }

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

    GlassShell(
        glass = isGlassBlurSupported(),
        darkTheme = true,
        items = IrisTab.entries.map { GlassBarItem(it.icon, it.label) },
        selectedIndex = 0,
        onSelect = { index ->
            when (index) {
                0 -> currentTab = IrisTab.HOME
                1 -> onOpenCamera()
                2 -> onOpenIrisId()
                3 -> onOpenAbout()
            }
        },
        snackbarHost = {},
        fallbackBar = {
            NavigationBar(containerColor = colors.cardSurface.copy(alpha = 0.96f)) {
                IrisTab.entries.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = false,
                        onClick = {
                            when (index) {
                                0 -> currentTab = IrisTab.HOME
                                1 -> onOpenCamera()
                                2 -> onOpenIrisId()
                                3 -> onOpenAbout()
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { _ ->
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
                    )
                }
        ) {
            // Dinamik Hareketli Parlama Efekti (Canvas)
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
                        onThemeSelected = {
                            currentTheme = it
                            onThemeSelected(it)
                        },
                        onOpenCamera = onOpenCamera,
                        onOpenIrisId = onOpenIrisId
                    )
                    IrisTab.CAMERA -> IrisCameraContent(
                        colors = colors,
                        statusText = if (irisTrackingEnabled)
                            "Durum Raporu: İris algılama aktif • Kalite: Yüksek"
                        else
                            "Durum Raporu: Beklemede (İris takibi kapalı)",
                        cameraPreviewContent = cameraPreviewContent
                    )
                    IrisTab.IRIS_ID, IrisTab.ABOUT -> Unit
                }
            }
    
        }
    }
}

// -----------------------------------------------------------------------------
// 4. ANA MENÜ İÇERİĞİ (Referans 1.png)
// -----------------------------------------------------------------------------

@Composable
private fun IrisHomeContent(
    colors: IrisUiColors,
    currentTheme: IrisThemeMode,
    onThemeSelected: (IrisThemeMode) -> Unit,
    onOpenCamera: () -> Unit,
    onOpenIrisId: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 22.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Iris",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
                Text(
                    text = "Göz analizi ve ekran gizliliği",
                    fontSize = 13.sp,
                    color = colors.textSecondary
                )
            }
            Surface(
                shape = CircleShape,
                color = colors.toggleOnTrack.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, colors.toggleOnTrack.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(colors.toggleOnTrack))
                    Text("Hazır", color = colors.textPrimary, fontSize = 12.sp)
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = colors.cardSurface,
            border = BorderStroke(1.dp, colors.cardBorder)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier.size(116.dp)
                        .clip(CircleShape)
                        .background(colors.primaryAccent.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawCircle(
                            color = colors.primaryAccent.copy(alpha = 0.30f),
                            radius = size.minDimension * 0.46f,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                        drawCircle(
                            color = colors.primaryAccent.copy(alpha = 0.20f),
                            radius = size.minDimension * 0.34f,
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Visibility,
                        contentDescription = null,
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(54.dp)
                    )
                }
                Text(
                    "Iris ID kayıtlı",
                    color = colors.textPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Cihaz sahibi tanımlandı. Kamera testini başlatarak kişi ve bakış takibini görüntüleyebilirsin.",
                    color = colors.textSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onOpenCamera,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.PhotoCamera, contentDescription = null)
                    Spacer(Modifier.width(9.dp))
                    Text("Test kamerasını aç")
                }
                OutlinedButton(
                    onClick = onOpenIrisId,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, colors.cardBorder)
                ) {
                    Icon(Icons.Rounded.Visibility, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Iris ID bilgileri")
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(18.dp),
                color = colors.cardSurface,
                border = BorderStroke(1.dp, colors.cardBorder)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(Icons.Rounded.PhonelinkLock, contentDescription = null, tint = colors.primaryAccent)
                    Text("Yerel işleme", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Veriler cihazda", color = colors.textSecondary, fontSize = 11.sp)
                }
            }
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(18.dp),
                color = colors.cardSurface,
                border = BorderStroke(1.dp, colors.cardBorder)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(Icons.Rounded.Groups, contentDescription = null, tint = colors.primaryAccent)
                    Text("Kişi takibi", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Çoklu kişi analizi", color = colors.textSecondary, fontSize = 11.sp)
                }
            }
        }

        IrisThemeSelectorCard(
            currentTheme = currentTheme,
            onThemeSelected = onThemeSelected,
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
                        .background(colors.primaryAccent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = title,
                        color = colors.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = subtitle,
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

@Composable
private fun IrisFloatingBottomBar(
    currentTab: IrisTab,
    onTabSelected: (IrisTab) -> Unit,
    colors: IrisUiColors,
    modifier: Modifier = Modifier
) {
    val homeScale by animateFloatAsState(
        targetValue = if (currentTab == IrisTab.HOME) 1f else 0.94f,
        animationSpec = spring(dampingRatio = 0.6f),
        label = "homeScale"
    )
    val cameraScale by animateFloatAsState(
        targetValue = if (currentTab == IrisTab.CAMERA) 1f else 0.94f,
        animationSpec = spring(dampingRatio = 0.6f),
        label = "cameraScale"
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (currentTab == IrisTab.HOME) {
            // Aktif Kapsül: Ana Menü
            ActivePillButton(
                tab = IrisTab.HOME,
                colors = colors,
                onClick = { onTabSelected(IrisTab.HOME) },
                modifier = Modifier.weight(1f).scale(homeScale)
            )
            // Pasif Tırtıklı Buton: Kamera
            ScallopedIconButton(
                icon = IrisTab.CAMERA.icon,
                colors = colors,
                onClick = { onTabSelected(IrisTab.CAMERA) },
                modifier = Modifier.scale(cameraScale)
            )
        } else {
            // Pasif Tırtıklı Buton: Ana Menü
            ScallopedIconButton(
                icon = IrisTab.HOME.icon,
                colors = colors,
                onClick = { onTabSelected(IrisTab.HOME) },
                modifier = Modifier.scale(homeScale)
            )
            // Aktif Kapsül: Test Kamerası
            ActivePillButton(
                tab = IrisTab.CAMERA,
                colors = colors,
                onClick = { onTabSelected(IrisTab.CAMERA) },
                modifier = Modifier.weight(1f).scale(cameraScale)
            )
        }
    }
}

@Composable
private fun ActivePillButton(
    tab: IrisTab,
    colors: IrisUiColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(64.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = colors.cardSurface.copy(alpha = 0.92f),
        border = BorderStroke(1.5.dp, colors.cardBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (tab == IrisTab.HOME) {
                Icon(tab.icon, contentDescription = tab.label, tint = colors.textPrimary, modifier = Modifier.size(28.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Text(tab.label, color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            } else {
                Text(tab.label, color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.width(12.dp))
                Icon(tab.icon, contentDescription = tab.label, tint = colors.textPrimary, modifier = Modifier.size(28.dp))
            }
        }
    }
}

@Composable
private fun ScallopedIconButton(
    icon: ImageVector,
    colors: IrisUiColors,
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
        color = colors.cardSurface.copy(alpha = 0.92f),
        border = BorderStroke(1.5.dp, colors.cardBorder)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.textPrimary,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}
