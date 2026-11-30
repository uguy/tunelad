//! The recogniser's query from a window's notes (`transcriptor/src/recognition.ts`) and FolkFriend's cleaned
//! energies as the decoder's extra class view (`transcriptor/src/folkfriendView.ts`,
//! `src/session/recognition/folkfriendView.ts`).

use crate::analysis::{analyse_audio, js_round, Note, DEFAULT_DECODER, RATE};
use folkfriend::FolkFriend;

/// FolkFriend's frames: 1024 samples at 48 kHz.
const FPS: f64 = 48000.0 / 1024.0;
const LOW_BPM: usize = 60;
const HIGH_BPM: usize = 180;
const INTERCEPT: f64 = 3.0;
const SLOPE: f64 = 0.2;
/// A note at most this long past its own end when the next onset is further (s).
const GAP: f64 = 0.25;
/// Shortest note kept (FolkFriend frames, its MIN_NOTE_DURATION).
const MIN_FRAMES: f64 = 3.0;

/// Notes as (class, frames, power) to FolkFriend's contour, empty when it would refuse (3 notes or fewer). A
/// note of no power is left out, as FolkFriend leaves out its weak notes.
pub fn contour_of(notes: &[(usize, f64, f64)]) -> String {
    let kept: Vec<&(usize, f64, f64)> = notes.iter().filter(|n| n.1 >= MIN_FRAMES && n.2 > 0.0).collect();
    if kept.len() <= 3 {
        return String::new();
    }
    let total: f64 = kept.iter().map(|n| n.1).sum();
    let mut best = f64::NEG_INFINITY;
    let mut best_q: Vec<usize> = Vec::new();
    let mut bpm = LOW_BPM;
    while bpm < HIGH_BPM {
        let fpq = FPS / ((bpm as f64 / 60.0) * 2.0);
        let (mut err, mut prob) = (0.0f64, 0.0f64);
        let q: Vec<usize> = kept
            .iter()
            .map(|&&(_, d, p)| {
                let exact = d / fpq;
                let n = if exact > 0.2 { std::cmp::max(1, js_round(exact) as usize) } else { 0 };
                err += (exact - n as f64).abs() * p;
                prob += INTERCEPT - SLOPE * n as f64;
                n
            })
            .collect();
        let score = (prob / kept.len() as f64) * (1.0 - (err * fpq) / total);
        if score > best {
            best = score;
            best_q = q;
        }
        bpm += 5;
    }
    let mut s = String::new();
    for (n, q) in kept.iter().zip(best_q) {
        for _ in 0..q {
            s.push((b'a' + n.0 as u8) as char);
        }
    }
    s
}

fn contour_of_notes(notes: &[Note]) -> String {
    let out: Vec<(usize, f64, f64)> = notes
        .iter()
        .enumerate()
        .map(|(i, n)| {
            let next = notes.get(i + 1).map(|x| x.onset).unwrap_or(n.offset);
            let end = n.offset.max(next.min(n.offset + GAP));
            (n.cls, (end - n.onset) * FPS, n.power)
        })
        .collect();
    contour_of(&out)
}

/// The window heard: its contour for the recogniser, another opinion on it (the same analysis decoded
/// otherwise, to re-score the shortlist with) and its tuning (semitones off A = 440).
pub struct RecognitionWindow {
    pub contour: String,
    pub opinions: Vec<String>,
    pub tuning: f64,
}

/// A window of `pcm` (at 48 kHz) as the recogniser's query; `view`: FolkFriend's cleaned class energies of the
/// same samples (12 a frame) with their hop.
pub fn recognition_contour(pcm: &[f32], view: (Vec<f32>, usize)) -> RecognitionWindow {
    let a = analyse_audio(pcm, RATE).with_view(view.0, view.1);
    let prepared = a.prepare();
    let contour = contour_of_notes(&a.decode(&prepared, DEFAULT_DECODER));
    // the other opinion: more cuts, its own views only, so that its errors fall elsewhere
    let other = contour_of_notes(&a.decode(&prepared, crate::analysis::DecoderOptions { cut_cost: 1.0, extra_weight: 0.0 }));
    RecognitionWindow { contour, opinions: vec![other], tuning: a.tuning }
}

