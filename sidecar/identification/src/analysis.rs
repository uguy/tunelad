//! The note decoder of Cadence's transcriptor (`transcriptor/src/decoder.ts`, `salience.ts`, `onsets.ts`),
//! ported to Rust: the spectral analysis of a window (by the vendored `cadence_transcriptor` crate), pitch
//! salience by harmonic summation, and the segmental decoder that turns it into notes.
//!
//! Only the settings the recogniser uses are ported: the options of `decoder.ts` that its defaults leave off
//! (interval model, energy dip, linear emission, top classes, grid) are not carried over.
//! Floating point follows the TypeScript: arithmetic in double precision, arrays of single precision where the
//! TypeScript has a `Float32Array`.

use cadence_transcriptor::Analyzer;

/// The rate every setting was measured at.
pub const RATE: u32 = 48_000;
/// Frames of the short window's analysis, in samples.
pub const HOP: usize = 256;

const SHORT_SIZE: usize = 1024;
const LONG_SIZE: usize = 8192;
const LONG_HOP: usize = 1024;
const ACF_LOW: usize = 40;
const ACF_NOTES: usize = 61;

/// JavaScript's `Math.round`: halves go up.
pub fn js_round(x: f64) -> f64 {
    (x + 0.5).floor()
}

/// The peaks of an analysis (`spectrum.ts`'s `Peaks`).
pub struct Peaks {
    pub hop: usize,
    pub frames: usize,
    /// Peak k of frame t: index `start[t] <= k < start[t + 1]`.
    pub start: Vec<u32>,
    pub freq: Vec<f32>,
    pub mag: Vec<f32>,
    pub energy: Vec<f32>,
    pub flux: Vec<f32>,
    pub acf: Option<Vec<f32>>,
}

#[derive(Clone, Copy)]
struct AnalysisOptions {
    size: usize,
    hop: usize,
    hpss_time: usize,
    hpss_freq: usize,
    acf: bool,
    peaks: bool,
    flux_lag: usize,
    max_peaks: usize,
}

/// `spectrum.ts`'s `analyse`, by the vendored crate (what Cadence runs as WebAssembly).
fn analyse(pcm: &[f32], rate: u32, o: AnalysisOptions) -> Peaks {
    let mut a =
        Analyzer::new(rate as f32, o.size, o.hop, 50.0, 60.0, 8000.0, o.hpss_time, o.hpss_freq, o.acf, 1, o.peaks, o.flux_lag, o.max_peaks);
    // fed a chunk at a time, as the TypeScript does
    for chunk in pcm.chunks(10 * rate as usize) {
        a.push(chunk);
    }
    let s = a.finish();
    Peaks {
        hop: o.hop,
        frames: s.frames(),
        start: s.start().to_vec(),
        freq: s.freq().to_vec(),
        mag: s.mag().to_vec(),
        energy: s.energy().to_vec(),
        flux: s.flux().to_vec(),
        acf: o.acf.then(|| s.acf().to_vec()),
    }
}

/// The recording's tuning, in semitones from A440 (-0.5..0.5): the magnitude-weighted circular mean of every
/// peak's deviation from the equal-tempered grid.
fn tuning_of(p: &Peaks) -> f64 {
    let (mut c, mut s) = (0.0f64, 0.0f64);
    // a mean over hundreds of thousands of peaks: one in four is plenty
    for i in (0..p.freq.len()).step_by(4) {
        let midi = 69.0 + 12.0 * (p.freq[i] as f64 / 440.0).log2();
        let a = 2.0 * std::f64::consts::PI * (midi - js_round(midi));
        let w = p.mag[i] as f64;
        c += w * a.cos();
        s += w * a.sin();
    }
    s.atan2(c) / (2.0 * std::f64::consts::PI)
}

