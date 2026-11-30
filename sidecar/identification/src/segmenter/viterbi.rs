//! The streaming Viterbi decoder over the tunes' score timeline and the segments it yields
//! (`viterbiDetector.ts`): states are the cleared tunes and "unknown", the observation of a tune in a window is
//! the log of its score, a change of state costs a penalty. Each new window extends the columns already
//! computed, so that decoding a whole recording is linear in its length, with the same result as decoding it
//! from scratch (`convergedThroughIndex`: how far back the path is the same whatever comes next).

use super::config::*;
use super::timeline::{SparseRow, Timeline, UNKNOWN_STATE};
use std::collections::HashMap;

/// A stretch of windows decoded as one tune (or as unknown).
#[derive(Clone, Debug)]
pub struct Segment {
    pub tune_id: String,
    pub display_name: String,
    pub setting_id: String,
    pub start_time: f64,
    pub end_time: f64,
    pub first_window_index: usize,
    pub confidence: f64,
    pub window_count: usize,
}

impl Segment {
    pub fn is_unknown(&self) -> bool {
        self.tune_id == UNKNOWN_STATE
    }

    /// The same stretch, read as unknown.
    pub fn as_unknown(&self) -> Segment {
        Segment {
            tune_id: UNKNOWN_STATE.into(),
            display_name: "UNKNOWN".into(),
            setting_id: String::new(),
            confidence: 0.0,
            ..self.clone()
        }
    }
}

pub struct ViterbiResult {
    pub segments: Vec<Segment>,
    pub converged_through_index: i64,
}

fn pre_admission_score() -> f64 {
    EPSILON.ln()
}

fn admission_index(timeline: &Timeline, tune_id: &str) -> i64 {
    match timeline.rows.get(tune_id) {
        Some(row) if !row.t.is_empty() => {
            for k in 0..row.t.len() {
                if row.score[k] >= MIN_CANDIDATE_PROBABILITY {
                    return row.t[k] as i64;
                }
            }
            row.t[0] as i64
        }
        _ => 0,
    }
}

fn observation_score(p: f64) -> f64 {
    if p <= 0.0 {
        return (ABSENT_OBSERVATION_RATIO * UNKNOWN_OBSERVATION_PROBABILITY).max(EPSILON).ln();
    }
    p.max(EPSILON).ln()
}

/// The time a run of windows `first..=last` covers: boundaries fall between the windows' centres.
pub fn window_range_to_time(first: usize, last: usize, timeline: &Timeline) -> (f64, f64) {
    let w = &timeline.windows;
    let centre = |i: usize| (w[i].t_start + w[i].t_end) / 2.0;
    let start = if first == 0 { w[0].t_start } else { (centre(first - 1) + centre(first)) / 2.0 };
    let end = if last == w.len() - 1 { w[last].t_end } else { (centre(last) + centre(last + 1)) / 2.0 };
    (start, end)
}

fn mean(probs: &[f64]) -> f64 {
    probs.iter().fold(0.0, |a, b| a + b) / probs.len() as f64
}

fn extract_segments(path: &[&str], timeline: &Timeline) -> Vec<Segment> {
    let mut segments = Vec::new();
    let mut run_start = 0;
    for t in 1..=path.len() {
        if t < path.len() && path[t] == path[run_start] {
            continue;
        }
        let state = path[run_start];
        let last = t - 1;
        let (start, end) = window_range_to_time(run_start, last, timeline);
        let mut probs = vec![0.0f64; last - run_start + 1];
        if state != UNKNOWN_STATE {
            let row = &timeline.rows[state];
            let mut k = row.start_at(run_start);
            while k < row.t.len() && row.t[k] <= last {
                probs[row.t[k] - run_start] = row.score[k];
                k += 1;
            }
        }
        let avg = mean(&probs);
        let meta = if state == UNKNOWN_STATE { None } else { timeline.meta.get(state) };
        segments.push(Segment {
            tune_id: state.to_string(),
            display_name: meta.map(|m| m.display_name.clone()).unwrap_or_else(|| "UNKNOWN".into()),
            setting_id: meta.map(|m| m.setting_id.clone()).unwrap_or_default(),
            start_time: start,
            end_time: end,
            first_window_index: run_start,
            confidence: avg,
            window_count: probs.len(),
        });
        run_start = t;
    }
    segments
}

