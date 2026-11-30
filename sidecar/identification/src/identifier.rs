//! Cadence's recognition engine over a whole recording: 10 s windows every 5 s, each heard by the note decoder
//! and queried against the index, then segmented into detections by the Viterbi segmenter, exactly as the
//! application does live (`session/recognition/transcriptorEngine.ts`, the import path of `ffWorker.ts`).

use crate::followed::{rescored, FollowedTunes};
use crate::query::{Candidate, TuneQuery};
use crate::recognition::{recognition_contour, FolkFriendView};
use crate::segmenter::{DetectionEvent, IncrementalViterbiSegmenter, WindowResult};
use folkfriend::index::TuneIndex;
use serde::Serialize;
use std::collections::{HashMap, HashSet};

/// The sample rate the audio is decoded to: Cadence measured 22 kHz as degrading transcription badly.
pub const SAMPLE_RATE: usize = 48_000;
/// Recognition analysis: hop and window, in seconds.
pub const ANALYSIS_HOP_S: usize = 5;
pub const ANALYSIS_WINDOW_S: usize = 10;
/// FolkFriend tune index (about 34 MB JSON, maps directly to thesession.org tune ids).
pub const TUNE_INDEX_URL: &str =
    "https://raw.githubusercontent.com/TomWyllie/folkfriend-app-data/master/public/folkfriend-non-user-data.json";

/// One tune the analysis heard, and when. Times are seconds from the start of the audio.
#[derive(Debug, Clone, Serialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Detection {
    pub tune_id: String,
    pub name: String,
    pub start: f64,
    pub end: f64,
    pub confidence: f64,
}

/// The engine over a loaded index.
pub struct Identifier {
    query: TuneQuery,
}

/// The windows of one recording, one at a time.
struct Engine<'a> {
    query: &'a TuneQuery,
    view: FolkFriendView,
    followed: FollowedTunes,
    /// Windows the segmenter has stepped: the next one's index.
    step_count: usize,
}

impl Engine<'_> {
    fn analyze(&mut self, pcm: &[f32], t_start: f64, t_end: f64) -> WindowResult {
        let view = self.view.of(pcm);
        let heard = recognition_contour(pcm, view);
        let (contour, tuning) = (heard.contour.as_str(), heard.tuning);
        let mut candidates: Vec<Candidate> = Vec::new();
        if !contour.is_empty() {
            candidates = self.query.query(contour, tuning);
            // the tune the segmenter follows, scored here even when it fell out of the 10
            let missing: Vec<String> =
                self.followed.tunes(self.step_count).into_iter().filter(|t| !candidates.iter().any(|c| &c.tune_id == t)).collect();
            if !missing.is_empty() {
                candidates.extend(self.query.shortlist(contour, &missing, tuning));
                candidates.sort_by(|p, q| q.score.total_cmp(&p.score));
            }
            // the shortlist re-scored by the window's other opinions
            let others: Vec<&String> = heard.opinions.iter().filter(|o| !o.is_empty()).collect();
            if !others.is_empty() && !candidates.is_empty() {
                let tunes: Vec<String> = candidates.iter().map(|c| c.tune_id.clone()).collect();
                let opinions: Vec<HashMap<String, f64>> = others
                    .iter()
                    .map(|o| self.query.shortlist(o, &tunes, tuning).into_iter().map(|c| (c.tune_id, c.score)).collect())
                    .collect();
                candidates = rescored(candidates, &opinions);
            }
        }
        WindowResult { t_start, t_end, candidates }
    }

    fn stepped(&mut self, events: &[DetectionEvent]) {
        self.followed.update(events, self.step_count);
        self.step_count += 1;
    }
}

impl Identifier {
    pub fn new(index: TuneIndex) -> Identifier {
        Identifier { query: TuneQuery::new(index) }
    }

    /// The tunes heard in `pcm` (mono, `SAMPLE_RATE`), in time order. When `allowed` is given, detections of other
    /// tunes are dropped. Synchronous and CPU-bound: about 5 % of the audio's duration.
    pub fn identify(&self, pcm: &[f32], allowed: Option<&HashSet<String>>) -> Vec<Detection> {
        let mut engine = Engine { query: &self.query, view: FolkFriendView::new(), followed: FollowedTunes::default(), step_count: 0 };
        let mut segmenter = IncrementalViterbiSegmenter::new();
        let window = ANALYSIS_WINDOW_S * SAMPLE_RATE;
        let hop = ANALYSIS_HOP_S * SAMPLE_RATE;
        // the detections as the segmenter last showed them, in the order they were first shown
        let mut shown: Vec<(String, Detection)> = Vec::new();
        let mut apply = |events: &[DetectionEvent]| {
            for event in events {
                match event {
                    DetectionEvent::Retract { id } => shown.retain(|(i, _)| i != id),
                    DetectionEvent::Open(d) | DetectionEvent::Update(d) | DetectionEvent::Close(d) => {
                        let detection = Detection {
                            tune_id: d.tune_id.clone(),
                            name: d.display_name.clone(),
                            start: d.start,
                            end: d.end.unwrap_or(d.start),
                            confidence: d.confidence,
                        };
                        match shown.iter_mut().find(|(i, _)| i == &d.id) {
                            Some(slot) => slot.1 = detection,
                            None => shown.push((d.id.clone(), detection)),
                        }
                    }
                }
            }
        };
        let mut end = window;
        while end <= pcm.len() {
            let t_start = (end - window) as f64 / SAMPLE_RATE as f64;
            let result = engine.analyze(&pcm[end - window..end], t_start, end as f64 / SAMPLE_RATE as f64);
            let events = segmenter.step(result);
            engine.stepped(&events);
            apply(&events);
            end += hop;
        }
        apply(&segmenter.finalize());
        let mut out: Vec<Detection> =
            shown.into_iter().map(|(_, d)| d).filter(|d| allowed.is_none_or(|a| a.contains(&d.tune_id))).collect();
        out.sort_by(|a, b| a.start.total_cmp(&b.start));
        out
    }
}
