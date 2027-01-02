package com.nevruz.edelweiss.iap.core.camera

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.SystemClock
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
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
import java.io.File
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
    onCaptureStarted: () -> Unit = {},
    onCaptureFileSaved: (Int, Int) -> Unit = { _, _ -> },
    onCaptureImageReady: (Int, Int) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnIrisFrame by rememberUpdatedState(onIrisFrame)
    val currentOnHighResolutionCapture by rememberUpdatedState(onHighResolutionCapture)
    val currentOnCaptureError by rememberUpdatedState(onCaptureError)
    val currentOnCameraError by rememberUpdatedState(onCameraError)
    val currentOnCaptureStarted by rememberUpdatedState(onCaptureStarted)
    val currentOnCaptureFileSaved by rememberUpdatedState(onCaptureFileSaved)
    val currentOnCaptureImageReady by rememberUpdatedState(onCaptureImageReady)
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
                            // Let CameraX trigger the rear flash only when exposure needs it.
                            // Forcing FLASH_MODE_ON was causing a bright pulse on every
                            // morning/daylight capture and making subjects blink.
                            ImageCapture.FLASH_MODE_AUTO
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

                previewUseCase = preview
                analysisUseCase = analysis
                captureUseCase = capture
                provider = cameraProvider

                // FaceLandmarker model creation can take noticeable time. Never do
                // that work on the main thread while Compose is opening the camera.
                analysisExecutor.execute {
                    val landmarkAnalyzer = try {
                        IrisLandmarkAnalyzer(
                            context = context,
                            onResult = { result -> currentOnIrisFrame(result) },
                            onError = { error -> currentOnCameraError(error) }
                        )
                    } catch (error: Exception) {
                        mainExecutor.execute {
                            if (!disposed) {
                                imageCapture = null
                                currentOnCameraError(error)
                            }
                        }
                        return@execute
                    }

                    mainExecutor.execute {
                        if (disposed || analysisExecutor.isShutdown) {
                            landmarkAnalyzer.close()
                            return@execute
                        }
                        try {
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
                            if (lensFacing == CameraSelector.LENS_FACING_BACK &&
                                !boundCamera.cameraInfo.hasFlashUnit()
                            ) {
                                capture.setFlashMode(ImageCapture.FLASH_MODE_OFF)
                            }
                            analyzer = landmarkAnalyzer
                            imageCapture = capture
                        } catch (error: Exception) {
                            analysis.clearAnalyzer()
                            landmarkAnalyzer.close()
                            imageCapture = null
                            currentOnCameraError(error)
                        }
                    }
                }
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

        val outputFile = File(
            context.cacheDir,
            "iap_capture_${SystemClock.elapsedRealtimeNanos()}.jpg"
        )
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()

        try {
            // JPEG is written by CameraX directly. This avoids converting a 12 MP
            // ImageProxy/YUV frame to Bitmap on the capture callback thread.
            currentOnCaptureStarted()
            capture.takePicture(
                outputOptions,
                captureExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        try {
                            val bounds = BitmapFactory.Options().apply {
                                inJustDecodeBounds = true
                            }
                            BitmapFactory.decodeFile(outputFile.absolutePath, bounds)
                            check(bounds.outWidth > 0 && bounds.outHeight > 0) {
                                "CameraX JPEG dosyası boş veya okunamadı."
                            }
                            currentOnCaptureFileSaved(bounds.outWidth, bounds.outHeight)

                            val bitmap = decodeCaptureBitmap(outputFile)
                            currentOnCaptureImageReady(bitmap.width, bitmap.height)
                            currentOnHighResolutionCapture(bitmap)
                        } catch (error: Exception) {
                            currentOnCaptureError(error)
                        } finally {
                            outputFile.delete()
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        outputFile.delete()
                        currentOnCaptureError(exception)
                    }
                }
            )
        } catch (error: Exception) {
            outputFile.delete()
            currentOnCaptureError(error)
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}


/**
 * Decodes the CameraX JPEG and applies the sensor orientation recorded in EXIF.
 * The returned bitmap is owned by the caller and must be recycled after analysis.
 */
private fun decodeCaptureBitmap(file: File): Bitmap {
    val decoded = BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
            inScaled = false
        }
    ) ?: throw IllegalStateException("CameraX fotoğrafı Bitmap'e dönüştürülemedi.")

    val orientation = runCatching {
        ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val transform = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> transform.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> transform.setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> transform.setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            transform.setRotate(90f)
            transform.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> transform.setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            transform.setRotate(-90f)
            transform.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> transform.setRotate(270f)
        else -> return decoded
    }

    return try {
        Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, transform, true)
            .also { if (it !== decoded) decoded.recycle() }
    } catch (error: Exception) {
        decoded.recycle()
        throw error
    }
}