/// Measured settings of FolkFriend's cleaned energies: each note minus its median over `DRONE` frames, the
/// median taken every `STRIDE` frames; frames of `HOP` samples at 48 kHz.
const DRONE: usize = 469;
const STRIDE: usize = 47;
pub const VIEW_HOP: usize = 1024;
/// Classes kept in each frame.
const KEEP: usize = 5;
/// FolkFriend's PCM window (`SPEC_WINDOW_SIZE`).
const PCM_WINDOW: usize = 1024;

/// FolkFriend's cleaned energies of a window, the note decoder's extra view.
pub struct FolkFriendView {
    ff: FolkFriend,
}

impl Default for FolkFriendView {
    fn default() -> Self {
        Self::new()
    }
}

impl FolkFriendView {
    pub fn new() -> FolkFriendView {
        let mut ff = FolkFriend::new();
        ff.set_sample_rate(RATE).expect("48 kHz is a rate FolkFriend takes");
        ff.enable_clean_features();
        FolkFriendView { ff }
    }

    /// The view of `pcm`: its whole frames fed, their cleaned energies folded to classes (12 a frame).
    pub fn of(&mut self, pcm: &[f32]) -> (Vec<f32>, usize) {
        for window in pcm.as_chunks::<PCM_WINDOW>().0 {
            self.ff.feed_single_pcm_window(*window);
        }
        (class_view(&self.ff.take_clean_features(DRONE, false, STRIDE, 0)), VIEW_HOP)
    }
}

/// `take_clean_features`'s frames x 48 folded to the 12 classes, each frame's 5 strongest kept.
fn class_view(f48: &[f32]) -> Vec<f32> {
    let frames = f48.len() / 48;
    let mut out = vec![0f32; frames * 12];
    let mut row = [0f32; 12];
    for f in 0..frames {
        for m in 0..48 {
            out[f * 12 + (m % 12)] += f48[f * 48 + m];
        }
        row.copy_from_slice(&out[f * 12..f * 12 + 12]);
        row.sort_by(|a, b| a.total_cmp(b));
        let keep = row[12 - KEEP];
        for c in 0..12 {
            if out[f * 12 + c] < keep {
                out[f * 12 + c] = 0.0;
            }
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn four_notes_or_fewer_make_no_contour() {
        let notes = vec![(0, 10.0, 0.5); 3];
        assert_eq!(contour_of(&notes), "");
    }

    #[test]
    fn notes_are_rounded_to_whole_quavers() {
        // 4 notes of class 2 ('c'), each of about 11 frames: at 60-175 crotchets a minute a quaver is 11-26
        // frames, so each is one quaver at the slow end and the contour has one symbol a note.
        let notes = vec![(2, 11.0, 0.5), (4, 11.0, 0.5), (2, 11.0, 0.5), (4, 11.0, 0.5)];
        let c = contour_of(&notes);
        assert!(c.len() >= 4, "{c}");
        assert!(c.chars().all(|ch| ch == 'c' || ch == 'e'), "{c}");
    }

    #[test]
    fn notes_of_no_power_or_too_short_are_left_out() {
        let notes = vec![(0, 10.0, 0.0), (1, 2.0, 0.5), (2, 10.0, 0.5), (3, 10.0, 0.5), (4, 10.0, 0.5)];
        assert_eq!(contour_of(&notes), "");
    }

    #[test]
    fn the_class_view_keeps_the_five_strongest_classes() {
        let mut f48 = vec![0f32; 48];
        for (c, v) in [(0, 1.0), (1, 2.0), (2, 3.0), (3, 4.0), (4, 5.0), (5, 6.0), (6, 7.0)] {
            f48[c] = v;
        }
        let view = class_view(&f48);
        assert_eq!(view.len(), 12);
        assert_eq!(&view[..7], &[0.0, 0.0, 3.0, 4.0, 5.0, 6.0, 7.0]);
    }
}
