//! The incremental Viterbi segmenter (`session/recognition/viterbiSegmenter.ts`): the windows' candidates
//! arrive one by one, and after each the segmenter says which detections opened, changed, closed or were
//! retracted. The detections' evidence and alternates, which the application's screen shows, are not part of
//! this port: nothing here reads them.

mod config;
mod pitch_split;
mod timeline;
mod viterbi;

use crate::query::Candidate;
use config::*;
use pitch_split::pitch_cuts;
use std::collections::HashMap;
use timeline::{TimelineBuilder, UNKNOWN_STATE};
use viterbi::{cut_segment, filter_short_segments, hide_unclear_tail, merge_nearby_same_tune, Segment, StreamingViterbiDecoder};

/// What the engine heard in one window: when, and the tunes it could be.
#[derive(Debug, Clone)]
pub struct WindowResult {
    pub t_start: f64,
    pub t_end: f64,
    /// Best first.
    pub candidates: Vec<Candidate>,
}

/// One tune heard, and when. Times are seconds from the start of the audio.
#[derive(Debug, Clone, PartialEq)]
pub struct Detection {
    pub id: String,
    pub tune_id: String,
    pub display_name: String,
    pub start: f64,
    /// None while the tune may still be playing.
    pub end: Option<f64>,
    pub confidence: f64,
}

#[derive(Debug, Clone, PartialEq)]
pub enum DetectionEvent {
    Open(Detection),
    Update(Detection),
    Close(Detection),
    Retract { id: String },
}

fn overlaps_time(a_start: f64, a_end: f64, b_start: f64, b_end: f64) -> bool {
    a_start < b_end && b_start < a_end
}

fn seg_equal(a: &Segment, b: &Segment) -> bool {
    a.tune_id == b.tune_id
        && a.setting_id == b.setting_id
        && a.start_time == b.start_time
        && a.end_time == b.end_time
        && (a.confidence - b.confidence).abs() < 1e-9
}

struct Tracked {
    id: String,
    seg: Segment,
    finalized: bool,
    /// Whether this segment was the live tail (no end yet in the emitted detection) the last time an event was
    /// emitted for it: its position in the array, not any of its own fields.
    open_ended: bool,
}

pub struct IncrementalViterbiSegmenter {
    windows: Vec<WindowResult>,
    tracked: Vec<Tracked>,
    decoder: StreamingViterbiDecoder,
    timeline_builder: TimelineBuilder,
    /// The pitch split's cuts per segment (tune, first window, window count): a window never changes once
    /// received, so the same segment always cuts the same way. Rebuilt each recompute with the segments still
    /// standing.
    pitch_cuts_memo: HashMap<String, Vec<usize>>,
    next_id: u64,
}

impl Default for IncrementalViterbiSegmenter {
    fn default() -> Self {
        Self::new()
    }
}

impl IncrementalViterbiSegmenter {
    pub fn new() -> Self {
        IncrementalViterbiSegmenter {
            windows: Vec::new(),
            tracked: Vec::new(),
            decoder: StreamingViterbiDecoder::new(),
            timeline_builder: TimelineBuilder::default(),
            pitch_cuts_memo: HashMap::new(),
            next_id: 0,
        }
    }

    pub fn step(&mut self, window: WindowResult) -> Vec<DetectionEvent> {
        self.windows.push(window);
        self.recompute(false)
    }

    /// No more windows will ever arrive: everything still standing is final.
    pub fn finalize(&mut self) -> Vec<DetectionEvent> {
        self.recompute(true)
    }

    fn detection(&self, id: &str, seg: &Segment, open_ended: bool, finalized: bool) -> Detection {
        Detection {
            id: id.to_string(),
            tune_id: seg.tune_id.clone(),
            display_name: seg.display_name.clone(),
            start: seg.start_time,
            // Still the last thing Viterbi decided and more of it might come: keep the open end. Once finalized
            // there is always a concrete end.
            end: if open_ended && !finalized { None } else { Some(seg.end_time) },
            confidence: seg.confidence,
        }
    }

