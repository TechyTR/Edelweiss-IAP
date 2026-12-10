package com.nevruz.edelweiss.iap.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.nevruz.edelweiss.iap.core.camera.FrontCameraPreview
import com.nevruz.edelweiss.iap.core.vision.IrisCaptureQuality
import com.nevruz.edelweiss.iap.core.vision.IrisCaptureQualityEvaluator
import com.nevruz.edelweiss.iap.core.vision.IrisFrameResult
import java.util.UUID

private enum class AppPage { MENU, TEST }

@Composable
fun IapPrototypeScreen() {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("iris_privacy_identity", Context.MODE_PRIVATE)
    }
    var enrolled by remember { mutableStateOf(prefs.getBoolean("iris_onboarding_complete", false)) }
    var irisId by remember { mutableStateOf(prefs.getString("iris_id", "").orEmpty()) }
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var page by remember { mutableStateOf(AppPage.MENU) }
    var frame by remember { mutableStateOf<IrisFrameResult?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
        frame = null
        cameraError = null
    }

    val quality = frame?.let { IrisCaptureQualityEvaluator.evaluate(it) }
    val captureReady = quality == IrisCaptureQuality.READY ||
        quality == IrisCaptureQuality.SINGLE_EYE_READY

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        when {
            !enrolled && !cameraGranted -> CameraPermissionStep(
                onRequest = { cameraPermission.launch(Manifest.permission.CAMERA) }
            )

            !enrolled -> EnrollmentStep(
                frame = frame,
                quality = quality,
                captureReady = captureReady,
                error = cameraError,
                onFrame = { frame = it },
                onError = { cameraError = it.localizedMessage ?: "Kamera hatası" },
                onSave = {
                    // A local profile ID only; no biometric template is claimed or stored.
                    val newId = "IRIS-" + UUID.randomUUID().toString()
                        .replace("-", "").take(8).uppercase()
                    prefs.edit()
                        .putString("iris_id", newId)
                        .putBoolean("iris_onboarding_complete", true)
                        .putString("iris_capture_state", "landmarks_only")
                        .apply()
                    irisId = newId
                    enrolled = true
                    page = AppPage.MENU
                }
            )

            else -> MainApp(
                irisId = irisId,
                page = page,
                frame = frame,
                quality = quality,
                cameraGranted = cameraGranted,
                cameraError = cameraError,
                onPageChange = { page = it },
                onFrame = { frame = it },
                onError = { cameraError = it.localizedMessage ?: "Kamera hatası" },
                onRequestCamera = { cameraPermission.launch(Manifest.permission.CAMERA) },
                onReset = {
                    prefs.edit()
                        .remove("iris_id")
                        .remove("iris_onboarding_complete")
                        .remove("iris_capture_state")
                        .apply()
                    irisId = ""
                    enrolled = false
                    frame = null
                    page = AppPage.MENU
                }
            )
        }
    }
}

@Composable
private fun CameraPermissionStep(onRequest: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("◎", color = MaterialTheme.colorScheme.primary, fontSize = 64.sp)
        Spacer(Modifier.height(24.dp))
        Text("Iris Privacy", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Başlamak için ön kameraya erişim izni gerekiyor.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRequest, modifier = Modifier.fillMaxWidth()) {
            Text("Kamera izni ver")
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Kamera yalnızca kayıt ve test ekranları açıkken çalışır. Görüntüler sunucuya gönderilmez.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun EnrollmentStep(
    frame: IrisFrameResult?,
    quality: IrisCaptureQuality?,
    captureReady: Boolean,
    error: String?,
    onFrame: (IrisFrameResult) -> Unit,
    onError: (Exception) -> Unit,
    onSave: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(16.dp))
        Text("Iris ID kaydı", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Yüzünü kameraya hizala. Görüntü kontrolü hazır olduğunda yerel Iris ID profilini oluşturabilirsin.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        Card(shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(360.dp)) {
                FrontCameraPreview(
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)),
                    onIrisFrame = onFrame,
                    onCameraError = onError
                )
                Surface(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                    color = Color(0xCC101114)
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            error ?: quality?.messageTr ?: "Kamera hazırlanıyor…",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "Algılanan iris noktası: ${frame?.eyes?.size ?: 0}/2",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onSave,
            enabled = captureReady,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("◎", fontSize = 18.sp)
            Spacer(Modifier.width(8.dp))
            Text("Iris ID oluştur")
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Bu sürüm iris noktalarını takip edip yerel bir profil ID'si oluşturur; henüz iris dokusu şablonu kaydetmez ve kişiyi tanıyamaz.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun MainApp(
    irisId: String,
    page: AppPage,
    frame: IrisFrameResult?,
    quality: IrisCaptureQuality?,
    cameraGranted: Boolean,
    cameraError: String?,
    onPageChange: (AppPage) -> Unit,
    onFrame: (IrisFrameResult) -> Unit,
    onError: (Exception) -> Unit,
    onRequestCamera: () -> Unit,
    onReset: () -> Unit
) {
    if (page == AppPage.TEST) {
        Box(Modifier.fillMaxSize()) {
            if (cameraGranted) {
                FrontCameraPreview(
                    modifier = Modifier.fillMaxSize(),
                    onIrisFrame = onFrame,
                    onCameraError = onError
                )
            } else {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("Kamera izni gerekli", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onRequestCamera) { Text("Kamera izni ver") }
                }
            }

            Surface(
                modifier = Modifier.align(Alignment.TopStart).padding(16.dp),
                shape = RoundedCornerShape(50),
                color = Color(0xCC101114)
            ) {
                TextButton(onClick = { onPageChange(AppPage.MENU) }) {
                    Text("‹  MENÜ", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }

            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                color = Color(0xE6101114)
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                "KİMLİK TEŞHİSİ",
                                color = Color(0xFFB8C7FF),
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                "UNKNOWN",
                                color = Color.White,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            "${frame?.eyes?.size ?: 0}/2 göz noktası",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        cameraError ?: quality?.messageTr ?: "Kamera görüntüsü analiz ediliyor…",
                        color = Color(0xFFD0D2DA),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Iris dokusu eşleştirmesi henüz etkin değil. Bu nedenle USER / STRANGER kararı üretilemiyor.",
                        color = Color(0xFFD0D2DA),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    } else {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = true,
                        onClick = { onPageChange(AppPage.MENU) },
                        icon = { Text("⌂", fontSize = 22.sp) },
                        label = { Text("Menü") }
                    )
                    NavigationBarItem(
                        selected = false,
                        onClick = { onPageChange(AppPage.TEST) },
                        icon = { Text("◎", fontSize = 22.sp) },
                        label = { Text("Test") }
                    )
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding)
                    .verticalScroll(rememberScrollState()).padding(20.dp)
            ) {
                Text(
                    "IRIS PRIVACY",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text("Kontrol merkezi", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                AssistChip(
                    onClick = {},
                    label = { Text(irisId.ifBlank { "Iris ID bulunamadı" }) },
                    leadingIcon = { Text("◎") }
                )
                Spacer(Modifier.height(16.dp))
                InfoCard(
                    title = "Iris ID profili",
                    body = "Bu cihazda oluşturulan yerel profil: $irisId"
                )
                InfoCard(
                    title = "Gizlilik",
                    body = "Kamera kareleri diske kaydedilmez ve sunucuya gönderilmez."
                )
                InfoCard(
                    title = "Tanıma motoru",
                    body = "Şu an MediaPipe iris landmark takibi etkin. Iris dokusu eşleştirmesi henüz uygulanmadı."
                )
                OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
                    Text("Iris ID kaydını sıfırla")
                }
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