/// Whether one of the segment's windows named its tune clearly: first or second of its shortlist within 0.005
/// of the best, ahead of the next tune by `lead` or of the third by `lead_over_third`.
fn has_clear_window(seg: &Segment, windows: &[super::WindowResult], lead: f64, lead_over_third: f64) -> bool {
    for i in seg.first_window_index..seg.first_window_index + seg.window_count {
        let Some(w) = windows.get(i) else { continue };
        let cs = &w.candidates;
        if cs.is_empty() {
            continue;
        }
        let Some(k) = cs.iter().position(|c| c.tune_id == seg.tune_id) else { continue };
        if k > 1 || cs[k].score < cs[0].score - 0.005 {
            continue;
        }
        let s = cs[k].score;
        let other = cs.iter().find(|c| c.tune_id != seg.tune_id).map(|c| c.score).unwrap_or(0.0);
        if s - other >= lead {
            return true;
        }
        if s - cs.get(2).map(|c| c.score).unwrap_or(0.0) >= lead_over_third {
            return true;
        }
    }
    false
}

/// The last segment, still open, must have named its tune clearly once: until then the screen names nothing
/// rather than a guess.
pub fn hide_unclear_tail(mut segments: Vec<Segment>, windows: &[super::WindowResult]) -> Vec<Segment> {
    match segments.last() {
        Some(last) if !last.is_unknown() => {
            if has_clear_window(last, windows, TAIL_CLEAR_LEAD, TAIL_CLEAR_LEAD_OVER_THIRD) {
                return segments;
            }
            let n = segments.len() - 1;
            segments[n] = segments[n].as_unknown();
            segments
        }
        _ => segments,
    }
}

fn count_top1_windows(tune_id: &str, first: usize, count: usize, timeline: &Timeline) -> usize {
    let Some(row) = timeline.rows.get(tune_id) else { return 0 };
    let end = first + count;
    let mut n = 0;
    let mut k = row.start_at(first);
    while k < row.t.len() && row.t[k] < end {
        if row.rank[k] == 1 {
            n += 1;
        }
        k += 1;
    }
    n
}

/// A segment where its tune ranked first in fewer than `min_window_count` windows is read as unknown, and
/// neighbouring unknowns are one. The last segment is exempt.
pub fn filter_short_segments(segments: Vec<Segment>, timeline: &Timeline, min_window_count: usize, exempt_last: bool) -> Vec<Segment> {
    let last = segments.len().wrapping_sub(1);
    let relabeled = segments.into_iter().enumerate().map(|(i, s)| {
        if s.is_unknown() || (exempt_last && i == last) {
            return s;
        }
        if count_top1_windows(&s.tune_id, s.first_window_index, s.window_count, timeline) >= min_window_count {
            return s;
        }
        s.as_unknown()
    });
    let mut merged: Vec<Segment> = Vec::new();
    for s in relabeled {
        if let Some(prev) = merged.last_mut() {
            if prev.is_unknown() && s.is_unknown() {
                prev.end_time = s.end_time;
                prev.window_count += s.window_count;
                continue;
            }
        }
        merged.push(s);
    }
    merged
}

fn last_real_index(segments: &[Segment]) -> Option<usize> {
    let last = segments.len().checked_sub(1)?;
    if !segments[last].is_unknown() {
        return Some(last);
    }
    if last > 0 && !segments[last - 1].is_unknown() {
        return Some(last - 1);
    }
    None
}

fn score_over(row: Option<&SparseRow>, first: usize, count: usize) -> Vec<f64> {
    let mut probs = vec![0.0f64; count];
    if let Some(row) = row {
        let end = first + count;
        let mut k = row.start_at(first);
        while k < row.t.len() && row.t[k] < end {
            probs[row.t[k] - first] = row.score[k];
            k += 1;
        }
    }
    probs
}

fn merge_two_same_tune(a: &Segment, b: &Segment, timeline: &Timeline) -> Segment {
    let first = a.first_window_index;
    let count = (b.first_window_index + b.window_count).saturating_sub(first);
    let avg = mean(&score_over(timeline.rows.get(&a.tune_id), first, count));
    Segment { end_time: b.end_time, window_count: count, confidence: avg, ..a.clone() }
}

