package com.nevruz.edelweiss.iap.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.nevruz.edelweiss.iap.R
import com.nevruz.edelweiss.iap.core.camera.FrontCameraPreview
import com.nevruz.edelweiss.iap.features.recognition.FaceIdentityStore
import com.nevruz.edelweiss.iap.features.recognition.IdentityState

private enum class IapStage { PERMISSION, ENROLLMENT, ENROLLMENT_COMPLETE, TEST }

private const val REQUIRED_SAMPLES = 5

@Composable
fun IapPrototypeScreen() {
    val context = LocalContext.current
    val identityStore = remember(context) { FaceIdentityStore(context) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var hasCameraPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(
            context, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED)
    }
    var hasIdentity by remember { mutableStateOf(identityStore.load() != null) }
    var stage by remember {
        mutableStateOf(
            when {
                !hasCameraPermission -> IapStage.PERMISSION
                hasIdentity -> IapStage.TEST
                else -> IapStage.ENROLLMENT
            }
        )
    }
    var captureStarted by remember { mutableStateOf(false) }
    var faceCount by remember { mutableIntStateOf(0) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }
    val enrollmentSamples: SnapshotStateList<FloatArray> = remember { mutableStateListOf() }
    val identityResults = remember { mutableStateListOf<IdentityState>() }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        permissionDenied = !granted
        if (granted) {
            hasIdentity = identityStore.load() != null
            stage = if (hasIdentity) IapStage.TEST else IapStage.ENROLLMENT
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF07110D))) {
        if (!hasCameraPermission || stage == IapStage.PERMISSION) {
            Column(
                Modifier.align(Alignment.Center).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(stringResource(R.string.camera_permission_title),
                    color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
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
                onEmbeddings = { embeddings ->
                    mainHandler.post {
                        faceCount = embeddings.size
                        cameraError = null
                        when (stage) {
                            IapStage.ENROLLMENT -> {
                                if (captureStarted && embeddings.size == 1 &&
                                    enrollmentSamples.size < REQUIRED_SAMPLES) {
                                    enrollmentSamples.add(embeddings.first())
                                    if (enrollmentSamples.size == REQUIRED_SAMPLES) {
                                        try {
                                            identityStore.save(
                                                FaceIdentityStore.averageNormalized(enrollmentSamples)
                                            )
                                            hasIdentity = true
                                            captureStarted = false
                                            stage = IapStage.ENROLLMENT_COMPLETE
                                        } catch (error: Exception) {
                                            cameraError = "Yüz kaydı kaydedilemedi: ${error.localizedMessage}"
                                            enrollmentSamples.clear()
                                            captureStarted = false
                                        }
                                    }
                                }
                            }
                            IapStage.TEST -> {
                                val saved = identityStore.load()
                                identityResults.clear()
                                embeddings.forEach { embedding ->
                                    val score = saved?.let {
                                        FaceIdentityStore.cosineSimilarity(it, embedding)
                                    }
                                    identityResults.add(FaceIdentityStore.classify(score))
                                }
                            }
                            else -> Unit
                        }
                    }
                },
                onCameraError = { error ->
                    mainHandler.post {
                        cameraError = error.localizedMessage ?: "Kamera veya MobileFaceNet başlatılamadı."
                    }
                }
            )

            Column(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(16.dp)
            ) {
                Surface(color = Color(0xE60B1C13), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("IRIS PRIVACY · FACE ID", color = Color.White,
                            fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        val heading = when (stage) {
                            IapStage.ENROLLMENT -> "Yüz kaydı"
                            IapStage.ENROLLMENT_COMPLETE -> "Kayıt tamamlandı"
                            IapStage.TEST -> "Canlı kimlik kontrolü"
                            else -> ""
                        }
                        Text(heading, color = Color(0xFF8AF0B5),
                            fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            when (stage) {
                                IapStage.ENROLLMENT -> "Yüzünü kadrajın ortasında tut. Kayıt başlatıldığında beş yüz örneği alınacak."
                                IapStage.ENROLLMENT_COMPLETE -> "Yüz vektörün cihazda şifreli olarak saklandı. Test ekranına geçebilirsin."
                                IapStage.TEST -> "Kamera görüntüsü MobileFaceNet ile analiz ediliyor. Sonuçlar her algılanan yüz için listelenir."
                                else -> ""
                            },
                            color = Color(0xFFD4E4DA), fontSize = 13.sp
                        )
                    }
                }
            }

            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp)
            ) {
                Surface(color = Color(0xF0101914), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Algılanan yüz: $faceCount",
                            color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        if (cameraError != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(cameraError!!, color = Color(0xFFFF9999), fontSize = 12.sp)
                        }
                        when (stage) {
                            IapStage.ENROLLMENT -> {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    if (captureStarted) "Yüz örnekleri alınıyor: ${enrollmentSamples.size}/$REQUIRED_SAMPLES"
                                    else "Kayıt için tek bir yüzün algılanması gerekiyor.",
                                    color = Color(0xFFD4E4DA), fontSize = 13.sp
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    enabled = !captureStarted && faceCount == 1 && cameraError == null,
                                    onClick = {
                                        enrollmentSamples.clear()
                                        captureStarted = true
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(if (captureStarted) "Örnekler alınıyor…" else "Yüzümü kaydet") }
                            }
                            IapStage.ENROLLMENT_COMPLETE -> {
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = {
                                        identityResults.clear()
                                        stage = IapStage.TEST
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Devam et") }
                            }
                            IapStage.TEST -> {
                                Spacer(Modifier.height(8.dp))
                                if (identityResults.isEmpty()) {
                                    Text("Henüz tanıma sonucu yok. Yüzünü kameraya göster.",
                                        color = Color(0xFFD4E4DA), fontSize = 13.sp)
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.heightIn(max = 150.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        itemsIndexed(identityResults) { index, result ->
                                            Text("Yüz ${index + 1}: ${result.name}",
                                                color = when (result) {
                                                    IdentityState.USER -> Color(0xFF8AF0B5)
                                                    IdentityState.STRANGER -> Color(0xFFFF9999)
                                                    IdentityState.UNKNOWN -> Color(0xFFFFD18A)
                                                }, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(
                                    onClick = {
                                        identityStore.clear()
                                        hasIdentity = false
                                        identityResults.clear()
                                        enrollmentSamples.clear()
                                        stage = IapStage.ENROLLMENT
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Yüz kaydını sıfırla") }
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
}
