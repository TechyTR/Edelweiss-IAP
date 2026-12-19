package com.nevruz.edelweiss.iap.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.border
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.nevruz.edelweiss.iap.core.camera.FrontCameraPreview
import com.nevruz.edelweiss.iap.core.vision.IrisCaptureQuality
import com.nevruz.edelweiss.iap.core.vision.IrisCaptureQualityEvaluator
import com.nevruz.edelweiss.iap.core.vision.IrisFrameResult
import com.nevruz.edelweiss.iap.core.vision.NativeIdentityEngine
import java.util.Locale
import kotlin.math.sqrt

private enum class IapPage { HOME, TEST, IRIS_ID, PRIVACY, SETTINGS, THEMES }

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

private enum class IapVisualTheme(val title: String, val description: String) {
    STANDARD("Standard", "Mevcut koyu arayüz"),
    FROSTED_GLASS("Frosted Glass", "Yarı saydam, buzlu cam yüzeyler"),
    MATERIAL_DESIGN("Material Design", "Material 3 yüzeyleri ve vurgu renkleri");

    val palette: IapPalette
        get() = when (this) {
            STANDARD -> IapPalette(
                Color(0xFF171717), Color(0xFF117800), Color(0xFF252525), Color(0xFF484848),
                Color(0xFFF5F5F5), Color(0xFFB5B5B5), Color(0xFF67CDFF),
                Color(0xFF718ED7), Color(0xFF5767F9)
            )
            FROSTED_GLASS -> IapPalette(
                Color(0xFF101820), Color(0xFF183B3A), Color(0xAA263746), Color(0x99566C7C),
                Color(0xFFF5FAFF), Color(0xFFC2D0DC), Color(0xFF8DDCFF),
                Color(0xFFB5A7FF), Color(0xFF526FAD), glass = true
            )
            MATERIAL_DESIGN -> IapPalette(
                Color(0xFF10131B), Color(0xFF173B32), Color(0xFF202735), Color(0xFF303D50),
                Color(0xFFF1F3FA), Color(0xFFBBC5D6), Color(0xFFB8C7FF),
                Color(0xFF9CCAFF), Color(0xFF526A9B)
            )
        }

    companion object {
        fun fromStored(value: String?): IapVisualTheme =
            entries.firstOrNull { it.name == value } ?: STANDARD
    }
}

private val LocalIapPalette = staticCompositionLocalOf {
    IapVisualTheme.STANDARD.palette
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val identityEngine = remember { NativeIdentityEngine() }
            var page by remember { mutableStateOf(IapPage.HOME) }
            var enrolled by remember { mutableStateOf(identityEngine.isEnrolled) }
            var privacyEnabled by remember { mutableStateOf(true) }
            var visualTheme by remember {
                mutableStateOf(
                    IapVisualTheme.fromStored(
                        getSharedPreferences("iap_preferences", MODE_PRIVATE).getString("visual_theme", "STANDARD")
                    )
                )
            }
            val palette = visualTheme.palette

            DisposableEffect(identityEngine) {
                onDispose { identityEngine.close() }
            }

            CompositionLocalProvider(LocalIapPalette provides palette) {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = palette.background,
                    surface = palette.surface,
                    primary = palette.accent,
                    secondary = palette.secondary,
                    onPrimary = Color(0xFF101010),
                    onBackground = palette.text,
                    onSurface = palette.text
                )
            ) {
                when (page) {
                    IapPage.HOME -> IapHomeScreen(
                        enrolled = enrolled,
                        privacyEnabled = privacyEnabled,
                        onNavigate = { page = it }
                    )
                    IapPage.TEST -> IapTestScreen(
                        identityEngine = identityEngine,
                        onBack = { page = IapPage.HOME },
                        onSettings = { page = IapPage.SETTINGS },
                        onEnrollmentChanged = { enrolled = it }
                    )
                    IapPage.IRIS_ID -> IapInfoScreen(
                        title = "Iris ID",
                        onBack = { page = IapPage.HOME }
                    ) {
                        Text(
                            if (enrolled) "Bu oturumda bir Iris ID örneği kaydedildi."
                            else "Henüz Iris ID kaydı yok.",
                            color = palette.text,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "Kayıt ve eşleşme şu anda deneysel RGB görsel tanımlayıcıyla çalışır. " +
                                "Bu sürüm doğrulanmış iris biyometrisi veya güvenlik kimlik doğrulaması değildir.",
                            color = palette.muted
                        )
                        ActionButton("Test ekranında Iris ID kaydet") { page = IapPage.TEST }
                    }
                    IapPage.PRIVACY -> IapInfoScreen(
                        title = "Gizlilik Modu",
                        onBack = { page = IapPage.HOME }
                    ) {
                        Text(
                            "Kamera yalnızca Test ekranını açıp izin verdiğinde çalışır. " +
                                "Bu prototip arka planda gizlice kamera kullanmaz.",
                            color = palette.muted
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Gizlilik modu", color = palette.text)
                            Switch(
                                checked = privacyEnabled,
                                onCheckedChange = { privacyEnabled = it }
                            )
                        }
                        Text(
                            if (privacyEnabled) "Etkin · yerel ve kullanıcı kontrollü çalışma"
                            else "Kapalı · kamera yine yalnızca Test ekranında başlatılır",
                            color = palette.muted
                        )
                    }
                    IapPage.THEMES -> IapThemeScreen(
                        selectedTheme = visualTheme,
                        onBack = { page = IapPage.HOME },
                        onSelect = { selected ->
                            visualTheme = selected
                            getSharedPreferences("iap_preferences", MODE_PRIVATE)
                                .edit().putString("visual_theme", selected.name).apply()
                            page = IapPage.HOME
                        }
                    )
                    IapPage.SETTINGS -> IapInfoScreen(
                        title = "Ayarlar",
                        onBack = { page = IapPage.HOME }
                    ) {
                        Text("Iris Analyzer Privacy · 1.0", color = palette.text)
                        Text("Developed by Nevruz / Weiss2X", color = palette.secondary)
                        Text(
                            "Arayüz IAP UI tasarımına göre düzenlendi. Analiz özellikleri prototip aşamasındadır.",
                            color = palette.muted
                        )
                    }
                }
            }
            }
        }
    }
}