/// Two segments of one tune, an unknown stretch of fewer than `max_gap_windows` windows apart, are one.
pub fn merge_nearby_same_tune(segments: Vec<Segment>, timeline: &Timeline, max_gap_windows: usize) -> Vec<Segment> {
    let mut result: Vec<Segment> = Vec::new();
    for s in segments {
        if !s.is_unknown() {
            if let Some(idx) = last_real_index(&result) {
                let prev = &result[idx];
                let gap = s.first_window_index as i64 - (prev.first_window_index + prev.window_count) as i64;
                if prev.tune_id == s.tune_id && gap < max_gap_windows as i64 {
                    let merged = merge_two_same_tune(prev, &s, timeline);
                    // both the previous segment and any unknown entry after it are absorbed into the merge
                    result.truncate(idx);
                    result.push(merged);
                    continue;
                }
            }
        }
        result.push(s);
    }
    result
}

/// A segment cut before each window in `cuts` (the pitch split).
pub fn cut_segment(seg: &Segment, cuts: &[usize], timeline: &Timeline) -> Vec<Segment> {
    if cuts.is_empty() {
        return vec![seg.clone()];
    }
    let end = seg.first_window_index + seg.window_count;
    let mut bounds = vec![seg.first_window_index];
    bounds.extend_from_slice(cuts);
    bounds.push(end);
    let row = timeline.rows.get(&seg.tune_id);
    let mut parts = Vec::new();
    for p in 0..bounds.len() - 1 {
        let (first, next) = (bounds[p], bounds[p + 1]);
        let avg = mean(&score_over(row, first, next - first));
        let (start, stop) = window_range_to_time(first, next - 1, timeline);
        parts.push(Segment {
            start_time: if p == 0 { seg.start_time } else { start },
            end_time: if next == end { seg.end_time } else { stop },
            first_window_index: first,
            window_count: next - first,
            confidence: avg,
            ..seg.clone()
        });
    }
    parts
}

// ── The streaming decoder ────────────────────────────────────────────────────────────────────────────────────

/// The states as slots, in the order they were admitted.
#[derive(Default)]
struct SlotSpace {
    slot_of: HashMap<String, usize>,
    names: Vec<String>,
    /// Canonical order: the tunes as the timeline lists them, then unknown.
    rank: Vec<i32>,
    tune_slots: Vec<usize>,
    unknown_slot: Option<usize>,
    admit_at: Vec<i64>,
}

fn sync_slot_space(s: &mut SlotSpace, timeline: &Timeline) {
    for id in &timeline.tune_ids {
        if !s.slot_of.contains_key(id) {
            s.slot_of.insert(id.clone(), s.names.len());
            s.names.push(id.clone());
        }
    }
    let unknown = match s.unknown_slot {
        Some(u) => u,
        None => {
            let u = s.names.len();
            s.unknown_slot = Some(u);
            s.slot_of.insert(UNKNOWN_STATE.into(), u);
            s.names.push(UNKNOWN_STATE.into());
            u
        }
    };
    for slot in s.admit_at.len()..s.names.len() {
        let v = if slot == unknown { 0 } else { admission_index(timeline, &s.names[slot]) };
        s.admit_at.push(v);
    }
    s.rank = vec![0; s.names.len()];
    s.tune_slots = timeline
        .tune_ids
        .iter()
        .enumerate()
        .map(|(i, id)| {
            let slot = s.slot_of[id];
            s.rank[slot] = i as i32;
            slot
        })
        .collect();
    s.rank[unknown] = timeline.tune_ids.len() as i32; // unknown is last in canonical order
}

/// One window's scores per slot and where each came from.
struct Column {
    score: Vec<f64>,
    prev: Vec<i32>,
}

fn score_at(col: &[f64], slot: usize) -> f64 {
    col.get(slot).copied().unwrap_or(f64::NEG_INFINITY)
}

fn prev_at(col: &[i32], slot: usize) -> i32 {
    col.get(slot).copied().unwrap_or(-1)
}

/// Reusable buffers of one column's computation, sized to the slots.
#[derive(Default)]
struct Scratch {
    group_gen: Vec<i32>,
    generation: i32,
    group_slot1: Vec<i32>,
    group_value1: Vec<f64>,
    group_slot2: Vec<i32>,
    group_value2: Vec<f64>,
    unpen_value: f64,
    pen_value: f64,
    obs_gen: Vec<i32>,
    obs_gen_counter: i32,
    obs_p: Vec<f64>,
    obs_score: Vec<f64>,
}

