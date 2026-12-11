#pragma once

#include <QObject>
#include <QString>
#include <cstdint>

struct AdaptiveController;

extern "C" {
struct CIapStepOutput {
    uint32_t state;
    uint32_t decision;
    uint64_t next_poll_interval_ms;
    uint8_t alert_required;
};

AdaptiveController* iap_controller_new();
void iap_controller_free(AdaptiveController* ptr);
CIapStepOutput iap_controller_step(
    AdaptiveController* ptr,
    uint64_t elapsed_ms,
    uint32_t face_count,
    uint8_t iris_points_detected,
    float quality_score,
    float best_similarity,
    uint8_t has_best_similarity,
    float second_similarity,
    uint8_t has_second_similarity
);
}

class IapController : public QObject {
    Q_OBJECT
    Q_PROPERTY(bool enrolled READ enrolled WRITE setEnrolled NOTIFY stateChanged)
    Q_PROPERTY(QString irisId READ irisId NOTIFY stateChanged)
    Q_PROPERTY(QString powerState READ powerState NOTIFY stateChanged)
    Q_PROPERTY(QString identityDecision READ identityDecision NOTIFY stateChanged)
    Q_PROPERTY(int irisPointsCount READ irisPointsCount NOTIFY stateChanged)
    Q_PROPERTY(double qualityScore READ qualityScore NOTIFY stateChanged)
    Q_PROPERTY(QString statusHint READ statusHint NOTIFY stateChanged)
    Q_PROPERTY(int nextPollIntervalMs READ nextPollIntervalMs NOTIFY stateChanged)
    Q_PROPERTY(bool alertActive READ alertActive NOTIFY stateChanged)

public:
    explicit IapController(QObject* parent = nullptr);
    ~IapController() override;

    bool enrolled() const { return m_enrolled; }
    void setEnrolled(bool value);

    QString irisId() const { return m_irisId; }
    QString powerState() const { return m_powerState; }
    QString identityDecision() const { return m_identityDecision; }
    int irisPointsCount() const { return m_irisPointsCount; }
    double qualityScore() const { return m_qualityScore; }
    QString statusHint() const { return m_statusHint; }
    int nextPollIntervalMs() const { return m_nextPollIntervalMs; }
    bool alertActive() const { return m_alertActive; }

    Q_INVOKABLE void createProfile();
    Q_INVOKABLE void resetProfile();
    Q_INVOKABLE void onFrameMetrics(
        quint64 elapsedMs,
        int faceCount,
        int irisPoints,
        double qualityScore,
        double bestSimilarity,
        bool hasBestSimilarity
    );

signals:
    void stateChanged();

private:
    AdaptiveController* m_rustController = nullptr;
    bool m_enrolled = false;
    QString m_irisId;
    QString m_powerState = QStringLiteral("IDLE");
    QString m_identityDecision = QStringLiteral("UNKNOWN");
    int m_irisPointsCount = 0;
    double m_qualityScore = 0.0;
    QString m_statusHint = QStringLiteral("Kamera hazır; gözlerini rehber çerçeveye hizala.");
    int m_nextPollIntervalMs = 250;
    bool m_alertActive = false;
};