/// A window heard: the short window (time) and the long one (pitch), the tuning, and optionally another view
/// of the pitch classes.
pub struct Analysis {
    short: Peaks,
    long: Peaks,
    pub tuning: f64,
    rate: u32,
    /// Another view of the 12 pitch classes: 12 energies a frame of `extra_hop` samples.
    extra: Option<(Vec<f32>, usize)>,
}

/// `analyseAudio(pcm, rate, { gridSize: 0 })`.
pub fn analyse_audio(pcm: &[f32], rate: u32) -> Analysis {
    let short = analyse(
        pcm,
        rate,
        AnalysisOptions { size: SHORT_SIZE, hop: HOP, hpss_time: 0, hpss_freq: 9, acf: true, peaks: false, flux_lag: 4, max_peaks: 0 },
    );
    // the long window is read for pitch, over whole notes: a coarser hop is enough
    let hpss_time = std::cmp::max(3, (js_round((9 * HOP) as f64 / LONG_HOP as f64) as usize) | 1);
    let long = analyse(
        pcm,
        rate,
        AnalysisOptions { size: LONG_SIZE, hop: LONG_HOP, hpss_time, hpss_freq: 9, acf: false, peaks: true, flux_lag: 0, max_peaks: 60 },
    );
    let tuning = tuning_of(&long);
    Analysis { short, long, tuning, rate, extra: None }
}

impl Analysis {
    /// Attaches another class view of the same samples (`withView`).
    pub fn with_view(mut self, classes: Vec<f32>, hop: usize) -> Analysis {
        self.extra = Some((classes, hop));
        self
    }
}

// ── Salience (salience.ts) ───────────────────────────────────────────────────────────────────────────────────

/// frames x notes (MIDI `low`..): all harmonics' votes, odd harmonics' votes.
struct Salience {
    frames: usize,
    low: usize,
    notes: usize,
    note: Vec<f32>,
    odd: Vec<f32>,
}

const SAL_LOW: usize = 40;
const SAL_HIGH: usize = 100;
const HARMONICS: usize = 10;
const ALPHA: f64 = 0.9;
const KERNEL: f64 = 1.0;
const PEAK_FLOOR_DB: f64 = 50.0;

fn salience(p: &Peaks, tuning: f64) -> Salience {
    let (low, high) = (SAL_LOW, SAL_HIGH);
    let s = high - low + 1;
    let mut note = vec![0f32; p.frames * s];
    let mut odd = vec![0f32; p.frames * s];
    let weight: Vec<f64> = (0..=HARMONICS).map(|h| if h == 0 { 0.0 } else { ALPHA.powf(h as f64 - 1.0) }).collect();
    // the kernel cos^2(pi/2 d), d in [0, 1], tabulated
    const KT: usize = 1024;
    let kern: Vec<f64> = (0..=KT + 1)
        .map(|i| {
            let c = ((std::f64::consts::PI / 2.0) * (i as f64 / KT as f64).min(1.0)).cos();
            c * c
        })
        .collect();
    let lg_h: Vec<f64> = (0..=HARMONICS).map(|h| if h == 0 { 0.0 } else { 12.0 * (h as f64).log2() }).collect();
    // the recording's level: the 99th percentile of its peak magnitudes (a sample of them)
    let mut min_mag = 0.0f64;
    if !p.mag.is_empty() {
        let step = std::cmp::max(1, p.mag.len() / 20000);
        let mut sample: Vec<f64> = (0..p.mag.len()).step_by(step).map(|i| p.mag[i] as f64).collect();
        sample.sort_by(|a, b| a.total_cmp(b));
        min_mag = sample[(0.99 * (sample.len() - 1) as f64).floor() as usize] * 10f64.powf(-PEAK_FLOOR_DB / 20.0);
    }
    for t in 0..p.frames {
        let row = t * s;
        for i in p.start[t] as usize..p.start[t + 1] as usize {
            if (p.mag[i] as f64) < min_mag {
                continue;
            }
            let a = (p.mag[i] as f64).sqrt();
            let m0 = 69.0 + 12.0 * (p.freq[i] as f64 / 440.0).log2() - tuning;
            for h in 1..=HARMONICS {
                let m = m0 - lg_h[h];
                if m < low as f64 - KERNEL {
                    break;
                }
                let lo = (low as f64).max((m - KERNEL).ceil()) as i64;
                let hi = (high as f64).min((m + KERNEL).floor()) as i64;
                for n in lo..=hi {
                    let v = a * weight[h] * kern[js_round(((m - n as f64).abs() / KERNEL) * KT as f64) as usize];
                    let idx = row + n as usize - low;
                    note[idx] = (note[idx] as f64 + v) as f32;
                    if h & 1 == 1 {
                        odd[idx] = (odd[idx] as f64 + v) as f32;
                    }
                }
            }
        }
    }
    Salience { frames: p.frames, low, notes: s, note, odd }
}