@Composable
private fun IapThemeScreen(
    selectedTheme: IapVisualTheme,
    onBack: () -> Unit,
    onSelect: (IapVisualTheme) -> Unit
) {
    val palette = LocalIapPalette.current
    Column(
        Modifier.fillMaxSize().background(palette.background).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TextButton(onClick = onBack) {
            Text("‹  Ana Menü", color = palette.muted)
        }
        Text("Temalar", color = palette.text, fontSize = 30.sp, fontWeight = FontWeight.Medium)
        Text(
            "Uygulamanın görünümünü seç. Seçimin cihazında saklanır.",
            color = palette.muted,
            style = MaterialTheme.typography.bodyMedium
        )
        IapVisualTheme.entries.forEach { theme ->
            val active = theme == selectedTheme
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (theme == IapVisualTheme.FROSTED_GLASS) theme.palette.card.copy(alpha = 0.78f) else theme.palette.card)
                    .clickable { onSelect(theme) }
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(theme.title, color = theme.palette.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    RadioButton(selected = active, onClick = { onSelect(theme) })
                }
                Text(theme.description, color = theme.palette.muted, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(theme.palette.background, theme.palette.card, theme.palette.accent, theme.palette.secondary).forEach { swatch ->
                        Box(Modifier.size(width = 42.dp, height = 10.dp).clip(RoundedCornerShape(50)).background(swatch))
                    }
                }
            }
        }
    }
}

