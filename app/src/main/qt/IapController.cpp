#include "IapController.hpp"
#include <QSettings>
#include <QUuid>
#include <algorithm>

namespace {
QString stateLabel(uint32_t code) {
    switch (code) {
        case 0: return QStringLiteral("IDLE");
        case 1: return QStringLiteral("WATCH");
        case 2: return QStringLiteral("VERIFY");
        case 3: return QStringLiteral("LEARN");
        case 4: return QStringLiteral("COOLDOWN");
        default: return QStringLiteral("IDLE");
    }
}

QString decisionLabel(uint32_t code) {
    switch (code) {
        case 1: return QStringLiteral("USER");
        case 2: return QStringLiteral("STRANGER");
        default: return QStringLiteral("UNKNOWN");
    }
}

uint32_t envCodeFromMode(const QString& mode) {
    return (mode.toUpper() == QStringLiteral("PUBLIC")) ? 1U : 0U;
}
}  // namespace

IapController::IapController(QObject* parent)
    : QObject(parent),
      m_engine(iap_proto_engine_new(32)) {
    QSettings s;
    m_cameraGranted = s.value(QStringLiteral("proto/cameraGranted"), false).toBool();
    m_enrolled = s.value(QStringLiteral("proto/enrolled"), false).toBool();
    m_irisId = s.value(QStringLiteral("proto/irisId"), QString()).toString();
    m_environmentMode = s.value(QStringLiteral("proto/envMode"), QStringLiteral("HOME")).toString();
    if (m_cameraGranted) {
        m_statusHint = m_enrolled
            ? QStringLiteral("Ön kamera hazır; ev/toplum profili aktif.")
            : QStringLiteral("Ön kamera hazır; ilk göz kaydını al.");
    }
}

IapController::~IapController() {
    if (m_engine != nullptr) {
        iap_proto_engine_free(m_engine);
        m_engine = nullptr;
    }
}

void IapController::setCameraGranted(bool granted) {
    if (m_cameraGranted == granted) return;
    m_cameraGranted = granted;
    QSettings s;
    s.setValue(QStringLiteral("proto/cameraGranted"), m_cameraGranted);
    m_statusHint = m_cameraGranted
        ? QStringLiteral("Ön kamera açıldı; göz çerçeveleri izleniyor.")
        : QStringLiteral("Kamera izni kapalı.");
    emit stateChanged();
}

void IapController::requestCameraPermission() {
    setCameraGranted(true);
}

void IapController::setEnvironmentMode(const QString& mode) {
    const QString normalized = (mode.toUpper() == QStringLiteral("PUBLIC"))
        ? QStringLiteral("PUBLIC")
        : QStringLiteral("HOME");
    if (m_environmentMode == normalized) return;
    m_environmentMode = normalized;
    QSettings s;
    s.setValue(QStringLiteral("proto/envMode"), m_environmentMode);
    m_statusHint = (m_environmentMode == QStringLiteral("HOME"))
        ? QStringLiteral("EV modu: derin analiz ve periyodik öğrenme hafızası aktif.")
        : QStringLiteral("TOPLUM modu: hızlı yabancı/tek-göz koruması ve düşük güç aktif.");
    emit stateChanged();
}

void IapController::enrollCurrentEye(const QVector<float>& feature) {
    if (feature.isEmpty()) return;
    if (iap_proto_enroll(m_engine, feature.constData(), static_cast<size_t>(feature.size())) == 0) {
        return;
    }
    const QString code = QUuid::createUuid().toString(QUuid::WithoutBraces).remove('-').left(8).toUpper();
    m_irisId = QStringLiteral("RGB-IRIS-") + code;
    m_enrolled = true;

    QSettings s;
    s.setValue(QStringLiteral("proto/enrolled"), true);
    s.setValue(QStringLiteral("proto/irisId"), m_irisId);

    m_statusHint = QStringLiteral("İlk göz kaydı hafızaya alındı.");
    emit stateChanged();
}

void IapController::resetEnrollment() {
    if (m_engine != nullptr) {
        iap_proto_engine_free(m_engine);
        m_engine = iap_proto_engine_new(32);
    }
    m_enrolled = false;
    m_irisId.clear();
    m_memorySamples = 0;
    m_overallDecision = QStringLiteral("UNKNOWN");
    m_leftDecision = QStringLiteral("UNKNOWN");
    m_rightDecision = QStringLiteral("UNKNOWN");
    m_strangerAlert = false;

    QSettings s;
    s.remove(QStringLiteral("proto/enrolled"));
    s.remove(QStringLiteral("proto/irisId"));

    m_statusHint = QStringLiteral("Kayıt ve öğrenme hafızası sıfırlandı.");
    emit stateChanged();
}