impl Scratch {
    fn new(slot_count: usize) -> Scratch {
        Scratch {
            group_gen: vec![0; slot_count],
            group_slot1: vec![0; slot_count],
            group_value1: vec![0.0; slot_count],
            group_slot2: vec![0; slot_count],
            group_value2: vec![0.0; slot_count],
            obs_gen: vec![0; slot_count],
            obs_p: vec![0.0; slot_count],
            obs_score: vec![0.0; slot_count],
            ..Default::default()
        }
    }
}

/// The window's observations as (slot, probability, score) of the tunes in the space.
fn obs_entries_for_window(space: &SlotSpace, timeline: &Timeline, t: usize) -> Vec<(usize, f64, f64)> {
    let mut out = Vec::new();
    for c in &timeline.windows[t].candidates {
        let Some(&slot) = space.slot_of.get(&c.tune_id) else { continue };
        if Some(slot) == space.unknown_slot {
            continue;
        }
        let p = c.score;
        if p != 0.0 {
            out.push((slot, p, observation_score(p)));
        }
    }
    out
}

/// The previous column's best predecessors, found once for all slots.
struct PrevRowIndex<'a> {
    prev_slot: &'a [i32],
    top1_slot: i32,
    top1_value: f64,
    top2_slot: i32,
    top2_value: f64,
    best_to_unknown_slot: i32,
    best_to_unknown_value: f64,
}

fn index_prev_row<'a>(tune_slots: &[usize], score: &[f64], prev_slot: &'a [i32], scratch: &mut Scratch) -> PrevRowIndex<'a> {
    let (mut top1_slot, mut top1_value) = (-1i32, 0.0f64);
    let (mut top2_slot, mut top2_value) = (-1i32, 0.0f64);
    let (mut best_to_unknown_slot, mut best_to_unknown_value) = (-1i32, 0.0f64);
    scratch.generation += 1;
    let gen = scratch.generation;
    for &slot in tune_slots {
        let raw = score_at(score, slot);
        let unpen_value = raw - TUNE_CHANGE_PENALTY;
        if top1_slot == -1 || unpen_value > top1_value {
            top2_slot = top1_slot;
            top2_value = top1_value;
            top1_slot = slot as i32;
            top1_value = unpen_value;
        } else if top2_slot == -1 || unpen_value > top2_value {
            top2_slot = slot as i32;
            top2_value = unpen_value;
        }
        let to_unknown_value = raw - TUNE_TO_UNKNOWN_PENALTY;
        if best_to_unknown_slot == -1 || to_unknown_value > best_to_unknown_value {
            best_to_unknown_slot = slot as i32;
            best_to_unknown_value = to_unknown_value;
        }
        let g = prev_at(prev_slot, slot);
        if g == -1 {
            continue; // t == 1: no predecessor history yet, contributes to no group
        }
        let g = g as usize;
        let pen_value = raw - TUNE_CHANGE_PENALTY - RAPID_CHANGE_PENALTY;
        if scratch.group_gen[g] != gen {
            scratch.group_gen[g] = gen;
            scratch.group_slot1[g] = slot as i32;
            scratch.group_value1[g] = pen_value;
            scratch.group_slot2[g] = -1;
        } else if pen_value > scratch.group_value1[g] {
            scratch.group_slot2[g] = scratch.group_slot1[g];
            scratch.group_value2[g] = scratch.group_value1[g];
            scratch.group_slot1[g] = slot as i32;
            scratch.group_value1[g] = pen_value;
        } else if scratch.group_slot2[g] == -1 || pen_value > scratch.group_value2[g] {
            scratch.group_slot2[g] = slot as i32;
            scratch.group_value2[g] = pen_value;
        }
    }
    PrevRowIndex { prev_slot, top1_slot, top1_value, top2_slot, top2_value, best_to_unknown_slot, best_to_unknown_value }
}

