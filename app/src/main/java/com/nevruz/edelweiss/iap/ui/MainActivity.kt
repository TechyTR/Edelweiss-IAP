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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

private enum class IapPage { HOME, TEST, IRIS_ID, PRIVACY, SETTINGS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val identityEngine = remember { NativeIdentityEngine() }
            var page by remember { mutableStateOf(IapPage.HOME) }
            var enrolled by remember { mutableStateOf(identityEngine.isEnrolled) }
            var privacyEnabled by remember { mutableStateOf(true) }

            DisposableEffect(identityEngine) {
                onDispose { identityEngine.close() }
            }

            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF171717),
                    surface = Color(0xFF252525),
                    primary = Color(0xFF67CDFF),
                    onPrimary = Color(0xFF101010),
                    onBackground = Color(0xFFF5F5F5),
                    onSurface = Color(0xFFF5F5F5)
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
                        onEnrollmentChanged = { enrolled = it }
                    )
                    IapPage.IRIS_ID -> IapInfoScreen(
                        title = "Iris ID",
                        onBack = { page = IapPage.HOME }
                    ) {
                        Text(
                            if (enrolled) "Bu oturumda bir Iris ID örneği kaydedildi."
                            else "Henüz Iris ID kaydı yok.",
                            color = Color(0xFFE5E5E5),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "Kayıt ve eşleşme şu anda deneysel RGB görsel tanımlayıcıyla çalışır. " +
                                "Bu sürüm doğrulanmış iris biyometrisi veya güvenlik kimlik doğrulaması değildir.",
                            color = Color(0xFFB5B5B5)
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
                            color = Color(0xFFB5B5B5)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Gizlilik modu", color = Color.White)
                            Switch(
                                checked = privacyEnabled,
                                onCheckedChange = { privacyEnabled = it }
                            )
                        }
                        Text(
                            if (privacyEnabled) "Etkin · yerel ve kullanıcı kontrollü çalışma"
                            else "Kapalı · kamera yine yalnızca Test ekranında başlatılır",
                            color = Color(0xFF9F9F9F)
                        )
                    }
                    IapPage.SETTINGS -> IapInfoScreen(
                        title = "Ayarlar",
                        onBack = { page = IapPage.HOME }
                    ) {
                        Text("Iris Analyzer Privacy · 1.0", color = Color.White)
                        Text("Developed by Nevruz / Weiss2X", color = Color(0xFF718ED7))
                        Text(
                            "Arayüz IAP UI tasarımına göre düzenlendi. Analiz özellikleri prototip aşamasındadır.",
                            color = Color(0xFFB5B5B5)
                        )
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
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(Color(0xFF171717))
    ) {
        val h = maxHeight
        Box(
            Modifier.fillMaxWidth().height(h * 0.265f).align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color(0xFF67CDFF),
                            0.48f to Color(0xFF5767F9),
                            1f to Color(0x00171717)
                        )
                    )
                )
        )

        Text(
            "Iris - 1.0",
            modifier = Modifier.align(Alignment.TopCenter).offset(y = h * 0.072f),
            color = Color.White,
            fontSize = 42.sp,
            fontWeight = FontWeight.Normal
        )
        Text(
            "Developed by Nevruz / Weiss2X",
            modifier = Modifier.align(Alignment.TopCenter).offset(y = h * 0.153f),
            color = Color(0xFF718ED7),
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
            title = "Ayarlar",
            statusColor = Color(0xFF117800),
            modifier = Modifier.align(Alignment.TopCenter).offset(y = h * 0.657f)
                .fillMaxWidth(0.90f).height(h * 0.08f)
        ) { onNavigate(IapPage.SETTINGS) }

        Row(
            modifier = Modifier.align(Alignment.TopCenter).offset(y = h * 0.846f)
                .fillMaxWidth(0.76f).height(h * 0.10f)
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF484848))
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
                drawPath(p, Color(0xFF9F9F9F))
            }
            Text("Ana Menü", color = Color(0xFF9F9F9F), fontSize = 22.sp)
            Canvas(
                Modifier.size(38.dp).clickable { onNavigate(IapPage.SETTINGS) }
            ) {
                val center = Offset(size.width / 2f, size.height / 2f)
                drawCircle(Color(0xFF9F9F9F), radius = size.minDimension * 0.34f, center = center, style = Stroke(3.dp.toPx()))
                drawCircle(Color(0xFF9F9F9F), radius = size.minDimension * 0.11f, center = center)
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
                    drawLine(Color(0xFF9F9F9F), start, end, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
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
    Box(
        modifier = modifier.clip(RoundedCornerShape(19.dp))
            .background(Color(0xFF484848))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(title, color = Color(0xFFE8E8E8), fontSize = 18.sp)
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
    Column(
        Modifier.fillMaxSize().background(Color(0xFF171717)).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        TextButton(onClick = onBack) { Text("‹  Ana Menü", color = Color(0xFF9F9F9F)) }
        Text(title, color = Color.White, fontSize = 30.sp)
        content()
    }
}

@Composable
private fun ActionButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF484848),
            contentColor = Color.White
        )
    ) { Text(text) }
}

