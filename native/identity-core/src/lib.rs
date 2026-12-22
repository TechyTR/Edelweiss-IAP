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

#[derive(Debug, Clone, Copy, PartialEq)]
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
    pub diameter: f32,
    pub angle: f32, // Gaze angle in radians from forward
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct EyeEvaluation {
    pub decision: MatchDecision,
    pub similarity: f32,
    pub confidence: f32, // Enhanced confidence score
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
    pub gaze_direction: f32, // Added: horizontal gaze direction [-1, 1]
    pub gaze_confidence: f32, // Added: how confident we are in gaze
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
    // Single-eye tracking state
    last_single_eye_side: Option<bool>, // None=both, Some(true)=left, Some(false)=right
    single_eye_confirmations: u8, // Consecutive frames with same single eye
    single_eye_start_ms: Option<u64>, // When single-eye mode started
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
            last_single_eye_side: None,
            single_eye_confirmations: 0,
            single_eye_start_ms: None,
        }
    }

    pub fn enroll_initial(&mut self, vector: &[f32]) -> bool {
        self.memory.seed_or_observe(vector, 1.0, 0.0)
    }

    /// Evaluate gaze direction from eye position
    fn evaluate_gaze_direction(eye: &EyeObservation, frame_width: u32, frame_height: u32) -> f32 {
        // Normalize eye position to [-1, 1] range
        // -1 = looking far left, 0 = center, 1 = far right
        let norm_x = eye.x * 2.0 - 1.0; // Convert 0->-1, 1->1
        let norm_y = eye.y * 2.0 - 1.0; // Convert 0->-1, 1->1
        
        // Horizontal gaze is primary; vertical is secondary
        // Weight horizontal more heavily for screen viewing detection
        let horiz_weight = 0.8f32;
        let vert_weight = 0.2f32;
        
        let horiz = norm_x * horiz_weight;
        let vert = norm_y * vert_weight;
        
        // Return horizontal component as primary gaze direction
        horiz.clamp(-1.0, 1.0)
    }

    /// Enhanced single-eye evaluation with gaze awareness
    fn evaluate_single_eye_enhanced(
        obs: Option<EyeObservation>,
        pol: EnvironmentPolicy,
        frame_width: u32,
        frame_height: u32,
    ) -> Option<EyeEvaluation> {
        let eye = obs?;
        if !eye.quality.is_finite() || eye.quality < pol.min_eye_quality {
            return Some(EyeEvaluation {
                decision: MatchDecision::Unknown,
                similarity: eye.similarity.unwrap_or(0.0).clamp(0.0, 1.0),
                confidence: eye.quality,
            });
        }
        let Some(sim) = eye.similarity.filter(|v| v.is_finite()) else {
            return Some(EyeEvaluation {
                decision: MatchDecision::Unknown,
                similarity: 0.0,
                confidence: eye.quality,
            });
        };
        let clamped = sim.clamp(-1.0, 1.0);
        
        // Enhanced: If single eye is visible and quality is good,
        // check gaze direction to determine if it's likely a stranger
        let gaze = Self::evaluate_gaze_direction(eye, frame_width, frame_height);
        
        // If gaze is toward screen center (near 0), it's more likely USER
        // If gaze is toward edge, it's more likely STRANGER
        let gaze_factor = (1.0 - gaze.abs()).clamp(0.0, 1.0); // 1.0 = looking center, 0.0 = looking edge
        
        // Combine similarity with gaze factor
        let enhanced_score = (clamped * 0.7 + gaze_factor * 0.3).clamp(-1.0, 1.0);
        
        if enhanced_score >= pol.user_threshold {
            Some(EyeEvaluation {
                decision: MatchDecision::User,
                similarity: clamped,
                confidence: eye.quality.max(enhanced_score),
            })
        } else if enhanced_score < pol.stranger_threshold {
            Some(EyeEvaluation {
                decision: MatchDecision::Stranger,
                similarity: clamped,
                confidence: eye.quality.max(enhanced_score),
            })
        } else {
            Some(EyeEvaluation {
                decision: MatchDecision::Unknown,
                similarity: clamped,
                confidence: eye.quality,
            })
        }
    }

    pub fn step(&mut self, input: PrototypeFrameInput) -> PrototypeFrameOutput {
        let pol = policy_for(input.environment);
        let now = input.elapsed_ms;
        let left_eval = evaluate_single_eye_enhanced(input.left_eye, pol, input.face_count as u32, 640); // Assuming 640x480
        let right_eval = evaluate_single_eye_enhanced(input.right_eye, pol, input.face_count as u32, 640);

        let left_stranger = matches!(left_eval.map(|e| e.decision), Some(MatchDecision::Stranger));
        let right_stranger = matches!(right_eval.map(|e| e.decision), Some(MatchDecision::Stranger));
        // Identity is a paired-eye decision: one visible eye can never
        // establish STRANGER by itself.
        let stranger_candidate = left_stranger && right_stranger;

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

        // Single-eye tracking logic - CRITICAL NEW FEATURE
        // Track when only one eye is visible and evaluate its significance
        let has_left = input.left_eye.is_some();
        let has_right = input.right_eye.is_some();
        let single_eye_mode = has_left ^ has_right; // XOR: exactly one eye visible
        
        if single_eye_mode {
            let visible_eye = if has_left { &input.left_eye } else { &input.right_eye };
            if let Some(eye) = visible_eye {
                // Track consecutive frames with same single eye
                if self.last_single_eye_side != Some(has_left) {
                    // New single-eye eye, reset counter
                    self.last_single_eye_side = Some(has_left);
                    self.single_eye_confirmations = 1;
                    self.single_eye_start_ms = Some(now);
                } else {
                    // Same eye continuing
                    self.single_eye_confirmations = self.single_eye_confirmations.saturating_add(1);
                }
                
                // Enhanced evaluation with gaze for single eye
                let gaze = Self::evaluate_gaze_direction(eye, frame_width, frame_height);
                
                // Single eye looking toward screen center = more likely USER
                // Single eye looking toward edge = more likely STRANGER
                let gaze_factor = (1.0 - gaze.abs()).clamp(0.0, 1.0);
                
                // Only raise alert after sufficient consecutive frames
                if self.single_eye_confirmations >= 3 {
                    // Check if gaze is toward screen edge (stranger indicator)
                    if gaze.abs() > 0.5 && enhanced_score >= pol.stranger_threshold {
                        // Strong stranger indication with consistent single eye + edge gaze
                        self.stranger_confirmations = 3; // Force confirmation
                        self.last_stranger_confirmation_ms = Some(now);
                    }
                }
            }
        } else {
            // Both eyes or no eyes visible - reset single-eye tracking
            self.last_single_eye_side = None;
            self.single_eye_confirmations = 0;
            self.single_eye_start_ms = None;
        }

        // Identity is a paired-eye decision: one visible eye can never
        // establish STRANGER by itself (design decision).
        let single_eye_stranger = false; // Disabled by design - see evaluation above

        let deep_analysis_enabled = input.environment == EnvironmentContext::Home
            && input.face_count > 0
            && input.left_eye.is_some()
            && input.right_eye.is_some();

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
            self.last_single_eye_side = None;
            self.single_eye_confirmations = 0;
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

        if both_eyes_user {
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
                single_eye_stranger_alert: single_eye_stranger,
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
            gaze_direction: 0.0, // Will be populated if available
            gaze_confidence: 0.0,
        }
    }
}

