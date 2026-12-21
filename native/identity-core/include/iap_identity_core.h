#ifndef IAP_IDENTITY_CORE_H
#define IAP_IDENTITY_CORE_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/*
 * Stable C ABI for native/identity-core.
 *
 * Enum values:
 *   state: 0 IDLE, 1 WATCH, 2 VERIFY, 3 LEARN, 4 COOLDOWN
 *   decision: 0 UNKNOWN, 1 USER, 2 STRANGER
 *   environment: 0 HOME, 1 PUBLIC; unknown values use PUBLIC policy
 *
 * Feature vectors are capped at 512 floats. Callers must pass valid,
 * readable pointers for the duration of each call. The engine owns no
 * caller-provided feature memory after the call returns.
 */
typedef struct IapPrototypeOutput {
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
} IapPrototypeOutput;

typedef struct IapPrototypeEngine IapPrototypeEngine;

IapPrototypeEngine* iap_proto_engine_new(size_t max_memory_samples);
void iap_proto_engine_free(IapPrototypeEngine* engine);

uint8_t iap_proto_enroll(
    IapPrototypeEngine* engine,
    const float* feature_vector,
    size_t feature_length
);

uint8_t iap_proto_learn_sample(
    IapPrototypeEngine* engine,
    uint64_t elapsed_ms,
    const float* feature_vector,
    size_t feature_length,
    float quality,
    uint32_t environment_code
);

uint8_t iap_proto_remove_learned_sample(
    IapPrototypeEngine* engine,
    uint64_t elapsed_ms
);

uint8_t iap_proto_similarity(
    const IapPrototypeEngine* engine,
    const float* feature_vector,
    size_t feature_length,
    float* out_similarity
);

IapPrototypeOutput iap_proto_step(
    IapPrototypeEngine* engine,
    uint64_t elapsed_ms,
    uint32_t face_count,
    uint32_t environment_code,
    uint8_t has_left,
    float left_x,
    float left_y,
    float left_width,
    float left_height,
    float left_quality,
    float left_similarity,
    uint8_t has_left_similarity,
    uint8_t has_right,
    float right_x,
    float right_y,
    float right_width,
    float right_height,
    float right_quality,
    float right_similarity,
    uint8_t has_right_similarity
);

size_t iap_memory_capacity_default(void);

#ifdef __cplusplus
}
#endif

#endif /* IAP_IDENTITY_CORE_H */
