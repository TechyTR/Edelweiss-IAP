use crate::{
    ContinualIrisMemory, EnvironmentContext, EyeObservation, MatchDecision, PowerState,
    PrototypeFrameInput, PrototypeIrisEngine,
};
use std::slice;

const MAX_FEATURE_DIMENSION: usize = 512;
const MAX_MEMORY_SAMPLES: usize = 256;

#[repr(C)]
#[derive(Debug, Clone, Copy)]
pub struct CPrototypeOutput {
    pub state: u32,
    pub overall_decision: u32,
    pub left_decision: u32,
    pub right_decision: u32,
    pub left_similarity: f32,
    pub right_similarity: f32,
    pub single_eye_stranger_alert: u8,
    pub deep_analysis_enabled: u8,
    pub memory_samples: u32,
    pub next_poll_interval_ms: u64,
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
        MatchDecision::Unknown => 0,
        MatchDecision::User => 1,
        MatchDecision::Stranger => 2,
    }
}

fn parse_env(env_code: u32) -> EnvironmentContext {
    match env_code {
        0 => EnvironmentContext::Home,
        1 => EnvironmentContext::Public,
        // Invalid/unknown contexts use the more conservative public policy.
        _ => EnvironmentContext::Public,
    }
}

#[no_mangle]
pub extern "C" fn iap_proto_engine_new(max_memory_samples: usize) -> *mut PrototypeIrisEngine {
    let bounded_capacity = max_memory_samples.clamp(4, MAX_MEMORY_SAMPLES);
    Box::into_raw(Box::new(PrototypeIrisEngine::with_capacity(bounded_capacity)))
}

#[no_mangle]
pub unsafe extern "C" fn iap_proto_engine_free(ptr: *mut PrototypeIrisEngine) {
    if !ptr.is_null() {
        drop(Box::from_raw(ptr));
    }
}

#[no_mangle]
pub unsafe extern "C" fn iap_proto_enroll(
    ptr: *mut PrototypeIrisEngine,
    vec_ptr: *const f32,
    len: usize,
) -> u8 {
    if ptr.is_null() || vec_ptr.is_null() || len == 0 || len > MAX_FEATURE_DIMENSION {
        return 0;
    }
    let engine = &mut *ptr;
    let slice_v = slice::from_raw_parts(vec_ptr, len);
    if engine.enroll_initial(slice_v) { 1 } else { 0 }
}

#[no_mangle]
pub unsafe extern "C" fn iap_proto_learn_sample(
    ptr: *mut PrototypeIrisEngine,
    elapsed_ms: u64,
    vec_ptr: *const f32,
    len: usize,
    quality: f32,
    env_code: u32,
) -> u8 {
    if ptr.is_null() || vec_ptr.is_null() || len == 0 {
        return 0;
    }
    let engine = &mut *ptr;
    let slice_v = slice::from_raw_parts(vec_ptr, len);
    if engine.learn_from_eye(elapsed_ms, slice_v, quality, parse_env(env_code)) {
        1
    } else {
        0
    }
}

#[no_mangle]
pub unsafe extern "C" fn iap_proto_similarity(
    ptr: *const PrototypeIrisEngine,
    vec_ptr: *const f32,
    len: usize,
    out_sim: *mut f32,
) -> u8 {
    if ptr.is_null() || vec_ptr.is_null() || out_sim.is_null() || len == 0 {
        return 0;
    }
    let engine = &*ptr;
    let slice_v = slice::from_raw_parts(vec_ptr, len);
    match engine.memory.similarity_to(slice_v) {
        Some(sim) => {
            *out_sim = sim;
            1
        }
        None => 0,
    }
}

