#pragma once

#include <QObject>
#include <QRectF>
#include <QString>
#include <QVector>
#include <cstdint>

struct PrototypeIrisEngine;

extern "C" {
struct CPrototypeOutput {
    uint32_t state;
    uint32_t overall_decision;
    uint32_t left_decision;
    uint32_t right_decision;
    float left_similarity;
    float right_similarity;
    uint8_t single_eye_stranger_alert;
    uint8_t deep_analysis_enabled;
    uint32_t memory_samples;
    uint64_t next_poll_interval_ms;
};

PrototypeIrisEngine* iap_proto_engine_new(size_t max_memory_samples);
void iap_proto_engine_free(PrototypeIrisEngine* ptr);
uint8_t iap_proto_enroll(PrototypeIrisEngine* ptr, const float* vec_ptr, size_t len);
uint8_t iap_proto_learn_sample(
    PrototypeIrisEngine* ptr,
    uint64_t elapsed_ms,
    const float* vec_ptr,
    size_t len,
    float quality,
    uint32_t env_code
);
uint8_t iap_proto_similarity(
    const PrototypeIrisEngine* ptr,
    const float* vec_ptr,
    size_t len,
    float* out_sim
);
CPrototypeOutput iap_proto_step(
    PrototypeIrisEngine* ptr,
    uint64_t elapsed_ms,
    uint32_t face_count,
    uint32_t env_code,
    uint8_t has_left,
    float lx, float ly, float lw, float lh, float lq, float lsim, uint8_t has_lsim,
    uint8_t has_right,
    float rx, float ry, float rw, float rh, float rq, float rsim, uint8_t has_rsim
);
}

class IapController : public QObject {
    Q_OBJECT
    Q_PROPERTY(bool cameraGranted READ cameraGranted WRITE setCameraGranted NOTIFY stateChanged)
    Q_PROPERTY(bool enrolled READ enrolled NOTIFY stateChanged)
    Q_PROPERTY(QString irisId READ irisId NOTIFY stateChanged)
    Q_PROPERTY(QString environmentMode READ environmentMode WRITE setEnvironmentMode NOTIFY stateChanged)
    Q_PROPERTY(QString powerState READ powerState NOTIFY stateChanged)
    Q_PROPERTY(QString overallDecision READ overallDecision NOTIFY stateChanged)
    Q_PROPERTY(QString leftDecision READ leftDecision NOTIFY stateChanged)
    Q_PROPERTY(QString rightDecision READ rightDecision NOTIFY stateChanged)
    Q_PROPERTY(QRectF leftEyeBox READ leftEyeBox NOTIFY stateChanged)
    Q_PROPERTY(QRectF rightEyeBox READ rightEyeBox NOTIFY stateChanged)
    Q_PROPERTY(bool hasLeftEye READ hasLeftEye NOTIFY stateChanged)
    Q_PROPERTY(bool hasRightEye READ hasRightEye NOTIFY stateChanged)
    Q_PROPERTY(bool deepAnalysisActive READ deepAnalysisActive NOTIFY stateChanged)
    Q_PROPERTY(int memorySamples READ memorySamples NOTIFY stateChanged)
    Q_PROPERTY(int nextPollIntervalMs READ nextPollIntervalMs NOTIFY stateChanged)
    Q_PROPERTY(bool strangerAlert READ strangerAlert NOTIFY stateChanged)
    Q_PROPERTY(QString statusHint READ statusHint NOTIFY stateChanged)

public:
    explicit IapController(QObject* parent = nullptr);
    ~IapController() override;

    bool cameraGranted() const { return m_cameraGranted; }
    void setCameraGranted(bool granted);

    bool enrolled() const { return m_enrolled; }
    QString irisId() const { return m_irisId; }
    QString environmentMode() const { return m_environmentMode; }
    void setEnvironmentMode(const QString& mode);

    QString powerState() const { return m_powerState; }
    QString overallDecision() const { return m_overallDecision; }
    QString leftDecision() const { return m_leftDecision; }
    QString rightDecision() const { return m_rightDecision; }
    QRectF leftEyeBox() const { return m_leftEyeBox; }
    QRectF rightEyeBox() const { return m_rightEyeBox; }
    bool hasLeftEye() const { return m_hasLeftEye; }
    bool hasRightEye() const { return m_hasRightEye; }
    bool deepAnalysisActive() const { return m_deepAnalysisActive; }
    int memorySamples() const { return m_memorySamples; }
    int nextPollIntervalMs() const { return m_nextPollIntervalMs; }
    bool strangerAlert() const { return m_strangerAlert; }
    QString statusHint() const { return m_statusHint; }

    Q_INVOKABLE void requestCameraPermission();
    Q_INVOKABLE void enrollCurrentEye(const QVector<float>& feature);
    Q_INVOKABLE void resetEnrollment();
    Q_INVOKABLE void ingestRgbEyeFrame(
        quint64 elapsedMs,
        int faceCount,
        bool hasLeft,
        double lx, double ly, double lw, double lh, double lq,
        const QVector<float>& leftFeature,
        bool hasRight,
        double rx, double ry, double rw, double rh, double rq,
        const QVector<float>& rightFeature
    );

signals:
    void stateChanged();

private:
    PrototypeIrisEngine* m_engine = nullptr;
    bool m_cameraGranted = false;
    bool m_enrolled = false;
    QString m_irisId;
    QString m_environmentMode = QStringLiteral("HOME");
    QString m_powerState = QStringLiteral("IDLE");
    QString m_overallDecision = QStringLiteral("UNKNOWN");
    QString m_leftDecision = QStringLiteral("UNKNOWN");
    QString m_rightDecision = QStringLiteral("UNKNOWN");
    QRectF m_leftEyeBox;
    QRectF m_rightEyeBox;
    bool m_hasLeftEye = false;
    bool m_hasRightEye = false;
    bool m_deepAnalysisActive = false;
    int m_memorySamples = 0;
    int m_nextPollIntervalMs = 220;
    bool m_strangerAlert = false;
    QString m_statusHint = QStringLiteral("Başlamak için ön kamera izni ver.");
};