@Composable
private fun IapHomeScreen(
    enrolled: Boolean,
    privacyEnabled: Boolean,
    onNavigate: (IapPage) -> Unit
) {
    val palette = LocalIapPalette.current
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(palette.background)
    ) {
        val h = maxHeight
        Box(
            Modifier.fillMaxWidth().height(h * 0.265f).align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to palette.accent,
                            0.48f to palette.gradientMid,
                            1f to palette.background.copy(alpha = 0f)
                        )
                    )
                )
        )

        Text(
            "Iris - 1.0",
            modifier = Modifier.align(Alignment.TopCenter).offset(y = h * 0.072f),
            color = palette.text,
            fontSize = 42.sp,
            fontWeight = FontWeight.Normal
        )
        Text(
            "Developed by Nevruz / Weiss2X",
            modifier = Modifier.align(Alignment.TopCenter).offset(y = h * 0.153f),
            color = palette.secondary,
            fontSize = 12.sp
        )

        MenuCard(
            title = "Test",
            statusColor = Color(0xFF571616),
            modifier = Modifier.align(Alignment.TopCenter).offset(y = h * 0.265f)
                .fillMaxWidth(0.90f).height(h * 0.10f)
        ) { onNavigate(IapPage.TEST) }

        MenuCard(
            title = "Iris ID",
            statusColor = if (enrolled) Color(0xFF117800) else Color(0xFF571616),
            modifier = Modifier.align(Alignment.TopCenter).offset(y = h * 0.388f)
                .fillMaxWidth(0.90f).height(h * 0.13f)
        ) { onNavigate(IapPage.IRIS_ID) }

        MenuCard(
            title = "Gizlilik Modu",
            statusColor = if (privacyEnabled) Color(0xFF117800) else Color(0xFF571616),
            modifier = Modifier.align(Alignment.TopCenter).offset(y = h * 0.546f)
                .fillMaxWidth(0.90f).height(h * 0.08f)
        ) { onNavigate(IapPage.PRIVACY) }

        MenuCard(
            title = "Temalar",
            statusColor = palette.secondary,
            modifier = Modifier.align(Alignment.TopCenter).offset(y = h * 0.755f)
                .fillMaxWidth(0.90f).height(h * 0.075f)
        ) { onNavigate(IapPage.THEMES) }

        MenuCard(
            title = "Ayarlar",
            statusColor = Color(0xFF117800),
            modifier = Modifier.align(Alignment.TopCenter).offset(y = h * 0.657f)
                .fillMaxWidth(0.90f).height(h * 0.08f)
        ) { onNavigate(IapPage.SETTINGS) }

        Row(
            modifier = Modifier.align(Alignment.TopCenter).offset(y = h * 0.846f)
                .fillMaxWidth(0.76f).height(h * 0.10f)
                .clip(RoundedCornerShape(28.dp))
                .background(palette.card)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Canvas(Modifier.size(38.dp).clickable { onNavigate(IapPage.HOME) }) {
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
            Text("Ana Menü", color = palette.muted, fontSize = 22.sp)
            Canvas(
                Modifier.size(38.dp).clickable { onNavigate(IapPage.SETTINGS) }
            ) {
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

@Composable
private fun MenuCard(
    title: String,
    statusColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalIapPalette.current
    Box(
        modifier = modifier.clip(RoundedCornerShape(19.dp))
            .background(if (palette.glass) palette.card.copy(alpha = 0.78f) else palette.card)
            .then(if (palette.glass) Modifier.border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(19.dp)) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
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
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalIapPalette.current
    Column(
        Modifier.fillMaxSize().background(palette.background).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        TextButton(onClick = onBack) { Text("‹  Ana Menü", color = palette.muted) }
        Text(title, color = palette.text, fontSize = 30.sp)
        content()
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
private fun IapTestScreen(
    identityEngine: NativeIdentityEngine,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onEnrollmentChanged: (Boolean) -> Unit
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
    var latestFeature by remember { mutableStateOf<FloatArray?>(null) }
    var canEnroll by remember { mutableStateOf(false) }
    var enrolled by remember { mutableStateOf(identityEngine.isEnrolled) }
    var identityStatus by remember { mutableStateOf("UNKNOWN · Iris ID kaydı bekleniyor.") }
    val activity = androidx.compose.ui.platform.LocalContext.current as ComponentActivity
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
        cameraError = if (granted) null else "Kamera izni verilmedi."
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(palette.testBackground)
    ) {
        val h = maxHeight
        Column(
            Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().height(h * 0.145f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.card)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text("Durum raporu", color = palette.text, style = MaterialTheme.typography.titleMedium)
                Text(
                    frameStatus,
                    color = palette.muted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 4
                )
                Text(
                    identityStatus,
                    color = when {
                        identityStatus.startsWith("USER") -> Color(0xFF8CE6A8)
                        identityStatus.startsWith("STRANGER") -> Color(0xFFFF9A90)
                        else -> Color(0xFFFFD58A)
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Box(
                Modifier.fillMaxWidth().weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.testBackground),
                contentAlignment = Alignment.Center
            ) {
                if (cameraGranted) {
                    FrontCameraPreview(
                        modifier = Modifier.fillMaxSize(),
                        onIrisFrame = { frame: IrisFrameResult ->
                            val quality = IrisCaptureQualityEvaluator.evaluate(frame)
                            val feature = averageFeatureVectors(frame.eyes.mapNotNull { it.rgbFeature })
                            val decision = if (identityEngine.isEnrolled) {
                                identityEngine.evaluate(
                                    faceCount = frame.faceCount,
                                    eyeCount = frame.eyes.size,
                                    quality = frame.lumaQualityScore,
                                    featureVector = feature
                                )
                            } else NativeIdentityEngine.DECISION_UNKNOWN

                            val label = when (decision) {
                                NativeIdentityEngine.DECISION_USER -> "USER · deneysel eşleşme"
                                NativeIdentityEngine.DECISION_STRANGER -> "STRANGER · deneysel eşleşme"
                                else -> if (identityEngine.isEnrolled) "UNKNOWN · güvenilir eşleşme yok"
                                    else "UNKNOWN · önce Iris ID kaydet"
                            }
                            val diameter = frame.eyes.maxOfOrNull { it.diameterPx }
                            activity.runOnUiThread {
                                latestFeature = feature
                                canEnroll = quality == IrisCaptureQuality.READY &&
                                    feature != null && frame.eyes.size == 2
                                enrolled = identityEngine.isEnrolled
                                onEnrollmentChanged(enrolled)
                                identityStatus = label
                                frameStatus = buildString {
                                    append(quality.messageTr)
                                    append("\nYüz: ${frame.faceCount} · Göz noktası: ${frame.eyes.size}")
                                    if (diameter != null) append("\nEn büyük tahmini iris çapı: ${"%.1f".format(Locale.US, diameter)} px")
                                    append("\nOrtalama parlaklık: ${frame.averageLuma}/255")
                                    append("\nKare kontrastı (std. sapma): ${"%.1f".format(Locale.US, frame.lumaStdDev)}")
                                    append("\nKare: ${frame.frameWidth}×${frame.frameHeight}")
                                }
                                cameraError = null
                            }
                        },
                        onCameraError = { error ->
                            activity.runOnUiThread {
                                cameraError = error.localizedMessage ?: "Kamera veya analiz başlatılamadı."
                            }
                        }
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            "Kamera analizi yalnızca bu ekranda ve sen başlattığında çalışır.",
                            color = palette.text,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        ActionButton("Kamerayı başlat") {
                            permissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }
                }

                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(palette.surface.copy(alpha = 0.94f))
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ActionButton(if (enrolled) "Iris ID örneği ekle" else "Iris ID kaydet") {
                        val feature = latestFeature
                        if (canEnroll && feature != null && identityEngine.enroll(feature)) {
                            enrolled = true
                            onEnrollmentChanged(true)
                            identityStatus = "USER · Iris ID oturum profili kaydedildi"
                        } else {
                            identityStatus = "UNKNOWN · kayıt için iki göz net ve kararlı görünmeli"
                        }
                    }
                    Text(
                        "RGB tanımlayıcı deneysel görsel profildir; doğrulanmış iris biyometrisi değildir.",
                        color = palette.muted,
                        style = MaterialTheme.typography.labelSmall
                    )
                    if (cameraGranted) {
                        TextButton(onClick = { cameraGranted = false }) {
                            Text("Kamerayı durdur", color = palette.text)
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().height(h * 0.10f)
                    .clip(RoundedCornerShape(28.dp))
                    .background(palette.card)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = onBack) { Text("⌂", color = palette.muted, fontSize = 26.sp) }
                Text("Test Kamerası", color = palette.muted, fontSize = 20.sp)
                TextButton(onClick = onSettings) { Text("⚙", color = palette.muted, fontSize = 24.sp) }
            }
        }
        cameraError?.let {
            Text(
                it,
                Modifier.align(Alignment.TopCenter).padding(top = h * 0.16f),
                color = Color(0xFFFFB4AB)
            )
        }
    }
}

private fun averageFeatureVectors(vectors: List<FloatArray>): FloatArray? {
    if (vectors.isEmpty()) return null
    val dimension = vectors.first().size
    if (dimension == 0 || vectors.any { it.size != dimension }) return null
    val result = FloatArray(dimension)
    for (vector in vectors) {
        for (index in vector.indices) result[index] += vector[index] / vectors.size
    }
    var normSquared = 0.0
    for (value in result) normSquared += value.toDouble() * value.toDouble()
    if (normSquared <= 1e-12) return null
    val inverseNorm = (1.0 / sqrt(normSquared)).toFloat()
    for (index in result.indices) result[index] *= inverseNorm
    return result
}