/// The best tune to come from into `cur_slot` at the plain change penalty, one that did not itself come from
/// `cur_slot` (a bounce back costs more).
fn best_unpenalized_excluding(cur_slot: usize, idx: &PrevRowIndex, tune_slots: &[usize], score: &[f64], scratch: &mut Scratch) -> i32 {
    let cur = cur_slot as i32;
    if idx.top1_slot != -1 && idx.top1_slot != cur && prev_at(idx.prev_slot, idx.top1_slot as usize) != cur {
        scratch.unpen_value = idx.top1_value;
        return idx.top1_slot;
    }
    if idx.top2_slot != -1 && idx.top2_slot != cur && prev_at(idx.prev_slot, idx.top2_slot as usize) != cur {
        scratch.unpen_value = idx.top2_value;
        return idx.top2_slot;
    }
    let (mut best_slot, mut best_value) = (-1i32, 0.0f64);
    for &p in tune_slots {
        if p == cur_slot {
            continue;
        }
        if prev_at(idx.prev_slot, p) == cur {
            continue;
        }
        let v = score_at(score, p) - TUNE_CHANGE_PENALTY;
        if best_slot == -1 || v > best_value {
            best_slot = p as i32;
            best_value = v;
        }
    }
    scratch.unpen_value = best_value;
    best_slot
}

/// The best tune to come from into `cur_slot` having itself come from `cur_slot` (a bounce back), at the
/// rapid-change penalty.
fn best_penalized_for(cur_slot: usize, scratch: &mut Scratch) -> i32 {
    if scratch.group_gen[cur_slot] != scratch.generation {
        return -1;
    }
    let s1 = scratch.group_slot1[cur_slot];
    if s1 == -1 {
        return -1;
    }
    if s1 != cur_slot as i32 {
        scratch.pen_value = scratch.group_value1[cur_slot];
        return s1;
    }
    let s2 = scratch.group_slot2[cur_slot];
    if s2 == -1 || s2 == cur_slot as i32 {
        return -1;
    }
    scratch.pen_value = scratch.group_value2[cur_slot];
    s2
}

#[allow(clippy::too_many_arguments)]
fn compute_column(
    space: &SlotSpace,
    scratch: &mut Scratch,
    obs_entries: &[(usize, f64, f64)],
    floor_score: f64,
    t: usize,
    eps_score: f64,
    prev: Option<&Column>,
) -> Column {
    let slot_count = space.names.len();
    let unknown_slot = space.unknown_slot.expect("the space has its unknown slot");
    scratch.obs_gen_counter += 1;
    let og = scratch.obs_gen_counter;
    for &(slot, p, s) in obs_entries {
        scratch.obs_gen[slot] = og;
        scratch.obs_p[slot] = p;
        scratch.obs_score[slot] = s;
    }
    let mut score = vec![0f64; slot_count];
    let mut prev_out = vec![0i32; slot_count];
    let admitted = |slot: usize| space.admit_at[slot] <= t as i64;
    let Some(prev) = prev else {
        for &slot in &space.tune_slots {
            let hit = admitted(slot) && scratch.obs_gen[slot] == og;
            score[slot] = if hit {
                scratch.obs_score[slot]
            } else if admitted(slot) {
                floor_score
            } else {
                eps_score
            };
            prev_out[slot] = -1;
        }
        score[unknown_slot] = observation_score(UNKNOWN_OBSERVATION_PROBABILITY);
        prev_out[unknown_slot] = -1;
        return Column { score, prev: prev_out };
    };
    let idx = index_prev_row(&space.tune_slots, &prev.score, &prev.prev, scratch);
    let unknown_score_prev = score_at(&prev.score, unknown_slot);
    let unknown_rank = space.rank[unknown_slot];
    for (ci, &cur_slot) in space.tune_slots.iter().enumerate() {
        // staying on the same tune
        let mut best_value = score_at(&prev.score, cur_slot) - SAME_TUNE_TRANSITION_COST;
        let mut best_slot = cur_slot as i32;
        let mut best_rank = ci as i32; // a tune's canonical rank IS its position in tune_slots
                                       // coming from unknown
        let unknown_value = unknown_score_prev - UNKNOWN_TO_TUNE_PENALTY;
        if unknown_value > best_value || (unknown_value == best_value && unknown_rank < best_rank) {
            best_value = unknown_value;
            best_slot = unknown_slot as i32;
            best_rank = unknown_rank;
        }
        // changing tune
        let unpen_slot = best_unpenalized_excluding(cur_slot, &idx, &space.tune_slots, &prev.score, scratch);
        if unpen_slot != -1 {
            let (v, r) = (scratch.unpen_value, space.rank[unpen_slot as usize]);
            if v > best_value || (v == best_value && r < best_rank) {
                best_value = v;
                best_slot = unpen_slot;
                best_rank = r;
            }
        }
        // changing tune right back
        let pen_slot = best_penalized_for(cur_slot, scratch);
        if pen_slot != -1 {
            let (v, r) = (scratch.pen_value, space.rank[pen_slot as usize]);
            if v > best_value || (v == best_value && r < best_rank) {
                best_value = v;
                best_slot = pen_slot;
                best_rank = r;
            }
        }
        let _ = best_rank;
        let hit = admitted(cur_slot) && scratch.obs_gen[cur_slot] == og;
        let s = if hit {
            scratch.obs_score[cur_slot]
        } else if admitted(cur_slot) {
            floor_score
        } else {
            eps_score
        };
        score[cur_slot] = s + best_value;
        prev_out[cur_slot] = best_slot;
    }
    {
        let mut best_value = unknown_score_prev - UNKNOWN_STAY_PENALTY;
        let mut best_slot = unknown_slot as i32;
        let best_rank = unknown_rank;
        if idx.best_to_unknown_slot != -1 {
            let (v, r) = (idx.best_to_unknown_value, space.rank[idx.best_to_unknown_slot as usize]);
            if v > best_value || (v == best_value && r < best_rank) {
                best_value = v;
                best_slot = idx.best_to_unknown_slot;
            }
        }
        score[unknown_slot] = observation_score(UNKNOWN_OBSERVATION_PROBABILITY) + best_value;
        prev_out[unknown_slot] = best_slot;
    }
    Column { score, prev: prev_out }
}

