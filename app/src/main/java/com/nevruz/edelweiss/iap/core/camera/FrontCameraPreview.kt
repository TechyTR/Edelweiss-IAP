
package com.nevruz.edelweiss.iap.core.camera

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nevruz.edelweiss.iap.core.vision.FaceDetectionAnalyzer
import java.util.concurrent.Executors

@Composable
fun FrontCameraPreview(
    modifier: Modifier = Modifier,
    onFacesDetected: (Int) -> Unit,
    onCameraError: (Exception) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val latestFacesCallback = rememberUpdatedState(onFacesDetected)
    val latestErrorCallback = rememberUpdatedState(onCameraError)

    val cameraExecutor = remember {
        Executors.newSingleThreadExecutor()
    }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode =
                PreviewView.ImplementationMode.PERFORMANCE

            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(cameraExecutor) {
        onDispose {
            cameraExecutor.shutdown()
        }
    }

    DisposableEffect(
        previewView,
        lifecycleOwner,
        cameraExecutor
    ) {
        val cameraProviderFuture =
            ProcessCameraProvider.getInstance(context)

        var disposed = false
        var cameraProvider: ProcessCameraProvider? = null
        var previewUseCase: Preview? = null
        var analysisUseCase: ImageAnalysis? = null
        var faceAnalyzer: FaceDetectionAnalyzer? = null

        cameraProviderFuture.addListener({

            if (disposed) return@addListener

            try {
                val provider = cameraProviderFuture.get()
                cameraProvider = provider

                val preview = Preview.Builder()
                    .build()
                    .also {
                        it.setSurfaceProvider(
                            previewView.surfaceProvider
                        )
                    }

                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(
                        android.util.Size(480, 360)
                    )
                    .setBackpressureStrategy(
                        ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                    )
                    .build()

                val analyzer = FaceDetectionAnalyzer(
                    onFacesDetected = {
                        latestFacesCallback.value(it)
                    },
                    onError = {
                        latestErrorCallback.value(it)
                    }
                )

                previewUseCase = preview
                analysisUseCase = analysis
                faceAnalyzer = analyzer

                analysis.setAnalyzer(
                    cameraExecutor,
                    analyzer
                )

                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    preview,
                    analysis
                )

            } catch (error: Exception) {
                analysisUseCase?.clearAnalyzer()
                faceAnalyzer?.close()
                latestErrorCallback.value(error)
            }

        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true

            analysisUseCase?.clearAnalyzer()

            val preview = previewUseCase
            val analysis = analysisUseCase

            if (preview != null && analysis != null) {
                cameraProvider?.unbind(preview, analysis)
            }

            faceAnalyzer?.close()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}
