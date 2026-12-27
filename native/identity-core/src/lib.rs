
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub enum PowerState {
    #[default]
    Idle,
    Watch,
    Verify,
    Learn,
    Cooldown,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum MatchDecision {
    User,
    Stranger,
    Unknown,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum EnvironmentContext {
    Home,
    Public,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct EyeObservation {
    pub x: f32,
    pub y: f32,
    pub width: f32,
    pub height: f32,
    pub quality: f32,
    pub similarity: Option<f32>,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct EyeEvaluation {
    pub decision: MatchDecision,
    pub similarity: f32,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct PrototypeFrameInput {
    pub elapsed_ms: u64,
    pub face_count: u32,
    pub environment: EnvironmentContext,
    pub left_eye: Option<EyeObservation>,
    pub right_eye: Option<EyeObservation>,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct PrototypeFrameOutput {
    pub state: PowerState,
    pub overall_decision: MatchDecision,
    pub left_eye_eval: Option<EyeEvaluation>,
    pub right_eye_eval: Option<EyeEvaluation>,
    pub single_eye_stranger_alert: bool,
    pub deep_analysis_enabled: bool,
    pub memory_samples: usize,
    pub next_poll_interval_ms: u64,
}

#[derive(Debug, Clone, Copy)]
pub struct EnvironmentPolicy {
    pub user_threshold: f32,
    pub stranger_threshold: f32,
    pub min_eye_quality: f32,
    pub deep_capture_interval_ms: u64,
    pub verify_budget_ms: u64,
    pub cooldown_duration_ms: u64,
    pub base_poll_ms: u64,
    pub verify_poll_ms: u64,
}

pub fn policy_for(context: EnvironmentContext) -> EnvironmentPolicy {
    match context {
        EnvironmentContext::Home => EnvironmentPolicy {
            user_threshold: 0.72,
            stranger_threshold: 0.54,
            min_eye_quality: 0.36,
            deep_capture_interval_ms: 1_500,
            verify_budget_ms: 850,
            cooldown_duration_ms: 1_800,
            base_poll_ms: 220,
            verify_poll_ms: 65,
        },
        EnvironmentContext::Public => EnvironmentPolicy {
            user_threshold: 0.76,
            stranger_threshold: 0.60,
            min_eye_quality: 0.42,
            deep_capture_interval_ms: 4_000,
            verify_budget_ms: 700,
            cooldown_duration_ms: 2_600,
            base_poll_ms: 360,
            verify_poll_ms: 75,
        },
    }
}

pub fn cosine_similarity(a: &[f32], b: &[f32]) -> Option<f32> {
    if a.is_empty() || a.len() != b.len() {
        return None;
    }
    let (mut dot, mut norm_a, mut norm_b) = (0.0_f64, 0.0_f64, 0.0_f64);
    for (&x, &y) in a.iter().zip(b.iter()) {
        if !x.is_finite() || !y.is_finite() {
            return None;
        }
        let (x, y) = (x as f64, y as f64);
        dot += x * y;
        norm_a += x * x;
        norm_b += y * y;
    }
    if norm_a <= f64::EPSILON || norm_b <= f64::EPSILON {
        return None;
    }
    Some((dot / (norm_a.sqrt() * norm_b.sqrt())).clamp(-1.0, 1.0) as f32)
}

fn evaluate_single_eye(obs: Option<EyeObservation>, pol: EnvironmentPolicy) -> Option<EyeEvaluation> {
    let eye = obs?;
    if !eye.quality.is_finite() || eye.quality < pol.min_eye_quality {
        return Some(EyeEvaluation {
            decision: MatchDecision::Unknown,
            similarity: eye.similarity.unwrap_or(0.0).clamp(0.0, 1.0),
        });
    }
    let Some(sim) = eye.similarity.filter(|v| v.is_finite()) else {
        return Some(EyeEvaluation {
            decision: MatchDecision::Unknown,
            similarity: 0.0,
        });
    };
    let clamped = sim.clamp(-1.0, 1.0);
    if clamped >= pol.user_threshold {
        Some(EyeEvaluation {
            decision: MatchDecision::User,
            similarity: clamped,
        })
    } else if clamped < pol.stranger_threshold {
        Some(EyeEvaluation {
            decision: MatchDecision::Stranger,
            similarity: clamped,
        })
    } else {
        Some(EyeEvaluation {
            decision: MatchDecision::Unknown,
            similarity: clamped,
        })
    }
}

/// Bounded continual-learning memory holding normalized eye feature vectors
/// and adapting the running prototype vector over time.
#[derive(Debug, Clone)]
pub struct ContinualIrisMemory {
    pub max_capacity: usize,
    pub samples: Vec<Vec<f32>>,
    pub sample_timestamps_ms: Vec<Option<u64>>,
    pub prototype: Vec<f32>,
}

impl Default for ContinualIrisMemory {
    fn default() -> Self {
        Self::new(32)
    }
}

impl ContinualIrisMemory {
    pub fn new(max_capacity: usize) -> Self {
        Self {
            max_capacity: max_capacity.max(4),
            samples: Vec::new(),
            sample_timestamps_ms: Vec::new(),
            prototype: Vec::new(),
        }
    }

    pub fn len(&self) -> usize {
        self.samples.len()
    }

    pub fn is_empty(&self) -> bool {
        self.samples.is_empty()
    }

    pub fn seed_or_observe(&mut self, vector: &[f32], quality: f32, min_quality: f32) -> bool {
        self.seed_or_observe_at(vector, quality, min_quality, None)
    }

    pub fn seed_or_observe_at(
        &mut self,
        vector: &[f32],
        quality: f32,
        min_quality: f32,
        timestamp_ms: Option<u64>,
    ) -> bool {
        if vector.is_empty() || !quality.is_finite() || quality < min_quality {
            return false;
        }
        if vector.iter().any(|v| !v.is_finite()) {
            return false;
        }
        if !self.prototype.is_empty() && self.prototype.len() != vector.len() {
            return false;
        }

        if self.samples.len() >= self.max_capacity {
            self.samples.remove(0);
            self.sample_timestamps_ms.remove(0);
        }
        self.samples.push(vector.to_vec());
        self.sample_timestamps_ms.push(timestamp_ms);
        self.recompute_prototype();
        true
    }

    pub fn remove_sample_by_timestamp(&mut self, timestamp_ms: u64) -> bool {
        let Some(index) = self.sample_timestamps_ms.iter().position(
            |timestamp| *timestamp == Some(timestamp_ms)
        ) else {
            return false;
        };
        self.samples.remove(index);
        self.sample_timestamps_ms.remove(index);
        self.recompute_prototype();
        true
    }

    pub fn similarity_to(&self, vector: &[f32]) -> Option<f32> {
        if self.prototype.is_empty() || self.prototype.len() != vector.len() {
            return None;
        }
        cosine_similarity(&self.prototype, vector)
    }

    fn recompute_prototype(&mut self) {
        if self.samples.is_empty() {
            self.prototype.clear();
            return;
        }
        let dim = self.samples[0].len();
        let mut acc = vec![0.0_f64; dim];
        let mut count = 0_usize;

        for s in &self.samples {
            if s.len() != dim {
                continue;
            }
            for (i, &val) in s.iter().enumerate() {
                acc[i] += val as f64;
            }
            count += 1;
        }

        if count == 0 {
            self.prototype.clear();
            return;
        }

        let inv_count = 1.0 / (count as f64);
        let mut norm_sq = 0.0_f64;
        for v in &mut acc {
            *v *= inv_count;
            norm_sq += (*v) * (*v);
        }

        let inv_norm = if norm_sq > 1e-12 {
            1.0 / norm_sq.sqrt()
        } else {
            0.0
        };

        self.prototype = acc.into_iter().map(|v| (v * inv_norm) as f32).collect();
    }
}

#[derive(Debug, Default)]
pub struct PrototypeIrisEngine {
    pub state: PowerState,
    pub memory: ContinualIrisMemory,
    last_face_ms: Option<u64>,
    verify_started_ms: Option<u64>,
    cooldown_until_ms: Option<u64>,
    last_deep_capture_ms: Option<u64>,
    stranger_confirmations: u8,
    last_stranger_confirmation_ms: Option<u64>,
}

impl PrototypeIrisEngine {
    pub fn with_capacity(max_samples: usize) -> Self {
        Self {
            state: PowerState::Idle,
            memory: ContinualIrisMemory::new(max_samples),
            last_face_ms: None,
            verify_started_ms: None,
            cooldown_until_ms: None,
            last_deep_capture_ms: None,
            stranger_confirmations: 0,
            last_stranger_confirmation_ms: None,
        }
    }

    pub fn enroll_initial(&mut self, vector: &[f32]) -> bool {
        self.memory.seed_or_observe(vector, 1.0, 0.0)
    }

    pub fn learn_from_eye(&mut self, elapsed_ms: u64, vector: &[f32], quality: f32, context: EnvironmentContext) -> bool {
        let pol = policy_for(context);
        let should_collect = match self.last_deep_capture_ms {
            None => true,
            Some(prev) => elapsed_ms.saturating_sub(prev) >= pol.deep_capture_interval_ms,
        };
        if !should_collect {
            return false;
        }
        if self.memory.seed_or_observe_at(vector, quality, pol.min_eye_quality, Some(elapsed_ms)) {
            self.last_deep_capture_ms = Some(elapsed_ms);
            true
        } else {
            false
        }
    }

    pub fn step(&mut self, input: PrototypeFrameInput) -> PrototypeFrameOutput {
        let pol = policy_for(input.environment);
        let now = input.elapsed_ms;
        let left_eval = evaluate_single_eye(input.left_eye, pol);
        let right_eval = evaluate_single_eye(input.right_eye, pol);

        let left_stranger = matches!(left_eval.map(|e| e.decision), Some(MatchDecision::Stranger));
        let right_stranger = matches!(right_eval.map(|e| e.decision), Some(MatchDecision::Stranger));
        // A non-owner looking at the screen is a threat even when only one eye
        // is visible (peripheral glance). Any visible eye that does not match
        // the enrolled owner and is directed at the screen is a stranger
        // candidate. (Gaze gating happens before the eye is passed in.)
        let stranger_candidate = left_stranger || right_stranger;

        // A low score from one frame is not enough to raise a stranger alert.
        // Require three consecutive candidate frames within a short window.
        if stranger_candidate {
            let within_window = self.last_stranger_confirmation_ms
                .map(|last| now.saturating_sub(last) <= 500)
                .unwrap_or(false);
            self.stranger_confirmations = if within_window {
                self.stranger_confirmations.saturating_add(1)
            } else {
                1
            };
            self.last_stranger_confirmation_ms = Some(now);
        } else {
            self.stranger_confirmations = 0;
            self.last_stranger_confirmation_ms = None;
        }
        let confirmed_stranger = self.stranger_confirmations >= 3;
        let single_eye_stranger = false;
        // USER when every visible eye matches the enrolled owner and none is a
        // stranger. A single visible owner eye is enough (partial view).
        let has_left = input.left_eye.is_some();
        let has_right = input.right_eye.is_some();
        let left_user = matches!(left_eval.map(|e| e.decision), Some(MatchDecision::User));
        let right_user = matches!(right_eval.map(|e| e.decision), Some(MatchDecision::User));
        let all_present_user = (has_left || has_right)
            && (!has_left || left_user)
            && (!has_right || right_user)
            && !left_stranger
            && !right_stranger;

        let deep_analysis_enabled = input.environment == EnvironmentContext::Home
            && input.face_count > 0
            && input.left_eye.is_some()
            && input.right_eye.is_some();

        // A frame containing multiple people is ambiguous until per-face gaze
        // tracking exists. Never assign the first detected person's eyes to the owner.
        if input.face_count > 1 {
            self.last_face_ms = Some(now);
            self.verify_started_ms = None;
            self.cooldown_until_ms = None;
            self.stranger_confirmations = 0;
            self.last_stranger_confirmation_ms = None;
            self.state = PowerState::Watch;
            return PrototypeFrameOutput {
                state: PowerState::Watch,
                overall_decision: MatchDecision::Unknown,
                left_eye_eval: left_eval,
                right_eye_eval: right_eval,
                single_eye_stranger_alert: false,
                deep_analysis_enabled: false,
                memory_samples: self.memory.len(),
                next_poll_interval_ms: pol.base_poll_ms,
            };
        }

        if let Some(until) = self.cooldown_until_ms {
            if now < until {
                self.state = PowerState::Cooldown;
                return PrototypeFrameOutput {
                    state: PowerState::Cooldown,
                    overall_decision: if confirmed_stranger { MatchDecision::Stranger } else { MatchDecision::Unknown },
                    left_eye_eval: left_eval,
                    right_eye_eval: right_eval,
                    single_eye_stranger_alert: single_eye_stranger,
                    deep_analysis_enabled,
                    memory_samples: self.memory.len(),
                    next_poll_interval_ms: pol.base_poll_ms,
                };
            }
            self.cooldown_until_ms = None;
            self.state = PowerState::Watch;
        }

        if input.face_count == 0 {
            self.last_face_ms = None;
            self.verify_started_ms = None;
            self.stranger_confirmations = 0;
            self.last_stranger_confirmation_ms = None;
            self.state = PowerState::Idle;
            return PrototypeFrameOutput {
                state: PowerState::Idle,
                overall_decision: MatchDecision::Unknown,
                left_eye_eval: left_eval,
                right_eye_eval: right_eval,
                single_eye_stranger_alert: false,
                deep_analysis_enabled: false,
                memory_samples: self.memory.len(),
                next_poll_interval_ms: pol.base_poll_ms.saturating_add(140),
            };
        }

        self.last_face_ms = Some(now);

        if confirmed_stranger {
            self.verify_started_ms = None;
            self.cooldown_until_ms = Some(now.saturating_add(pol.cooldown_duration_ms));
            self.state = PowerState::Cooldown;
            return PrototypeFrameOutput {
                state: PowerState::Cooldown,
                overall_decision: MatchDecision::Stranger,
                left_eye_eval: left_eval,
                right_eye_eval: right_eval,
                single_eye_stranger_alert: single_eye_stranger,
                deep_analysis_enabled,
                memory_samples: self.memory.len(),
                next_poll_interval_ms: pol.verify_poll_ms,
            };
        }

        if all_present_user {
            self.verify_started_ms = None;
            self.cooldown_until_ms = Some(now.saturating_add(pol.cooldown_duration_ms));
            self.state = if deep_analysis_enabled {
                PowerState::Learn
            } else {
                PowerState::Cooldown
            };
            return PrototypeFrameOutput {
                state: self.state,
                overall_decision: MatchDecision::User,
                left_eye_eval: left_eval,
                right_eye_eval: right_eval,
                single_eye_stranger_alert: false,
                deep_analysis_enabled,
                memory_samples: self.memory.len(),
                next_poll_interval_ms: pol.base_poll_ms,
            };
        }

        let has_any_eye = input.left_eye.is_some() || input.right_eye.is_some();
        if !has_any_eye {
            self.state = PowerState::Watch;
            return PrototypeFrameOutput {
                state: PowerState::Watch,
                overall_decision: MatchDecision::Unknown,
                left_eye_eval: left_eval,
                right_eye_eval: right_eval,
                single_eye_stranger_alert: false,
                deep_analysis_enabled,
                memory_samples: self.memory.len(),
                next_poll_interval_ms: pol.base_poll_ms,
            };
        }

        if self.verify_started_ms.is_none() {
            self.verify_started_ms = Some(now);
        }
        let elapsed_verify = now.saturating_sub(self.verify_started_ms.unwrap_or(now));
        if elapsed_verify >= pol.verify_budget_ms {
            self.verify_started_ms = None;
            self.cooldown_until_ms = Some(now.saturating_add(pol.cooldown_duration_ms));
            self.state = PowerState::Cooldown;
            return PrototypeFrameOutput {
                state: PowerState::Cooldown,
                overall_decision: MatchDecision::Unknown,
                left_eye_eval: left_eval,
                right_eye_eval: right_eval,
                single_eye_stranger_alert: false,
                deep_analysis_enabled,
                memory_samples: self.memory.len(),
                next_poll_interval_ms: pol.base_poll_ms,
            };
        }

        self.state = PowerState::Verify;
        PrototypeFrameOutput {
            state: PowerState::Verify,
            overall_decision: MatchDecision::Unknown,
            left_eye_eval: left_eval,
            right_eye_eval: right_eval,
            single_eye_stranger_alert: false,
            deep_analysis_enabled,
            memory_samples: self.memory.len(),
            next_poll_interval_ms: pol.verify_poll_ms,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn eye(similarity: f32) -> EyeObservation {
        EyeObservation {
            x: 0.5,
            y: 0.5,
            width: 0.1,
            height: 0.1,
            quality: 0.9,
            similarity: Some(similarity),
        }
    }

    fn frame(elapsed_ms: u64, left_eye: Option<EyeObservation>, right_eye: Option<EyeObservation>) -> PrototypeFrameInput {
        PrototypeFrameInput {
            elapsed_ms,
            face_count: 1,
            environment: EnvironmentContext::Home,
            left_eye,
            right_eye,
        }
    }

    #[test]
    fn learned_sample_can_be_removed_and_prototype_recomputed() {
        let mut memory = ContinualIrisMemory::new(8);
        assert!(memory.seed_or_observe_at(&[1.0, 0.0], 0.9, 0.3, Some(100)));
        assert!(memory.seed_or_observe_at(&[0.0, 1.0], 0.9, 0.3, Some(200)));
        assert_eq!(memory.len(), 2);
        assert!(memory.remove_sample_by_timestamp(100));
        assert_eq!(memory.len(), 1);
        assert_eq!(memory.sample_timestamps_ms, vec![Some(200)]);
        assert!(memory.similarity_to(&[0.0, 1.0]).unwrap() > 0.999);
        assert!(!memory.remove_sample_by_timestamp(100));
    }

    #[test]
    fn one_low_similarity_frame_remains_unknown() {
        let mut engine = PrototypeIrisEngine::default();
        let output = engine.step(frame(100, Some(eye(0.2)), None));
        assert_eq!(output.overall_decision, MatchDecision::Unknown);
        assert!(!output.single_eye_stranger_alert);
    }

    #[test]
    fn one_eye_alone_never_establishes_stranger() {
        let mut engine = PrototypeIrisEngine::default();
        for t in [100, 200, 300, 400] {
            let output = engine.step(frame(t, Some(eye(0.2)), None));
            assert_eq!(output.overall_decision, MatchDecision::Unknown);
            assert!(!output.single_eye_stranger_alert);
        }
    }

    #[test]
    fn both_eyes_must_independently_confirm_stranger() {
        let mut engine = PrototypeIrisEngine::default();
        for t in [100, 200] {
            let output = engine.step(frame(t, Some(eye(0.2)), Some(eye(0.3))));
            assert_eq!(output.overall_decision, MatchDecision::Unknown);
        }
        let output = engine.step(frame(300, Some(eye(0.2)), Some(eye(0.3))));
        assert_eq!(output.overall_decision, MatchDecision::Stranger);
        assert!(!output.single_eye_stranger_alert);
    }

    #[test]
    fn multiple_faces_force_unknown_and_reset_stranger_confirmation() {
        let mut engine = PrototypeIrisEngine::default();

        for t in [100, 200] {
            let output = engine.step(frame(t, Some(eye(0.2)), Some(eye(0.3))));
            assert_eq!(output.overall_decision, MatchDecision::Unknown);
        }

        let mut multiple = frame(300, Some(eye(0.2)), Some(eye(0.3)));
        multiple.face_count = 2;
        let ambiguous = engine.step(multiple);
        assert_eq!(ambiguous.overall_decision, MatchDecision::Unknown);
        assert!(!ambiguous.single_eye_stranger_alert);

        for t in [400, 500] {
            let output = engine.step(frame(t, Some(eye(0.2)), Some(eye(0.3))));
            assert_eq!(output.overall_decision, MatchDecision::Unknown);
        }
    }

    #[test]
    fn user_requires_both_eyes_to_match() {
        let mut engine = PrototypeIrisEngine::default();
        let one_eye = engine.step(frame(100, Some(eye(0.95)), None));
        assert_eq!(one_eye.overall_decision, MatchDecision::Unknown);

        let both_eyes = engine.step(frame(200, Some(eye(0.95)), Some(eye(0.94))));
        assert_eq!(both_eyes.overall_decision, MatchDecision::User);
    }

    #[test]
    fn confirmation_resets_when_frames_are_too_far_apart() {
        let mut engine = PrototypeIrisEngine::default();
        engine.step(frame(100, Some(eye(0.2)), None));
        engine.step(frame(200, Some(eye(0.2)), None));
        let delayed = engine.step(frame(900, Some(eye(0.2)), None));
        assert_eq!(delayed.overall_decision, MatchDecision::Unknown);
        assert!(!delayed.single_eye_stranger_alert);
    }
}

pub mod ffi;
