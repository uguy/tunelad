//! The per-tune score timeline the Viterbi detector reads, built a window at a time
//! (`temporalObservationBuilder.ts`'s `IncrementalTimelineBuilder`).

use super::config::*;
use crate::query::Candidate;
use std::collections::{HashMap, HashSet};

/// The state of a window that names no tune: silence, talk or noise.
pub const UNKNOWN_STATE: &str = "__UNKNOWN__";

/// What a detection shows of its tune: the best-scoring window's setting and name.
#[derive(Clone)]
pub struct TuneMeta {
    pub setting_id: String,
    pub display_name: String,
}

/// A tune's observations: window index, score and rank (1 = first) of every window it was a candidate in.
#[derive(Default, Clone)]
pub struct SparseRow {
    pub t: Vec<usize>,
    pub score: Vec<f64>,
    pub rank: Vec<u32>,
}

impl SparseRow {
    /// Index of the first entry at window `t` or later.
    pub fn start_at(&self, t: usize) -> usize {
        self.t.partition_point(|x| *x < t)
    }

    fn push(&mut self, t: usize, score: f64, rank: u32) {
        if self.t.last() == Some(&t) {
            let n = self.t.len() - 1;
            self.score[n] = score;
            self.rank[n] = rank;
            return;
        }
        self.t.push(t);
        self.score.push(score);
        self.rank.push(rank);
    }
}

/// A window as the Viterbi detector sees it (after the flat-window filter).
pub struct SeenWindow {
    pub t_start: f64,
    pub t_end: f64,
    pub candidates: Vec<Candidate>,
}

#[derive(Default)]
pub struct Timeline {
    pub windows: Vec<SeenWindow>,
    /// Tunes cleared for the detector, in the order they were first seen.
    pub tune_ids: Vec<String>,
    pub meta: HashMap<String, TuneMeta>,
    pub rows: HashMap<String, SparseRow>,
}

/// Builds the timeline of a recording one window at a time.
#[derive(Default)]
pub struct TimelineBuilder {
    pub timeline: Timeline,
    max_prob_seen: HashMap<String, f64>,
    first_seen_order: Vec<String>,
    first_seen_set: HashSet<String>,
    cleared: HashSet<String>,
    appearances: HashMap<String, Vec<(usize, f64, u32)>>,
}

impl TimelineBuilder {
    #[allow(clippy::len_without_is_empty)]
    pub fn len(&self) -> usize {
        self.timeline.windows.len()
    }

    /// Appends a window. A window whose best candidates are about as good as each other names nothing clearly:
    /// the detector sees it as empty (`filterFlatWindows`).
    pub fn push(&mut self, t_start: f64, t_end: f64, candidates: &[Candidate]) {
        let flat = candidates.len() >= FLAT_WINDOW_TOP_N
            && candidates[0].score - candidates[FLAT_WINDOW_TOP_N - 1].score < FLAT_WINDOW_MARGIN_THRESHOLD;
        let kept: Vec<Candidate> = if flat { Vec::new() } else { candidates.to_vec() };
        let t = self.timeline.windows.len();
        let mut newly_cleared: Vec<String> = Vec::new();
        for (idx, c) in kept.iter().enumerate() {
            let rank = idx as u32 + 1;
            if self.first_seen_set.insert(c.tune_id.clone()) {
                self.first_seen_order.push(c.tune_id.clone());
            }
            self.appearances.entry(c.tune_id.clone()).or_default().push((t, c.score, rank));
            let prev_max = self.max_prob_seen.get(&c.tune_id).copied().unwrap_or(f64::NEG_INFINITY);
            if c.score > prev_max {
                self.max_prob_seen.insert(c.tune_id.clone(), c.score);
                self.timeline
                    .meta
                    .insert(c.tune_id.clone(), TuneMeta { setting_id: c.setting_id.clone(), display_name: c.display_name.clone() });
            }
            if self.cleared.contains(&c.tune_id) {
                self.timeline.rows.get_mut(&c.tune_id).expect("a cleared tune has a row").push(t, c.score, rank);
            } else if self.max_prob_seen[&c.tune_id] >= MIN_CANDIDATE_PROBABILITY {
                newly_cleared.push(c.tune_id.clone());
            }
        }
        for id in newly_cleared {
            if self.cleared.contains(&id) {
                continue;
            }
            let mut row = SparseRow::default();
            for (at, score, rank) in &self.appearances[&id] {
                row.push(*at, *score, *rank);
            }
            self.timeline.rows.insert(id.clone(), row);
            self.cleared.insert(id);
        }
        self.timeline.tune_ids = self.first_seen_order.iter().filter(|id| self.cleared.contains(*id)).cloned().collect();
        self.timeline.windows.push(SeenWindow { t_start, t_end, candidates: kept });
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    pub fn cand(tune: &str, score: f64) -> Candidate {
        Candidate {
            tune_id: tune.into(),
            setting_id: format!("s{tune}"),
            display_name: format!("Tune {tune}"),
            score,
            pitch: None,
            other_pitches: vec![],
        }
    }

    #[test]
    fn a_tune_is_cleared_once_it_scored_high_enough_and_keeps_its_earlier_windows() {
        let mut b = TimelineBuilder::default();
        b.push(0.0, 10.0, &[cand("1", 0.2), cand("2", 0.1)]);
        assert!(b.timeline.tune_ids.is_empty());
        b.push(5.0, 15.0, &[cand("1", 0.5), cand("2", 0.1)]);
        assert_eq!(b.timeline.tune_ids, vec!["1".to_string()]);
        let row = &b.timeline.rows["1"];
        assert_eq!(row.t, vec![0, 1]);
        assert_eq!(row.rank, vec![1, 1]);
        assert_eq!(b.timeline.meta["1"].display_name, "Tune 1");
    }

    #[test]
    fn a_flat_window_is_read_as_empty() {
        let mut b = TimelineBuilder::default();
        b.push(0.0, 10.0, &[cand("1", 0.5), cand("2", 0.49), cand("3", 0.48)]);
        assert!(b.timeline.windows[0].candidates.is_empty());
        assert!(b.timeline.tune_ids.is_empty());
        b.push(5.0, 15.0, &[cand("1", 0.5), cand("2", 0.3)]);
        assert_eq!(b.timeline.windows[1].candidates.len(), 2);
    }

    #[test]
    fn rows_are_searched_by_window() {
        let row = SparseRow { t: vec![1, 3, 7], score: vec![0.1, 0.2, 0.3], rank: vec![1, 2, 1] };
        assert_eq!(row.start_at(0), 0);
        assert_eq!(row.start_at(3), 1);
        assert_eq!(row.start_at(4), 2);
        assert_eq!(row.start_at(8), 3);
    }
}
