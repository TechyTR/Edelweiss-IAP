package com.nevruz.edelweiss.iap.core.camera

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Matrix
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nevruz.edelweiss.iap.core.vision.IrisLandmarkAnalyzer
import java.util.concurrent.Executors

/**
 * Live analysis remains deliberately lightweight (640x480); still capture uses
 * ImageCapture targets a 12MP-class 4:3 still to balance iris detail and memory
 * pressure. CameraX may choose a different supported size; the returned Bitmap
 * dimensions are the authoritative measurement.
 */
@Composable
fun AdaptiveCameraPreview(
    modifier: Modifier = Modifier,
    lensFacing: Int,
    captureRequestId: Int,
    onIrisFrame: (com.nevruz.edelweiss.iap.core.vision.IrisFrameResult) -> Unit,
    onHighResolutionCapture: (Bitmap) -> Unit,
    onCaptureError: (Exception) -> Unit,
    onCameraError: (Exception) -> Unit,
    onCaptureStarted: () -> Unit = {}
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnIrisFrame by rememberUpdatedState(onIrisFrame)
    val currentOnHighResolutionCapture by rememberUpdatedState(onHighResolutionCapture)
    val currentOnCaptureError by rememberUpdatedState(onCaptureError)
    val currentOnCameraError by rememberUpdatedState(onCameraError)
    val currentOnCaptureStarted by rememberUpdatedState(onCaptureStarted)
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var lastHandledCaptureRequest by remember { mutableIntStateOf(0) }
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    // JPEG/YUV-to-Bitmap conversion can be expensive at 12 MP. Keep it off the
    // main thread so the preview and Compose flash overlay remain responsive.
    val captureExecutor = remember(context) {
        Executors.newSingleThreadExecutor { task ->
            Thread(task, "iap-image-capture").apply { priority = Thread.NORM_PRIORITY }
        }
    }
    DisposableEffect(captureExecutor) {
        onDispose { captureExecutor.shutdown() }
    }

    DisposableEffect(previewView, lifecycleOwner, configuration.orientation, lensFacing) {
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val future = ProcessCameraProvider.getInstance(context)
        var disposed = false
        var provider: ProcessCameraProvider? = null
        var previewUseCase: Preview? = null
        var analysisUseCase: ImageAnalysis? = null
        var captureUseCase: ImageCapture? = null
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
                    .build()
                    .also { it.setSurfaceProvider(previewView.surfaceProvider) }

                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(android.util.Size(640, 480))
                    .setTargetRotation(targetRotation)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    // Rear enrollment captures use CameraX's exposure-synchronised
                    // still flash. The front camera keeps its existing screen flash.
                    .setFlashMode(
                        if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            ImageCapture.FLASH_MODE_ON
                        } else {
                            ImageCapture.FLASH_MODE_OFF
                        }
                    )
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    android.util.Size(4032, 3024),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                                )
                            )
                            .build()
                    )
                    .setTargetRotation(targetRotation)
                    .build()

                val landmarkAnalyzer = IrisLandmarkAnalyzer(
                    context = context,
                    onResult = { result -> currentOnIrisFrame(result) },
                    onError = { error -> currentOnCameraError(error) }
                )
                analysis.setAnalyzer(analysisExecutor, landmarkAnalyzer)

                cameraProvider.unbindAll()
                val boundCamera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.Builder().requireLensFacing(lensFacing).build(),
                    preview,
                    analysis,
                    capture
                )
                // Some devices expose a rear camera without a flash unit.
                // Do not leave the capture use case in a misleading flash-on state.
                if (lensFacing == CameraSelector.LENS_FACING_BACK &&
                    !boundCamera.cameraInfo.hasFlashUnit()
                ) {
                    capture.setFlashMode(ImageCapture.FLASH_MODE_OFF)
                }

                previewUseCase = preview
                analysisUseCase = analysis
                captureUseCase = capture
                analyzer = landmarkAnalyzer
                provider = cameraProvider
                imageCapture = capture
            } catch (error: Exception) {
                analysisUseCase?.clearAnalyzer()
                analyzer?.close()
                imageCapture = null
                currentOnCameraError(error)
            }
        }, mainExecutor)

        onDispose {
            disposed = true
            imageCapture = null
            analysisUseCase?.clearAnalyzer()
            provider?.let { cameraProvider ->
                val uses = listOfNotNull(previewUseCase, analysisUseCase, captureUseCase)
                if (uses.isNotEmpty()) cameraProvider.unbind(*uses.toTypedArray())
            }
            val toClose = analyzer
            if (toClose != null && !analysisExecutor.isShutdown) {
                analysisExecutor.execute { toClose.close() }
            }
            analysisExecutor.shutdown()
        }
    }

    LaunchedEffect(captureRequestId, imageCapture) {
        val capture = imageCapture ?: return@LaunchedEffect
        if (captureRequestId <= lastHandledCaptureRequest) return@LaunchedEffect
        lastHandledCaptureRequest = captureRequestId
        try {
            capture.takePicture(
                captureExecutor,
                object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureStarted() {
                    currentOnCaptureStarted()
                }

                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val source = image.toBitmap()
                        val rotation = image.imageInfo.rotationDegrees
                        val bitmap = if (rotation == 0) source else {
                            Bitmap.createBitmap(
                                source, 0, 0, source.width, source.height,
                                Matrix().apply { postRotate(rotation.toFloat()) }, true
                            ).also { if (it !== source) source.recycle() }
                        }
                        currentOnHighResolutionCapture(bitmap)
                    } catch (error: Exception) {
                        currentOnCaptureError(error)
                    } finally {
                        image.close()
                    }
                }

                    override fun onError(exception: androidx.camera.core.ImageCaptureException) {
                        currentOnCaptureError(exception)
                    }
                }
            )
        } catch (error: Exception) {
            currentOnCaptureError(error)
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}