@Composable
private fun IapTestScreen(
    identityEngine: NativeIdentityEngine,
    onBack: () -> Unit,
    onEnrollmentChanged: (Boolean) -> Unit
) {
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                androidx.compose.ui.platform.LocalContext.current,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var frameStatus by remember { mutableStateOf("Kamera henüz başlatılmadı.") }
    var latestFeature by remember { mutableStateOf<FloatArray?>(null) }
    var canEnroll by remember { mutableStateOf(false) }
    var enrolled by remember { mutableStateOf(identityEngine.isEnrolled) }
    var identityStatus by remember { mutableStateOf("Iris ID kaydı bekleniyor.") }
    val activity = androidx.compose.ui.platform.LocalContext.current as ComponentActivity
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
        cameraError = if (granted) null else "Kamera izni verilmedi."
    }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF171717)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TextButton(onClick = onBack) { Text("‹  Ana Menü", color = Color(0xFF9F9F9F)) }
        Text("Test", color = Color.White, fontSize = 28.sp)
        if (cameraGranted) {
            Box(
                Modifier.fillMaxWidth().weight(1f)
                    .background(Color(0xFF101010), RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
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
            }
            Text(frameStatus, color = Color(0xFFC7E8D3), style = MaterialTheme.typography.bodySmall)
            Text(
                identityStatus,
                color = when {
                    identityStatus.startsWith("USER") -> Color(0xFF8CE6A8)
                    identityStatus.startsWith("STRANGER") -> Color(0xFFFF9A90)
                    else -> Color(0xFFFFD58A)
                },
                style = MaterialTheme.typography.titleMedium
            )
            ActionButton(if (enrolled) "Iris ID örneği ekle" else "Iris ID kaydet") {
                val feature = latestFeature
                if (feature != null && identityEngine.enroll(feature)) {
                    enrolled = true
                    onEnrollmentChanged(true)
                    identityStatus = "Iris ID kaydedildi · deneysel görsel profil"
                } else {
                    identityStatus = "Kayıt başarısız; iki gözün de net görünmesini sağla."
                }
            }
            Text(
                "Profil bu oturum boyunca bellekte tutulur. RGB tanımlayıcı doğrulanmış iris biyometrisi değildir; sonuçlar deneysel kabul edilmelidir.",
                color = Color(0xFF9F9F9F),
                style = MaterialTheme.typography.bodySmall
            )
            TextButton(onClick = { cameraGranted = false }) {
                Text("Kamerayı durdur", color = Color(0xFF9F9F9F))
            }
        } else {
            Text(
                "Kamera analizi yalnızca Test ekranında ve sen başlattığında çalışır.",
                color = Color(0xFFB5B5B5)
            )
            ActionButton("Kamerayı başlat") { permissionLauncher.launch(Manifest.permission.CAMERA) }
        }
        cameraError?.let { Text(it, color = Color(0xFFFFB4AB)) }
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
