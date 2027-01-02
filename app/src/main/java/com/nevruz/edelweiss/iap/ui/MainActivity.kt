package com.nevruz.edelweiss.iap.ui

import android.Manifest
import android.speech.tts.TextToSpeech
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.content.pm.PackageManager
import android.graphics.ImageDecoder
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.nevruz.edelweiss.iap.BuildConfig
import com.nevruz.edelweiss.iap.core.camera.AdaptiveCameraPreview
import com.nevruz.edelweiss.iap.core.camera.CameraCapabilityLab
import com.nevruz.edelweiss.iap.ui.liquidglass.GlassBarItem
import com.nevruz.edelweiss.iap.ui.liquidglass.GlassShell
import com.nevruz.edelweiss.iap.ui.liquidglass.isGlassBlurSupported
import com.nevruz.edelweiss.iap.core.vision.BiometricEnrollmentStore
import com.nevruz.edelweiss.iap.core.vision.FacePoseCaptureTracker
import com.nevruz.edelweiss.iap.core.vision.IrisTextureEngine
import com.nevruz.edelweiss.iap.core.vision.IrisCaptureQuality
import com.nevruz.edelweiss.iap.core.vision.IrisCaptureQualityEvaluator
import com.nevruz.edelweiss.iap.core.vision.IrisFrameResult
import com.nevruz.edelweiss.iap.core.vision.IrisLandmarkAnalyzer
import com.google.mediapipe.tasks.vision.core.RunningMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.nevruz.edelweiss.iap.core.vision.NativeIdentityEngine
import com.nevruz.edelweiss.iap.core.vision.DecisionLogEntry
import com.nevruz.edelweiss.iap.core.vision.DecisionLogRepository
import com.nevruz.edelweiss.iap.core.vision.IdentityMemoryStore
import com.nevruz.edelweiss.iap.core.sensor.SensorFusionController
import com.nevruz.edelweiss.iap.core.vision.GazeCalibrationEngine
import com.nevruz.edelweiss.iap.core.vision.GazeCalibrationSample
import com.nevruz.edelweiss.iap.core.vision.FaceIdentityDecisionStabilizer
import com.nevruz.edelweiss.iap.core.vision.ScreenPrivacyDecisionPolicy
import com.nevruz.edelweiss.iap.core.vision.FaceAttentionObservation
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalView

private enum class IapPage { ONBOARDING, HOME, TEST, IRIS_ID, ABOUT, PRIVACY, SETTINGS, THEMES, LOG }

private data class IapPalette(
    val background: Color,
    val testBackground: Color,
    val surface: Color,
    val card: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val secondary: Color,
    val gradientMid: Color,
    val glass: Boolean = false
)

private enum class IapVisualTheme {
    LIQUID_GLASS,
    MATERIAL_DESIGN,
    FROSTED_GLASS,
    AURORA;

    companion object {
        fun fromStored(value: String?): IapVisualTheme = when (value) {
            "LIQUID_GLASS" -> LIQUID_GLASS
            "MATERIAL_DESIGN" -> MATERIAL_DESIGN
            "FROSTED_GLASS" -> FROSTED_GLASS
            "AURORA", "MIDNIGHT" -> AURORA
            "LIGHT", "MATERIAL_YOU", null -> LIQUID_GLASS
            else -> LIQUID_GLASS
        }
    }

    fun title(isTurkish: Boolean): String = when (this) {
        LIQUID_GLASS -> "Liquid Glass"
        MATERIAL_DESIGN -> "Material Design"
        FROSTED_GLASS -> "Frosted Glass"
        AURORA -> "Aurora"
    }

    fun description(isTurkish: Boolean): String = when (this) {
        LIQUID_GLASS -> if (isTurkish) "Derinlikli, parlak ve cam hissi" else "Depth, reflections and a glass feel"
        MATERIAL_DESIGN -> if (isTurkish) "Temiz, dengeli ve kişiselleştirilebilir" else "Clean, balanced and customizable"
        FROSTED_GLASS -> if (isTurkish) "Buzlu cam ve yumuşak yüzeyler" else "Soft surfaces with a frosted finish"
        AURORA -> if (isTurkish) "Kuzey ışıklarından ilham alan tonlar" else "Colors inspired by the northern lights"
    }
}

private enum class IapColorPalette(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color
) {
    INDIGO(Color(0xFFB8C7FF), Color(0xFF9CCAFF), Color(0xFFB9A8FF)),
    OCEAN(Color(0xFF83D8F2), Color(0xFF8EBBFF), Color(0xFF8DE0D0)),
    EMERALD(Color(0xFF8BE0B3), Color(0xFF9DD9D0), Color(0xFFC0E6A0)),
    VIOLET(Color(0xFFD0B5FF), Color(0xFFAFC4FF), Color(0xFFF0B6E8)),
    ROSE(Color(0xFFFFB6C8), Color(0xFFFFC2A5), Color(0xFFD6B5FF)),
    AMBER(Color(0xFFFFD18B), Color(0xFFE7BD92), Color(0xFFB6D8FF));

    fun title(isTurkish: Boolean): String = when (this) {
        INDIGO -> "Indigo"
        OCEAN -> if (isTurkish) "Okyanus" else "Ocean"
        EMERALD -> if (isTurkish) "Zümrüt" else "Emerald"
        VIOLET -> if (isTurkish) "Menekşe" else "Violet"
        ROSE -> if (isTurkish) "Gül" else "Rose"
        AMBER -> if (isTurkish) "Kehribar" else "Amber"
    }
}

private enum class IapNavigationStyle(val title: String, val description: String) {
    MATERIAL("Material 3", "Standart ve sade gezinme çubuğu"),
    MIUIX("MIUIX Liquid Glass", "Sıvı cam çubuğu · API 36+ destekli cihazlarda");

    companion object {
        fun fromStored(value: String?): IapNavigationStyle =
            entries.firstOrNull { it.name == value } ?: MATERIAL
    }
}

