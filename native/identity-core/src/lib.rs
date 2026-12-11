//! Deterministic identity matching and adaptive power-state machine for Iris Privacy.

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub mod ffi;
pub enum PowerState {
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
pub struct FrameSignal {
    pub elapsed_ms: u64,
    pub face_count: u32,
    pub iris_points_detected: u8,
    pub quality_score: f32,
    pub best_similarity: Option<f32>,
    pub second_similarity: Option<f32>,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct EngineOutput {
    pub state: PowerState,
    pub decision: MatchDecision,
    pub next_poll_interval_ms: u64,
    pub alert_required: bool,
}

#[derive(Debug, Clone, Copy)]
pub struct PowerPolicyConfig {
    pub min_quality_to_verify: f32,
    pub min_quality_to_learn: f32,
    pub user_threshold: f32,
    pub min_margin: f32,
    pub watch_idle_timeout_ms: u64,
    pub verify_budget_ms: u64,
    pub cooldown_duration_ms: u64,
}

impl Default for PowerPolicyConfig {
    fn default() -> Self {
        Self {
            min_quality_to_verify: 0.45,
            min_quality_to_learn: 0.70,
            user_threshold: 0.72,
            min_margin: 0.06,
            watch_idle_timeout_ms: 4_000,
            verify_budget_ms: 1_500,
            cooldown_duration_ms: 3_000,
        }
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

pub fn classify_similarity(
    best_score: Option<f32>,
    second_best_score: Option<f32>,
    threshold: f32,
    min_margin: f32,
) -> MatchDecision {
    let Some(best) = best_score.filter(|v| v.is_finite()) else {
        return MatchDecision::Unknown;
    };
    if !threshold.is_finite() || !min_margin.is_finite() {
        return MatchDecision::Unknown;
    }
    if best < threshold {
        return MatchDecision::Stranger;
    }
    if let Some(second) = second_best_score.filter(|v| v.is_finite()) {
        if best - second < min_margin {
            return MatchDecision::Unknown;
        }
    }
    MatchDecision::User
}

#[derive(Debug, Default)]
pub struct AdaptiveController {
    pub state: PowerState,
    last_face_seen_ms: Option<u64>,
    verify_started_ms: Option<u64>,
    cooldown_until_ms: Option<u64>,
}

impl Default for PowerState {
    fn default() -> Self {
        PowerState::Idle
    }
}

impl AdaptiveController {
    pub fn step(&mut self, signal: FrameSignal, cfg: PowerPolicyConfig) -> EngineOutput {
        let now = signal.elapsed_ms;

        if let Some(until) = self.cooldown_until_ms {
            if now < until {
                self.state = PowerState::Cooldown;
                return EngineOutput {
                    state: PowerState::Cooldown,
                    decision: MatchDecision::Unknown,
                    next_poll_interval_ms: 450,
                    alert_required: false,
                };
            }
            self.cooldown_until_ms = None;
            self.state = PowerState::Watch;
        }

        if signal.face_count > 0 {
            self.last_face_seen_ms = Some(now);
        } else if let Some(last_seen) = self.last_face_seen_ms {
            if now.saturating_sub(last_seen) >= cfg.watch_idle_timeout_ms {
                self.state = PowerState::Idle;
                self.verify_started_ms = None;
                return EngineOutput {
                    state: PowerState::Idle,
                    decision: MatchDecision::Unknown,
                    next_poll_interval_ms: 500,
                    alert_required: false,
                };
            }
        } else {
            self.state = PowerState::Idle;
            return EngineOutput {
                state: PowerState::Idle,
                decision: MatchDecision::Unknown,
                next_poll_interval_ms: 500,
                alert_required: false,
            };
        }

        let quality_ok = signal.quality_score.is_finite()
            && signal.quality_score >= cfg.min_quality_to_verify
            && signal.iris_points_detected >= 1;

        if !quality_ok {
            self.state = PowerState::Watch;
            return EngineOutput {
                state: PowerState::Watch,
                decision: MatchDecision::Unknown,
                next_poll_interval_ms: 180,
                alert_required: false,
            };
        }

        if self.verify_started_ms.is_none() {
            self.verify_started_ms = Some(now);
        }
        let elapsed_verify = now.saturating_sub(self.verify_started_ms.unwrap_or(now));

        let decision = classify_similarity(
            signal.best_similarity,
            signal.second_similarity,
            cfg.user_threshold,
            cfg.min_margin,
        );

        match decision {
            MatchDecision::User => {
                self.verify_started_ms = None;
                self.cooldown_until_ms = Some(now.saturating_add(cfg.cooldown_duration_ms));
                self.state = if signal.quality_score >= cfg.min_quality_to_learn {
                    PowerState::Learn
                } else {
                    PowerState::Cooldown
                };
                EngineOutput {
                    state: self.state,
                    decision: MatchDecision::User,
                    next_poll_interval_ms: 350,
                    alert_required: false,
                }
            }
            MatchDecision::Stranger => {
                self.verify_started_ms = None;
                self.cooldown_until_ms = Some(now.saturating_add(cfg.cooldown_duration_ms));
                self.state = PowerState::Cooldown;
                EngineOutput {
                    state: PowerState::Cooldown,
                    decision: MatchDecision::Stranger,
                    next_poll_interval_ms: 250,
                    alert_required: true,
                }
            }
            MatchDecision::Unknown => {
                if elapsed_verify >= cfg.verify_budget_ms {
                    self.verify_started_ms = None;
                    self.cooldown_until_ms = Some(now.saturating_add(cfg.cooldown_duration_ms));
                    self.state = PowerState::Cooldown;
                    EngineOutput {
                        state: PowerState::Cooldown,
                        decision: MatchDecision::Unknown,
                        next_poll_interval_ms: 350,
                        alert_required: false,
                    }
                } else {
                    self.state = PowerState::Verify;
                    EngineOutput {
                        state: PowerState::Verify,
                        decision: MatchDecision::Unknown,
                        next_poll_interval_ms: 90,
                        alert_required: false,
                    }
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn identical_vectors_score_one() {
        let s = cosine_similarity(&[1.0, 2.0, 3.0], &[1.0, 2.0, 3.0]).unwrap();
        assert!((s - 1.0).abs() < 1e-6);
    }

    #[test]
    fn transitions_through_verify_user_and_cooldown() {
        let mut ctrl = AdaptiveController::default();
        let cfg = PowerPolicyConfig::default();

        let out1 = ctrl.step(
            FrameSignal {
                elapsed_ms: 100,
                face_count: 1,
                iris_points_detected: 2,
                quality_score: 0.82,
                best_similarity: None,
                second_similarity: None,
            },
            cfg,
        );
        assert_eq!(out1.state, PowerState::Verify);

        let out2 = ctrl.step(
            FrameSignal {
                elapsed_ms: 220,
                face_count: 1,
                iris_points_detected: 2,
                quality_score: 0.85,
                best_similarity: Some(0.89),
                second_similarity: Some(0.60),
            },
            cfg,
        );
        assert_eq!(out2.state, PowerState::Learn);
        assert_eq!(out2.decision, MatchDecision::User);
        assert!(!out2.alert_required);
    }
}