/// How far back every state's best path is the same: windows up to that index can never change. `bound`: the
/// index already known to be frozen (-1: none), which ends the search early.
fn convergence_from_slots(columns: &[Column], slot_count: usize, t_len: usize, bound: i64) -> i64 {
    if t_len == 0 {
        return -1;
    }
    if slot_count <= 1 {
        return t_len as i64 - 1;
    }
    let mut pointer: Vec<i32> = (0..slot_count as i32).collect();
    let mut next = vec![0i32; slot_count];
    for t in (1..t_len).rev() {
        let prev_col = &columns[t].prev;
        let first = pointer[0];
        let mut p0 = prev_at(prev_col, first as usize);
        if p0 == -1 {
            p0 = first;
        }
        next[0] = p0;
        let mut all_same = true;
        for s in 1..slot_count {
            let cur = pointer[s];
            let mut p = prev_at(prev_col, cur as usize);
            if p == -1 {
                p = cur;
            }
            next[s] = p;
            if p != p0 {
                all_same = false;
            }
        }
        std::mem::swap(&mut pointer, &mut next);
        if all_same {
            return t as i64 - 1;
        }
        if bound >= 0 && t as i64 - 1 <= bound {
            return bound;
        }
    }
    -1
}

fn build_result_from_slots(t_len: usize, space: &SlotSpace, columns: &[Column], timeline: &Timeline, converged: i64) -> ViterbiResult {
    let unknown_slot = space.unknown_slot.expect("the space has its unknown slot");
    let last_score = &columns[t_len - 1].score;
    let mut best_slot = usize::MAX;
    let mut best_final = f64::NEG_INFINITY;
    for &slot in &space.tune_slots {
        let sc = score_at(last_score, slot);
        if sc > best_final {
            best_final = sc;
            best_slot = slot;
        }
    }
    if score_at(last_score, unknown_slot) > best_final {
        best_slot = unknown_slot;
    }
    if best_slot == usize::MAX {
        best_slot = unknown_slot;
    }
    let mut slot_path = vec![0usize; t_len];
    slot_path[t_len - 1] = best_slot;
    for t in (1..t_len).rev() {
        let p = prev_at(&columns[t].prev, slot_path[t]);
        slot_path[t - 1] = if p < 0 { unknown_slot } else { p as usize };
    }
    let path: Vec<&str> = slot_path.iter().map(|s| space.names[*s].as_str()).collect();
    ViterbiResult { segments: extract_segments(&path, timeline), converged_through_index: converged }
}

/// The Viterbi decode kept between windows.
#[derive(Default)]
pub struct StreamingViterbiDecoder {
    columns: Vec<Column>,
    space: SlotSpace,
    scratch: Scratch,
    frozen_through: i64,
}

