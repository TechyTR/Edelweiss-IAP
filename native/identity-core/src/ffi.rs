use crate::{
    cosine_similarity, AdaptiveController, EngineOutput, FrameSignal, MatchDecision,
    PowerPolicyConfig, PowerState,
};
use std::slice;

#[repr(C)]
#[derive(Debug, Clone, Copy)]
pub struct CIapStepOutput {
    pub state: u32,
    pub decision: u32,
    pub next_poll_interval_ms: u64,
    pub alert_required: u8,
}

fn map_state(s: PowerState) -> u32 {
    match s {
        PowerState::Idle => 0,
        PowerState::Watch => 1,
        PowerState::Verify => 2,
        PowerState::Learn => 3,
        PowerState::Cooldown => 4,
    }
}

fn map_decision(d: MatchDecision) -> u32 {
    match d {
        MatchDecision::User => 1,
        MatchDecision::Stranger => 2,
        MatchDecision::Unknown => 0,
    }
}

#[no_mangle]
pub extern "C" fn iap_controller_new() -> *mut AdaptiveController {
    Box::into_raw(Box::new(AdaptiveController::default()))
}

#[no_mangle]
pub unsafe extern "C" fn iap_controller_free(ptr: *mut AdaptiveController) {
    if !ptr.is_null() {
        drop(Box::from_raw(ptr));
    }
}

#[no_mangle]
pub unsafe extern "C" fn iap_controller_step(
    ptr: *mut AdaptiveController,
    elapsed_ms: u64,
    face_count: u32,
    iris_points_detected: u8,
    quality_score: f32,
    best_similarity: f32,
    has_best_similarity: u8,
    second_similarity: f32,
    has_second_similarity: u8,
) -> CIapStepOutput {
    if ptr.is_null() {
        return CIapStepOutput {
            state: 0,
            decision: 0,
            next_poll_interval_ms: 500,
            alert_required: 0,
        };
    }

    let ctrl = &mut *ptr;
    let signal = FrameSignal {
        elapsed_ms,
        face_count,
        iris_points_detected,
        quality_score,
        best_similarity: if has_best_similarity != 0 {
            Some(best_similarity)
        } else {
            None
        },
        second_similarity: if has_second_similarity != 0 {
            Some(second_similarity)
        } else {
            None
        },
    };

    let out: EngineOutput = ctrl.step(signal, PowerPolicyConfig::default());
    CIapStepOutput {
        state: map_state(out.state),
        decision: map_decision(out.decision),
        next_poll_interval_ms: out.next_poll_interval_ms,
        alert_required: if out.alert_required { 1 } else { 0 },
    }
}

#[no_mangle]
pub unsafe extern "C" fn iap_cosine_similarity(
    a_ptr: *const f32,
    b_ptr: *const f32,
    len: usize,
    out_score: *mut f32,
) -> u8 {
    if a_ptr.is_null() || b_ptr.is_null() || out_score.is_null() || len == 0 {
        return 0;
    }
    let a = slice::from_raw_parts(a_ptr, len);
    let b = slice::from_raw_parts(b_ptr, len);
    match cosine_similarity(a, b) {
        Some(score) => {
            *out_score = score;
            1
        }
        None => 0,
    }
}
