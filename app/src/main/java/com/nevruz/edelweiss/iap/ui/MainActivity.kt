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
import com.nevruz.edelweiss.iap.core.vision.IrisCaptureQualityEvaluator
import com.nevruz.edelweiss.iap.core.vision.IrisFrameResult

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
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
                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    cameraGranted = granted
                    cameraError = if (granted) null else "Kamera izni verilmedi."
                }

                Surface(Modifier.fillMaxSize(), color = Color(0xFF07110D)) {
                    Column(
                        Modifier.fillMaxSize().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            "Göz Algılayıcısı",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color(0xFFE8FFF1)
                        )
                        Text("Görsel analiz prototipi", color = Color(0xFF9BB8A7))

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
                                        val diameter = frame.eyes.maxOfOrNull { it.diameterPx }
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
                                    },
                                    onCameraError = { error ->
                                        cameraError = error.localizedMessage
                                            ?: "Kamera veya analiz başlatılamadı."
                                    }
                                )
                            }
                            Text(frameStatus, color = Color(0xFFC7E8D3))
                            Text(
                                "Bu aşama yalnızca görüntü kalitesini ve göz noktalarını ölçer; " +
                                    "kimlik doğrulaması yapmaz.",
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
                                    "USER/STRANGER kimlik eşleştirmesi henüz etkin değildir.",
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
