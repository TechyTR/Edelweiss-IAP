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
import com.nevruz.edelweiss.iap.core.vision.IrisFrameResult
import com.nevruz.edelweiss.iap.core.vision.IrisLandmarkAnalyzer
import java.util.concurrent.Executors

@Composable
fun FrontCameraPreview(
    modifier: Modifier = Modifier,
    onIrisFrame: (IrisFrameResult) -> Unit,
    onCameraError: (Exception) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestFrame = rememberUpdatedState(onIrisFrame)
    val latestError = rememberUpdatedState(onCameraError)
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(previewView, lifecycleOwner, cameraExecutor) {
        val future = ProcessCameraProvider.getInstance(context)
        var disposed = false
        var provider: ProcessCameraProvider? = null
        var preview: Preview? = null
        var analysis: ImageAnalysis? = null
        var analyzer: IrisLandmarkAnalyzer? = null

        future.addListener({
            if (disposed) return@addListener
            try {
                val cameraProvider = future.get()
                if (disposed) return@addListener
                provider = cameraProvider

                val previewUseCase = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysisUseCase = ImageAnalysis.Builder()
                    .setTargetResolution(android.util.Size(1280, 720))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                val irisAnalyzer = IrisLandmarkAnalyzer(
                    context = context,
                    onResult = { latestFrame.value(it) },
                    onError = { latestError.value(it) }
                )
                preview = previewUseCase
                analysis = analysisUseCase
                analyzer = irisAnalyzer
                analysisUseCase.setAnalyzer(cameraExecutor, irisAnalyzer)
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    previewUseCase,
                    analysisUseCase
                )
            } catch (error: Exception) {
                analysis?.clearAnalyzer()
                val toClose = analyzer
                if (toClose != null) {
                    cameraExecutor.execute { toClose.close() }
                }
                latestError.value(error)
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            analysis?.clearAnalyzer()
            val p = provider
            val previewUseCase = preview
            val analysisUseCase = analysis
            if (p != null) {
                if (previewUseCase != null) p.unbind(previewUseCase)
                if (analysisUseCase != null) p.unbind(analysisUseCase)
            }

            // Close MediaPipe only after any in-flight analyzer task has finished.
            val toClose = analyzer
            if (toClose != null && !cameraExecutor.isShutdown) {
                cameraExecutor.execute { toClose.close() }
            }
            cameraExecutor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}