private val LocalIapPalette = staticCompositionLocalOf {
    IapPalette(
        background = Color(0xFF10131B),
        testBackground = Color(0xFF202735),
        surface = Color(0xFF202735),
        card = Color(0xFF303D50),
        text = Color(0xFFF1F3FA),
        muted = Color(0xFFBBC5D6),
        accent = Color(0xFFB8C7FF),
        secondary = Color(0xFF9CCAFF),
        gradientMid = Color(0xFF526A9B),
        glass = true
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val biometricStore = remember { BiometricEnrollmentStore(this@MainActivity) }
            val identityEngine = remember {
                NativeIdentityEngine(
                    memoryStore = IdentityMemoryStore(this@MainActivity),
                    biometricStore = biometricStore
                )
            }
            val decisionLog = remember { DecisionLogRepository(this@MainActivity) }
            var logRevision by remember { mutableIntStateOf(0) }
            val initialPage = when {
                !identityEngine.isEnrolled -> IapPage.ONBOARDING
                !identityEngine.hasFaceIdentityProfile -> IapPage.IRIS_ID
                else -> IapPage.HOME
            }
            var page by rememberSaveable { mutableStateOf(initialPage) }
            var themeReturnPage by remember { mutableStateOf(IapPage.IRIS_ID) }
            var selectedNavigationIndex by rememberSaveable {
                mutableIntStateOf(
                    when (initialPage) {
                        IapPage.ONBOARDING -> 1
                        IapPage.IRIS_ID -> 2
                        else -> 0
                    }
                )
            }
            var enrolled by remember { mutableStateOf(identityEngine.isEnrolled) }
            var selectedCameraLensFacing by rememberSaveable {
                mutableIntStateOf(CameraSelector.LENS_FACING_FRONT)
            }
            var navigationStyle by remember {
                mutableStateOf(
                    IapNavigationStyle.fromStored(
                        getSharedPreferences("iap_preferences", MODE_PRIVATE)
                            .getString("navigation_style", "MATERIAL")
                    )
                )
            }
            var identityResetError by remember { mutableStateOf<String?>(null) }
            var privacyEnabled by remember { mutableStateOf(true) }
            val preferences = remember { getSharedPreferences("iap_preferences", MODE_PRIVATE) }
            val isTurkish = remember {
                resources.configuration.locales[0].language.equals("tr", ignoreCase = true)
            }
            var darkMode by remember {
                mutableStateOf(preferences.getBoolean("dark_mode", true))
            }
            var colorPalette by remember {
                mutableStateOf(
                    IapColorPalette.entries.firstOrNull {
                        it.name == preferences.getString("color_palette", "INDIGO")
                    } ?: IapColorPalette.INDIGO
                )
            }
            var visualTheme by remember {
                mutableStateOf(
                    IapVisualTheme.fromStored(preferences.getString("visual_theme", "LIQUID_GLASS"))
                )
            }
            LaunchedEffect(visualTheme) {
                navigationStyle = if (visualTheme == IapVisualTheme.LIQUID_GLASS) {
                    IapNavigationStyle.MIUIX
                } else {
                    IapNavigationStyle.MATERIAL
                }
            }
            val materialScheme = remember(visualTheme, colorPalette, darkMode) {
                val background = when (visualTheme) {
                    IapVisualTheme.LIQUID_GLASS -> if (darkMode) Color(0xFF0B1020) else Color(0xFFF1F4FC)
                    IapVisualTheme.MATERIAL_DESIGN -> if (darkMode) Color(0xFF111318) else Color(0xFFF7F7FA)
                    IapVisualTheme.FROSTED_GLASS -> if (darkMode) Color(0xFF151A22) else Color(0xFFF1F3F6)
                    IapVisualTheme.AURORA -> if (darkMode) Color(0xFF07131C) else Color(0xFFEEF5F5)
                }
                val surface = when (visualTheme) {
                    IapVisualTheme.LIQUID_GLASS -> if (darkMode) Color(0xFF172238) else Color(0xFFE5EBF8)
                    IapVisualTheme.MATERIAL_DESIGN -> if (darkMode) Color(0xFF1B1B20) else Color.White
                    IapVisualTheme.FROSTED_GLASS -> if (darkMode) Color(0xFF202833) else Color(0xFFF9FAFC)
                    IapVisualTheme.AURORA -> if (darkMode) Color(0xFF10232C) else Color(0xFFE1EEEE)
                }
                val surfaceVariant = if (darkMode) surface.copy(red = (surface.red * 1.22f).coerceAtMost(1f), green = (surface.green * 1.22f).coerceAtMost(1f), blue = (surface.blue * 1.22f).coerceAtMost(1f))
                    else background.copy(red = (background.red * 0.94f).coerceAtLeast(0f), green = (background.green * 0.94f).coerceAtLeast(0f), blue = (background.blue * 0.94f).coerceAtLeast(0f))
                if (darkMode) darkColorScheme(
                    primary = colorPalette.primary,
                    secondary = colorPalette.secondary,
                    tertiary = colorPalette.tertiary,
                    background = background,
                    surface = surface,
                    surfaceVariant = surfaceVariant
                ) else lightColorScheme(
                    primary = colorPalette.primary.copy(red = (colorPalette.primary.red * 0.68f).coerceAtLeast(0f), green = (colorPalette.primary.green * 0.68f).coerceAtLeast(0f), blue = (colorPalette.primary.blue * 0.68f).coerceAtLeast(0f)),
                    secondary = colorPalette.secondary,
                    tertiary = colorPalette.tertiary,
                    background = background,
                    surface = surface,
                    surfaceVariant = surfaceVariant
                )
            }
            val palette = remember(materialScheme, visualTheme) {
                IapPalette(
                    background = materialScheme.background,
                    testBackground = materialScheme.surfaceVariant,
                    surface = materialScheme.surface,
                    card = when (visualTheme) {
                        IapVisualTheme.LIQUID_GLASS -> materialScheme.surface.copy(alpha = 0.48f)
                        IapVisualTheme.MATERIAL_DESIGN -> materialScheme.surfaceVariant
                        IapVisualTheme.FROSTED_GLASS -> materialScheme.surface.copy(alpha = 0.78f)
                        IapVisualTheme.AURORA -> materialScheme.surface.copy(alpha = 0.72f)
                    },
                    text = materialScheme.onSurface,
                    muted = materialScheme.onSurfaceVariant,
                    accent = materialScheme.primary,
                    secondary = materialScheme.secondary,
                    gradientMid = materialScheme.tertiary,
                    glass = visualTheme != IapVisualTheme.MATERIAL_DESIGN
                )
            }
            val licenseText = remember {
                assets.open("LICENSE").bufferedReader().use { it.readText() }
            }

            DisposableEffect(identityEngine) {
                onDispose { identityEngine.close() }
            }

            CompositionLocalProvider(LocalIapPalette provides palette, LocalIapLanguage provides isTurkish) {
            MaterialTheme(
                colorScheme = materialScheme,
                typography = IrisTypography
            ) {
                val hapticView = LocalView.current
                val lastHapticAt = remember { mutableLongStateOf(0L) }
                val lightHaptic = remember(hapticView) {
                    {
                        val now = SystemClock.uptimeMillis()
                        if (now - lastHapticAt.longValue >= 90L) {
                            hapticView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            lastHapticAt.longValue = now
                        }
                    }
                }
                var previousPage by remember { mutableStateOf(page) }
                LaunchedEffect(page) {
                    if (previousPage != page) {
                        lightHaptic()
                        previousPage = page
                    }
                }

                LiquidGlassHost {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .hapticTapFeedback(lightHaptic)
                    ) {
                when (page) {
                    IapPage.HOME -> IrisAppScreen(
                        initialTheme = IrisThemeMode.MATERIAL,
                        useLiquidNavigation = visualTheme == IapVisualTheme.LIQUID_GLASS && isGlassBlurSupported(),
                        darkTheme = darkMode,
                        onThemeSelected = {
                            visualTheme = IapVisualTheme.MATERIAL_DESIGN
                            navigationStyle = IapNavigationStyle.MATERIAL
                            preferences.edit()
                                .putString("visual_theme", visualTheme.name)
                                .putString("navigation_style", navigationStyle.name)
                                .apply()
                        },
                        onOpenCamera = { selectedNavigationIndex = 1; page = IapPage.TEST },
                        onOpenIrisId = { selectedNavigationIndex = 2; page = IapPage.IRIS_ID },
                        onOpenAbout = { selectedNavigationIndex = 3; page = IapPage.ABOUT }
                    )
                    IapPage.ONBOARDING -> IapTestScreen(
                        identityEngine = identityEngine,
                        biometricStore = biometricStore,
cameraLensFacing = selectedCameraLensFacing,
onCameraLensFacingChange = { selectedCameraLensFacing = it },
logRepository = decisionLog,
                        onLogChanged = { logRevision++ },
                        onBack = {},
                        onSettings = {},
                        onEnrollmentChanged = { enrolled = it },
                        enrollmentOnly = true,
                        onEnrollmentCompleted = {
                            enrolled = true
                            selectedNavigationIndex = 0
                            page = IapPage.HOME
                        }
                    )
                    IapPage.TEST -> IapNavigationShell(
                        navigationStyle = navigationStyle,
                        darkTheme = darkMode,
                        selectedIndex = selectedNavigationIndex,
                        onNavigate = { index ->
                            selectedNavigationIndex = index
                            page = when (index) {
                                0 -> IapPage.HOME
                                1 -> IapPage.TEST
                                2 -> IapPage.IRIS_ID
                                else -> IapPage.ABOUT
                            }
                        }
                    ) {
                        IapTestScreen(
                            identityEngine = identityEngine,
                            biometricStore = biometricStore,
                            // The live test camera must always use the front-facing lens.
                            // Enrollment may use the rear lens, but that choice must not
                            // leak into the normal test screen.
                            cameraLensFacing = CameraSelector.LENS_FACING_FRONT,
                            onCameraLensFacingChange = { },
                            logRepository = decisionLog,
                            onLogChanged = { logRevision++ },
                            onBack = { selectedNavigationIndex = 0; page = IapPage.HOME },
                            onSettings = { page = IapPage.SETTINGS },
                            onEnrollmentChanged = { enrolled = it }
                        )
                    }
                    IapPage.LOG -> IapNavigationShell(
                        navigationStyle = navigationStyle,
                        darkTheme = darkMode,
                        selectedIndex = selectedNavigationIndex,
                        onNavigate = { index ->
                            selectedNavigationIndex = index
                            page = listOf(IapPage.HOME, IapPage.TEST, IapPage.IRIS_ID, IapPage.ABOUT)[index]
                        }
                    ) {
                        IapLearningLogScreen(
                            repository = decisionLog,
                            identityEngine = identityEngine,
                            refreshVersion = logRevision,
                            onBack = { selectedNavigationIndex = 0; page = IapPage.HOME }
                        )
                    }
                    IapPage.IRIS_ID -> IapNavigationShell(
                        navigationStyle = navigationStyle,
                        darkTheme = darkMode,
                        selectedIndex = selectedNavigationIndex,
                        onNavigate = { index ->
                            selectedNavigationIndex = index
                            page = listOf(IapPage.HOME, IapPage.TEST, IapPage.IRIS_ID, IapPage.ABOUT)[index]
                        }
                    ) {
                        IapThemeScreen(
                            selectedTheme = visualTheme,
                            selectedPalette = colorPalette,
                            darkMode = darkMode,
                            onDarkModeChange = { enabled ->
                                darkMode = enabled
                                preferences.edit().putBoolean("dark_mode", enabled).apply()
                            },
                            onBack = { selectedNavigationIndex = 0; page = IapPage.HOME },
                            onSelectTheme = { selected ->
                                visualTheme = selected
                                navigationStyle = if (selected == IapVisualTheme.LIQUID_GLASS) {
                                    IapNavigationStyle.MIUIX
                                } else {
                                    IapNavigationStyle.MATERIAL
                                }
                                preferences.edit()
                                    .putString("visual_theme", selected.name)
                                    .putString("navigation_style", navigationStyle.name)
                                    .apply()
                            },
                            onSelectPalette = { selected ->
                                colorPalette = selected
                                preferences.edit().putString("color_palette", selected.name).apply()
                            }
                        )
                    }
                    IapPage.ABOUT -> IapNavigationShell(
                        navigationStyle = navigationStyle,
                        darkTheme = darkMode,
                        selectedIndex = selectedNavigationIndex,
                        onNavigate = { index ->
                            selectedNavigationIndex = index
                            page = listOf(IapPage.HOME, IapPage.TEST, IapPage.IRIS_ID, IapPage.ABOUT)[index]
                        }
                    ) {
                        IapInfoScreen(
                            title = if (isTurkish) "Hakkında" else "About",
                            onBack = { selectedNavigationIndex = 0; page = IapPage.HOME },
                            glassContent = false
                        ) {
                            Column(
                                Modifier.fillMaxWidth().liquidGlassSurface(
                                    shape = RoundedCornerShape(24.dp),
                                    tint = palette.card,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f),
                                    blurRadius = 28.dp
                                ).padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("Iris Analyzer Privacy", color = palette.text, style = MaterialTheme.typography.titleMedium)
                                Text((if (isTurkish) "Sürüm " else "Version ") + BuildConfig.VERSION_NAME, color = palette.secondary, style = MaterialTheme.typography.labelLarge)
                                Text(
                                    if (isTurkish) "Iris, ön kamera görüntüsünden göz bölgelerini analiz etmeyi ve cihaz üzerinde deneysel bir Iris ID profili oluşturmayı amaçlayan bir gizlilik projesidir." else "Iris is a privacy project that analyzes eye regions from the front camera and creates an experimental Iris ID profile on-device.",
                                    color = palette.muted
                                )
                                Text(
                                    if (isTurkish) "Kamera yalnızca Test ekranı açıkken ve kamera izni verildiğinde çalışır. Analiz ve öğrenme kayıtları cihazda tutulur." else "The camera runs only while the Test screen is open and permission is granted. Analysis and learning logs stay on this device.",
                                    color = palette.muted
                                )
                                Text(
                                    if (isTurkish) "Önemli: Mevcut RGB tabanlı tanımlayıcı doğrulanmış iris biyometrisi veya güvenlik doğrulaması değildir." else "Important: The current RGB-based descriptor is not verified iris biometrics or a security authenticator.",
                                    color = palette.muted
                                )
                                Text(
                                    "Developed by Nevruz",
                                    color = palette.secondary,
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                            Text(
                                if (isTurkish) "Lisans · GNU General Public License v3.0" else "License · GNU General Public License v3.0",
                                color = palette.text,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Column(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(palette.surface.copy(alpha = 0.96f))
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f),
                                        RoundedCornerShape(20.dp)
                                    )
                                    .padding(16.dp)
                            ) {
                                SelectionContainer {
                                    Text(
                                        licenseText,
                                        color = palette.muted,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            Text(
                                if (isTurkish) "Üçüncü taraf açık kaynak bileşenlerin lisansları THIRD_PARTY_NOTICES.md dosyasında listelenmiştir." else "Licenses for third-party open-source components are listed in THIRD_PARTY_NOTICES.md.",
                                color = palette.muted
                            )
                        }
                    }
                    IapPage.PRIVACY -> IapNavigationShell(
                        navigationStyle = navigationStyle,
                        darkTheme = darkMode,
                        selectedIndex = selectedNavigationIndex,
                        onNavigate = { index ->
                            selectedNavigationIndex = index
                            page = listOf(IapPage.HOME, IapPage.TEST, IapPage.IRIS_ID, IapPage.ABOUT)[index]
                        }
                    ) {
                        IapInfoScreen(
                            title = if (isTurkish) "Gizlilik Modu" else "Privacy Mode",
                            onBack = { selectedNavigationIndex = 0; page = IapPage.HOME }
                        ) {
                        Text(
                            if (isTurkish) "Kamera yalnızca Test ekranını açıp izin verdiğinde çalışır. Bu prototip arka planda gizlice kamera kullanmaz." else "The camera runs only after you open the Test screen and grant permission. This prototype does not secretly use the camera in the background.",
                            color = palette.muted
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (isTurkish) "Gizlilik modu" else "Privacy mode", color = palette.text)
                            Switch(
                                checked = privacyEnabled,
                                onCheckedChange = { privacyEnabled = it }
                            )
                        }
                        Text(
                            if (privacyEnabled) {
                                if (isTurkish) "Etkin · yerel ve kullanıcı kontrollü çalışma" else "On · local and user-controlled operation"
                            } else {
                                if (isTurkish) "Kapalı · kamera yine yalnızca Test ekranında başlatılır" else "Off · the camera still starts only on the Test screen"
                            },
                            color = palette.muted
                        )
                        }
                    }
                    IapPage.THEMES -> IapNavigationShell(
                        navigationStyle = navigationStyle,
                        darkTheme = darkMode,
                        selectedIndex = selectedNavigationIndex,
                        onNavigate = { index ->
                            selectedNavigationIndex = index
                            page = listOf(IapPage.HOME, IapPage.TEST, IapPage.IRIS_ID, IapPage.ABOUT)[index]
                        }
                    ) {
                        IapThemeScreen(
                            selectedTheme = visualTheme,
                            selectedPalette = colorPalette,
                            darkMode = darkMode,
                            onDarkModeChange = { enabled ->
                                darkMode = enabled
                                preferences.edit().putBoolean("dark_mode", enabled).apply()
                            },
                            onBack = { page = themeReturnPage },
                            onSelectTheme = { selected ->
                                visualTheme = selected
                                navigationStyle = if (selected == IapVisualTheme.LIQUID_GLASS) IapNavigationStyle.MIUIX else IapNavigationStyle.MATERIAL
                                preferences.edit()
                                    .putString("visual_theme", selected.name)
                                    .putString("navigation_style", navigationStyle.name)
                                    .apply()
                            },
                            onSelectPalette = { selected ->
                                colorPalette = selected
                                preferences.edit().putString("color_palette", selected.name).apply()
                            }
                        )
                    }
                    IapPage.SETTINGS -> IapNavigationShell(
                        navigationStyle = navigationStyle,
                        darkTheme = darkMode,
                        selectedIndex = selectedNavigationIndex,
                        onNavigate = { index ->
                            selectedNavigationIndex = index
                            page = listOf(IapPage.HOME, IapPage.TEST, IapPage.IRIS_ID, IapPage.ABOUT)[index]
                        }
                    ) {
                        IapInfoScreen(
                            title = if (isTurkish) "Ayarlar" else "Settings",
                            onBack = { selectedNavigationIndex = 0; page = IapPage.HOME }
                        ) {
                        Text("Iris Analyzer Privacy · 1.0", color = palette.text)
                        Text("Developed by Nevruz / Weiss2X", color = palette.secondary)
                        ActionButton(if (isTurkish) "Temalar" else "Themes") {
                            themeReturnPage = IapPage.SETTINGS
                            page = IapPage.THEMES
                        }
                        ActionButton(if (isTurkish) "Öğrenme Günlüğü" else "Learning log") { page = IapPage.LOG }
                        if (enrolled && !identityEngine.hasFaceIdentityProfile) {
                            ActionButton(if (isTurkish) "Kişi profilini yeniden oluştur" else "Rebuild identity profile") {
                                identityResetError = null
                                if (identityEngine.clearPersistentIdentity()) {
                                    enrolled = false
                                    selectedNavigationIndex = 1
                                    page = IapPage.ONBOARDING
                                } else {
                                    identityResetError = if (isTurkish) "Eski profil temizlenemedi." else "The previous profile could not be cleared."
                                }
                            }
                        }
                        identityResetError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        Text(
                            if (isTurkish) "Arayüz ayarları cihazında saklanır. Kamera analizi yalnızca Test ekranında çalışır." else "Interface preferences are stored on this device. Camera analysis runs only on the Test screen.",
                            color = palette.muted
                        )
                        }
                    }
                }
                    }
                }
            }
            }
        }
    }
}


