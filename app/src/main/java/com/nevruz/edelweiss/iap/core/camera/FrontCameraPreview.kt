package com.nevruz.edelweiss.iap.core.camera

import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * CameraX preview-only isolation stage.
 *
 * ImageAnalysis, MediaPipe and JNI are intentionally not started here.
 * This keeps the camera preview independent from the currently unverified
 * native/vision pipeline, so startup stability can be tested separately.
 */
@Composable
fun FrontCameraPreview(
    modifier: Modifier = Modifier,
    onIrisFrame: (com.nevruz.edelweiss.iap.core.vision.IrisFrameResult) -> Unit,
    onCameraError: (Exception) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(previewView, lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        var disposed = false
        var provider: ProcessCameraProvider? = null
        var previewUseCase: Preview? = null

        future.addListener({
            if (disposed) return@addListener
            try {
                val cameraProvider = future.get()
                if (disposed) return@addListener

                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                previewUseCase = preview
                provider = cameraProvider

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    preview
                )
            } catch (error: Exception) {
                onCameraError(error)
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            val p = provider
            val useCase = previewUseCase
            if (p != null && useCase != null) {
                p.unbind(useCase)
            }
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}
