package com.nevruz.edelweiss.iap.core.camera

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.util.Size
import androidx.camera.core.CameraSelector

data class CameraCapabilityReport(
    val lensFacing: Int,
    val cameraCount: Int,
    val cameraIds: List<String>,
    val largestJpegSize: Size?,
    val minimumFocusDistanceDiopters: Float?,
    val focalLengthsMm: List<Float>,
    val autofocusAvailable: Boolean,
    val summary: String
)

/**
 * Reads camera hardware metadata before enrollment. These are advertised camera
 * capabilities, not a guarantee that a given close-up image will be sharp.
 */
object CameraCapabilityLab {
    fun inspect(context: Context, lensFacing: Int): CameraCapabilityReport {
        val manager = context.applicationContext.getSystemService(CameraManager::class.java)
        val matching = runCatching {
            manager.cameraIdList.mapNotNull { id ->
                val characteristics = manager.getCameraCharacteristics(id)
                val facing = characteristics.get(CameraCharacteristics.LENS_FACING)
                val expected = when (lensFacing) {
                    CameraSelector.LENS_FACING_FRONT -> CameraCharacteristics.LENS_FACING_FRONT
                    else -> CameraCharacteristics.LENS_FACING_BACK
                }
                if (facing != expected) return@mapNotNull null
                val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val largest = map?.getOutputSizes(ImageFormat.JPEG)
                    ?.maxByOrNull { it.width.toLong() * it.height.toLong() }
                CameraCapabilityReport(
                    lensFacing = lensFacing,
                    cameraCount = 1,
                    cameraIds = listOf(id),
                    largestJpegSize = largest,
                    minimumFocusDistanceDiopters =
                        characteristics.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE),
                    focalLengthsMm = characteristics
                        .get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                        ?.toList().orEmpty(),
                    autofocusAvailable = characteristics.get(
                        CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES
                    )?.any { it != CameraCharacteristics.CONTROL_AF_MODE_OFF } == true,
                    summary = ""
                )
            }
        }.getOrElse { emptyList() }

        val largest = matching.maxByOrNull {
            val size = it.largestJpegSize
            if (size == null) 0L else size.width.toLong() * size.height.toLong()
        }
        val facingLabel = if (lensFacing == CameraSelector.LENS_FACING_FRONT) "Ön" else "Arka"
        val sizeText = largest?.largestJpegSize?.let { "${it.width}×${it.height}" } ?: "bilinmiyor"
        val focusText = largest?.minimumFocusDistanceDiopters?.let {
            if (it <= 0f) "sabit/odak sınırı bilinmiyor" else String.format(
                java.util.Locale.US, "%.2f D", it
            )
        } ?: "bilinmiyor"
        val autofocus = if (largest?.autofocusAvailable == true) "AF mevcut" else "AF bilgisi yok"
        val summary = if (largest == null) {
            "$facingLabel kamera donanım bilgisi okunamadı."
        } else {
            "$facingLabel kamera · en büyük JPEG $sizeText · yakın odak ${focusText} · $autofocus"
        }
        return largest?.copy(
            cameraCount = matching.size,
            cameraIds = matching.flatMap { it.cameraIds },
            summary = summary
        ) ?: CameraCapabilityReport(
            lensFacing = lensFacing,
            cameraCount = 0,
            cameraIds = emptyList(),
            largestJpegSize = null,
            minimumFocusDistanceDiopters = null,
            focalLengthsMm = emptyList(),
            autofocusAvailable = false,
            summary = summary
        )
    }
}
