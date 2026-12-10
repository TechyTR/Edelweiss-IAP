package com.nevruz.edelweiss.iap.ui.screens

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.nevruz.edelweiss.iap.R
import com.nevruz.edelweiss.iap.core.camera.FrontCameraPreview
import com.nevruz.edelweiss.iap.core.vision.IrisFrameResult
import com.nevruz.edelweiss.iap.core.vision.IrisCaptureQualityEvaluator
import com.nevruz.edelweiss.iap.core.vision.IrisCaptureQuality

@Composable
fun IapPrototypeScreen() {
    val context = LocalContext.current
    val view = LocalView.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDenied by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var frame by remember { mutableStateOf<IrisFrameResult?>(null) }
    var screenLight by remember { mutableStateOf(false) }
    var manualLightOverride by remember { mutableStateOf<Boolean?>(null) }
    val lightEnabled = manualLightOverride ?: screenLight

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        permissionDenied = !granted
    }

    DisposableEffect(lightEnabled) {
        val window = (view.context as? Activity)?.window
        val previous = window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window?.let {
            val attributes = it.attributes
            attributes.screenBrightness = if (lightEnabled) 1f else previous
            it.attributes = attributes
        }
        onDispose {
            window?.let {
                val attributes = it.attributes
                attributes.screenBrightness = previous
                it.attributes = attributes
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF050806))) {
        if (!hasCameraPermission) {
            Column(
                Modifier.align(Alignment.Center).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(stringResource(R.string.camera_permission_title), color = Color.White,
                    fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.camera_permission_message),
                    color = Color(0xFFB8C9BE), fontSize = 14.sp)
                if (permissionDenied) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.camera_permission_denied),
                        color = Color(0xFFFF9999), fontSize = 12.sp)
                }
                Spacer(Modifier.height(20.dp))
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text(stringResource(R.string.grant_camera_permission))
                }
            }
        } else {
            FrontCameraPreview(
                modifier = Modifier.fillMaxSize(),
                onIrisFrame = { result ->
                    mainHandler.post {
                        frame = result
                        if (manualLightOverride == null) {
                            screenLight = when {
                                result.averageLuma < 62 -> true
                                result.averageLuma > 92 -> false
                                else -> screenLight
                            }
                        }
                        cameraError = null
                    }
                },
                onCameraError = { error ->
                    mainHandler.post {
                        cameraError = error.localizedMessage ?: "İris takip modeli başlatılamadı."
                    }
                }
            )

            if (lightEnabled) {
                Box(Modifier.fillMaxSize().background(Color(0xFFFFD27A).copy(alpha = 0.16f)))
            }

            frame?.let { current ->
                Canvas(Modifier.fillMaxSize()) {
                    val sourceWidth = current.frameWidth.toFloat()
                    val sourceHeight = current.frameHeight.toFloat()
                    if (sourceWidth > 0f && sourceHeight > 0f) {
                        val scale = maxOf(size.width / sourceWidth, size.height / sourceHeight)
                        val offsetX = (size.width - sourceWidth * scale) / 2f
                        val offsetY = (size.height - sourceHeight * scale) / 2f
                        current.eyes.forEach { eye ->
                            val px = (1f - eye.x) * sourceWidth * scale + offsetX
                            val py = eye.y * sourceHeight * scale + offsetY
                            val radius = (eye.diameterPx * scale * 0.75f).coerceIn(7f, 24f)
                            drawCircle(Color(0xFFFFD27A), radius, Offset(px, py), style = Stroke(2.5f))
                            drawCircle(Color(0xFFFFD27A), 3.5f, Offset(px, py))
                        }
                    }
                }
            }

            Column(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(14.dp)
            ) {
                Surface(color = Color(0xE6101914), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("IRIS PRIVACY", color = Color.White, fontSize = 19.sp,
                            fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(5.dp))
                        Text("İris görüntüsü analizi", color = Color(0xFFFFD27A),
                            fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            when {
                                cameraError != null -> cameraError!!
                                frame == null -> "Kamera hazırlanıyor…"
                                IrisCaptureQualityEvaluator.evaluate(frame!!) != IrisCaptureQuality.READY ->
                                    IrisCaptureQualityEvaluator.evaluate(frame!!).messageTr
                                IrisCaptureQualityEvaluator.evaluate(frame!!) == IrisCaptureQuality.SINGLE_EYE_READY ->
                                    "Tek iris takip ediliyor. Diğer gözün görünmesi zorunlu değil; kimlik eşleştirme henüz etkin değil."
                                else -> "İris noktaları takip ediliyor. Kimlik eşleştirme henüz etkin değil."
                            },
                            color = Color(0xFFD4E4DA), fontSize = 13.sp
                        )
                    }
                }
            }

            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(14.dp)) {
                Surface(color = Color(0xF0101914), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(15.dp)) {
                        Text(
                            "Işık seviyesi: ${frame?.averageLuma ?: 0} / 255",
                            color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            if (lightEnabled) "Sıcak ekran aydınlatması açık"
                            else "Ortam yeterince aydınlık",
                            color = Color(0xFFFFD27A), fontSize = 12.sp
                        )
                        Spacer(Modifier.height(9.dp))
                        OutlinedButton(
                            onClick = { manualLightOverride = !lightEnabled },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (lightEnabled) "Ekran ışığını kapat" else "Sıcak ekran ışığını aç")
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(
                            "Not: Bu sürüm iris noktalarını ve görüntü kalitesini izler; USER / STRANGER kararı vermez. Doğrulanmış görünür-ışık iris eşleştiricisi henüz bağlanmadı.",
                            color = Color(0xFFB8C9BE), fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}