impl StreamingViterbiDecoder {
    pub fn new() -> Self {
        StreamingViterbiDecoder { frozen_through: -1, ..Default::default() }
    }

    /// Decodes the timeline, computing only the windows that arrived since the last call.
    pub fn extend(&mut self, timeline: &Timeline) -> ViterbiResult {
        let t_len = timeline.windows.len();
        if t_len == 0 {
            return ViterbiResult { segments: Vec::new(), converged_through_index: -1 };
        }
        sync_slot_space(&mut self.space, timeline);
        if self.scratch.group_gen.len() != self.space.names.len() {
            self.scratch = Scratch::new(self.space.names.len());
        }
        let floor_score = observation_score(0.0);
        let eps_score = pre_admission_score();
        for t in self.columns.len()..t_len {
            let entries = obs_entries_for_window(&self.space, timeline, t);
            let col = compute_column(&self.space, &mut self.scratch, &entries, floor_score, t, eps_score, self.columns.last());
            self.columns.push(col);
        }
        self.frozen_through = convergence_from_slots(&self.columns, self.space.names.len(), t_len, self.frozen_through);
        build_result_from_slots(t_len, &self.space, &self.columns, timeline, self.frozen_through)
    }
}

#[cfg(test)]
mod tests {
    use super::super::timeline::TimelineBuilder;
    use super::*;
    use crate::query::Candidate;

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

    /// Decodes windows fed one at a time, as the segmenter does.
    fn decode(windows: &[Vec<Candidate>]) -> ViterbiResult {
        let mut b = TimelineBuilder::default();
        let mut d = StreamingViterbiDecoder::new();
        let mut last = None;
        for (i, w) in windows.iter().enumerate() {
            b.push(i as f64 * 5.0, i as f64 * 5.0 + 10.0, w);
            last = Some(d.extend(&b.timeline));
        }
        last.expect("a window")
    }

    #[test]
    fn a_tune_heard_in_many_windows_is_one_segment() {
        let w = vec![cand("1", 0.7), cand("2", 0.3)];
        let result = decode(&vec![w; 6]);
        assert_eq!(result.segments.len(), 1);
        assert_eq!(result.segments[0].tune_id, "1");
        assert_eq!(result.segments[0].window_count, 6);
        assert_eq!(result.segments[0].start_time, 0.0);
        assert_eq!(result.segments[0].end_time, 35.0);
    }

    #[test]
    fn silence_between_two_tunes_is_unknown() {
        let a = vec![cand("1", 0.7)];
        let none: Vec<Candidate> = vec![];
        let b = vec![cand("2", 0.7)];
        let mut windows = vec![a; 5];
        windows.extend(vec![none; 5]);
        windows.extend(vec![b; 5]);
        let result = decode(&windows);
        let names: Vec<&str> = result.segments.iter().map(|s| s.tune_id.as_str()).collect();
        assert_eq!(names, vec!["1", UNKNOWN_STATE, "2"]);
    }

    #[test]
    fn nothing_heard_is_one_unknown_segment() {
        let none: Vec<Candidate> = vec![];
        let result = decode(&vec![none; 4]);
        assert_eq!(result.segments.len(), 1);
        assert!(result.segments[0].is_unknown());
    }

    #[test]
    fn two_stretches_of_a_tune_close_together_are_merged() {
        let timeline_windows: Vec<Vec<Candidate>> = (0..8).map(|i| if i == 4 { vec![] } else { vec![cand("1", 0.7)] }).collect();
        let mut b = TimelineBuilder::default();
        for (i, w) in timeline_windows.iter().enumerate() {
            b.push(i as f64 * 5.0, i as f64 * 5.0 + 10.0, w);
        }
        let seg = |first: usize, count: usize| Segment {
            tune_id: "1".into(),
            display_name: "Tune 1".into(),
            setting_id: "s1".into(),
            start_time: 0.0,
            end_time: 0.0,
            first_window_index: first,
            confidence: 0.0,
            window_count: count,
        };
        let unknown = seg(4, 1).as_unknown();
        let merged = merge_nearby_same_tune(vec![seg(0, 4), unknown, seg(5, 3)], &b.timeline, 10);
        assert_eq!(merged.len(), 1);
        assert_eq!(merged[0].window_count, 8);
    }
}
