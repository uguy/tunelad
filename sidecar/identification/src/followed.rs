//! What the segmenter follows, and a second opinion on the shortlist (`session/recognition/followedTunes.ts`).
//!
//! A window's query returns its best 10 tunes out of some 50 000 settings. When an intruder takes the lead in a
//! confused window, the tune actually playing can fall out of those 10, and the segmenter then receives nothing
//! for it, read as "absent". So the tune the segmenter is following (its open detection, or one closed a window
//! ago) is scored on the window's own contour whenever it is missing, against an index holding that tune alone.
//! Then the whole shortlist is re-scored by a second contour of the same window.

use crate::query::Candidate;
use crate::segmenter::DetectionEvent;
use std::collections::HashMap;

/// Windows after its close a detection's tune is still followed.
const FOLLOW_AFTER_CLOSE: usize = 1;

struct Live {
    id: String,
    tune_id: String,
    open: bool,
    last_open: usize,
}

/// The detections the segmenter follows, in the order it showed them.
#[derive(Default)]
pub struct FollowedTunes {
    live: Vec<Live>,
}

impl FollowedTunes {
    /// The segmenter's events after it stepped the window of index `k`.
    pub fn update(&mut self, events: &[DetectionEvent], k: usize) {
        for e in events {
            match e {
                DetectionEvent::Retract { id } => self.live.retain(|l| &l.id != id),
                DetectionEvent::Open(d) | DetectionEvent::Update(d) | DetectionEvent::Close(d) => {
                    let open = d.end.is_none();
                    match self.live.iter_mut().find(|l| l.id == d.id) {
                        Some(prev) => {
                            // the window it was last seen open in (a detection first met closed counts from now)
                            let last_open = if open || prev.open { k } else { prev.last_open };
                            *prev = Live { id: d.id.clone(), tune_id: d.tune_id.clone(), open, last_open };
                        }
                        None => self.live.push(Live { id: d.id.clone(), tune_id: d.tune_id.clone(), open, last_open: k }),
                    }
                }
            }
        }
    }

    /// The tunes to score in the window of index `k`.
    pub fn tunes(&self, k: usize) -> Vec<String> {
        let mut out: Vec<String> = Vec::new();
        for d in &self.live {
            if (d.open || k.saturating_sub(d.last_open) <= FOLLOW_AFTER_CLOSE) && !out.contains(&d.tune_id) {
                out.push(d.tune_id.clone());
            }
        }
        out
    }
}

/// `candidates` re-scored by other opinions (each: tune -> its score there): each tune at the mean of its scores;
/// a tune an opinion did not score, at the lowest that opinion gave. An opinion that scored nothing is left out.
/// Best first.
pub fn rescored(candidates: Vec<Candidate>, opinions: &[HashMap<String, f64>]) -> Vec<Candidate> {
    let heard: Vec<&HashMap<String, f64>> = opinions.iter().filter(|o| !o.is_empty()).collect();
    if heard.is_empty() {
        return candidates;
    }
    let floors: Vec<f64> = heard.iter().map(|o| o.values().cloned().fold(f64::INFINITY, f64::min)).collect();
    let mut out: Vec<Candidate> = candidates
        .into_iter()
        .map(|mut c| {
            let sum = heard.iter().enumerate().fold(c.score, |s, (i, o)| s + o.get(&c.tune_id).copied().unwrap_or(floors[i]));
            c.score = sum / (heard.len() + 1) as f64;
            c
        })
        .collect();
    out.sort_by(|p, q| q.score.total_cmp(&p.score));
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::segmenter::Detection;

    fn candidate(tune: &str, score: f64) -> Candidate {
        Candidate { tune_id: tune.into(), setting_id: tune.into(), display_name: tune.into(), score, pitch: None, other_pitches: vec![] }
    }

    fn detection(id: &str, tune: &str, end: Option<f64>) -> Detection {
        Detection { id: id.into(), tune_id: tune.into(), display_name: tune.into(), start: 0.0, end, confidence: 0.5 }
    }

    #[test]
    fn an_open_detection_is_followed_and_a_closed_one_for_a_window() {
        let mut f = FollowedTunes::default();
        f.update(&[DetectionEvent::Open(detection("a", "1", None))], 0);
        assert_eq!(f.tunes(5), vec!["1".to_string()]);
        f.update(&[DetectionEvent::Close(detection("a", "1", Some(10.0)))], 6);
        // the window it was last open in is the one the close arrived in
        assert_eq!(f.tunes(7), vec!["1".to_string()]);
        assert!(f.tunes(8).is_empty());
    }

    #[test]
    fn a_retracted_detection_is_forgotten() {
        let mut f = FollowedTunes::default();
        f.update(&[DetectionEvent::Open(detection("a", "1", None))], 0);
        f.update(&[DetectionEvent::Retract { id: "a".into() }], 1);
        assert!(f.tunes(1).is_empty());
    }

    #[test]
    fn rescoring_averages_and_floors_unscored_tunes() {
        let candidates = vec![candidate("1", 0.8), candidate("2", 0.6)];
        let opinion: HashMap<String, f64> = [("2".to_string(), 0.9), ("3".to_string(), 0.3)].into();
        let out = rescored(candidates, &[opinion, HashMap::new()]);
        // "1" was not scored by the opinion: its floor, 0.3; "2" at 0.9
        assert_eq!(out[0].tune_id, "2");
        assert!((out[0].score - 0.75).abs() < 1e-12);
        assert!((out[1].score - 0.55).abs() < 1e-12);
    }
}
