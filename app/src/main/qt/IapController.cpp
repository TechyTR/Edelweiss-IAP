#include "IapController.hpp"
#include <QSettings>
#include <QUuid>
#include <algorithm>

namespace {
QString stateToString(uint32_t code) {
    switch (code) {
        case 0: return QStringLiteral("IDLE");
        case 1: return QStringLiteral("WATCH");
        case 2: return QStringLiteral("VERIFY");
        case 3: return QStringLiteral("LEARN");
        case 4: return QStringLiteral("COOLDOWN");
        default: return QStringLiteral("IDLE");
    }
}

QString decisionToString(uint32_t code) {
    switch (code) {
        case 1: return QStringLiteral("USER");
        case 2: return QStringLiteral("STRANGER");
        default: return QStringLiteral("UNKNOWN");
    }
}
}  // namespace

IapController::IapController(QObject* parent)
    : QObject(parent),
      m_rustController(iap_controller_new()) {
    QSettings settings;
    m_enrolled = settings.value(QStringLiteral("profile/enrolled"), false).toBool();
    m_irisId = settings.value(QStringLiteral("profile/irisId"), QString()).toString();
    if (m_enrolled && !m_irisId.isEmpty()) {
        m_statusHint = QStringLiteral("Kayıtlı yerel profil yüklendi.");
    }
}

IapController::~IapController() {
    if (m_rustController != nullptr) {
        iap_controller_free(m_rustController);
        m_rustController = nullptr;
    }
}

void IapController::setEnrolled(bool value) {
    if (m_enrolled == value) return;
    m_enrolled = value;
    QSettings settings;
    settings.setValue(QStringLiteral("profile/enrolled"), m_enrolled);
    emit stateChanged();
}

void IapController::createProfile() {
    const QString raw = QUuid::createUuid().toString(QUuid::WithoutBraces).remove('-').left(8).toUpper();
    m_irisId = QStringLiteral("IRIS-") + raw;
    m_enrolled = true;
    m_statusHint = QStringLiteral("Yerel profil oluşturuldu. Canlı test sekmesinden doğrulamayı deneyebilirsin.");

    QSettings settings;
    settings.setValue(QStringLiteral("profile/enrolled"), true);
    settings.setValue(QStringLiteral("profile/irisId"), m_irisId);

    emit stateChanged();
}

void IapController::resetProfile() {
    m_enrolled = false;
    m_irisId.clear();
    m_identityDecision = QStringLiteral("UNKNOWN");
    m_powerState = QStringLiteral("IDLE");
    m_alertActive = false;
    m_statusHint = QStringLiteral("Profil sıfırlandı. Yeniden kayıt için gözlerini hizala.");

    QSettings settings;
    settings.remove(QStringLiteral("profile/enrolled"));
    settings.remove(QStringLiteral("profile/irisId"));

    emit stateChanged();
}

void IapController::onFrameMetrics(
    quint64 elapsedMs,
    int faceCount,
    int irisPoints,
    double qualityScore,
    double bestSimilarity,
    bool hasBestSimilarity
) {
    const int safeFaces = std::max(0, faceCount);
    const int safeIris = std::clamp(irisPoints, 0, 2);
    const double safeQuality = std::clamp(qualityScore, 0.0, 1.0);

    const CIapStepOutput out = iap_controller_step(
        m_rustController,
        static_cast<uint64_t>(elapsedMs),
        static_cast<uint32_t>(safeFaces),
        static_cast<uint8_t>(safeIris),
        static_cast<float>(safeQuality),
        static_cast<float>(bestSimilarity),
        hasBestSimilarity ? 1 : 0,
        0.0f,
        0
    );

    m_irisPointsCount = safeIris;
    m_qualityScore = safeQuality;
    m_powerState = stateToString(out.state);
    m_identityDecision = decisionToString(out.decision);
    m_nextPollIntervalMs = static_cast<int>(out.next_poll_interval_ms);
    m_alertActive = (out.alert_required != 0);

    if (safeFaces == 0) {
        m_statusHint = QStringLiteral("Yüz algılanmadı; düşük güç izleme modunda bekleniyor.");
    } else if (safeIris == 0) {
        m_statusHint = QStringLiteral("İris noktaları net değil; kameraya biraz yaklaş.");
    } else if (safeQuality < 0.45) {
        m_statusHint = QStringLiteral("Kontrast veya ışık yetersiz; ortam ışığını dengele.");
    } else if (m_identityDecision == QStringLiteral("STRANGER")) {
        m_statusHint = QStringLiteral("Tanımlı kullanıcı dışında biri algılandı.");
    } else if (m_identityDecision == QStringLiteral("USER")) {
        m_statusHint = QStringLiteral("Kimlik doğrulandı; cihaz içi oturum güvenli.");
    } else {
        m_statusHint = QStringLiteral("İris noktaları takipte; kalite doğrulama için uygun.");
    }

    emit stateChanged();
}
