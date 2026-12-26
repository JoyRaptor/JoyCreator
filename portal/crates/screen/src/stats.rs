//! The spread of a set of times. Never only an average.

/// Median, 95th and worst, in the unit given.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Spread {
    /// How many samples.
    pub n: usize,
    /// Middle.
    pub median: f64,
    /// 95 of 100 are at or below this.
    pub p95: f64,
    /// The worst.
    pub worst: f64,
}

/// `None` when there is nothing to report.
pub fn spread(samples: &[f64]) -> Option<Spread> {
    let mut s = samples.to_vec();
    s.sort_by(f64::total_cmp);
    let at = |p: usize| s[(s.len() * p).div_ceil(100).max(1) - 1];
    (!s.is_empty()).then(|| Spread {
        n: s.len(),
        median: at(50),
        p95: at(95),
        worst: at(100),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn nearest_rank() {
        let v: Vec<f64> = (1..=100).rev().map(f64::from).collect();
        let s = spread(&v).unwrap();
        assert_eq!((s.median, s.p95, s.worst), (50.0, 95.0, 100.0));
        assert_eq!(spread(&[]), None);
    }
}