/// Each note minus its median over `span` frames around (taken every `stride` frames): what holds for seconds
/// (a drone, a held chord, the room) is not the melody. In place.
fn remove_sustained(x: &mut [f32], frames: usize, notes: usize, span: usize, fraction: f64, stride: usize) {
    const SUB: usize = 8;
    if span == 0 {
        return;
    }
    let blocks = frames.div_ceil(stride);
    let mut med = vec![0f32; blocks * notes];
    let mut col: Vec<f32> = Vec::with_capacity(span / SUB + 2);
    for b in 0..blocks {
        let t = b * stride;
        let lo = t.saturating_sub(span >> 1);
        let hi = std::cmp::min(frames, t + (span >> 1) + 1);
        for n in 0..notes {
            col.clear();
            let mut u = lo;
            while u < hi {
                col.push(x[u * notes + n]);
                u += SUB;
            }
            med[b * notes + n] = if col.is_empty() {
                0.0
            } else {
                let k = col.len() >> 1;
                *col.select_nth_unstable_by(k, |a, b| a.total_cmp(b)).1
            };
        }
    }
    for t in 0..frames {
        let b = std::cmp::min(blocks - 1, js_round(t as f64 / stride as f64) as usize);
        for n in 0..notes {
            let v = x[t * notes + n] as f64 - fraction * med[b * notes + n] as f64;
            x[t * notes + n] = if v > 0.0 { v as f32 } else { 0.0 };
        }
    }
}

/// frames x 12 class salience: the notes summed over octaves.
fn classes(x: &[f32], frames: usize, low: usize, notes: usize) -> Vec<f32> {
    let mut cls = vec![0f32; frames * 12];
    for t in 0..frames {
        for n in 0..notes {
            cls[t * 12 + ((low + n) % 12)] += x[t * notes + n];
        }
    }
    cls
}

// ── Onsets (onsets.ts) ───────────────────────────────────────────────────────────────────────────────────────

/// Pitch-change novelty from frames x 12 class saliences.
fn pitch_change(cls: &[f32], frames: usize, lag: usize) -> Vec<f32> {
    let mut out = vec![0f32; frames];
    let sums: Vec<f64> = (0..frames).map(|t| (0..12).map(|k| cls[t * 12 + k] as f64).sum::<f64>()).collect();
    let norm = |t: usize, k: usize, s: f64| if s > 0.0 { cls[t * 12 + k] as f64 / s } else { 0.0 };
    for t in lag..frames {
        let mut d = 0.0f64;
        for k in 0..12 {
            let x = norm(t, k, sums[t]) - norm(t - lag, k, sums[t - lag]);
            if x > 0.0 {
                d += x;
            }
        }
        out[t - (lag >> 1)] = d as f32;
    }
    out
}

