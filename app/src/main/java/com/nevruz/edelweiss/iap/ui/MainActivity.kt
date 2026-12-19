package com.nevruz.edelweiss.iap.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.nevruz.edelweiss.iap.core.camera.FrontCameraPreview
import com.nevruz.edelweiss.iap.core.vision.IrisCaptureQuality
import com.nevruz.edelweiss.iap.core.vision.IrisCaptureQualityEvaluator
import com.nevruz.edelweiss.iap.core.vision.IrisFrameResult
import com.nevruz.edelweiss.iap.core.vision.NativeIdentityEngine
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val identityEngine = remember { NativeIdentityEngine() }
            DisposableEffect(identityEngine) {
                onDispose { identityEngine.close() }
            }

            MaterialTheme {
                var cameraGranted by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(
                            this@MainActivity,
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

                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    cameraGranted = granted
                    cameraError = if (granted) null else "Kamera izni verilmedi."
                }

                Surface(Modifier.fillMaxSize(), color = Color(0xFF07110D)) {
                    Column(
                        Modifier.fillMaxSize().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            "Göz Algılayıcısı",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color(0xFFE8FFF1)
                        )
                        Text("Görsel analiz ve kimlik motoru prototipi", color = Color(0xFF9BB8A7))

                        if (cameraGranted) {
                            Box(
                                Modifier.fillMaxWidth().weight(1f)
                                    .background(Color(0xFF101D16), RoundedCornerShape(20.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                FrontCameraPreview(
                                    modifier = Modifier.fillMaxSize(),
                                    onIrisFrame = { frame: IrisFrameResult ->
                                        val quality = IrisCaptureQualityEvaluator.evaluate(frame)
                                        val feature = averageFeatureVectors(
                                            frame.eyes.mapNotNull { it.rgbFeature }
                                        )
                                        val decision = if (identityEngine.isEnrolled) {
                                            identityEngine.evaluate(
                                                faceCount = frame.faceCount,
                                                eyeCount = frame.eyes.size,
                                                quality = frame.lumaQualityScore,
                                                featureVector = feature
                                            )
                                        } else {
                                            NativeIdentityEngine.DECISION_UNKNOWN
                                        }
                                        val label = when (decision) {
                                            NativeIdentityEngine.DECISION_USER -> "USER · deneysel eşleşme"
                                            NativeIdentityEngine.DECISION_STRANGER -> "STRANGER · deneysel eşleşme"
                                            else -> if (identityEngine.isEnrolled) {
                                                "UNKNOWN · güvenilir eşleşme yok"
                                            } else {
                                                "UNKNOWN · önce Iris ID kaydet"
                                            }
                                        }
                                        val diameter = frame.eyes.maxOfOrNull { it.diameterPx }
                                        runOnUiThread {
                                            latestFeature = feature
                                            canEnroll = quality == IrisCaptureQuality.READY &&
                                                feature != null && frame.eyes.size == 2
                                            identityStatus = label
                                            frameStatus = buildString {
                                                append(quality.messageTr)
                                                append("\nYüz: ${frame.faceCount} · Göz noktası: ${frame.eyes.size}")
                                                if (diameter != null) {
                                                    append("\nEn büyük tahmini iris çapı: ${"%.1f".format(diameter)} px")
                                                }
                                                append("\nOrtalama parlaklık: ${frame.averageLuma}/255")
                                                append("\nKare kontrastı (std. sapma): ${"%.1f".format(frame.lumaStdDev)}")
                                                append("\nKare: ${frame.frameWidth}×${frame.frameHeight}")
                                            }
                                            cameraError = null
                                        }
                                    },
                                    onCameraError = { error ->
                                        runOnUiThread {
                                            cameraError = error.localizedMessage
                                                ?: "Kamera veya analiz başlatılamadı."
                                        }
                                    }
                                )
                            }

                            Text(frameStatus, color = Color(0xFFC7E8D3))
                            Text(
                                identityStatus,
                                color = when {
                                    identityStatus.startsWith("USER") -> Color(0xFF8CE6A8)
                                    identityStatus.startsWith("STRANGER") -> Color(0xFFFF9A90)
                                    else -> Color(0xFFFFD58A)
                                },
                                style = MaterialTheme.typography.titleMedium
                            )

                            Button(
                                onClick = {
                                    val feature = latestFeature
                                    if (feature != null && identityEngine.enroll(feature)) {
                                        enrolled = true
                                        identityStatus = "Iris ID kaydedildi · deneysel görsel profil"
                                    } else {
                                        identityStatus = "Kayıt başarısız; iki gözün de net görünmesini sağla."
                                    }
                                },
                                enabled = canEnroll,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (enrolled) "Iris ID örneği ekle" else "Iris ID kaydet")
                            }

                            Text(
                                "Profil şu an yalnızca uygulama oturumu boyunca bellekte tutulur. " +
                                    "RGB tabanlı özellik tanımlayıcı deneysel olup doğrulanmış iris biyometrisi değildir; " +
                                    "USER/STRANGER sonuçları bilimsel doğrulama tamamlanana kadar kesin kimlik kanıtı sayılmaz.",
                                color = Color(0xFF9BB8A7),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(
                                onClick = {
                                    cameraGranted = false
                                    frameStatus = "Kamera durduruldu."
                                    cameraError = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Kamerayı durdur") }
                        } else {
                            Text(
                                "Kamera analizi yalnızca sen başlattığında çalışır. " +
                                    "Iris ID kaydı için kamera izni gerekir.",
                                color = Color(0xFFC7E8D3),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Button(
                                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Kamerayı başlat") }
                        }

                        cameraError?.let { message ->
                            Text(message, color = Color(0xFFFFB4AB))
                        }
                    }
                }
            }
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