@Composable
private fun IapNavigationShell(
    navigationStyle: IapNavigationStyle,
    darkTheme: Boolean,
    selectedIndex: Int,
    onNavigate: (Int) -> Unit,
    content: @Composable () -> Unit
) {
    val isTurkish = LocalIapLanguage.current
    val items = listOf(
        GlassBarItem(Icons.Rounded.Home, if (isTurkish) "Ana Menü" else "Home"),
        GlassBarItem(Icons.Rounded.PhotoCamera, if (isTurkish) "Test" else "Test"),
        GlassBarItem(Icons.Rounded.Visibility, if (isTurkish) "Temalar" else "Themes"),
        GlassBarItem(Icons.Rounded.Info, if (isTurkish) "Hakkında" else "About")
    )
    GlassShell(
        glass = navigationStyle == IapNavigationStyle.MIUIX && isGlassBlurSupported(),
        darkTheme = darkTheme,
        items = items,
        selectedIndex = selectedIndex,
        onSelect = onNavigate,
        snackbarHost = {},
        fallbackBar = {
            NavigationBar {
                items.forEachIndexed { index, item ->
                    NavigationBarItem(
                        selected = index == selectedIndex,
                        onClick = { onNavigate(index) },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label) }
                    )
                }
            }
        }
    ) { content() }
}

@Composable
private fun IapThemeScreen(
    selectedTheme: IapVisualTheme,
    selectedPalette: IapColorPalette,
    darkMode: Boolean,
    onDarkModeChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSelectTheme: (IapVisualTheme) -> Unit,
    onSelectPalette: (IapColorPalette) -> Unit
) {
    val palette = LocalIapPalette.current
    val isTurkish = LocalIapLanguage.current
    Column(
        Modifier.fillMaxSize()
            .background(
                if (selectedTheme == IapVisualTheme.AURORA) {
                    Brush.verticalGradient(listOf(palette.background, palette.gradientMid.copy(alpha = 0.22f), palette.background))
                } else Brush.verticalGradient(listOf(palette.background, palette.background))
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        TextButton(onClick = onBack) {
            Text(if (isTurkish) "‹  Ana Menü" else "‹  Home", color = palette.muted)
        }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                if (isTurkish) "Temalar" else "Themes",
                color = palette.text,
                fontSize = 30.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                if (isTurkish) "Iris arayüzünü tarzına göre düzenle." else "Personalize the Iris interface to match your style.",
                color = palette.muted,
                style = MaterialTheme.typography.bodyMedium
            )
        }

        Column(
            Modifier.fillMaxWidth().liquidGlassSurface(
                shape = RoundedCornerShape(26.dp),
                tint = palette.card,
                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                blurRadius = 20.dp
            ).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                if (isTurkish) "Arayüz stili" else "Interface style",
                color = palette.text,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleMedium
            )
            IapVisualTheme.entries.forEach { theme ->
                val selected = theme == selectedTheme
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (selected) palette.accent.copy(alpha = 0.13f) else Color.Transparent)
                        .clickable { onSelectTheme(theme) }
                        .padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(15.dp))
                            .background(
                                when (theme) {
                                    IapVisualTheme.LIQUID_GLASS -> Brush.linearGradient(listOf(Color(0xFF9DCBFF), Color(0xFF6D83B9), Color(0xFFDAE7FF)))
                                    IapVisualTheme.MATERIAL_DESIGN -> Brush.linearGradient(listOf(Color(0xFF6750A4), Color(0xFF9A83D8)))
                                    IapVisualTheme.FROSTED_GLASS -> Brush.linearGradient(listOf(Color(0xFFB7C7D9), Color(0xFF71849C), Color(0xFFE1E9F2)))
                                    IapVisualTheme.AURORA -> Brush.linearGradient(listOf(Color(0xFF39D5B2), Color(0xFF5E7CE2), Color(0xFFB56AD9)))
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            when (theme) {
                                IapVisualTheme.LIQUID_GLASS -> Icons.Rounded.WaterDrop
                                IapVisualTheme.MATERIAL_DESIGN -> Icons.Rounded.Palette
                                IapVisualTheme.FROSTED_GLASS -> Icons.Rounded.BlurOn
                                IapVisualTheme.AURORA -> Icons.Rounded.AutoAwesome
                            },
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(theme.title(isTurkish), color = palette.text, fontWeight = FontWeight.SemiBold)
                        Text(theme.description(isTurkish), color = palette.muted, style = MaterialTheme.typography.bodySmall)
                    }
                    if (selected) Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = palette.accent)
                }
            }
        }

        Column(
            Modifier.fillMaxWidth().liquidGlassSurface(
                shape = RoundedCornerShape(26.dp),
                tint = palette.card,
                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                blurRadius = 18.dp
            ).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                if (isTurkish) "Material Design renk paleti" else "Material Design color palette",
                color = palette.text,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                if (isTurkish) "Vurgu rengini seç. Seçimin uygulama genelinde kullanılır." else "Choose an accent palette. Your choice is applied across the app.",
                color = palette.muted,
                style = MaterialTheme.typography.bodySmall
            )
            IapColorPalette.entries.chunked(3).forEach { rowPalettes ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowPalettes.forEach { option ->
                        val selected = option == selectedPalette
                        Column(
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) palette.accent.copy(alpha = 0.12f) else Color.Transparent)
                                .clickable { onSelectPalette(option) }
                                .padding(9.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(10.dp))
                                    .background(Brush.horizontalGradient(listOf(option.primary, option.secondary, option.tertiary)))
                            )
                            Text(
                                option.title(isTurkish),
                                color = palette.text,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                            if (selected) Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        }
                    }
                    repeat(3 - rowPalettes.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().liquidGlassSurface(
                shape = RoundedCornerShape(22.dp),
                tint = palette.card,
                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                blurRadius = 16.dp
            ).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(if (isTurkish) "Koyu tema" else "Dark theme", color = palette.text, fontWeight = FontWeight.SemiBold)
                Text(if (isTurkish) "Daha düşük ışıkta rahat kullanım" else "Comfortable in low-light environments", color = palette.muted, style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = darkMode, onCheckedChange = onDarkModeChange)
        }

        Column(
            Modifier.fillMaxWidth().liquidGlassSurface(
                shape = RoundedCornerShape(22.dp),
                tint = palette.card,
                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                blurRadius = 14.dp
            ).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(if (isTurkish) "Dil" else "Language", color = palette.text, fontWeight = FontWeight.SemiBold)
            Text(
                if (isTurkish) "Sistem dili: Türkçe" else "System language: English",
                color = palette.muted,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                if (isTurkish) "Uygulama dili cihazının sistem dilini takip eder. Türkçe değilse İngilizce kullanılır." else "The app follows your device language. If it is not Turkish, English is used.",
                color = palette.muted,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Text(
            if (isTurkish) {
                if (isGlassBlurSupported()) "Liquid Glass efektleri cihazında destekleniyor." else "Bu Android sürümünde hafif cam görünümü kullanılır; ağır bulanıklık ve shader efektleri kapalıdır."
            } else {
                if (isGlassBlurSupported()) "Liquid Glass effects are supported on this device." else "A lightweight glass style is used on this Android version; heavy blur and shader effects are disabled."
            },
            color = palette.muted,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun IapHomeScreen(
    enrolled: Boolean,
    privacyEnabled: Boolean,
    onNavigate: (IapPage) -> Unit
) {
    val palette = LocalIapPalette.current
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }

    val headerProgress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 700),
    )
    val testProgress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 520, delayMillis = 100),
    )
    val irisProgress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 520, delayMillis = 190),
    )
    val privacyProgress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 520, delayMillis = 280),
    )
    val settingsProgress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 520, delayMillis = 370),
    )
    val navProgress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 600, delayMillis = 460),
    )

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(palette.background)
    ) {
        val h = maxHeight
        Box(
            Modifier.fillMaxWidth().height(h * 0.275f).align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color(0xFF536BFF),
                            0.46f to Color(0xFF443E8F),
                            1f to palette.background.copy(alpha = 0f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier.fillMaxSize()
                .padding(horizontal = 20.dp)
                .padding(top = h * 0.055f, bottom = h * 0.035f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().weight(0.95f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Iris - 1.0",
                    color = Color.White,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Normal,
                    modifier = Modifier.graphicsLayer {
                        alpha = headerProgress
                        translationY = (1f - headerProgress) * 18f
                    }
                )
                Text(
                    "Developed by Nevruz / Weiss2X",
                    color = Color(0xFF78B9FF),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp).graphicsLayer {
                        alpha = headerProgress
                        translationY = (1f - headerProgress) * 12f
                    }
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth().weight(3.8f),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                MenuCard(
                    title = "Test",
                    statusColor = Color(0xFF571616),
                    modifier = Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                        alpha = testProgress
                        translationY = (1f - testProgress) * 28f
                    }
                ) { onNavigate(IapPage.TEST) }

                MenuCard(
                    title = if (LocalIapLanguage.current) "Temalar" else "Themes",
                    statusColor = if (enrolled) Color(0xFF117800) else Color(0xFF571616),
                    modifier = Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                        alpha = irisProgress
                        translationY = (1f - irisProgress) * 28f
                    }
                ) { onNavigate(IapPage.IRIS_ID) }

                MenuCard(
                    title = "Gizlilik Modu",
                    statusColor = if (privacyEnabled) Color(0xFF117800) else Color(0xFF571616),
                    modifier = Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                        alpha = privacyProgress
                        translationY = (1f - privacyProgress) * 28f
                    }
                ) { onNavigate(IapPage.PRIVACY) }

                MenuCard(
                    title = "Ayarlar",
                    statusColor = Color(0xFF117800),
                    modifier = Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                        alpha = settingsProgress
                        translationY = (1f - settingsProgress) * 28f
                    }
                ) { onNavigate(IapPage.SETTINGS) }
            }

            Row(
                modifier = Modifier.padding(top = 18.dp).fillMaxWidth(0.84f)
                    .height(70.dp)
                    .graphicsLayer {
                        alpha = navProgress
                        translationY = (1f - navProgress) * 20f
                    }
                    .clip(RoundedCornerShape(28.dp))
                    .background(palette.card)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Canvas(Modifier.size(34.dp).clickable { onNavigate(IapPage.HOME) }) {
                    val p = Path().apply {
                        moveTo(size.width * 0.12f, size.height * 0.46f)
                        lineTo(size.width * 0.50f, size.height * 0.14f)
                        lineTo(size.width * 0.88f, size.height * 0.46f)
                        lineTo(size.width * 0.80f, size.height * 0.46f)
                        lineTo(size.width * 0.80f, size.height * 0.88f)
                        lineTo(size.width * 0.58f, size.height * 0.88f)
                        lineTo(size.width * 0.58f, size.height * 0.62f)
                        lineTo(size.width * 0.42f, size.height * 0.62f)
                        lineTo(size.width * 0.42f, size.height * 0.88f)
                        lineTo(size.width * 0.20f, size.height * 0.88f)
                        lineTo(size.width * 0.20f, size.height * 0.46f)
                        close()
                    }
                    drawPath(p, palette.muted)
                }
                Text(if (LocalIapLanguage.current) "Ana Menü" else "Home", color = palette.muted, fontSize = 21.sp)
                Canvas(Modifier.size(34.dp).clickable { onNavigate(IapPage.SETTINGS) }) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(palette.muted, radius = size.minDimension * 0.34f, center = center, style = Stroke(3.dp.toPx()))
                    drawCircle(palette.muted, radius = size.minDimension * 0.11f, center = center)
                    for (i in 0 until 8) {
                        val angle = i * (Math.PI / 4.0)
                        val start = Offset(
                            center.x + kotlin.math.cos(angle).toFloat() * size.minDimension * 0.34f,
                            center.y + kotlin.math.sin(angle).toFloat() * size.minDimension * 0.34f
                        )
                        val end = Offset(
                            center.x + kotlin.math.cos(angle).toFloat() * size.minDimension * 0.46f,
                            center.y + kotlin.math.sin(angle).toFloat() * size.minDimension * 0.46f
                        )
                        drawLine(palette.muted, start, end, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuCard(
    title: String,
    statusColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalIapPalette.current
    Box(
        modifier = modifier.liquidGlassSurface(
            shape = RoundedCornerShape(22.dp),
            tint = palette.card,
            borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f),
            blurRadius = 30.dp
        ).clickable(onClick = onClick).padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(title, color = palette.text, fontSize = 18.sp)
        Box(
            Modifier.align(Alignment.CenterEnd).width(66.dp).height(38.dp)
                .clip(RoundedCornerShape(50)).background(statusColor)
        )
        Box(
            Modifier.align(Alignment.CenterEnd).size(38.dp)
                .clip(CircleShape).background(Color.White)
                .padding(3.dp)
                .clip(CircleShape).background(Color.White)
        ) {
            Box(
                Modifier.align(Alignment.Center).size(10.dp)
                    .clip(CircleShape).background(statusColor)
            )
        }
    }
}

@Composable
private fun IapInfoScreen(
    title: String,
    onBack: () -> Unit,
    glassContent: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalIapPalette.current
    Column(
        Modifier.fillMaxSize()
            .background(palette.background)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        TextButton(onClick = onBack) { Text(if (LocalIapLanguage.current) "‹  Ana Menü" else "‹  Home", color = palette.muted) }
        Text(title, color = palette.text, fontSize = 30.sp)
        if (glassContent) {
            Column(
                Modifier.fillMaxWidth().liquidGlassSurface(
                    shape = RoundedCornerShape(28.dp),
                    tint = palette.card.copy(alpha = 0.78f),
                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f),
                    blurRadius = 32.dp
                ).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content
            )
        } else {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content
            )
        }
    }
}

