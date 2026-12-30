package com.nevruz.edelweiss.iap.core.camera

import android.content.res.Configuration
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nevruz.edelweiss.iap.core.vision.IrisLandmarkAnalyzer
import java.util.concurrent.Executors

/**
 * Camera preview and MediaPipe landmark analysis.
 * Native RGB/JNI feature extraction remains isolated until the camera analysis
 * path is verified on-device.
 */
@Composable
fun FrontCameraPreview(
    modifier: Modifier = Modifier,
    onIrisFrame: (com.nevruz.edelweiss.iap.core.vision.IrisFrameResult) -> Unit,
    onCameraError: (Exception) -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnIrisFrame by rememberUpdatedState(onIrisFrame)
    val currentOnCameraError by rememberUpdatedState(onCameraError)
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    DisposableEffect(previewView, lifecycleOwner, configuration.orientation) {
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val future = ProcessCameraProvider.getInstance(context)
        var disposed = false
        var provider: ProcessCameraProvider? = null
        var previewUseCase: Preview? = null
        var analysisUseCase: ImageAnalysis? = null
        var analyzer: IrisLandmarkAnalyzer? = null

        future.addListener({
            if (disposed) return@addListener
            try {
                val cameraProvider = future.get()
                if (disposed) return@addListener

                val fallbackRotation = if (
                    configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                ) Surface.ROTATION_90 else Surface.ROTATION_0
                val targetRotation = previewView.display?.rotation ?: fallbackRotation
                val preview = Preview.Builder()
                    .setTargetRotation(targetRotation)
                    .build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(android.util.Size(640, 480))
                    .setTargetRotation(targetRotation)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                // MediaPipe model is supplied and checksum-verified by CI.
                val landmarkAnalyzer = IrisLandmarkAnalyzer(
                    context = context,
                    onResult = { result -> currentOnIrisFrame(result) },
                    onError = { error -> currentOnCameraError(error) }
                )
                analysis.setAnalyzer(analysisExecutor, landmarkAnalyzer)

                previewUseCase = preview
                analysisUseCase = analysis
                analyzer = landmarkAnalyzer
                provider = cameraProvider

                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    preview,
                    analysis
                )
            } catch (error: Exception) {
                analysisUseCase?.clearAnalyzer()
                analyzer?.close()
                currentOnCameraError(error)
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            analysisUseCase?.clearAnalyzer()
            val p = provider
            if (p != null) {
                val uses = listOfNotNull(previewUseCase, analysisUseCase)
                if (uses.isNotEmpty()) p.unbind(*uses.toTypedArray())
            }
            val toClose = analyzer
            if (toClose != null && !analysisExecutor.isShutdown) {
                analysisExecutor.execute { toClose.close() }
            }
            analysisExecutor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}
