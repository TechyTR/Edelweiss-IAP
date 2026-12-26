package com.nevruz.edelweiss.iap.core.vision

enum class IrisCaptureQuality(val messageTr: String) {
    NO_FACE("Göz referansı bulunamadı; kameraya hizalan."),
    MULTIPLE_FACES("Birden fazla yüz algılandı; kişi takibi belirsiz, tehdit kararı verilmedi."),
    EYES_NOT_VISIBLE("Göz/iris noktaları algılanamadı; kameraya hizalan."),
    SINGLE_EYE_READY("Tek göz bölgesi yeterli; diğer göz yeniden hizalanmalı."),
    TOO_DARK("Göz bölgesi karanlık; ortam ışığını artır."),
    TOO_BRIGHT("Göz bölgesi aşırı parlak; ışığı azalt."),
    LOW_CONTRAST("Göz çevresindeki yerel kontrast düşük."),
    BLURRY("Göz çevresi net değil; hareketi azalt ve odağın oturmasını bekle."),
    IRIS_TOO_SMALL("İris görüntüsü çok küçük; kameraya biraz yaklaş."),
    LOW_REGION_QUALITY("Göz bölgesi görüntü kalitesi yetersiz."),
    READY("İki göz bölgesi kalite kontrollerini geçti.")
}

object IrisCaptureQualityEvaluator {
    private const val MIN_IRIS_DIAMETER_PX = 10f
    private const val MIN_REGION_QUALITY = 0.36f
    private const val MIN_CONTRAST = 8f
    private const val MIN_SHARPNESS = 0.12f

    fun evaluate(frame: IrisFrameResult): IrisCaptureQuality {
        if (frame.faceCount > 1) return IrisCaptureQuality.MULTIPLE_FACES
        if (frame.faceCount <= 0) return IrisCaptureQuality.NO_FACE
        if (frame.eyes.isEmpty()) return IrisCaptureQuality.EYES_NOT_VISIBLE
        if (frame.eyes.all { it.meanLuma < 35 }) return IrisCaptureQuality.TOO_DARK
        if (frame.eyes.all { it.meanLuma > 235 }) return IrisCaptureQuality.TOO_BRIGHT
        if (frame.eyes.any { it.diameterPx < MIN_IRIS_DIAMETER_PX }) {
            return IrisCaptureQuality.IRIS_TOO_SMALL
        }
        if (frame.eyes.any { it.contrastStdDev < MIN_CONTRAST }) {
            return IrisCaptureQuality.LOW_CONTRAST
        }
        if (frame.eyes.any { it.sharpnessScore < MIN_SHARPNESS }) {
            return IrisCaptureQuality.BLURRY
        }
        if (frame.eyes.any { it.qualityScore < MIN_REGION_QUALITY }) {
            return IrisCaptureQuality.LOW_REGION_QUALITY
        }
        return if (frame.eyes.size == 1) {
            IrisCaptureQuality.SINGLE_EYE_READY
        } else {
            IrisCaptureQuality.READY
        }
    }

    fun isEyeUsable(eye: IrisEyePoint?): Boolean =
        eye != null &&
            eye.rgbFeature != null &&
            eye.diameterPx >= MIN_IRIS_DIAMETER_PX &&
            eye.qualityScore >= MIN_REGION_QUALITY &&
            eye.contrastStdDev >= MIN_CONTRAST &&
            eye.sharpnessScore >= MIN_SHARPNESS &&
            eye.clippedFraction <= 0.35f
}