/// Each value over the median of the values within `span` frames (a level that adapts).
fn over_local_median(x: &[f32], span: usize) -> Vec<f32> {
    let n = x.len();
    let mut out = vec![0f32; n];
    let step = std::cmp::max(1, span >> 3);
    let mut med = 0.0f64;
    let mut win: Vec<f32> = Vec::new();
    for t in 0..n {
        if t % step == 0 {
            win.clear();
            win.extend_from_slice(&x[t.saturating_sub(span)..std::cmp::min(n, t + span)]);
            win.sort_by(|a, b| a.total_cmp(b));
            med = win.get(win.len() >> 1).copied().unwrap_or(0.0) as f64;
        }
        out[t] = (x[t] as f64 - med).max(0.0) as f32;
    }
    out
}

/// Local maxima within `radius` frames over `threshold` x the function's mean.
fn peaks(x: &[f32], radius: usize, threshold: f64) -> Vec<usize> {
    let mut mean = 0.0f64;
    for v in x {
        mean += *v as f64;
    }
    mean /= if x.is_empty() { 1.0 } else { x.len() as f64 };
    let thr = threshold * mean;
    let mut out = Vec::new();
    for t in 0..x.len() {
        let v = x[t];
        if v as f64 <= thr {
            continue;
        }
        let mut top = true;
        let mut u = t.saturating_sub(radius);
        while u <= std::cmp::min(x.len() - 1, t + radius) && top {
            if x[u] > v || (x[u] == v && u < t) {
                top = false;
            }
            u += 1;
        }
        if top {
            out.push(t);
        }
    }
    out
}

// ── The decoder (decoder.ts) ─────────────────────────────────────────────────────────────────────────────────

/// The decoder's settings (`DEFAULTS` of `decoder.ts`, the ones that are read).
#[derive(Clone, Copy)]
pub struct DecoderOptions {
    pub cut_cost: f64,
    pub extra_weight: f64,
}

/// The settings measured best: ONE regime for writing ABC and for recognising.
pub const DEFAULT_DECODER: DecoderOptions = DecoderOptions { cut_cost: 1.5, extra_weight: 0.2 };

const RADIUS: usize = 3;
const THRESHOLD: f64 = 0.5;
const PITCH_WEIGHT: f64 = 0.25;
const ONSET_GAIN: f64 = 0.9;
const REPEAT_COST: f64 = 8.0;
const REPEAT_GAIN: f64 = 0.5;
const FLOOR: f64 = 0.01;
const REST_LEVEL: f64 = 0.1;
const REST_SLOPE: f64 = 2.0;
const LEVEL_PCT: f64 = 0.95;
const MIN_FRAMES: i64 = 10;
const MIN_REST_FRAMES: i64 = 4;
const MAX_FRAMES: i64 = 600;
const SUSTAIN_SPAN: f64 = 1875.0;
const SUSTAIN_FRACTION: f64 = 0.5;
const ACF_WEIGHT: f64 = 0.3;

/// A note the decoder heard.
#[derive(Debug, Clone, PartialEq)]
pub struct Note {
    pub cls: usize,
    /// Seconds.
    pub onset: f64,
    pub offset: f64,
    /// Mean share of the class over the note.
    pub power: f64,
}

/// The long window's saliences and class saliences, which the decodings of one analysis share.
pub struct Prepared {
    sal: Salience,
    cls: Vec<f32>,
    cls_acf: Option<Vec<f32>>,
}

impl Analysis {
    /// `prepare(a, o)` of `decoder.ts`.
    pub fn prepare(&self) -> Prepared {
        let mut sal = salience(&self.long, self.tuning);
        let span = js_round(SUSTAIN_SPAN * HOP as f64 / self.long.hop as f64) as usize;
        let stride = std::cmp::max(1, js_round(100.0 * HOP as f64 / self.long.hop as f64) as usize);
        let (frames, notes) = (sal.frames, sal.notes);
        remove_sustained(&mut sal.note, frames, notes, span, SUSTAIN_FRACTION, stride);
        remove_sustained(&mut sal.odd, frames, notes, span, SUSTAIN_FRACTION, stride);
        let cls_acf = self.short.acf.as_ref().map(|acf| {
            let mut x = acf.clone();
            remove_sustained(&mut x, self.short.frames, ACF_NOTES, SUSTAIN_SPAN as usize, SUSTAIN_FRACTION, 100);
            classes(&x, self.short.frames, ACF_LOW, ACF_NOTES)
        });
        let cls = classes(&sal.note, sal.frames, sal.low, sal.notes);
        Prepared { sal, cls, cls_acf }
    }