@Composable
private fun ActionButton(text: String, onClick: () -> Unit) {
    val palette = LocalIapPalette.current
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = palette.card,
            contentColor = palette.text
        )
    ) { Text(text) }
}

@Composable
private fun MiniMenuCard(
    title: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalIapPalette.current
    Row(
        modifier.liquidGlassSurface(
            shape = RoundedCornerShape(18.dp),
            tint = palette.card,
            borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
            blurRadius = 22.dp
        ).clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = palette.text, fontSize = 14.sp, maxLines = 1)
        Box(Modifier.size(9.dp).clip(CircleShape).background(palette.secondary))
    }
}

@Composable
private fun IapLearningLogScreen(
    repository: DecisionLogRepository,
    identityEngine: NativeIdentityEngine,
    refreshVersion: Int,
    onBack: () -> Unit
) {
    val palette = LocalIapPalette.current
    val isTurkish = LocalIapLanguage.current
    var entries by remember { mutableStateOf(repository.readAll()) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refreshVersion) { entries = repository.readAll() }

    Column(
        Modifier.fillMaxSize().background(palette.background).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹  Ana Menü", color = palette.muted) }
            Spacer(Modifier.weight(1f))
            Text(entries.size.toString() + "/250", color = palette.muted, style = MaterialTheme.typography.labelMedium)
        }
        Text(if (isTurkish) "Öğrenme Günlüğü" else "Learning Log", color = palette.text, fontSize = 28.sp, fontWeight = FontWeight.Medium)
        Text(
            if (isTurkish) "Motorun kararları, iki gözün ayrı skorları ve öğrenme olayları burada tutulur. Kayıtlar yalnızca bu cihazda saklanır; kamera görüntüsü veya özellik vektörü kaydedilmez. Öğrenmeye eklenmiş hatalı bir kaydı silmek, ilgili örneği iki göz belleğinden de geri alır." else "Engine decisions, separate scores for each eye, and learning events are listed here. Logs stay on this device; camera frames and feature vectors are not stored. Deleting an incorrect learned entry also rolls its sample back from both eye memories.",
            color = palette.muted,
            style = MaterialTheme.typography.bodySmall
        )
        if (entries.isNotEmpty()) {
            TextButton(onClick = {
                entries.filter { it.learned }.forEach { entry ->
                    entry.learningElapsedMs?.let { identityEngine.undoLearning(it) }
                }
                repository.clear()
                entries = emptyList()
                notice = "Günlük temizlendi. Bellekte bulunan öğrenme örnekleri de geri alındı."
            }) { Text(if (isTurkish) "Tüm kayıtları sil" else "Delete all logs", color = Color(0xFFFF9A90)) }
        }
        notice?.let { Text(it, color = palette.secondary, style = MaterialTheme.typography.bodySmall) }
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (isTurkish) "Henüz karar kaydı yok." else "No decision logs yet.", color = palette.muted)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(entries, key = { it.id }) { entry ->
                    DecisionLogCard(entry = entry, onDelete = {
                        val rolledBack = entry.learningElapsedMs?.let {
                            identityEngine.undoLearning(it)
                        } ?: !entry.learned
                        repository.delete(entry.id)
                        entries = entries.filterNot { it.id == entry.id }
                        notice = if (entry.learned && !rolledBack) {
                            "Kayıt silindi; örnek bellekte bulunamadığı için geri alma uygulanmadı."
                        } else if (entry.learned) {
                            "Kayıt ve iki göze eklenmiş öğrenme örneği silindi."
                        } else {
                            "Karar kaydı silindi."
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun DecisionLogCard(entry: DecisionLogEntry, onDelete: () -> Unit) {
    val palette = LocalIapPalette.current
    val formatter = remember { SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()) }
    val decisionText = when (entry.decision) {
        NativeIdentityEngine.DECISION_USER -> "USER"
        NativeIdentityEngine.DECISION_STRANGER -> "STRANGER"
        else -> "UNKNOWN"
    }
    val leftText = when (entry.leftDecision) {
        NativeIdentityEngine.DECISION_USER -> "USER"
        NativeIdentityEngine.DECISION_STRANGER -> "STRANGER"
        else -> "UNKNOWN"
    }
    val rightText = when (entry.rightDecision) {
        NativeIdentityEngine.DECISION_USER -> "USER"
        NativeIdentityEngine.DECISION_STRANGER -> "STRANGER"
        else -> "UNKNOWN"
    }
    val leftSim = entry.leftSimilarity?.let { String.format(Locale.US, "%.2f", it) } ?: "—"
    val rightSim = entry.rightSimilarity?.let { String.format(Locale.US, "%.2f", it) } ?: "—"
    Column(
        Modifier.fillMaxWidth().liquidGlassSurface(
            shape = RoundedCornerShape(20.dp),
            tint = palette.card,
            borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
            blurRadius = 24.dp
        ).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(decisionText, color = palette.text, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text(formatter.format(Date(entry.timestampMs)), color = palette.muted, style = MaterialTheme.typography.labelSmall)
        }
        Text("Sol göz: " + leftText + "  ·  Sağ göz: " + rightText, color = palette.text, style = MaterialTheme.typography.bodySmall)
        Text("Benzerlik: sol " + leftSim + " / sağ " + rightSim, color = palette.muted, style = MaterialTheme.typography.bodySmall)
        Text(
            "Kalite: sol " + String.format(Locale.US, "%.2f", entry.leftQuality) +
                " / sağ " + String.format(Locale.US, "%.2f", entry.rightQuality),
            color = palette.muted,
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            if (entry.learned) "Öğrenme belleğine örnek eklendi." else "Öğrenme belleğine örnek eklenmedi.",
            color = if (entry.learned) Color(0xFF8CE6A8) else palette.muted,
            style = MaterialTheme.typography.labelSmall
        )
        Text(entry.reason, color = palette.muted, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDelete) { Text("Kaydı sil", color = Color(0xFFFF9A90)) }
        }
    }
}

@Composable
private fun BoxScope.IrisEnrollmentOverlay(
    progress: Int,
    status: String,
    cameraGranted: Boolean,
    isCapturing: Boolean,
    isLandscape: Boolean,
    lensFacing: Int,
    cameraError: String?,
    onGrantCamera: () -> Unit,
    onSelectFront: () -> Unit,
    onSelectBack: () -> Unit
) {
    val palette = LocalIapPalette.current
    Row(
        Modifier.align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .navigationBarsPadding()
            .liquidGlassSurface(
                shape = RoundedCornerShape(24.dp),
                tint = palette.surface.copy(alpha = 0.86f),
                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f),
                blurRadius = 22.dp
            )
            .padding(horizontal = 12.dp, vertical = if (isLandscape) 7.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        IrisEyeGuide(Modifier.size(if (isLandscape) 66.dp else 82.dp))
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                "Iris ID · 1/2",
                color = palette.text,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(status, color = palette.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            Box(
                Modifier.fillMaxWidth().height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(palette.muted.copy(alpha = 0.20f))
            ) {
                Box(
                    Modifier.fillMaxWidth((progress / 10f).coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(palette.accent)
                )
            }
            Text("$progress / 10", color = palette.muted, style = MaterialTheme.typography.labelSmall)
            if (cameraError != null) {
                Text(cameraError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (!cameraGranted) {
                Button(onClick = onGrantCamera) { Text("İzin") }
            } else if (isCapturing) {
                CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 3.dp, color = palette.accent)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(
                    onClick = onSelectFront,
                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(if (lensFacing == CameraSelector.LENS_FACING_FRONT) "✓ Ön" else "Ön", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(
                    onClick = onSelectBack,
                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(if (lensFacing == CameraSelector.LENS_FACING_BACK) "✓ Arka" else "Arka", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun IrisEyeGuide(modifier: Modifier = Modifier) {
    val palette = LocalIapPalette.current
    Canvas(modifier) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val rx = size.width * 0.43f
        val ry = size.height * 0.28f
        val eye = Path().apply {
            moveTo(cx - rx, cy)
            cubicTo(cx - rx * 0.45f, cy - ry * 1.8f, cx + rx * 0.45f, cy - ry * 1.8f, cx + rx, cy)
            cubicTo(cx + rx * 0.45f, cy + ry * 1.8f, cx - rx * 0.45f, cy + ry * 1.8f, cx - rx, cy)
            close()
        }
        drawPath(eye, palette.accent.copy(alpha = 0.13f))
        drawPath(eye, palette.accent, style = Stroke(width = size.minDimension * 0.035f))
        drawCircle(palette.accent.copy(alpha = 0.18f), size.minDimension * 0.22f, Offset(cx, cy))
        drawCircle(palette.accent, size.minDimension * 0.13f, Offset(cx, cy))
        drawCircle(Color.White.copy(alpha = 0.9f), size.minDimension * 0.045f, Offset(cx - size.minDimension * 0.045f, cy - size.minDimension * 0.05f))
    }
}

@Composable
private fun BoxScope.FaceEnrollmentOverlay(
    poseKey: String,
    lensFacing: Int,
    onSelectFront: () -> Unit,
    onSelectBack: () -> Unit,
    poseLabel: String,
    progress: Int,
    total: Int,
    isLandscape: Boolean,
    isCapturing: Boolean,
    status: String,
    cameraGranted: Boolean,
    canComplete: Boolean,
    onGrantCamera: () -> Unit,
    onComplete: () -> Unit
) {
    val palette = LocalIapPalette.current
    Row(
        Modifier.align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = if (isLandscape) 14.dp else 10.dp, vertical = 10.dp)
            .navigationBarsPadding()
            .liquidGlassSurface(
                shape = RoundedCornerShape(24.dp),
                tint = palette.surface.copy(alpha = 0.86f),
                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f),
                blurRadius = 22.dp
            )
            .padding(horizontal = 12.dp, vertical = if (isLandscape) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FacePoseGuide(
            poseKey = poseKey,
            modifier = Modifier.size(if (isLandscape) 82.dp else 104.dp)
        )
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                if (progress >= total) "Face ID hazır" else poseLabel,
                color = palette.text,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1
            )
            Text(
                if (progress >= total) "Yüz kurulumu tamamlandı." else status,
                color = palette.muted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1
            )
            Box(
                Modifier.fillMaxWidth().height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(palette.muted.copy(alpha = 0.20f))
            ) {
                Box(
                    Modifier.fillMaxWidth((progress.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(palette.accent)
                )
            }
            Text(
                "${progress.coerceAtMost(total)} / $total",
                color = palette.muted,
                style = MaterialTheme.typography.labelSmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onSelectFront,
                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp)
                ) {
                    Text(
                        if (lensFacing == CameraSelector.LENS_FACING_FRONT) "✓ Ön kamera" else "Ön kamera",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                TextButton(
                    onClick = onSelectBack,
                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp)
                ) {
                    Text(
                        if (lensFacing == CameraSelector.LENS_FACING_BACK) "✓ Arka kamera" else "Arka kamera",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
        when {
            !cameraGranted -> {
                Button(onClick = onGrantCamera) { Text("Kamera izni") }
            }
            canComplete -> {
                Button(onClick = onComplete) { Text("Tamamla") }
            }
            isCapturing -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 3.dp,
                    color = palette.accent
                )
            }
        }
    }
}

@Composable
private fun FacePoseGuide(
    poseKey: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalIapPalette.current
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val unit = size.minDimension
        val cx = w * 0.5f
        val cy = h * 0.5f
        val head = Path().apply {
            moveTo(cx, h * 0.12f)
            cubicTo(w * 0.25f, h * 0.10f, w * 0.18f, h * 0.30f, w * 0.23f, h * 0.57f)
            cubicTo(w * 0.27f, h * 0.82f, w * 0.39f, h * 0.91f, cx, h * 0.91f)
            cubicTo(w * 0.61f, h * 0.91f, w * 0.73f, h * 0.82f, w * 0.77f, h * 0.57f)
            cubicTo(w * 0.82f, h * 0.30f, w * 0.75f, h * 0.10f, cx, h * 0.12f)
            close()
        }
        drawPath(head, palette.accent.copy(alpha = 0.14f))
        drawPath(head, palette.accent, style = Stroke(width = unit * 0.018f))
        drawCircle(palette.accent, radius = unit * 0.035f, center = Offset(w * 0.39f, h * 0.43f))
        drawCircle(palette.accent, radius = unit * 0.035f, center = Offset(w * 0.61f, h * 0.43f))
        val nose = Path().apply {
            moveTo(cx, h * 0.46f)
            lineTo(w * 0.47f, h * 0.58f)
            lineTo(w * 0.53f, h * 0.58f)
        }
        drawPath(nose, palette.accent, style = Stroke(width = unit * 0.018f, cap = StrokeCap.Round))
        val mouth = Path().apply {
            moveTo(w * 0.40f, h * 0.68f)
            quadraticTo(cx, h * 0.75f, w * 0.60f, h * 0.68f)
        }
        drawPath(mouth, palette.accent, style = Stroke(width = unit * 0.018f, cap = StrokeCap.Round))

        val direction = when (poseKey) {
            "yaw_negative" -> Offset(1f, 0f)
            "yaw_positive" -> Offset(-1f, 0f)
            "pitch_negative" -> Offset(0f, -1f)
            "pitch_positive" -> Offset(0f, 1f)
            else -> Offset(0f, 0f)
        }
        if (direction != Offset.Zero) {
            val start = Offset(cx + direction.x * unit * 0.22f, cy + direction.y * unit * 0.22f)
            val end = Offset(cx + direction.x * unit * 0.47f, cy + direction.y * unit * 0.47f)
            drawLine(
                palette.secondary,
                start,
                end,
                strokeWidth = unit * 0.045f,
                cap = StrokeCap.Round
            )
            val angle = kotlin.math.atan2(direction.y, direction.x)
            val headSize = unit * 0.12f
            val left = Offset(
                end.x - kotlin.math.cos(angle - 0.55f) * headSize,
                end.y - kotlin.math.sin(angle - 0.55f) * headSize
            )
            val right = Offset(
                end.x - kotlin.math.cos(angle + 0.55f) * headSize,
                end.y - kotlin.math.sin(angle + 0.55f) * headSize
            )
            drawLine(palette.secondary, end, left, unit * 0.045f, cap = StrokeCap.Round)
            drawLine(palette.secondary, end, right, unit * 0.045f, cap = StrokeCap.Round)
        } else {
            drawCircle(
                palette.secondary.copy(alpha = 0.48f),
                radius = unit * 0.49f,
                center = Offset(cx, cy),
                style = Stroke(width = unit * 0.012f)
            )
        }
    }
}

private data class EyeOverlayMarker(
    val x: Float,
    val y: Float,
    val frameWidth: Int,
    val frameHeight: Int,
    val decision: Int,
    val label: String,
    val detail: String = ""
)

@Composable
private fun IapTestScreen(
    identityEngine: NativeIdentityEngine,
    biometricStore: BiometricEnrollmentStore,
    cameraLensFacing: Int,
    onCameraLensFacingChange: (Int) -> Unit,
    logRepository: DecisionLogRepository,
    onLogChanged: () -> Unit,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onEnrollmentChanged: (Boolean) -> Unit,
    enrollmentOnly: Boolean = false,
    onEnrollmentCompleted: () -> Unit = {}
) {
    val palette = LocalIapPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var frameStatus by remember { mutableStateOf("Kamera henüz başlatılmadı.") }
    var enrolled by remember { mutableStateOf(identityEngine.isEnrolled) }
    var isCollecting by remember { mutableStateOf(identityEngine.isCollectingEnrollment) }
    var enrollmentProgress by remember { mutableIntStateOf(identityEngine.enrollmentSampleCount) }
    var identityStatus by remember { mutableStateOf("UNKNOWN · Iris ID kaydı bekleniyor.") }
    var eyeMarkers by remember { mutableStateOf(emptyList<EyeOverlayMarker>()) }
    var attentionStatus by remember { mutableStateOf("Dikkat analizi bekleniyor") }
    val attentionEngine = remember { com.nevruz.edelweiss.iap.core.vision.ScreenAttentionEngine() }
    val identityDecisionStabilizer = remember { FaceIdentityDecisionStabilizer() }
    val sensorFusion = remember { SensorFusionController(context) }
    val gazeCalibrationEngine = remember { GazeCalibrationEngine() }
    var gazeCalibrationProfile by remember { mutableStateOf<GazeCalibrationEngine.Profile?>(null) }
    var calibrationSamples by remember { mutableStateOf(emptyList<GazeCalibrationSample>()) }
    var calibrationTargetIndex by remember { mutableIntStateOf(-1) }
    var calibrationStatus by remember { mutableStateOf("Bakış kalibrasyonu yapılmadı") }
    var isImportingImages by remember { mutableStateOf(false) }
    var imageImportStatus by remember { mutableStateOf("Farklı açılardan fotoğraf ekleyebilirsin.") }
    val cameraCapabilityReport = remember(cameraLensFacing) {
        CameraCapabilityLab.inspect(context, cameraLensFacing)
    }
    var highResolutionCaptureRequest by remember { mutableIntStateOf(0) }
    var captureInFlight by remember { mutableStateOf(false) }
    var captureCallbackStarted by remember { mutableStateOf(false) }
    var captureImageReceived by remember { mutableStateOf(false) }
    var autoCaptureReadyFrames by remember { mutableIntStateOf(0) }
    var lastAutoCaptureAt by remember { mutableLongStateOf(0L) }
    var screenFlashVisible by remember { mutableStateOf(false) }
    var captureStage by remember {
        mutableStateOf(
            if (biometricStore.irisCount(0) >= BiometricEnrollmentStore.REQUIRED_IRIS_SAMPLES &&
                biometricStore.irisCount(1) >= BiometricEnrollmentStore.REQUIRED_IRIS_SAMPLES
            ) "FACE" else "IRIS"
        )
    }
    var highResolutionCaptureStatus by remember { mutableStateOf("Yüksek detaylı kayıt henüz yapılmadı.") }
    var poseProgressRevision by remember { mutableIntStateOf(0) }
    var lastSpokenPrompt by remember { mutableStateOf("") }
    var lastSpokenPromptAt by remember { mutableLongStateOf(0L) }
    val poseTracker = remember(biometricStore) { FacePoseCaptureTracker(biometricStore) }
    var stillAnalyzer by remember(context) {
        mutableStateOf<IrisLandmarkAnalyzer?>(null)
    }
    var enrollmentScreenActive by remember { mutableStateOf(true) }
    LaunchedEffect(context, enrollmentOnly) {
        if (!enrollmentOnly) return@LaunchedEffect
        enrollmentScreenActive = true
        // IMAGE-mode MediaPipe is only needed by setup; never start an extra
        // heavy model instance when the user opens the regular Test camera.
        val created = withContext(Dispatchers.Default) {
            IrisLandmarkAnalyzer(
                context = context,
                onResult = {},
                onError = {},
                runningMode = RunningMode.IMAGE
            )
        }
        if (enrollmentScreenActive) {
            stillAnalyzer = created
        } else {
            withContext(Dispatchers.IO) { created.close() }
        }
    }
    val speechEngine = remember(context) {
        var engine: TextToSpeech? = null
        val instance = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale("tr", "TR")
            }
        }
        engine = instance
        instance
    }
    DisposableEffect(speechEngine) {
        onDispose {
            enrollmentScreenActive = false
            val analyzerToClose = stillAnalyzer
            if (analyzerToClose != null) {
                Thread({ analyzerToClose.close() }, "iap-still-analyzer-close").start()
            }
            speechEngine.shutdown()
        }
    }
    val enrollmentScope = rememberCoroutineScope()
    fun scheduleCaptureWatchdog(requestId: Int) {
        enrollmentScope.launch {
            delay(25_000L)
            if (captureInFlight && highResolutionCaptureRequest == requestId && !captureImageReceived) {
                val didStart = captureCallbackStarted
                captureInFlight = false
                captureCallbackStarted = false
                screenFlashVisible = false
                autoCaptureReadyFrames = 0
                highResolutionCaptureStatus = if (didStart) {
                    "Kamera çekimi başladı ancak görüntü dönmedi. Otomatik tekrar denenecek."
                } else {
                    "Kamera çekim isteğine yanıt vermedi. Otomatik tekrar denenecek."
                }
            }
        }
    }
    var latestCalibrationObservation by remember { mutableStateOf<FaceAttentionObservation?>(null) }
    val calibrationTargets = remember {
        listOf(
            0.5f to 0.12f, 0.12f to 0.12f, 0.5f to 0.12f, 0.88f to 0.12f,
            0.12f to 0.40f, 0.88f to 0.40f, 0.12f to 0.68f, 0.5f to 0.68f, 0.88f to 0.68f
        )
    }
    DisposableEffect(sensorFusion, cameraGranted) {
        if (cameraGranted) sensorFusion.start()
        onDispose { sensorFusion.stop() }
    }
    var lastLoggedSignature by remember { mutableStateOf("") }
    var lastLoggedAt by remember { mutableLongStateOf(0L) }
    val activity = androidx.compose.ui.platform.LocalContext.current as ComponentActivity

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
        cameraError = if (granted) null else "Kamera izni verilmedi."
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris ->
        if (uris.isNotEmpty() && !isImportingImages) {
            enrollmentScope.launch {
                isImportingImages = true
                imageImportStatus = "Fotoğraflar analiz ediliyor…"
                try {
                    if (!identityEngine.isCollectingEnrollment) {
                        identityEngine.beginEnrollment()
                        isCollecting = true
                        enrollmentProgress = 0
                    }
                    val result = withContext(Dispatchers.IO) {
                        val acceptedFrames = mutableListOf<IrisFrameResult>()
                        var skipped = 0
                        val stillAnalyzer = IrisLandmarkAnalyzer(
                            context = context,
                            onResult = {},
                            onError = {},
                            runningMode = RunningMode.IMAGE
                        )
                        try {
                            uris.forEach { uri ->
                                var bitmap: android.graphics.Bitmap? = null
                                try {
                                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                                    bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                                        val scale = minOf(
                                            1f,
                                            1600f / maxOf(info.size.width, info.size.height).toFloat()
                                        )
                                        decoder.setTargetSize(
                                            (info.size.width * scale).toInt().coerceAtLeast(1),
                                            (info.size.height * scale).toInt().coerceAtLeast(1)
                                        )
                                    }
                                    val frame = stillAnalyzer.analyzeStillImage(bitmap)
                                    if (frame != null && frame.faceCount == 1) {
                                        acceptedFrames += frame
                                    } else {
                                        skipped++
                                    }
                                } catch (_: Exception) {
                                    skipped++
                                } finally {
                                    bitmap?.recycle()
                                }
                            }
                        } finally {
                            stillAnalyzer.close()
                        }
                        acceptedFrames to skipped
                    }
                    val before = identityEngine.enrollmentSampleCount
                    result.first.forEach { frame ->
                        identityEngine.collectEnrollmentFrame(frame, enforceCameraInterval = false)
                    }
                    enrollmentProgress = identityEngine.enrollmentSampleCount
                    val added = enrollmentProgress - before
                    imageImportStatus = "$added kaliteli fotoğraf örneği eklendi · ${result.second} fotoğraf atlandı"
                } catch (error: Exception) {
                    imageImportStatus = "Fotoğraf analizi başarısız: ${error.localizedMessage ?: "bilinmeyen hata"}"
                } finally {
                    isImportingImages = false
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        if (!cameraGranted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }
    LaunchedEffect(cameraGranted, enrolled) {
        if (cameraGranted && !enrolled && !identityEngine.isCollectingEnrollment) {
            identityEngine.beginEnrollment()
            isCollecting = true
            enrollmentProgress = 0
            identityStatus = "Iris ID kaydı başladı · kaliteli göz örnekleri bekleniyor"
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(palette.testBackground)) {
        val isLandscape = maxWidth > maxHeight
        val viewportAspect = maxWidth.value / maxHeight.value.coerceAtLeast(1f)
        if (cameraGranted) {
            AdaptiveCameraPreview(
                modifier = Modifier.fillMaxSize(),
                lensFacing = cameraLensFacing,
                captureRequestId = highResolutionCaptureRequest,
                onIrisFrame = { frame: IrisFrameResult ->
                    val quality = IrisCaptureQualityEvaluator.evaluate(frame)
                    val left = frame.eyes.firstOrNull { it.side == 0 }
                    val right = frame.eyes.firstOrNull { it.side == 1 }

                    val shouldCollectLegacySample = !enrollmentOnly ||
                        (captureStage == "FACE" && poseTracker.nextTarget()?.key == "front" &&
                            identityEngine.enrollmentSampleCount < 10)
                    val count = if (identityEngine.isCollectingEnrollment && shouldCollectLegacySample) {
                        identityEngine.collectEnrollmentFrame(frame)
                    } else identityEngine.enrollmentSampleCount

                    val evaluation = identityEngine.evaluate(frame, includeFaceIdentity = false)
                    val faceIdentityCandidates = frame.faceObservations.map { observation ->
                        identityEngine.evaluateFaceIdentity(
                            observation.identityDescriptor,
                            observation.attention.headYawProxy
                        )
                    }
                    val verifiedOwnerIndex = faceIdentityCandidates.indexOfFirst {
                        it == NativeIdentityEngine.DECISION_USER
                    }.takeIf { it >= 0 }
                    val frameTimestampMs = android.os.SystemClock.elapsedRealtime()
                    val attention = attentionEngine.process(
                        faces = frame.attentionFaces,
                        timestampMs = frameTimestampMs,
                        directlyVerifiedOwnerIndex = verifiedOwnerIndex,
                        sensorSnapshot = sensorFusion.snapshot(),
                        calibrationProfile = gazeCalibrationProfile
                    )
                    val sideGazeCount = attention.people.count {
                        it.state == com.nevruz.edelweiss.iap.core.vision.AttentionState.LOOKING &&
                            it.gazeMode == com.nevruz.edelweiss.iap.core.vision.GazeMode.SIDE
                    }
                    val sensorState = sensorFusion.snapshot()
                    val sensorLabel = when {
                        sensorState.isMoving -> " · telefon hareketli"
                        sensorState.lightSampleAgeMs <= 10_000L &&
                            sensorState.ambientLux != null && sensorState.ambientLux < 8f -> " · düşük ortam ışığı"
                        sensorState.isNearObject -> " · yakınlık uyarısı"
                        else -> ""
                    }
                    val attentionLine = when {
                        attention.people.isEmpty() -> "Dikkat: yüz algılanmadı" 
                        attention.ownerTrackId == null && attention.unassignedLooking > 0 ->
                            "Dikkat: ekrana yönelen kişi var · kullanıcı henüz doğrulanmadı"
                        attention.otherPeopleLooking > 0 ->
                            "Gizlilik: başka kişi ekrana yöneliyor"
                        attention.ownerTrackId == null ->
                            "Dikkat: kişi takibi · kullanıcı doğrulaması bekleniyor"
                        else -> "Dikkat: " + attention.people.size + " kişi · diğer bakış: yok"
                    } + (if (sideGazeCount > 0) " · yan bakış: " + sideGazeCount else "") + sensorLabel
                    // Stabilize each face independently. The global Rust evaluator
                    // intentionally abstains on multi-face frames; the per-face path
                    // supplies the owner decision without mixing people together.
                    val attentionByFaceIndex = attention.people.associateBy { it.faceIndex }
                    val faceIdentityDistances = frame.faceObservations.map { observation ->
                        identityEngine.faceIdentityDistance(observation.identityDescriptor)
                    }
                    val decisionsByFaceIndex = frame.faceObservations.mapIndexed { index, _ ->
                        val tracked = attentionByFaceIndex[index]
                        val rawCandidate = faceIdentityCandidates.getOrNull(index)
                            ?: NativeIdentityEngine.DECISION_UNKNOWN
                        // A non-owner is only called STRANGER after sustained screen-facing
                        // gaze. Looking away, uncertain gaze or missing gaze evidence remains UNKNOWN.
                        // A confirmed USER stays USER regardless of gaze. Every other
                        // face becomes STRANGER only after sustained screen-facing gaze;
                        // this includes faces whose identity distance is ambiguous.
                        val candidate = ScreenPrivacyDecisionPolicy.resolve(
                            rawIdentityDecision = rawCandidate,
                            attentionState = tracked?.state
                        )
                        // Do not make face identity dependent on gaze-track creation. A
                        // stable per-frame slot is a fallback while the attention tracker
                        // acquires a track for a newly visible face.
                        val trackId = tracked?.trackId ?: (Long.MIN_VALUE + index.toLong() + 1L)
                        identityDecisionStabilizer.update(trackId, candidate, frameTimestampMs)
                    }
                    val hasConfirmedUser = decisionsByFaceIndex.any {
                        it == NativeIdentityEngine.DECISION_USER
                    }
                    val confirmedStrangerCount = decisionsByFaceIndex.count {
                        it == NativeIdentityEngine.DECISION_STRANGER
                    }
                    val displayDecision = when {
                        hasConfirmedUser -> NativeIdentityEngine.DECISION_USER
                        confirmedStrangerCount > 0 -> NativeIdentityEngine.DECISION_STRANGER
                        frame.faceCount == 1 -> decisionsByFaceIndex.singleOrNull()
                            ?: NativeIdentityEngine.DECISION_UNKNOWN
                        else -> NativeIdentityEngine.DECISION_UNKNOWN
                    }
                    val label = when {
                        !identityEngine.isEnrolled ->
                            "UNKNOWN · Iris ID kaydı bekleniyor"
                        hasConfirmedUser && confirmedStrangerCount > 0 ->
                            "USER · ayrıca " + confirmedStrangerCount + " STRANGER"
                        hasConfirmedUser && frame.faceCount > 1 ->
                            "USER · çoklu kişi arasında eşleşti"
                        displayDecision == NativeIdentityEngine.DECISION_USER ->
                            "USER · yüz profili eşleşti"
                        displayDecision == NativeIdentityEngine.DECISION_STRANGER ->
                            "STRANGER · yüz profili eşleşmedi"
                        frame.faceCount > 1 ->
                            "UNKNOWN · yüz profilleri karşılaştırılıyor"
                        evaluation.faceContinuity ->
                            "UNKNOWN · yüz eşleşmesi yeniden doğrulanıyor"
                        else -> "UNKNOWN · yüz verisi yeterince net değil"
                    }

                    val now = System.currentTimeMillis()
                    val signature = displayDecision.toString() + ":" +
                        evaluation.leftDecision.toString() + ":" + evaluation.rightDecision.toString()
                    val shouldLog = identityEngine.isEnrolled && (
                        signature != lastLoggedSignature ||
                            now - lastLoggedAt >= 5_000L ||
                            evaluation.learned
                    )
                    if (shouldLog) {
                        logRepository.add(
                            DecisionLogEntry(
                                id = "",
                                timestampMs = now,
                                decision = displayDecision,
                                leftDecision = evaluation.leftDecision,
                                rightDecision = evaluation.rightDecision,
                                leftSimilarity = evaluation.leftSimilarity,
                                rightSimilarity = evaluation.rightSimilarity,
                                leftQuality = left?.qualityScore ?: 0f,
                                rightQuality = right?.qualityScore ?: 0f,
                                learned = evaluation.learned,
                                reason = quality.messageTr,
                                learningElapsedMs = evaluation.learningElapsedMs
                            )
                        )
                        lastLoggedSignature = signature
                        lastLoggedAt = now
                    }

                    val leftQuality = left?.let { String.format(Locale.US, "%.2f", it.qualityScore) } ?: "yok"
                    val rightQuality = right?.let { String.format(Locale.US, "%.2f", it.qualityScore) } ?: "yok"
                    val qualityLine = quality.messageTr +
                        " · Yüz: " + frame.faceCount +
                        " · Göz: " + frame.eyes.size +
                        " · Sol kalite: " + leftQuality +
                        " · Sağ kalite: " + rightQuality

                    // Decide once per tracked person; all eye markers for that
                    // person receive the same fused eye+face result. If iris landmarks
                    // are absent, keep a label at the estimated eye line.
                    val markers = frame.faceObservations.mapIndexed { index, observation ->
                        val decision = decisionsByFaceIndex.getOrElse(index) {
                            NativeIdentityEngine.DECISION_UNKNOWN
                        }
                        val rawCandidate = faceIdentityCandidates.getOrElse(index) {
                            NativeIdentityEngine.DECISION_UNKNOWN
                        }
                        val tracked = attentionByFaceIndex[index]
                        val identityLabel = when (decision) {
                            NativeIdentityEngine.DECISION_USER -> "USER"
                            NativeIdentityEngine.DECISION_STRANGER -> "STRANGER"
                            else -> "UNKNOWN"
                        }
                        val candidateLabel = when (rawCandidate) {
                            NativeIdentityEngine.DECISION_USER -> "USER"
                            NativeIdentityEngine.DECISION_STRANGER -> "STRANGER"
                            else -> "UNKNOWN"
                        }
                        val gazeLabel = when (tracked?.state) {
                            com.nevruz.edelweiss.iap.core.vision.AttentionState.EXEMPT -> "KULLANICI · BAKIŞ ATLANDI"
                            com.nevruz.edelweiss.iap.core.vision.AttentionState.LOOKING -> "BAKIYOR"
                            com.nevruz.edelweiss.iap.core.vision.AttentionState.NOT_LOOKING -> "BAKMIYOR"
                            else -> "BAKIŞ BELİRSİZ"
                        }
                        val distanceLabel = faceIdentityDistances.getOrNull(index)?.let {
                            String.format(Locale.US, "Δ %.3f", it)
                        } ?: "Δ —"
                        val detail = "$distanceLabel · aday $candidateLabel · $gazeLabel"
                        if (observation.eyes.isNotEmpty()) {
                            observation.eyes.map { eye ->
                                EyeOverlayMarker(
                                    x = eye.x,
                                    y = eye.y,
                                    frameWidth = frame.frameWidth,
                                    frameHeight = frame.frameHeight,
                                    decision = decision,
                                    label = identityLabel,
                                    detail = detail
                                )
                            }
                        } else {
                            listOf(
                                EyeOverlayMarker(
                                    x = observation.attention.centerX,
                                    y = (observation.attention.centerY -
                                        observation.attention.height * 0.18f).coerceIn(0f, 1f),
                                    frameWidth = frame.frameWidth,
                                    frameHeight = frame.frameHeight,
                                    decision = decision,
                                    label = identityLabel,
                                    detail = detail
                                )
                            )
                        }
                    }.flatten()

                    if (enrollmentOnly && cameraLensFacing == CameraSelector.LENS_FACING_BACK) {
                        val spokenPrompt = if (captureStage == "IRIS") {
                            when (quality) {
                                IrisCaptureQuality.NO_FACE -> "Yüzünüzü arka kameranın görüş alanına getirin."
                                IrisCaptureQuality.MULTIPLE_FACES -> "Kadrajda yalnızca bir kişi bulunsun."
                                IrisCaptureQuality.TOO_DARK -> "Daha aydınlık bir ortama geçin."
                                IrisCaptureQuality.BLURRY -> "Telefonu sabit tutun ve netliğin oturmasını bekleyin."
                                IrisCaptureQuality.IRIS_TOO_SMALL -> "Gözler kamerada yeterince büyük değil. Biraz yaklaşın."
                                IrisCaptureQuality.SINGLE_EYE_READY -> "Tek göz algılandı. İki gözünüzü de kadraja getirin."
                                IrisCaptureQuality.READY -> "Gözler net algılandı. Kıpırdamayın; otomatik çekim birazdan yapılacak."
                                else -> "Gözlerinizi kameraya yöneltin. Görüntü yeterince net olduğunda otomatik çekim yapılacak."
                            }
                        } else {
                            poseTracker.guidance(frame.attentionFaces.singleOrNull())
                        }
                        val speechNow = android.os.SystemClock.elapsedRealtime()
                        if (spokenPrompt != lastSpokenPrompt && speechNow - lastSpokenPromptAt >= 1_400L) {
                            lastSpokenPrompt = spokenPrompt
                            lastSpokenPromptAt = speechNow
                            activity.runOnUiThread {
                                speechEngine.speak(
                                    spokenPrompt,
                                    TextToSpeech.QUEUE_FLUSH,
                                    null,
                                    "iap-enrollment-guidance"
                                )
                            }
                        }
                    }

                    activity.runOnUiThread {
                        if (enrollmentOnly) {
                            val poseGuidance = poseTracker.guidance(frame.attentionFaces.singleOrNull())
                            val poseReady = poseGuidance.startsWith("Açı uygun.") ||
                                poseGuidance.startsWith("Ön açı uygun.")
                            // The preview is only a trigger. High-resolution still analysis
                            // decides whether the iris sample is usable; do not block capture
                            // on strict low-resolution preview quality thresholds.
                            val captureReady = if (captureStage == "IRIS") {
                                frame.faceCount == 1
                            } else {
                                frame.faceCount == 1 && poseReady
                            }
                            if (captureReady && !captureInFlight) {
                                autoCaptureReadyFrames++
                                val captureNow = SystemClock.elapsedRealtime()
                                if (autoCaptureReadyFrames >= 3 && captureNow - lastAutoCaptureAt >= 2_200L) {
                                    captureInFlight = true
                                    captureCallbackStarted = false
                                    captureImageReceived = false
                                    lastAutoCaptureAt = captureNow
                                    autoCaptureReadyFrames = 0
                                    highResolutionCaptureStatus = if (
                                        cameraLensFacing == CameraSelector.LENS_FACING_FRONT
                                    ) "Ekran ışığı açık · net görüntü bekleniyor…" else "Otomatik yüksek detaylı çekim…"
                                    if (cameraLensFacing == CameraSelector.LENS_FACING_FRONT) {
                                        screenFlashVisible = true
                                        enrollmentScope.launch {
                                            // Let the white Compose panel illuminate the face without
                                            // changing Window brightness or disturbing camera preview.
                                            delay(320L)
                                            highResolutionCaptureRequest++
                                            scheduleCaptureWatchdog(highResolutionCaptureRequest)
                                        }
                                    } else {
                                        highResolutionCaptureRequest++
                                        scheduleCaptureWatchdog(highResolutionCaptureRequest)
                                    }
                                }
                            } else if (!captureInFlight) {
                                autoCaptureReadyFrames = 0
                            }
                        }
                        enrollmentProgress = count
                        isCollecting = identityEngine.isCollectingEnrollment
                        frameStatus = qualityLine + " · " + attentionLine
                        latestCalibrationObservation = frame.attentionFaces.singleOrNull()
                        attentionStatus = attentionLine
                        identityStatus = if (isCollecting) {
                            if (count >= 10) {
                                "KAYIT HAZIR · " + count + " yüz + göz örneği"
                            } else {
                                "KAYIT · " + count + "/10 kaliteli yüz + göz örneği"
                            }
                        } else label
                        eyeMarkers = markers
                        enrolled = identityEngine.isEnrolled
                        onEnrollmentChanged(enrolled)
                        if (shouldLog) onLogChanged()
                        cameraError = null
                    }
                },
                onHighResolutionCapture = { bitmap ->
                    val stageForCapture = captureStage
                    enrollmentScope.launch(Dispatchers.Default) {
                        var processingStage = "MediaPipe iris/yüz analizi"
                        try {
                            withContext(Dispatchers.Main) {
                                highResolutionCaptureStatus =
                                    "MediaPipe analiz ediyor · ${bitmap.width}×${bitmap.height} görüntü"
                            }
                            val analysisStartedAt = SystemClock.elapsedRealtime()
                            val imageAnalyzer = stillAnalyzer
                                ?: throw IllegalStateException("Görüntü analiz motoru henüz hazır değil.")
                            val stillFrame = imageAnalyzer.analyzeStillImage(
                                bitmap,
                                includeEyeAuxiliaryFeatures = stageForCapture != "IRIS"
                            )
                            val analysisDuration = SystemClock.elapsedRealtime() - analysisStartedAt
                            if (stillFrame == null || stillFrame.faceCount != 1) {
                                withContext(Dispatchers.Main) {
                                    highResolutionCaptureStatus = "Tek ve net bir yüz algılanamadı. Kamerayı yeniden hizala."
                                }
                            } else if (stageForCapture == "IRIS") {
                                withContext(Dispatchers.Main) {
                                    highResolutionCaptureStatus =
                                        "MediaPipe tamamlandı · ${stillFrame.faceCount} yüz · ${stillFrame.eyes.size} iris noktası · ${analysisDuration} ms"
                                }
                                processingStage = "İris doku çıkarımı"
                                val descriptors = IrisTextureEngine.extract(bitmap, stillFrame)
                                if (descriptors.isEmpty()) {
                                    val eyeDiagnostics = stillFrame.eyes.joinToString(" · ") { eye ->
                                        "Göz ${eye.side + 1}: ${eye.diameterPx.toInt()} px / kalite ${
                                            String.format(Locale.US, "%.2f", eye.qualityScore)
                                        }"
                                    }.ifEmpty { "MediaPipe iris noktası üretmedi" }
                                    val rejectionReason = when {
                                        stillFrame.eyes.isEmpty() ->
                                            "478 noktalı iris verisi alınamadı."
                                        stillFrame.eyes.all {
                                            it.diameterPx < IrisTextureEngine.MIN_IRIS_DIAMETER_PX
                                        } ->
                                            "İris görüntüsü minimum ${IrisTextureEngine.MIN_IRIS_DIAMETER_PX.toInt()} px değerinden küçük."
                                        else ->
                                            "Doku kontrastı veya netlik eşiği geçilemedi."
                                    }
                                    withContext(Dispatchers.Main) {
                                        highResolutionCaptureStatus =
                                            "İris kaydedilemedi · $eyeDiagnostics · $rejectionReason"
                                    }
                                } else {
                                    withContext(Dispatchers.Main) {
                                        highResolutionCaptureStatus =
                                            "İris dokusu çıkarıldı · ${descriptors.size} göz örneği · şifreli kayıt yapılıyor…"
                                    }
                                    processingStage = "AES-GCM şifreli biyometrik kayıt"
                                    val previousCounts = biometricStore.irisCount(0) to biometricStore.irisCount(1)
                                    val counts = biometricStore.addIrisDescriptors(descriptors)
                                    val addedDistinctSamples =
                                        counts.first > previousCounts.first || counts.second > previousCounts.second
                                    withContext(Dispatchers.Main) {
                                        highResolutionCaptureStatus = if (addedDistinctSamples) {
                                            "İris örneği kaydedildi · sol ${counts.first}/5 · sağ ${counts.second}/5 · ${bitmap.width}×${bitmap.height}"
                                        } else {
                                            "Bu göz örneği önceki kayıtla çok benziyor. Başınızı az miktarda değiştirip tekrar çekin."
                                        }
                                        if (counts.first >= 5 && counts.second >= 5) {
                                            captureStage = "FACE"
                                            speechEngine.speak(
                                                "Iris ID örnekleri alındı. Şimdi yüz açılarını kaydediyoruz.",
                                                TextToSpeech.QUEUE_FLUSH,
                                                null,
                                                "iap-iris-complete"
                                            )
                                        }
                                        if (addedDistinctSamples) {
                                            val vibrator = context.getSystemService(Vibrator::class.java)
                                            if (vibrator?.hasVibrator() == true) {
                                                vibrator.vibrate(VibrationEffect.createOneShot(55L, 90))
                                            }
                                        }
                                    }
                                }
                            } else {
                                // Face-pose enrollment needs a stable face descriptor,
                                // not two simultaneously READY iris ROIs.
                                val observation = stillFrame.faceObservations.singleOrNull()?.attention
                                val descriptor = stillFrame.faceObservations.singleOrNull()?.identityDescriptor
                                val result = poseTracker.record(observation, descriptor)
                                if (result.accepted && result.target.key == "front" &&
                                    identityEngine.isCollectingEnrollment &&
                                    identityEngine.enrollmentSampleCount < 10
                                ) {
                                    identityEngine.collectEnrollmentFrame(stillFrame, enforceCameraInterval = false)
                                }
                                withContext(Dispatchers.Main) {
                                    poseProgressRevision++
                                    enrollmentProgress = identityEngine.enrollmentSampleCount
                                    highResolutionCaptureStatus = if (result.accepted) {
                                        "${result.message} · ${bitmap.width}×${bitmap.height}"
                                    } else result.message
                                    if (result.accepted) {
                                        val vibrator = context.getSystemService(Vibrator::class.java)
                                        if (vibrator?.hasVibrator() == true) {
                                            vibrator.vibrate(VibrationEffect.createOneShot(55L, 90))
                                        }
                                    }
                                }
                            }
                        } catch (error: Exception) {
                            withContext(Dispatchers.Main) {
                                highResolutionCaptureStatus =
                                    "$processingStage başarısız: ${error.localizedMessage ?: error.javaClass.simpleName}"
                            }
                        } finally {
                            if (!bitmap.isRecycled) bitmap.recycle()
                            withContext(Dispatchers.Main) {
                                captureInFlight = false
                                captureCallbackStarted = false
                                captureImageReceived = false
                                screenFlashVisible = false
                            }
                        }
                    }
                },
                onCaptureStarted = {
                    activity.runOnUiThread {
                        captureCallbackStarted = true
                        highResolutionCaptureStatus = "Kamera fotoğraf kaydını başlatıyor…"
                    }
                },
                onCaptureFileSaved = { width, height ->
                    activity.runOnUiThread {
                        captureImageReceived = true
                        highResolutionCaptureStatus =
                            "Fotoğraf dosyası alındı · ${width}×${height} · görüntü belleğe aktarılıyor…"
                    }
                },
                onCaptureImageReady = { width, height ->
                    activity.runOnUiThread {
                        highResolutionCaptureStatus =
                            "Fotoğraf belleğe alındı · ${width}×${height} · MediaPipe iris analizi başlıyor…"
                    }
                },
                onCaptureError = { error ->
                    activity.runOnUiThread {
                        captureInFlight = false
                        captureCallbackStarted = false
                        captureImageReceived = false
                        screenFlashVisible = false
                        highResolutionCaptureStatus = error.localizedMessage ?: "Yüksek çözünürlüklü çekim başarısız."
                    }
                },
                onCameraError = { error ->
                    activity.runOnUiThread {
                        cameraError = error.localizedMessage ?: "Kamera veya analiz başlatılamadı."
                        captureInFlight = false
                        captureCallbackStarted = false
                        captureImageReceived = false
                        screenFlashVisible = false
                    }
                }
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(28.dp)
                ) {
                    Text(
                        if (enrollmentOnly) "Iris ID kurulumu için ön kamera izni gerekiyor." else "Göz analizi için ön kamera izni gerekiyor.",
                        color = palette.text,
                        style = MaterialTheme.typography.titleMedium
                    )
                    ActionButton("Kamerayı başlat") {
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                }
            }
        }

        // Front-camera screen flash: a solid white panel illuminates the face
        // without washing out the live camera preview itself.
        if (screenFlashVisible && cameraLensFacing == CameraSelector.LENS_FACING_FRONT) {
            Box(
                Modifier.align(Alignment.TopCenter)
                    .padding(top = 76.dp)
                    .fillMaxWidth(0.78f)
                    .height(112.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White)
            )
        }

        // First-run setup keeps the camera visible with a compact identity header.
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .liquidGlassSurface(
                    shape = RoundedCornerShape(18.dp),
                    tint = palette.surface.copy(alpha = 0.66f),
                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f),
                    blurRadius = 24.dp
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (enrollmentOnly) "IRIS ID · İLK KURULUM"
                    else if (cameraGranted) "IAP · ÇOKLU KİŞİ ANALİZİ" else "IAP · KAMERA BEKLENİYOR",
                    color = palette.text,
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    if (enrollmentOnly) "Bu cihazın sahibini tanımla"
                    else if (cameraGranted) attentionStatus else "UNKNOWN · kamera başlatılmadı",
                    color = if (enrollmentOnly) MaterialTheme.colorScheme.primary else when {
                        identityStatus.startsWith("USER") -> MaterialTheme.colorScheme.tertiary
                        identityStatus.startsWith("STRANGER") -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.secondary
                    },
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
            if (enrollmentOnly) {
                Text(
                    "${enrollmentProgress.coerceAtMost(10)}/10",
                    color = palette.text,
                    style = MaterialTheme.typography.labelLarge
                )
            } else {
                IconButton(onClick = onSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Ayarlar", tint = Color.White)
                }
            }
        }

        if (!enrollmentOnly && calibrationTargetIndex in calibrationTargets.indices) {
            val target = calibrationTargets[calibrationTargetIndex]
            Box(
                Modifier.offset(
                    x = (maxWidth * target.first - 14.dp).coerceIn(0.dp, maxWidth - 28.dp),
                    y = (maxHeight * target.second - 14.dp).coerceIn(0.dp, maxHeight - 28.dp)
                ).size(28.dp).border(3.dp, Color(0xFF7CE7FF), CircleShape)
                    .background(Color(0x557CE7FF), CircleShape)
            )
        }

        if (!enrollmentOnly) {
        // Her iris noktasının hemen üzerinde kendi USER / STRANGER / UNKNOWN etiketi.
        eyeMarkers.forEach { marker ->
            val imageAspect = marker.frameWidth.toFloat() /
                marker.frameHeight.coerceAtLeast(1).toFloat()
            val visibleWidthFraction = (viewportAspect / imageAspect).coerceIn(0.01f, 1f)
            val mirroredX = 1f - marker.x
            val visibleX = (
                (mirroredX - (1f - visibleWidthFraction) / 2f) / visibleWidthFraction
            ).coerceIn(0.06f, 0.94f)
            val visibleY = marker.y.coerceIn(0.08f, 0.92f)
            val decisionText = when (marker.decision) {
                NativeIdentityEngine.DECISION_USER -> "USER"
                NativeIdentityEngine.DECISION_STRANGER -> "STRANGER"
                else -> "UNKNOWN"
            }
            val markerColor = when (marker.decision) {
                NativeIdentityEngine.DECISION_USER -> Color(0xFF65E69A)
                NativeIdentityEngine.DECISION_STRANGER -> Color(0xFFFF6F75)
                else -> Color(0xFFFFC96B)
            }
            Column(
                modifier = Modifier.offset(
                    x = (maxWidth * visibleX - 52.dp).coerceIn(0.dp, maxWidth - 104.dp),
                    y = (maxHeight * visibleY - 46.dp).coerceIn(54.dp, maxHeight - 100.dp)
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Column(
                    modifier = Modifier.clip(RoundedCornerShape(14.dp))
                        .background(Color(0xDD101820))
                        .border(1.dp, markerColor.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        marker.label,
                        color = markerColor,
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        marker.detail,
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 9.sp,
                        maxLines = 1
                    )
                }
                Box(
                    Modifier.size(12.dp).border(2.dp, markerColor, CircleShape)
                )
            }
        }

        }

        cameraError?.let {
            Text(
                it,
                Modifier.align(Alignment.TopCenter).padding(top = 92.dp)
                    .liquidGlassSurface(
                    shape = RoundedCornerShape(12.dp),
                    tint = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.88f),
                    borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                    blurRadius = 16.dp
                )
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }

        if (enrollmentOnly) {
            if (captureStage == "FACE") {
                val poseTarget = poseTracker.nextTarget()
                val facePoseProgress = poseTracker.counts().values.sum()
                val facePoseTotal = BiometricEnrollmentStore.FACE_POSE_BUCKETS.size *
                    BiometricEnrollmentStore.REQUIRED_POSE_SAMPLES
                val setupStatus = when {
                    !cameraGranted -> "Kamera izni gerekli."
                    captureInFlight -> "Yüz yönü taranıyor…"
                    highResolutionCaptureStatus.contains("başarısız", ignoreCase = true) ||
                        highResolutionCaptureStatus.contains("algılanamadı", ignoreCase = true) ||
                        highResolutionCaptureStatus.contains("kaydedilemedi", ignoreCase = true) ->
                        "Yüzünü biraz daha ortala ve tekrar dene."
                    poseTarget == null -> "Yüz kurulumu tamamlandı."
                    else -> "Oku takip ederek başını hafifçe çevir."
                }
                val canCompleteFaceSetup = cameraGranted && poseTracker.isComplete() &&
                    (identityEngine.isEnrolled || identityEngine.enrollmentSampleCount >= 10)
                FaceEnrollmentOverlay(
                    poseKey = poseTarget?.key ?: "front",
                    lensFacing = cameraLensFacing,
                    onSelectFront = { onCameraLensFacingChange(CameraSelector.LENS_FACING_FRONT) },
                    onSelectBack = { onCameraLensFacingChange(CameraSelector.LENS_FACING_BACK) },
                    poseLabel = poseTarget?.label ?: "Tamamlandı",
                    progress = facePoseProgress,
                    total = facePoseTotal,
                    isLandscape = isLandscape,
                    isCapturing = captureInFlight,
                    status = setupStatus,
                    cameraGranted = cameraGranted,
                    canComplete = canCompleteFaceSetup,
                    onGrantCamera = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onComplete = {
                        val identitySaved = identityEngine.isEnrolled || identityEngine.finishEnrollment()
                        if (identitySaved) {
                            enrolled = true
                            isCollecting = false
                            enrollmentProgress = 0
                            onEnrollmentChanged(true)
                            identityStatus = "USER · Iris ID ve Face ID kayıtları tamamlandı"
                            onEnrollmentCompleted()
                        } else {
                            identityStatus = "Ön yüz örnekleri tamamlanamadı. Yüzünüzü karşıya çevirip kameraya sabit tutun."
                        }
                    }
                )
            } else {
                val irisProgress = biometricStore.irisCount(0) + biometricStore.irisCount(1)
                val irisStatus = when {
                    !cameraGranted -> "Kamera izni gerekli."
                    captureInFlight -> "Göz örneği alınıyor…"
                    highResolutionCaptureStatus.contains("kaydedildi", ignoreCase = true) -> "Örnek kaydedildi."
                    highResolutionCaptureStatus.contains("benzer", ignoreCase = true) -> "Başını hafifçe değiştir."
                    highResolutionCaptureStatus.contains("kaydedilemedi", ignoreCase = true) -> "Daha aydınlık ve net bir görüntü dene."
                    highResolutionCaptureStatus.contains("algılanamadı", ignoreCase = true) -> "Yüzünü kameranın ortasına getir."
                    else -> "Yüzünü kameraya ortala, iki gözün görünsün."
                }
                IrisEnrollmentOverlay(
                    progress = irisProgress.coerceAtMost(10),
                    status = irisStatus,
                    cameraGranted = cameraGranted,
                    isCapturing = captureInFlight,
                    isLandscape = isLandscape,
                    lensFacing = cameraLensFacing,
                    cameraError = cameraError,
                    onGrantCamera = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onSelectFront = {
                        onCameraLensFacingChange(CameraSelector.LENS_FACING_FRONT)
                        speechEngine.speak("Ön kamera.", TextToSpeech.QUEUE_FLUSH, null, "iap-camera-mode")
                    },
                    onSelectBack = {
                        onCameraLensFacingChange(CameraSelector.LENS_FACING_BACK)
                        speechEngine.speak(
                            "Arka kamerayı kullan. Telefonu yüzünüze çevirin.",
                            TextToSpeech.QUEUE_FLUSH,
                            null,
                            "iap-camera-mode"
                        )
                    }
                )
            }
        } else {
        // Alt kontrol kartı kompakt tutulur; kamera arka planda tam ekran kalır.
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(horizontal = 14.dp)
                .padding(bottom = if (calibrationTargetIndex in calibrationTargets.indices) 24.dp else 100.dp)
                .heightIn(max = if (isLandscape) 132.dp else 360.dp)
                .verticalScroll(rememberScrollState())
                .liquidGlassSurface(
                    shape = RoundedCornerShape(22.dp),
                    tint = palette.surface.copy(alpha = 0.76f),
                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f),
                    blurRadius = 26.dp
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (cameraGranted) {
                if (!enrolled) {
                    ActionButton(
                        if (!isCollecting) "Iris ID kaydını başlat"
                        else if (enrollmentProgress >= 10) "Kaydı tamamla · " + enrollmentProgress + "/10"
                        else "Kaliteli örnek bekleniyor · " + enrollmentProgress + "/10"
                    ) {
                        if (!isCollecting) {
                            identityEngine.beginEnrollment()
                            isCollecting = true
                            enrollmentProgress = 0
                            identityStatus = "KAYIT · kaliteli göz örnekleri bekleniyor"
                        } else if (identityEngine.finishEnrollment()) {
                            enrolled = true
                            isCollecting = false
                            enrollmentProgress = 0
                            onEnrollmentChanged(true)
                            identityStatus = "USER · sol ve sağ göz profilleri kaydedildi"
                        } else {
                            identityStatus = "UNKNOWN · yüz ve iki gözden 10 kaliteli örnek gerekli (" +
                                enrollmentProgress + "/10)"
                        }
                    }
                    if (isCollecting) {
                        TextButton(onClick = {
                            identityEngine.cancelEnrollment()
                            isCollecting = false
                            enrollmentProgress = 0
                            identityStatus = "UNKNOWN · Iris ID kaydı iptal edildi"
                        }) { Text("Kaydı iptal et", color = Color.White.copy(alpha = 0.8f)) }
                    }
                } else {
                    Text(
                        if (identityEngine.hasFaceIdentityProfile) {
                            "Kişi bazlı yüz + göz karşılaştırması etkin"
                        } else {
                            "Eski profil · yüz verisi yok · yeniden kayıt gerekli"
                        },
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Text(
                    frameStatus,
                    color = Color.White.copy(alpha = 0.68f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2
                )
                Text(
                    "Deneysel RGB profilidir; güvenlik amaçlı biyometrik doğrulama değildir.",
                    color = Color.White.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
                Text(
                    if (calibrationTargetIndex in calibrationTargets.indices) {
                        "Kalibrasyon noktası " + (calibrationTargetIndex + 1) + "/9 · hedefe bakıp örnek kaydet"
                    } else calibrationStatus,
                    color = Color(0xFF9EDFF5),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        calibrationSamples = emptyList()
                        calibrationTargetIndex = 0
                        gazeCalibrationProfile = null
                        calibrationStatus = "Kalibrasyon başladı · 9 hedef"
                    }) {
                        Text("Bakış kalibrasyonu", color = Color(0xFF9EDFF5))
                    }
                    if (calibrationTargetIndex in calibrationTargets.indices) {
                        TextButton(onClick = {
                            val observation = latestCalibrationObservation
                            val horizontal = listOfNotNull(
                                observation?.leftEyeHorizontalOffset,
                                observation?.rightEyeHorizontalOffset
                            )
                            val vertical = listOfNotNull(
                                observation?.leftEyeVerticalOffset,
                                observation?.rightEyeVerticalOffset
                            )
                            if (observation == null || horizontal.isEmpty() || vertical.isEmpty()) {
                                calibrationStatus = "Göz verisi yetersiz · yüzü kameraya çevir"
                            } else {
                                val target = calibrationTargets[calibrationTargetIndex]
                                val sample = GazeCalibrationSample(
                                    headYawProxy = observation.headYawProxy.toDouble(),
                                    headPitchProxy = observation.headPitchProxy.toDouble(),
                                    eyeHorizontalOffset = horizontal.average().toDouble(),
                                    eyeVerticalOffset = vertical.average().toDouble(),
                                    targetX = target.first.toDouble(),
                                    targetY = target.second.toDouble()
                                )
                                calibrationSamples = calibrationSamples + sample
                                val next = calibrationTargetIndex + 1
                                if (next >= calibrationTargets.size) {
                                    val fitted = gazeCalibrationEngine.fit(calibrationSamples)
                                    if (fitted != null) {
                                        gazeCalibrationProfile = fitted
                                        calibrationTargetIndex = -1
                                        calibrationStatus = "Kalibrasyon tamamlandı · RMS " +
                                            String.format(Locale.US, "%.3f", fitted.residualRms)
                                    } else {
                                        calibrationTargetIndex = -1
                                        calibrationStatus = "Kalibrasyon başarısız · örnekleri yenileyip tekrar dene"
                                    }
                                } else {
                                    calibrationTargetIndex = next
                                    calibrationStatus = "Örnek kaydedildi · " + (next + 1) + "/9"
                                }
                            }
                        }) {
                            Text("Örnek kaydet", color = Color.White)
                        }
                    }
                }
                TextButton(onClick = {
                    calibrationTargetIndex = -1
                    cameraGranted = false
                    eyeMarkers = emptyList()
                    frameStatus = "Kamera durduruldu."
                    identityStatus = "UNKNOWN · kamera durduruldu"
                }) {
                    Text("Kamerayı durdur", color = Color.White)
                }
            } else {
                Text("Kamera kapalı", color = Color.White)
                ActionButton("Kamerayı başlat") {
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                }
            }
                if (!enrolled) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .liquidGlassSurface(
                                shape = RoundedCornerShape(14.dp),
                                tint = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.76f),
                                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f),
                                blurRadius = 18.dp
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "Seçtiğiniz görseller yalnızca telefonunuzda analiz edilir. Gerekli göz verileri çıkarıldıktan sonra uygulamadaki geçici görüntü verileri bellekten serbest bırakılır. Fotoğraflar kopyalanmaz, uygulamada saklanmaz veya sunucuya gönderilmez; orijinal fotoğraflar galerinizde kalır.",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    TextButton(
                        enabled = !isImportingImages,
                        onClick = {
                            imagePickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    ) {
                        Text(
                            if (isImportingImages) "Fotoğraflar işleniyor…" else "Farklı açılardan fotoğraf ekle",
                            color = Color(0xFF9EDFF5)
                        )
                    }
                    Text(
                        imageImportStatus,
                        color = Color.White.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 2
                    )
                    Text(
                        "Önden, hafif sağ/sol ve hafif yukarı/aşağı açılardan; iki gözün de net göründüğü fotoğrafları seç.",
                        color = Color.White.copy(alpha = 0.58f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 2
                    )
                }
        }
        }
    }
}