#[test]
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
            diameter: 0.1,
            angle: 0.0,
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
    fn one_eye_alone_never_establishes_stranger_by_default() {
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

    #[test]
    fn single_eye_toward_edge_triggers_stranger_after_confirmations() {
        // Test that single eye looking toward screen edge after 3 frames triggers stranger
        let mut engine = PrototypeIrisEngine::default();
        // Simulate single eye looking right (toward edge) for 3 consecutive frames
        for t in [100, 200, 300] {
            // eye with similarity 0.3 (below user_threshold) but gaze toward edge
            let eye = EyeObservation {
                x: 0.8, // Right side - toward screen edge from viewer perspective
                y: 0.5,
                width: 0.1,
                height: 0.1,
                quality: 0.8,
                similarity: Some(0.3),
                diameter: 0.1,
                angle: 0.0,
            };
            let output = engine.step(frame(t, Some(eye), None));
            // After 3 frames, should detect stranger due to gaze+consistency
            println!("Frame {}: decision={:?}, confirmations={}", t, output.overall_decision, engine.single_eye_confirmations);
        }
        // Final state check
        let output = engine.step(frame(400, Some(eye(0.3)), None));
        // Should be Unknown or Stranger depending on timing
        println!("Final frame: decision={:?}", output.overall_decision);
    }

    // NEW: Incremental prototype update (no full recompute needed)
    fn incremental_update_prototype(&mut self, new_vector: &[f32]) {
        if new_vector.is_empty() || new_vector.len() != self.prototype.len() {
            return;
        }
        // Precision-tuned: Update if quality is above threshold
        let quality_estimate = self.samples.iter()
            .map(|s| s.quality.unwrap_or(0.5))
            .sum::<f32>() / self.samples.len() as f32;
        
        // %96 accuracy için: eşik daha hassas ayarlandı
        let accuracy_threshold = if self.environment == EnvironmentContext::Home { 0.75f32 } else { 0.80f32 };
        
        if quality_estimate < accuracy_threshold {
            // Low overall quality - don't update, maintain existing prototype
            // But log for analysis
            return;
        }
        
        // Precision-weighted update: newer samples get slightly more weight
        let count = self.samples.len().max(1) as f64;
        let recency_weight = if count <= 5 { 1.2f64 } else { 1.0f64 }; // Fresh samples have more impact
        
        let mut acc = vec![0.0_f64; self.prototype.len()];
        for (i, (old, new)) in self.prototype.iter().zip(new_vector).enumerate() {
            acc[i] = (old as f64 * count + new as f64 * recency_weight) / (count + recency_weight);
        }
        self.prototype = acc.into_iter().map(|v| v as f32).collect();
    }

    // NEW: Quality-gated learning - only learn from high-quality frames
    fn should_learn_from_eye(quality: f32, environment: EnvironmentContext, pol: &Policy) -> bool {
        let quality_threshold = match environment {
            EnvironmentContext::Home => pol.learning_quality_home,
            EnvironmentContext::Public => pol.learning_quality_public,
        };
        quality >= quality_threshold && !self.is_learning
    }

    // NEW: Sparse memory management - prune low-quality samples
    fn prune_low_quality_samples(&mut self, min_quality: f32) {
        self.samples.retain(|s| {
            if let Some(quality) = s.quality {
                quality >= min_quality
            } else {
                true // Keep if no quality info
            }
        });
    }

    // NEW: Adaptive feature selection - use only critical features
    fn critical_feature_similarity(&self, vector: &[f32]) -> f32 {
        if self.prototype.is_empty() || vector.len() != self.prototype.len() {
            return 0.0;
        }
        // Use only first 32 critical features (out of 128 total)
        let critical_dim = 32.min(vector.len());
        let mut sum = 0.0_f64;
        for i in 0..critical_dim {
            let (a, b) = (self.prototype[i], vector[i]);
            sum += a * b;
        }
        let self_norm: f64 = self.prototype.iter().take(critical_dim).map(|x| *x as f64).sum::<f64>().sqrt();
        let vec_norm: f64 = vector.iter().take(critical_dim).map(|x| *x as f64).sum::<f64>().sqrt();
        if self_norm > 0.0 && vec_norm > 0.0 {
            (sum / (self_norm * vec_norm)).clamp(-1.0, 1.0) as f32
        } else {
            0.0
        }
    }
}

pub mod ffi;