    fn recompute(&mut self, force_finalize_all: bool) -> Vec<DetectionEvent> {
        if self.windows.is_empty() {
            return Vec::new();
        }
        // The timeline's flat-window filter only shapes what Viterbi sees as evidence.
        for t in self.timeline_builder.len()..self.windows.len() {
            let w = &self.windows[t];
            self.timeline_builder.push(w.t_start, w.t_end, &w.candidates);
        }
        let timeline = &self.timeline_builder.timeline;
        let result = self.decoder.extend(timeline);
        // The most recent segment is never filtered for being short: what is on screen when the recording ends
        // stays. But it must first have named its tune clearly once.
        let tail_checked = hide_unclear_tail(result.segments, &self.windows);
        let filtered = filter_short_segments(tail_checked, timeline, MIN_SEGMENT_WINDOWS, true);
        // Bridges a brief unknown drop between two occurrences of the same tune into one segment.
        let merged = merge_nearby_same_tune(filtered, timeline, SAME_TUNE_MERGE_GAP_WINDOWS);
        // The same tune played again straight away at another pitch is another detection, after the merge, so
        // that one bridged across a pause is cut too.
        let mut memo: HashMap<String, Vec<usize>> = HashMap::new();
        let mut segments: Vec<Segment> = Vec::new();
        for s in merged {
            if s.tune_id == UNKNOWN_STATE {
                segments.push(s);
                continue;
            }
            let key = format!("{}|{}|{}", s.tune_id, s.first_window_index, s.window_count);
            let cuts = self.pitch_cuts_memo.remove(&key).unwrap_or_else(|| {
                pitch_cuts(&self.windows, &s.tune_id, s.first_window_index, s.window_count, PITCH_SPLIT_LAMBDA, PITCH_SPLIT_TOLERANCE)
            });
            segments.extend(cut_segment(&s, &cuts, timeline));
            memo.insert(key, cuts);
        }
        self.pitch_cuts_memo = memo;
        let last_index = segments.len() - 1;

        let mut claimed = vec![false; self.tracked.len()];
        let mut next_tracked: Vec<Tracked> = Vec::new();
        let mut events: Vec<DetectionEvent> = Vec::new();
        let old = std::mem::take(&mut self.tracked);

        for (si, seg) in segments.iter().enumerate() {
            if seg.tune_id == UNKNOWN_STATE {
                continue;
            }
            let match_idx = old.iter().enumerate().position(|(i, prev)| {
                !claimed[i]
                    && prev.seg.tune_id == seg.tune_id
                    && overlaps_time(prev.seg.start_time, prev.seg.end_time, seg.start_time, seg.end_time)
            });
            let open_ended = si == last_index;
            // Safe from any future revision: the Viterbi path is settled that far, and a same-tune neighbour can
            // only be merged in from within the merge gap of the segment's last window.
            let last_window_index = (seg.first_window_index + seg.window_count - 1) as i64;
            let finalized = force_finalize_all || result.converged_through_index >= last_window_index + SAME_TUNE_MERGE_GAP_WINDOWS as i64;

            let Some(mi) = match_idx else {
                self.next_id += 1;
                let id = format!("d{}", self.next_id);
                events.push(DetectionEvent::Open(self.detection(&id, seg, open_ended, finalized)));
                next_tracked.push(Tracked { id, seg: seg.clone(), finalized, open_ended });
                continue;
            };
            claimed[mi] = true;
            let prev = &old[mi];
            let just_finalized = finalized && !prev.finalized;
            let open_ended_changed = open_ended != prev.open_ended;
            if prev.finalized || (seg_equal(&prev.seg, seg) && !just_finalized && !open_ended_changed) {
                // nothing worth telling: carry the tracking forward under the same id
                next_tracked.push(Tracked { id: prev.id.clone(), seg: seg.clone(), finalized, open_ended });
                continue;
            }
            let detection = self.detection(&prev.id, seg, open_ended, finalized);
            events.push(if just_finalized { DetectionEvent::Close(detection) } else { DetectionEvent::Update(detection) });
            next_tracked.push(Tracked { id: prev.id.clone(), seg: seg.clone(), finalized, open_ended });
        }

        // Previously tracked, still provisional segments that vanished this pass are retracted, never closed:
        // a segment that is real keeps reappearing and finalizes on its own merits.
        for (i, prev) in old.iter().enumerate() {
            if claimed[i] || prev.finalized {
                continue;
            }
            events.push(DetectionEvent::Retract { id: prev.id.clone() });
        }
        self.tracked = next_tracked;
        events
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn cand(tune: &str, score: f64) -> Candidate {
        Candidate {
            tune_id: tune.into(),
            setting_id: format!("s{tune}"),
            display_name: format!("Tune {tune}"),
            score,
            pitch: None,
            other_pitches: vec![],
        }
    }

    fn window(i: usize, candidates: Vec<Candidate>) -> WindowResult {
        WindowResult { t_start: i as f64 * 5.0, t_end: i as f64 * 5.0 + 10.0, candidates }
    }

    /// The detections standing after the events, as the identifier collects them.
    fn standing(events: &[DetectionEvent], shown: &mut Vec<Detection>) {
        for e in events {
            match e {
                DetectionEvent::Retract { id } => shown.retain(|d| &d.id != id),
                DetectionEvent::Open(d) | DetectionEvent::Update(d) | DetectionEvent::Close(d) => {
                    match shown.iter_mut().find(|x| x.id == d.id) {
                        Some(x) => *x = d.clone(),
                        None => shown.push(d.clone()),
                    }
                }
            }
        }
    }

    #[test]
    fn a_tune_heard_throughout_is_one_detection_that_ends_when_finalized() {
        let mut s = IncrementalViterbiSegmenter::new();
        let mut shown = Vec::new();
        for i in 0..6 {
            // clear leads over the next tune, so the tail is not hidden as unclear
            standing(&s.step(window(i, vec![cand("1", 0.8), cand("2", 0.3)])), &mut shown);
        }
        assert_eq!(shown.len(), 1);
        assert_eq!(shown[0].tune_id, "1");
        assert_eq!(shown[0].end, None, "the tune may still be playing");
        standing(&s.finalize(), &mut shown);
        assert_eq!(shown.len(), 1);
        assert_eq!(shown[0].start, 0.0);
        assert_eq!(shown[0].end, Some(35.0));
        assert!((shown[0].confidence - 0.8).abs() < 1e-12);
        assert_eq!(shown[0].display_name, "Tune 1");
    }

    #[test]
    fn a_tail_that_never_named_its_tune_clearly_is_not_shown() {
        let mut s = IncrementalViterbiSegmenter::new();
        let mut shown = Vec::new();
        for i in 0..4 {
            // three tunes about as good as each other: no window names one clearly
            standing(&s.step(window(i, vec![cand("1", 0.5), cand("2", 0.49), cand("3", 0.45)])), &mut shown);
        }
        assert!(shown.is_empty(), "{shown:?}");
    }

    #[test]
    fn two_tunes_one_after_the_other_are_two_detections_in_time_order() {
        let mut s = IncrementalViterbiSegmenter::new();
        let mut shown = Vec::new();
        for i in 0..12 {
            let tune = if i < 6 { "1" } else { "2" };
            standing(&s.step(window(i, vec![cand(tune, 0.8), cand("9", 0.2)])), &mut shown);
        }
        standing(&s.finalize(), &mut shown);
        let tunes: Vec<&str> = shown.iter().map(|d| d.tune_id.as_str()).collect();
        assert_eq!(tunes, vec!["1", "2"]);
        assert!(shown[0].end.unwrap() <= shown[1].start + 5.0);
    }

    #[test]
    fn no_windows_no_events() {
        let mut s = IncrementalViterbiSegmenter::new();
        assert!(s.finalize().is_empty());
    }
}