void IapController::ingestRgbEyeFrame(
    quint64 elapsedMs,
    int faceCount,
    bool hasLeft,
    double lx, double ly, double lw, double lh, double lq,
    const QVector<float>& leftFeature,
    bool hasRight,
    double rx, double ry, double rw, double rh, double rq,
    const QVector<float>& rightFeature
) {
    if (!m_cameraGranted || m_engine == nullptr) return;

    const uint32_t envCode = envCodeFromMode(m_environmentMode);

    float lSim = 0.0f;
    uint8_t hasLSim = 0;
    if (hasLeft && !leftFeature.isEmpty()) {
        hasLSim = iap_proto_similarity(
            m_engine, leftFeature.constData(), static_cast<size_t>(leftFeature.size()), &lSim
        );
    }

    float rSim = 0.0f;
    uint8_t hasRSim = 0;
    if (hasRight && !rightFeature.isEmpty()) {
        hasRSim = iap_proto_similarity(
            m_engine, rightFeature.constData(), static_cast<size_t>(rightFeature.size()), &rSim
        );
    }

    const CPrototypeOutput out = iap_proto_step(
        m_engine,
        static_cast<uint64_t>(elapsedMs),
        static_cast<uint32_t>(std::max(0, faceCount)),
        envCode,
        hasLeft ? 1 : 0,
        static_cast<float>(lx), static_cast<float>(ly),
        static_cast<float>(lw), static_cast<float>(lh),
        static_cast<float>(lq), lSim, hasLSim,
        hasRight ? 1 : 0,
        static_cast<float>(rx), static_cast<float>(ry),
        static_cast<float>(rw), static_cast<float>(rh),
        static_cast<float>(rq), rSim, hasRSim
    );

    // Continual learning in HOME mode when user eye is matched and quality is sufficient.
    if (out.deep_analysis_enabled != 0 && out.overall_decision == 1) {
        if (hasLeft && !leftFeature.isEmpty() && out.left_decision == 1) {
            iap_proto_learn_sample(
                m_engine, elapsedMs, leftFeature.constData(),
                static_cast<size_t>(leftFeature.size()), static_cast<float>(lq), envCode
            );
        } else if (hasRight && !rightFeature.isEmpty() && out.right_decision == 1) {
            iap_proto_learn_sample(
                m_engine, elapsedMs, rightFeature.constData(),
                static_cast<size_t>(rightFeature.size()), static_cast<float>(rq), envCode
            );
        }
    }

    m_hasLeftEye = hasLeft;
    m_hasRightEye = hasRight;
    m_leftEyeBox = QRectF(lx, ly, lw, lh);
    m_rightEyeBox = QRectF(rx, ry, rw, rh);
    m_leftDecision = decisionLabel(out.left_decision);
    m_rightDecision = decisionLabel(out.right_decision);
    m_overallDecision = decisionLabel(out.overall_decision);
    m_powerState = stateLabel(out.state);
    m_deepAnalysisActive = (out.deep_analysis_enabled != 0);
    m_memorySamples = static_cast<int>(out.memory_samples);
    m_nextPollIntervalMs = static_cast<int>(out.next_poll_interval_ms);
    m_strangerAlert = (out.single_eye_stranger_alert != 0);

    if (m_strangerAlert) {
        m_statusHint = QStringLiteral("YABANCI GÖZ TESPİTİ: Tek göz bile yabancı eşleşti!");
    } else if (m_overallDecision == QStringLiteral("USER")) {
        m_statusHint = m_deepAnalysisActive
            ? QStringLiteral("Kullanıcı doğrulandı • Ev bellek örneği: %1").arg(m_memorySamples)
            : QStringLiteral("Kullanıcı doğrulandı • Toplum koruması aktif.");
    } else if (faceCount <= 0) {
        m_statusHint = QStringLiteral("Yüz bekleniyor; düşük güç izleme açık.");
    } else {
        m_statusHint = QStringLiteral("Gözler kare içinde izleniyor (%1).").arg(m_powerState);
    }

    emit stateChanged();
}
