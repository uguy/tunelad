//! The same tune played again straight away in another key is another detection (`pitchSplit.ts`): the cuts of
//! a segment where the pitch its windows were heard at changes, found by a two-state-cost Viterbi.

use super::WindowResult;
use crate::query::wrap_semitones;

struct Pitched {
    index: usize,
    score: f64,
    pitch: f64,
    others: Vec<(f64, f64)>,
}

/// The window's score for the tune played at `state`: the one at the pitch it was heard at, or the best of its
/// other aligned pitches, when within `tol`.
fn score_near(w: &Pitched, state: f64, tol: f64) -> f64 {
    let mut best = if wrap_semitones(w.pitch - state).abs() <= tol { w.score } else { 0.0 };
    for (p, s) in &w.others {
        if *s > best && wrap_semitones(*p - state).abs() <= tol {
            best = *s;
        }
    }
    best
}

fn mean_pitch<'a>(ws: impl Iterator<Item = &'a Pitched>) -> f64 {
    let (mut c, mut s) = (0.0f64, 0.0f64);
    for w in ws {
        let a = (2.0 * std::f64::consts::PI * w.pitch) / 12.0;
        c += w.score * a.cos();
        s += w.score * a.sin();
    }
    wrap_semitones((s.atan2(c) * 12.0) / (2.0 * std::f64::consts::PI))
}

/// Where the segment of `tune_id` over windows `first..first + count` should be cut: indices of the first
/// window of each new part. Empty when it was played at one pitch.
pub fn pitch_cuts(windows: &[WindowResult], tune_id: &str, first: usize, count: usize, lambda: f64, tol: f64) -> Vec<usize> {
    let mut ws: Vec<Pitched> = Vec::new();
    for i in first..first + count {
        let Some(w) = windows.get(i) else { continue };
        let Some(c) = w.candidates.iter().find(|x| x.tune_id == tune_id) else { continue };
        let Some(pitch) = c.pitch else { continue };
        ws.push(Pitched { index: i, score: c.score, pitch, others: c.other_pitches.clone() });
    }
    if ws.len() < 2 {
        return Vec::new();
    }
    let off = |w: &Pitched, s: f64| (w.score - score_near(w, s, tol)).max(0.0);
    // the states: the pitches heard, the best-scoring windows' first, merged within half the tolerance
    let mut states: Vec<f64> = Vec::new();
    let mut by_score: Vec<&Pitched> = ws.iter().collect();
    by_score.sort_by(|a, b| b.score.total_cmp(&a.score));
    for w in by_score {
        if !states.iter().any(|s| wrap_semitones(*s - w.pitch).abs() < tol / 2.0) {
            states.push(w.pitch);
        }
    }
    let (n_states, n) = (states.len(), ws.len());
    let mut cost: Vec<f64> = states.iter().map(|s| off(&ws[0], *s)).collect();
    let mut back: Vec<Vec<usize>> = Vec::new();
    for w in ws.iter().skip(1) {
        let mut bi = 0;
        for j in 1..n_states {
            if cost[j] < cost[bi] {
                bi = j;
            }
        }
        let mut next = vec![0.0; n_states];
        let mut from = vec![0usize; n_states];
        for j in 0..n_states {
            let (stay, mv) = (cost[j], cost[bi] + lambda);
            if stay <= mv {
                next[j] = stay;
                from[j] = j;
            } else {
                next[j] = mv;
                from[j] = bi;
            }
            next[j] += off(w, states[j]);
        }
        back.push(from);
        cost = next;
    }
    let mut j = 0;
    for i in 1..n_states {
        if cost[i] < cost[j] {
            j = i;
        }
    }
    let mut path = vec![0usize; n];
    path[n - 1] = j;
    for t in (1..n).rev() {
        j = back[t - 1][j];
        path[t - 1] = j;
    }
    // the runs of one state, then neighbouring runs of about the same pitch merged
    let mut parts: Vec<Vec<usize>> = Vec::new();
    let mut run: Vec<usize> = vec![0];
    for t in 1..n {
        if path[t] == path[t - 1] {
            run.push(t);
        } else {
            parts.push(std::mem::replace(&mut run, vec![t]));
        }
    }
    parts.push(run);
    let mut merged: Vec<(Vec<usize>, f64)> = Vec::new();
    for p in parts {
        let pitch = mean_pitch(p.iter().map(|i| &ws[*i]));
        match merged.last_mut() {
            Some(prev) if wrap_semitones(prev.1 - pitch).abs() <= tol => {
                prev.0.extend(p);
                prev.1 = mean_pitch(prev.0.iter().map(|i| &ws[*i]));
            }
            _ => merged.push((p, pitch)),
        }
    }
    let mut cuts = Vec::new();
    for k in 1..merged.len() {
        let last = ws[*merged[k - 1].0.last().expect("a part has windows")].index;
        let next = ws[merged[k].0[0]].index;
        cuts.push(last + 1 + (next - last - 1) / 2);
    }
    cuts
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::query::Candidate;

    fn window(i: usize, pitch: Option<f64>) -> WindowResult {
        let c =
            Candidate { tune_id: "1".into(), setting_id: "1".into(), display_name: "T".into(), score: 0.8, pitch, other_pitches: vec![] };
        WindowResult { t_start: i as f64 * 5.0, t_end: i as f64 * 5.0 + 10.0, candidates: vec![c] }
    }

    #[test]
    fn a_tune_at_one_pitch_is_not_cut() {
        let ws: Vec<_> = (0..6).map(|i| window(i, Some(0.0))).collect();
        assert!(pitch_cuts(&ws, "1", 0, 6, 0.6, 0.5).is_empty());
    }

    #[test]
    fn a_tune_played_again_in_another_key_is_cut_between_the_two() {
        let ws: Vec<_> = (0..8).map(|i| window(i, Some(if i < 4 { 0.0 } else { 2.0 }))).collect();
        assert_eq!(pitch_cuts(&ws, "1", 0, 8, 0.6, 0.5), vec![4]);
    }

    #[test]
    fn windows_without_a_pitch_never_cut() {
        let ws: Vec<_> = (0..8).map(|i| window(i, None)).collect();
        assert!(pitch_cuts(&ws, "1", 0, 8, 0.6, 0.5).is_empty());
    }
}
