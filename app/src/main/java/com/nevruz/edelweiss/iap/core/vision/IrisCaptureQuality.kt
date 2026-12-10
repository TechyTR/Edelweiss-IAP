package com.nevruz.edelweiss.iap.core.vision

/**
 * Conservative capture gate for the current RGB-camera prototype.
 * These thresholds are engineering heuristics, not clinically or biometrically validated.
 */
enum class IrisCaptureQuality(val messageTr: String) {
    NO_FACE("Yüz algılanmadı; kameraya hizalan."),
    EYES_NOT_VISIBLE("Göz/iris algılanamadı; kameraya hizalan."),
    SINGLE_EYE_READY("Tek iris görünür durumda; tek-göz takibi sürüyor."),
    TOO_DARK("Görüntü çok karanlık; ortam ışığını artır."),
    TOO_BRIGHT("Görüntü aşırı parlak; ışığı azalt."),
    IRIS_TOO_SMALL("İris görüntüsü küçük; kameraya biraz yaklaş."),
    READY("İris noktaları takip ediliyor; görüntü temel kontrolleri geçti.")
}

object IrisCaptureQualityEvaluator {
    private const val MIN_LUMA = 45
    private const val MAX_LUMA = 235
    private const val MIN_IRIS_DIAMETER_PX = 14f

    fun evaluate(frame: IrisFrameResult): IrisCaptureQuality {
        if (frame.faceCount <= 0) return IrisCaptureQuality.NO_FACE
        if (frame.eyes.isEmpty()) return IrisCaptureQuality.EYES_NOT_VISIBLE
        if (frame.averageLuma < MIN_LUMA) return IrisCaptureQuality.TOO_DARK
        if (frame.averageLuma > MAX_LUMA) return IrisCaptureQuality.TOO_BRIGHT
        if (frame.eyes.any { it.diameterPx < MIN_IRIS_DIAMETER_PX }) {
            return IrisCaptureQuality.IRIS_TOO_SMALL
        }
        return if (frame.eyes.size == 1) IrisCaptureQuality.SINGLE_EYE_READY else IrisCaptureQuality.READY
    }
}
