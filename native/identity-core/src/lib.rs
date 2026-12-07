//! Deterministic identity-matching core. Image inference and secure storage live elsewhere.

/// Returns cosine similarity in [-1, 1]. Invalid or zero-length vectors return None.
pub fn cosine_similarity(a: &[f32], b: &[f32]) -> Option<f32> {
    if a.is_empty() || a.len() != b.len() { return None; }
    let (mut dot, mut norm_a, mut norm_b) = (0.0_f64, 0.0_f64, 0.0_f64);
    for (&x, &y) in a.iter().zip(b.iter()) {
        if !x.is_finite() || !y.is_finite() { return None; }
        let (x, y) = (x as f64, y as f64);
        dot += x * y;
        norm_a += x * x;
        norm_b += y * y;
    }
    if norm_a <= f64::EPSILON || norm_b <= f64::EPSILON { return None; }
    Some((dot / (norm_a.sqrt() * norm_b.sqrt())).clamp(-1.0, 1.0) as f32)
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum MatchDecision { User, Stranger, Unknown }

/// Conservative decision helper. Thresholds must be calibrated for the shipped model.
pub fn classify_similarity(best_score: Option<f32>, second_best_score: Option<f32>,
                            threshold: f32, min_margin: f32) -> MatchDecision {
    let Some(best) = best_score.filter(|v| v.is_finite()) else {
        return MatchDecision::Unknown;
    };
    if !threshold.is_finite() || !min_margin.is_finite() { return MatchDecision::Unknown; }
    if best < threshold { return MatchDecision::Stranger; }
    if let Some(second) = second_best_score.filter(|v| v.is_finite()) {
        if best - second < min_margin { return MatchDecision::Unknown; }
    }
    MatchDecision::User
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test] fn identical_vectors_score_one() {
        let s = cosine_similarity(&[1.0, 2.0, 3.0], &[1.0, 2.0, 3.0]).unwrap();
        assert!((s - 1.0).abs() < 1e-6);
    }
    #[test] fn orthogonal_vectors_score_zero() {
        let s = cosine_similarity(&[1.0, 0.0], &[0.0, 1.0]).unwrap();
        assert!(s.abs() < 1e-6);
    }
    #[test] fn rejects_invalid_vectors() {
        assert!(cosine_similarity(&[0.0, 0.0], &[1.0, 1.0]).is_none());
        assert!(cosine_similarity(&[1.0], &[1.0, 2.0]).is_none());
        assert!(cosine_similarity(&[f32::NAN], &[1.0]).is_none());
    }
    #[test] fn ambiguous_match_is_unknown() {
        assert_eq!(classify_similarity(Some(0.91), Some(0.90), 0.80, 0.05), MatchDecision::Unknown);
    }
    #[test] fn confident_match_is_user() {
        assert_eq!(classify_similarity(Some(0.92), Some(0.70), 0.80, 0.05), MatchDecision::User);
    }
}