#[no_mangle]
pub unsafe extern "C" fn iap_proto_step(
    ptr: *mut PrototypeIrisEngine,
    elapsed_ms: u64,
    face_count: u32,
    env_code: u32,
    has_left: u8,
    lx: f32,
    ly: f32,
    lw: f32,
    lh: f32,
    lq: f32,
    lsim: f32,
    has_lsim: u8,
    has_right: u8,
    rx: f32,
    ry: f32,
    rw: f32,
    rh: f32,
    rq: f32,
    rsim: f32,
    has_rsim: u8,
) -> CPrototypeOutput {
    if ptr.is_null() {
        return CPrototypeOutput {
            state: 0,
            overall_decision: 0,
            left_decision: 0,
            right_decision: 0,
            left_similarity: 0.0,
            right_similarity: 0.0,
            single_eye_stranger_alert: 0,
            deep_analysis_enabled: 0,
            memory_samples: 0,
            next_poll_interval_ms: 300,
        };
    }

    let engine = &mut *ptr;
    let left_eye = if has_left != 0 {
        Some(EyeObservation {
            x: lx,
            y: ly,
            width: lw,
            height: lh,
            quality: lq,
            similarity: if has_lsim != 0 { Some(lsim) } else { None },
        })
    } else {
        None
    };

    let right_eye = if has_right != 0 {
        Some(EyeObservation {
            x: rx,
            y: ry,
            width: rw,
            height: rh,
            quality: rq,
            similarity: if has_rsim != 0 { Some(rsim) } else { None },
        })
    } else {
        None
    };

    let out = engine.step(PrototypeFrameInput {
        elapsed_ms,
        face_count,
        environment: parse_env(env_code),
        left_eye,
        right_eye,
    });

    CPrototypeOutput {
        state: map_state(out.state),
        overall_decision: map_decision(out.overall_decision),
        left_decision: out.left_eye_eval.map(|e| map_decision(e.decision)).unwrap_or(0),
        right_decision: out.right_eye_eval.map(|e| map_decision(e.decision)).unwrap_or(0),
        left_similarity: out.left_eye_eval.map(|e| e.similarity).unwrap_or(0.0),
        right_similarity: out.right_eye_eval.map(|e| e.similarity).unwrap_or(0.0),
        single_eye_stranger_alert: if out.single_eye_stranger_alert { 1 } else { 0 },
        deep_analysis_enabled: if out.deep_analysis_enabled { 1 } else { 0 },
        memory_samples: out.memory_samples as u32,
        next_poll_interval_ms: out.next_poll_interval_ms,
    }
}

#[no_mangle]
pub unsafe extern "C" fn iap_memory_capacity_default() -> usize {
    ContinualIrisMemory::default().max_capacity
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn unknown_environment_uses_conservative_public_policy() {
        let public = crate::policy_for(EnvironmentContext::Public);
        let unknown = crate::policy_for(parse_env(u32::MAX));
        assert_eq!(unknown.user_threshold, public.user_threshold);
        assert_eq!(unknown.min_eye_quality, public.min_eye_quality);
        assert_eq!(unknown.base_poll_ms, public.base_poll_ms);
    }

    #[test]
    fn null_engine_operations_fail_safely() {
        let mut similarity = 123.0_f32;
        let result = unsafe {
            iap_proto_similarity(
                std::ptr::null(),
                [0.1_f32].as_ptr(),
                1,
                &mut similarity,
            )
        };
        assert_eq!(result, 0);
        assert_eq!(similarity, 123.0);

        let enrolled = unsafe {
            iap_proto_enroll(std::ptr::null_mut(), [0.1_f32].as_ptr(), 1)
        };
        assert_eq!(enrolled, 0);
        unsafe { iap_proto_engine_free(std::ptr::null_mut()) };
    }

    #[test]
    fn feature_dimension_is_bounded() {
        let engine = iap_proto_engine_new(8);
        let oversized = vec![0.25_f32; MAX_FEATURE_DIMENSION + 1];
        let result = unsafe {
            iap_proto_enroll(engine, oversized.as_ptr(), oversized.len())
        };
        assert_eq!(result, 0);
        unsafe { iap_proto_engine_free(engine) };
    }

    #[test]
    fn memory_capacity_is_bounded() {
        let engine = iap_proto_engine_new(usize::MAX);
        assert!(!engine.is_null());
        let capacity = unsafe { (*engine).memory.max_capacity };
        assert_eq!(capacity, MAX_MEMORY_SAMPLES);
        unsafe { iap_proto_engine_free(engine) };
    }
}
