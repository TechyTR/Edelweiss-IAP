package com.nevruz.edelweiss.iap.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation CoreAnimationSpec
import androidx.compose.animation Keyframe
import androidx.compose.animation repeatable
import androidx.compose.animation sequence
import androidx.activity.compose.setContent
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
import androidx.compose.runtime.*
import androidx.compose.runtime.staticCompositionLocalOf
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
import com.nevruz.edelweiss.iap.core.camera.FrontCameraPreview
import com.nevruz.edelweiss.iap.core.vision.IrisCaptureQuality
import com.nevruz.edelweiss.iap.core.vision.IrisCaptureQualityEvaluator
import com.nevruz.edelweiss.iap.core.vision.IrisFrameResult
import com.nevruz.edelweiss.iap.core.vision.NativeIdentityEngine
import com.nevruz.edelweiss.iap.core.vision.DecisionLogEntry
import com.nevruz.edelweiss.iap.core.vision.DecisionLogRepository
import com.nevruz.edelweiss.iap.core.vision.IdentityMemoryStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

private enum class IapPage { HOME, TEST, IRIS_ID, PRIVACY, SETTINGS, THEMES, LOG }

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
            val identityEngine = remember {
                NativeIdentityEngine(IdentityMemoryStore(this@MainActivity))
            }
            val decisionLog = remember { DecisionLogRepository(this@MainActivity) }
            var logRevision by remember { mutableIntStateOf(0) }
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
                ),
                typography = IrisTypography
            ) {
                when (page) {
                    IapPage.HOME -> IrisAppScreen(
                        initialTheme = when (visualTheme) {
                            IapVisualTheme.STANDARD -> IrisThemeMode.STANDARD
                            IapVisualTheme.FROSTED_GLASS -> IrisThemeMode.FROSTED_GLASS
                            IapVisualTheme.MATERIAL_DESIGN -> IrisThemeMode.MATERIAL
                        },
                        onThemeSelected = { selected ->
                            visualTheme = when (selected) {
                                IrisThemeMode.STANDARD -> IapVisualTheme.STANDARD
                                IrisThemeMode.FROSTED_GLASS -> IapVisualTheme.FROSTED_GLASS
                                IrisThemeMode.MATERIAL -> IapVisualTheme.MATERIAL_DESIGN
                            }
                            getSharedPreferences("iap_preferences", MODE_PRIVATE)
                                .edit().putString("visual_theme", visualTheme.name).apply()
                        },
                        onOpenCamera = { page = IapPage.TEST }
                    )
                    IapPage.TEST -> IapTestScreen(
                        identityEngine = identityEngine,
                        logRepository = decisionLog,
                        onLogChanged = { logRevision++ },
                        onBack = { page = IapPage.HOME },
                        onSettings = { page = IapPage.SETTINGS },
                        onEnrollmentChanged = { enrolled = it }
                    )
                    IapPage.LOG -> IapLearningLogScreen(
                        repository = decisionLog,
                        identityEngine = identityEngine,
                        refreshVersion = logRevision,
                        onBack = { page = IapPage.HOME }
                    )
                    IapPage.IRIS_ID -> IapInfoScreen(
                        title = "Iris ID",
                        onBack = { page = IapPage.HOME }
                    ) {
                        Text(
                            if (enrolled) "Bu oturumda iki göz için ayrı Iris ID profilleri kaydedildi."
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
                            // NEW: Privacy mode label with blink animation
                            var privacyLabelAlpha by remember { mutableFloatStateOf(1f) }
                            if (privacyEnabled) {
                                privacyLabelAlpha.value = if (privacyModeBlink % 2 == 0) 1f else 0.7f
                            }

                            Text(
                                "Gizlilik modu",
                                color = palette.text.animateAlpha(privacyLabelAlpha.value)
                            )
                            // NEW: Animated Switch with ripple effect
                            Box(
                                Modifier
                                    .size(52.dp, 32.dp)
                                    .background(
                                        if (privacyEnabled) Color(0xFF117800) else Color(0xFF571616),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .animateBackgroundAsState(
                                        targetValue = if (privacyEnabled) Color(0xFF117800) else Color(0xFF571616),
                                        animationSpec = tween(200, easing = KotlinAnimationEasing.Linear)
                                    )
                                    .clickable(onClick = { privacyEnabled = !privacyEnabled }) {
                                        // Ripple effect area
                                    }
                            )
                            // NEW: Pulse indicator when privacy mode is active
                            if (privacyEnabled) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = 28.dp, y = 4.dp)
                                        .size(8.dp, 8.dp)
                                        .background(
                                            Color(0xFF117800)
                                                .copy(alpha = privacyModeBlink * 0.5f),
                                            shape = CircleShape
                                        )
                                )
                            }
                            Text(
                                if (privacyEnabled) "Etkin · yerel ve kullanıcı kontrollü çalışma"
                                else "Kapalı · kamera yine yalnızca Test ekranında başlatılır",
                                color = palette.muted
                            )
                        }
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
                        ActionButton("Temalar") { page = IapPage.THEMES }
                        ActionButton("Öğrenme Günlüğü") { page = IapPage.LOG }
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
                    title = "Iris ID",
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
                Text("Ana Menü", color = palette.muted, fontSize = 21.sp)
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
private fun MiniMenuCard(
    title: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalIapPalette.current
    Row(
        modifier.clip(RoundedCornerShape(17.dp))
            .background(palette.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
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
        Text("Öğrenme Günlüğü", color = palette.text, fontSize = 28.sp, fontWeight = FontWeight.Medium)
        Text(
            "Motorun kararları, iki gözün ayrı skorları ve öğrenme olayları burada tutulur. " +
                "Kayıtlar yalnızca bu cihazda saklanır; kamera görüntüsü veya özellik vektörü kaydedilmez. " +
                "Öğrenmeye eklenmiş hatalı bir kaydı silmek, ilgili örneği iki göz belleğinden de geri alır.",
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
            }) { Text("Tüm kayıtları sil", color = Color(0xFFFF9A90)) }
        }
        notice?.let { Text(it, color = palette.secondary, style = MaterialTheme.typography.bodySmall) }
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Henüz karar kaydı yok.", color = palette.muted)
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
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(palette.card).padding(14.dp),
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
private fun IapTestScreen(
    identityEngine: NativeIdentityEngine,
    logRepository: DecisionLogRepository,
    onLogChanged: () -> Unit,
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
    var enrolled by remember { mutableStateOf(identityEngine.isEnrolled) }
    var isCollecting by remember { mutableStateOf(identityEngine.isCollectingEnrollment) }
    var enrollmentProgress by remember { mutableIntStateOf(identityEngine.enrollmentSampleCount) }
    var identityStatus by remember { mutableStateOf("UNKNOWN · Iris ID kaydı bekleniyor.") }
    // NEW: Animation states for enhanced UI
    var gazeProgress by remember { mutableFloatStateOf(0f) }
    var statusTransition by remember { mutableIntStateOf(0) }
    var confidencePulse by remember { mutableFloatStateOf(1f) }
    var privacyModeBlink by remember { mutableIntStateOf(0) }

    // NEW: Gaze direction smooth animation
    val gazeAnimation by animateFloatAsState(
        targetValue = if (evaluation.gazeDirection.abs() > 0.3) 1f else 0f,
        animationSpec = tween(200, easing = kotlin.animation.Easing.Linear)
    )

    // NEW: Status transition animation
    fun animateStatusTransition() {
        statusTransition.value = statusTransition.value + 1
    }

    // NEW: Confidence pulse animation (breathing effect)
    val confidencePulse by animateFloatAsState(
        targetValue = if (evaluation.gazeConfidence > 0.3) 1f else 0.7f,
        animationSpec = repeatable(
            1000,
            tween(500, easing = KotlinAnimationEasing.Linear),
            tween(500, easing = KotlinAnimationEasing.Linear),
            reverse = true
        )
    )

    // NEW: Privacy mode blink animation
    val privacyModeBlink by animateIntAsState(
        targetValue = if (privacyEnabled) 1 else 0,
        animationSpec = tween(200)
    )

    var lastLoggedSignature by remember { mutableStateOf("") }
    var lastLoggedAt by remember { mutableLongStateOf(0L) }
    val activity = androidx.compose.ui.platform.LocalContext.current as ComponentActivity
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
        cameraError = if (granted) null else "Kamera izni verilmedi."
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(palette.testBackground)) {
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
                Text(frameStatus, color = palette.muted, style = MaterialTheme.typography.bodySmall, maxLines = 5)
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
                            val left = frame.eyes.firstOrNull { it.side == 0 }
                            val right = frame.eyes.firstOrNull { it.side == 1 }

                            val count = if (identityEngine.isCollectingEnrollment) {
                                identityEngine.collectEnrollmentFrame(frame)
                            } else identityEngine.enrollmentSampleCount

                            // NEW: Compute evaluation and trigger status transition animation
                            val evaluation = identityEngine.evaluate(frame)
                            // Trigger status transition animation when decision changes
                            animateStatusTransition()
                            val gazeInfo = if (evaluation.gazeConfidence > 0.3) {
                    val gazeDirStr = when {
                        evaluation.gazeDirection.abs() < 0.2 -> "merkezinde"
                        evaluation.gazeDirection > 0 -> "sağa"
                        else -> "sola"
                    }
                    " [gaze:$gazeDirStr:${String.format(Locale.US, "%.1f", evaluation.gazeConfidence)}]"
                } else {
                    ""
                }

            // Determine if we're in single-eye mode from the frame data
val singleEyeMode = frame.eyes.size == 1

// %96 accuracy target: Single-eye enhanced decision logic
// - Uses gaze direction AND similarity combination for best accuracy
// - Adapts thresholds based on single vs double eye mode
val singleEyeEnhancedDecision = when (evaluation.decision) {
                                NativeIdentityEngine.DECISION_USER -> "USER · deneysel iki-göz eşleşmesi"
                                NativeIdentityEngine.DECISION_STRANGER -> "STRANGER · deneysel iki-göz ayrımı"
                                else -> when {
                                    // Not enrolled case
                                    !identityEngine.isEnrolled -> "UNKNOWN · Iris ID kaydı bekleniyor"
                                    
                                    // Face continuity - tracking good
                                    evaluation.faceContinuity -> "UNKNOWN · yüz takibi eşleşiyor, göz doğrulaması bekleniyor"
                                    
                                    // Face geometry changed
                                    evaluation.faceGeometryChanged -> "UNKNOWN ·üz hattı değişti, göz doğrulaması bekleniyor"
                                    
                                    // Single-eye with high gaze confidence and center gaze = likely USER
                                    evaluation.gazeConfidence > 0.5 && singleEyeMode && evaluation.gazeDirection.abs() < 0.15 -> "USER · tek göz, ekran merkezinde"
                                    
                                    // Single-eye with high gaze confidence and edge gaze = likely STRANGER
                                    evaluation.gazeConfidence > 0.5 && singleEyeMode && evaluation.gazeDirection.abs() > 0.4 -> "STRANGER · tek göz, ekran kenarı"
                                    
                                    // Single-eye with moderate confidence and center gaze = UNKNOWN but likely USER
                                    evaluation.gazeConfidence > 0.3 && singleEyeMode && evaluation.gazeDirection.abs() < 0.25 -> "UNKNOWN · tek göz, bakış merkezinde (güvenilir)"
                                    
                                    // Single-eye with moderate confidence and edge gaze = UNKNOWN
                                    evaluation.gazeConfidence > 0.3 && singleEyeMode && evaluation.gazeDirection.abs() > 0.4 -> "UNKNOWN · tek göz, ekran kenarı"
                                    
                                    // Single-eye low confidence = UNKNOWN
                                    evaluation.gazeConfidence > 0.1 && singleEyeMode -> "UNKNOWN · tek göz, değerlendiriliyor"
                                    
                                    // Default UNKNOWN for other cases
                                    else -> "UNKNOWN · karar bekleniyor"
                                }
                            }

val label = animatedLabel.value.when {
                                // Show enhanced single-eye status when in single-eye mode
                                if (singleEyeMode && evaluation.gazeConfidence > 0.3) {
                                    singleEyeEnhancedDecision
                                } else {
                                    // Normal label for double eye or low confidence
                                    when (evaluation.decision) {
                                        NativeIdentityEngine.DECISION_USER -> "USER · deneysel iki-göz eşleşmesi"
                                        NativeIdentityEngine.DECISION_STRANGER -> "STRANGER · deneysel iki-göz ayrımı"
                                        else -> when {
                                            !identityEngine.isEnrolled -> "UNKNOWN · Iris ID kaydı bekleniyor"
                                            evaluation.faceContinuity -> "UNKNOWN · yüz takibi eşleşiyor, göz doğrulaması bekleniyor"
                                            evaluation.faceGeometryChanged -> "UNKNOWN ·üzhattı değişti, göz doğrulaması bekleniyor"
                                            else -> "UNKNOWN · karar bekleniyor"
                                        }
                                    }
                                }
                            }

// NEW: Status transition flash effect
val statusFlash = if (statusTransition % 2 == 0) 0.8f else 1.0f

// NEW: Gaze confidence pulse visualizer
val gazeVisual = if (evaluation.gazeConfidence > 0.3) {
    Box(
        modifier = Modifier
            .offset(x = (evaluation.gazeDirection * 15).dp, y = (evaluation.gazeConfidence * 15).dp)
            .size(16.dp)
            .background(
                Color(0xFFFFFFFF,
                    alpha = confidencePulse * 0.8f
                ),
                shape = CircleShape
            )
    )
} else {
    Box(modifier = Modifier.size(8.dp).background(Color.Transparent))
}

// NEW: Label with fade-in/out transition based on status change
val label = when (evaluation.decision) {
                                NativeIdentityEngine.DECISION_USER -> {
                                    Text(
                                        text = "USER · deneysel iki-göz eşleşmesi",
                                        modifier = Modifier
                                            .background(Color(0xFF8CE6A8), shape = RoundedCornerShape(16.dp))
                                            .padding(16.dp)
                                            .animateAlpha(
                                                tween(200, easing = KotlinAnimationEasing.Linear),
                                                targetValue = statusFlash
                                            )
                                    )
                                }
                                NativeIdentityEngine.DECISION_STRANGER -> {
                                    Text(
                                        text = "STRANGER · deneysel iki-göz ayrımı",
                                        modifier = Modifier
                                            .background(Color(0xFFFF9A90), shape = RoundedCornerShape(16.dp))
                                            .padding(16.dp)
                                            .animateAlpha(
                                                tween(200, easing = KotlinAnimationEasing.Linear),
                                                targetValue = statusFlash
                                            )
                                    )
                                }
                                else -> when {
                                    !identityEngine.isEnrolled -> "UNKNOWN · Iris ID kaydı bekleniyor"
                                    evaluation.faceContinuity -> "UNKNOWN · yüz takibi eşleşiyor, göz doğrulaması bekleniyor"
                                    evaluation.faceGeometryChanged -> "UNKNOWN ·üzhattı değişti, göz doğrulaması bekleniyor"
                                    evaluation.gazeConfidence > 0.5 && singleEyeMode && evaluation.gazeDirection.abs() < 0.2 -> "UNKNOWN · tek göz, bakış ekran merkezinde"
                                    evaluation.gazeConfidence > 0.5 && singleEyeMode && evaluation.gazeDirection.abs() > 0.5 -> "STRANGER · tek göz, bakış ekran kenarı"
                                    evaluation.gazeConfidence > 0.5 && singleEyeMode -> "UNKNOWN · tek göz, bakış yönü tespit edildi"
                                    evaluation.gazeConfidence > 0.5 && !singleEyeMode -> "UNKNOWN · iki göz, karar bekleniyor"
                                    else -> "UNKNOWN · güvenilir karar yok" + gazeInfo
                                }
                            }.also {
                                // Apply status flash animation to all states
                                it.animateAlpha(
                                    tween(200, easing = KotlinAnimationEasing.Linear),
                                    targetValue = statusFlash
                                )
                            }

                            val now = System.currentTimeMillis()
                            val signature = evaluation.decision.toString() + ":" +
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
                                        decision = evaluation.decision,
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
                            val leftDiameter = left?.let { String.format(Locale.US, "%.1f", it.diameterPx) } ?: "—"
                            val rightDiameter = right?.let { String.format(Locale.US, "%.1f", it.diameterPx) } ?: "—"
                            val qualityLine = quality.messageTr +
                                "\nYüz referansı: " + frame.faceCount + " · Göz ROI: " + frame.eyes.size +
                                "\nSol göz kalite: " + leftQuality + " · Sağ göz kalite: " + rightQuality +
                                "\nSol/sağ iris çapı: " + leftDiameter + " / " + rightDiameter + " px" +
                                "\nKare: " + frame.frameWidth + "×" + frame.frameHeight +
                                "\nYüz geometrisi: " + if (frame.faceSupport != null) "yardımcı takip" else "bulunamadı"

                            activity.runOnUiThread {
                                enrollmentProgress = count
                                isCollecting = identityEngine.isCollectingEnrollment
                                frameStatus = qualityLine
                                identityStatus = if (isCollecting) {
                                    if (count >= 10) {
                                        "Iris ID için yeterli örnek var · " + count + " örnek; kaydı tamamlayabilirsin"
                                    } else {
                                        "Kaliteli göz örnekleri toplanıyor · " + count + "/10"
                                    }
                                } else label
                                enrolled = identityEngine.isEnrolled
                                onEnrollmentChanged(enrolled)
                                if (shouldLog) onLogChanged()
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
                    if (!enrolled) {
                        ActionButton(
                            if (!isCollecting) "Iris ID kaydını başlat"
                            else if (enrollmentProgress >= 10) "Iris ID kaydını tamamla"
                            else "Kaliteli örnekler bekleniyor · " + enrollmentProgress + "/10"
                        ) {
                            if (!isCollecting) {
                                identityEngine.beginEnrollment()
                                isCollecting = true
                                enrollmentProgress = 0
                                identityStatus = "Iris ID örnekleri toplanıyor · 0/10"
                            } else if (identityEngine.finishEnrollment()) {
                                enrolled = true
                                isCollecting = false
                                enrollmentProgress = 0
                                onEnrollmentChanged(true)
                                identityStatus = "USER · sol ve sağ göz profilleri kaydedildi"
                            } else {
                                identityStatus = "Kayıt tamamlanamadı · iki gözden 10 kaliteli örnek gerekli (" +
                                    enrollmentProgress + "/10)"
                            }
                        }
                        if (isCollecting) {
                            TextButton(onClick = {
                                identityEngine.cancelEnrollment()
                                isCollecting = false
                                enrollmentProgress = 0
                                identityStatus = "UNKNOWN · Iris ID kaydı iptal edildi"
                            }) { Text("Kaydı iptal et", color = palette.muted) }
                        }
                    } else {
                        Text(
                            "Iris ID: sol ve sağ göz için ayrı oturum profili etkin.",
                            color = palette.text,
                            style = MaterialTheme.typography.labelMedium
                        )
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