    /// The notes of the window, decoded with `o`.
    pub fn decode(&self, prepared: &Prepared, o: DecoderOptions) -> Vec<Note> {
        let short = &self.short;
        let Prepared { sal, cls, cls_acf } = prepared;
        let aw = if cls_acf.is_some() { ACF_WEIGHT } else { 0.0 };
        let hop_s = HOP as f64 / self.rate as f64;
        let lh = self.long.hop as f64;
        let (ss, ls) = (SHORT_SIZE as f64, LONG_SIZE as f64);
        let long_of = |t: usize| js_round((t as f64 * HOP as f64 + ss / 2.0 - ls / 2.0) / lh) as i64;
        let min_f = MIN_FRAMES;
        let min_rest = std::cmp::min(min_f, MIN_REST_FRAMES);
        let mut n = short.frames;
        while n > 0 && long_of(n - 1) >= sal.frames as i64 {
            n -= 1;
        }
        if n < 8 {
            return Vec::new();
        }
        let j_of: Vec<i64> = (0..n).map(long_of).collect();
        let cls_at = |t: usize, k: usize| if j_of[t] >= 0 { cls[j_of[t] as usize * 12 + k] as f64 } else { 0.0 };
        // onset functions, mean-normalised
        let norm = |x: Vec<f32>| -> Vec<f32> {
            let mut m = 0.0f64;
            for v in &x {
                m += *v as f64;
            }
            m /= if x.is_empty() { 1.0 } else { x.len() as f64 };
            let d = if m == 0.0 { 1.0 } else { m };
            x.iter().map(|v| (*v as f64 / d) as f32).collect()
        };
        let flux = norm(over_local_median(&short.flux, 40));
        let pc = norm(over_local_median(
            &pitch_change(cls, sal.frames, std::cmp::max(1, js_round(4.0 * HOP as f64 / lh) as usize)),
            js_round(40.0 * HOP as f64 / lh) as usize,
        ));
        let mut odf = vec![0f32; n];
        for t in 0..n {
            let p = if j_of[t] >= 0 { pc.get(j_of[t] as usize).copied().unwrap_or(0.0) as f64 } else { 0.0 };
            odf[t] = (flux[t] as f64 + PITCH_WEIGHT * p) as f32;
        }
        let cand: Vec<usize> = peaks(&odf, RADIUS, THRESHOLD).into_iter().filter(|t| *t > 0 && *t < n).collect();
        // boundaries (frames)
        let mut b: Vec<usize> = Vec::with_capacity(cand.len() + 2);
        b.push(0);
        b.extend(&cand);
        b.push(n);
        // per-frame emission of each state (12 classes, 12 = rest), prefix-summed
        let tot: Vec<f64> = (0..n).map(|t| (0..12).map(|k| cls_at(t, k)).sum()).collect();
        let vx: Vec<f64> = (0..n).map(|t| (short.energy[t] as f64).sqrt()).collect();
        let mut sorted = vx.clone();
        sorted.sort_by(|a, b| a.total_cmp(b));
        let level = {
            let l = sorted[std::cmp::min(sorted.len() - 1, (LEVEL_PCT * sorted.len() as f64).floor() as usize)];
            if l == 0.0 || l.is_nan() {
                1.0
            } else {
                l
            }
        };
        let mut e = vec![0f64; (n + 1) * 13];
        let norm12 = (1.0 + 12.0 * FLOOR).ln();
        // the extra class view: the frame of it under each short frame's centre
        let xw = if self.extra.is_some() { o.extra_weight } else { 0.0 };
        let (extra, extra_hop) = match &self.extra {
            Some((v, h)) => (v.as_slice(), *h),
            None => (&[][..], 1),
        };
        let x_frames = if xw > 0.0 { extra.len() / 12 } else { 0 };
        for t in 0..n {
            let v = 1.0 / (1.0 + ((REST_LEVEL * level) / (vx[t] + 1e-12)).powf(REST_SLOPE)); // P(voiced)
            let lv = (v + 1e-9).ln();
            let mut ta = 0.0f64;
            if aw > 0.0 {
                let acf = cls_acf.as_ref().expect("acf classes");
                for k in 0..12 {
                    ta += acf[t * 12 + k] as f64;
                }
            }
            let (mut xf, mut tx) = (-1i64, 0.0f64);
            if xw > 0.0 {
                xf = std::cmp::min(x_frames as i64 - 1, (((t * HOP) as f64 + ss / 2.0) / extra_hop as f64).floor() as i64);
                if xf >= 0 {
                    for k in 0..12 {
                        tx += extra[xf as usize * 12 + k] as f64;
                    }
                }
            }
            for k in 0..12 {
                let mut share = if tot[t] > 0.0 { cls_at(t, k) / tot[t] } else { 1.0 / 12.0 };
                if aw > 0.0 {
                    let acf = cls_acf.as_ref().expect("acf classes");
                    share = (1.0 - aw) * share + aw * if ta > 0.0 { acf[t * 12 + k] as f64 / ta } else { 1.0 / 12.0 };
                }
                if xw > 0.0 {
                    share = (1.0 - xw) * share + xw * if tx > 0.0 { extra[xf as usize * 12 + k] as f64 / tx } else { 1.0 / 12.0 };
                }
                e[(t + 1) * 13 + k] = e[t * 13 + k] + lv + (share + FLOOR).ln() - norm12;
            }
            e[(t + 1) * 13 + 12] = e[t * 13 + 12] + (1.0 - v + 1e-9).ln() + (1.0f64 / 12.0).ln();
        }
        let seg = |i: usize, j: usize, k: usize| e[b[j] * 13 + k] - e[b[i] * 13 + k];
        // dynamic programming over boundaries
        let nb = b.len();
        const S: usize = 13;
        let mut d = vec![f64::NEG_INFINITY; nb * S];
        let mut back = vec![-1i64; nb * S];
        let mut back_k = vec![0i8; nb * S];
        let mut m = vec![f64::NEG_INFINITY; nb * S];
        let mut mk = vec![0i8; nb * S];
        d[..S].fill(0.0); // boundary 0: any state may start
        for j in 1..nb {
            // M[i][k]: best way to start a segment of state k at boundary i = j - 1
            let i = j - 1;
            if i == 0 {
                for k in 0..S {
                    m[k] = 0.0;
                    mk[k] = -1;
                }
            } else {
                let t = b[i];
                // the interval model weighs 0 (DEFAULTS.intervalWeight) and the energy dip is off
                let cut = -o.cut_cost + ONSET_GAIN * (1.0 + odf[t] as f64).ln();
                let rep = -REPEAT_COST + REPEAT_GAIN * (1.0 + flux[t] as f64).ln();
                for k in 0..S {
                    let (mut best, mut arg) = (f64::NEG_INFINITY, 0usize);
                    for q in 0..S {
                        let dq = d[i * S + q];
                        if dq == f64::NEG_INFINITY {
                            continue;
                        }
                        let mut v = dq + cut;
                        if q == k {
                            if k == 12 {
                                continue;
                            }
                            v += rep;
                        } else {
                            v += 0.0;
                        }
                        if v > best {
                            best = v;
                            arg = q;
                        }
                    }
                    m[i * S + k] = best;
                    mk[i * S + k] = arg as i8;
                }
            }
            // D[j][k]: best segmentation up to boundary j, its last segment of state k
            for i2 in (0..j).rev() {
                let len = (b[j] - b[i2]) as i64;
                if len > MAX_FRAMES {
                    break;
                }
                let inner = j < nb - 1 && i2 > 0;
                if len < min_rest && inner {
                    continue;
                }
                for k in 0..S {
                    // a note shorter than minFrames is not one; a silence that short is an articulation
                    if k < 12 && len < min_f && inner {
                        continue;
                    }
                    let mv = m[i2 * S + k];
                    if mv == f64::NEG_INFINITY {
                        continue;
                    }
                    let v = mv + seg(i2, j, k);
                    if v > d[j * S + k] {
                        d[j * S + k] = v;
                        back[j * S + k] = i2 as i64;
                        back_k[j * S + k] = mk[i2 * S + k];
                    }
                }
            }
        }
        // trace back
        let mut k = 0usize;
        for q in 1..S {
            if d[(nb - 1) * S + q] > d[(nb - 1) * S + k] {
                k = q;
            }
        }
        let mut segs: Vec<(usize, usize, usize)> = Vec::new();
        let mut j = nb - 1;
        while j > 0 {
            let i = back[j * S + k];
            if i < 0 {
                break;
            }
            segs.push((i as usize, j, k));
            let pk = back_k[j * S + k];
            j = i as usize;
            k = if pk < 0 { 0 } else { pk as usize };
        }
        segs.reverse();
        // notes
        let centre = ss / 2.0 / self.rate as f64;
        let mut out = Vec::new();
        for (si, sj, sk) in segs {
            if sk == 12 {
                continue;
            }
            let (t0, t1) = (b[si], b[sj]);
            let mut share = 0.0f64;
            for (t, total) in tot.iter().enumerate().take(t1).skip(t0) {
                share += if *total > 0.0 { cls_at(t, sk) / total } else { 0.0 };
            }
            out.push(Note {
                cls: sk,
                onset: t0 as f64 * hop_s + centre,
                offset: t1 as f64 * hop_s + centre,
                power: share / (t1 - t0) as f64,
            });
        }
        out
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn js_round_rounds_halves_up() {
        assert_eq!(js_round(2.5), 3.0);
        assert_eq!(js_round(-3.5), -3.0);
        assert_eq!(js_round(468.75), 469.0);
    }

    #[test]
    fn peaks_picks_local_maxima_over_the_threshold() {
        let x = [0.0f32, 1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 5.0, 0.0, 0.0];
        assert_eq!(peaks(&x, 2, 0.5), vec![1, 7]);
    }

    #[test]
    fn over_local_median_removes_the_level() {
        let x = [1.0f32; 16];
        assert!(over_local_median(&x, 8).iter().all(|v| *v == 0.0));
    }

    #[test]
    fn silence_has_no_notes() {
        let pcm = vec![0f32; RATE as usize * 3];
        let a = analyse_audio(&pcm, RATE);
        let p = a.prepare();
        assert!(a.decode(&p, DEFAULT_DECODER).is_empty());
    }

    #[test]
    fn a_steady_tone_is_heard_as_its_pitch_class() {
        // A4 = 440 Hz, pitch class 9 (C = 0), for ten seconds, in four bursts so that onsets exist
        let n = RATE as usize * 10;
        let pcm: Vec<f32> = (0..n)
            .map(|i| {
                let t = i as f32 / RATE as f32;
                let burst = if ((t * 2.0) as usize).is_multiple_of(2) { 1.0 } else { 0.0 };
                burst * 0.5 * (2.0 * std::f32::consts::PI * 440.0 * t).sin()
            })
            .collect();
        let a = analyse_audio(&pcm, RATE);
        let p = a.prepare();
        let notes = a.decode(&p, DEFAULT_DECODER);
        assert!(!notes.is_empty(), "the tone should be heard");
        assert!(notes.iter().all(|n| n.cls == 9), "{notes:?}");
    }
}
