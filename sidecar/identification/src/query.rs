//! Querying the tune index (`session/recognition/folkfriendQuery.ts`) and the pitch a tune was played at
//! (`playedPitch.ts`): FolkFriend's query engine, one pitch class a quaver, searched in every key against the
//! index folded to pitch classes.

use crate::analysis::js_round;
use folkfriend::index::schema::Setting;
use folkfriend::index::TuneIndex;
use folkfriend::query::{QueryEngine, TranscriptionQueryRecord};
use std::collections::HashMap;
use std::sync::Mutex;

/// A window's candidate: a tune, as its best setting scored.
#[derive(Debug, Clone)]
pub struct Candidate {
    pub tune_id: String,
    pub setting_id: String,
    pub display_name: String,
    pub score: f64,
    /// The pitch the tune was heard at, comparable from window to window (semitones, `PlayedPitch`).
    pub pitch: Option<f64>,
    /// The tune's best score at every other whole pitch it was aligned at: (pitch, score).
    pub other_pitches: Vec<(f64, f64)>,
}

/// The candidates kept of a window's query: the Viterbi detector builds a per-tune score timeline across the
/// whole recording, so it needs more headroom than a single online winner would.
pub const TOP_N_CANDIDATES: usize = 10;
/// FolkFriend hands back at most this many results to its callers (`run_transcription_query`).
const QUERY_RESULTS: usize = 20;

// The tuned search (sessionConfig.ts, with the measurements).
const FF_QUERY_REPASS_SIZE: usize = 4000;
const FF_MIN_QUERY_LENGTH: usize = 20;

/// An engine set up to query as Cadence does: pitch classes, every key. Before its index is loaded: the index is
/// folded as it arrives.
fn configured() -> QueryEngine {
    let mut q = QueryEngine::new();
    q.set_num_repass(FF_QUERY_REPASS_SIZE);
    q.set_min_query_length(FF_MIN_QUERY_LENGTH);
    q.use_pitch_classes();
    q.set_any_key(true);
    q.set_source_order(Vec::new());
    q
}

/// A score as the JavaScript engine saw it: FolkFriend built its JSON from the single-precision number widened
/// to a double.
fn as_js_number(x: f32) -> f64 {
    f64::from(x)
}

/// `TRAILING_ARTICLE` of `tuneDisplayName.ts`: "Mossy Banks, The" is shown "The Mossy Banks".
pub fn normalize_display_name(name: &str) -> String {
    if let Some((head, article)) = name.rsplit_once(',') {
        let article = article.trim_start();
        let lower = article.to_ascii_lowercase();
        if !head.is_empty() && matches!(lower.as_str(), "the" | "a" | "an") {
            return format!("{article} {head}");
        }
    }
    name.to_string()
}

/// Wrapped to (-6, 6] semitones.
pub fn wrap_semitones(x: f64) -> f64 {
    let y = ((x % 12.0) + 12.0) % 12.0;
    if y > 6.0 {
        y - 12.0
    } else {
        y
    }
}

fn round_to(x: f64, digits: i32) -> f64 {
    let f = 10f64.powi(digits);
    js_round(x * f) / f
}

// FolkFriend's contour alphabet (`ff_config::CONTOUR_TO_QUERY_CHAR`): one letter per semitone from MIDI 48; the
// index folded to pitch classes uses 'a'..'l'.
const CONTOUR_CHARS: &str = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUV";

/// Note 3-grams (pitch classes, repeated notes merged) of a contour, as codes.
fn grams(contour: &str) -> Vec<usize> {
    let mut notes: Vec<usize> = Vec::new();
    for ch in contour.chars() {
        if let Some(k) = CONTOUR_CHARS.find(ch) {
            if notes.last() != Some(&(k % 12)) {
                notes.push(k % 12);
            }
        }
    }
    notes.windows(3).map(|w| w[0] * 144 + w[1] * 12 + w[2]).collect()
}

/// How many semitones setting `a` is written above setting `b` (-5..6): the shift that makes most of a's note
/// 3-grams appear among b's. Ties keep the smaller shift upwards (0 first).
pub fn setting_offset(a: &str, b: &str) -> i32 {
    let ga = grams(a);
    let gb: std::collections::HashSet<usize> = grams(b).into_iter().collect();
    let (mut best, mut best_hits) = (0usize, -1i64);
    for d in 0..12usize {
        let mut hits = 0i64;
        for x in &ga {
            let p0 = (x / 144 + 12 - d) % 12;
            let p1 = (x / 12 % 12 + 12 - d) % 12;
            let p2 = (x % 12 + 12 - d) % 12;
            if gb.contains(&(p0 * 144 + p1 * 12 + p2)) {
                hits += 1;
            }
        }
        if hits > best_hits {
            best = d;
            best_hits = hits;
        }
    }
    if best > 6 {
        best as i32 - 12
    } else {
        best as i32
    }
}

/// What the played pitch reads of the loaded index.
struct Ctx<'a> {
    index: &'a TuneIndex,
    by_tune: &'a HashMap<String, Vec<String>>,
}

struct TuneSettings {
    main: String,
    contours: Vec<(String, String)>,
}

/// Per-index cache of the tunes' main settings and of setting offsets.
#[derive(Default)]
struct PlayedPitch {
    tunes: HashMap<String, Option<TuneSettings>>,
    offsets: HashMap<(String, String), Option<i32>>,
}

impl PlayedPitch {
    fn tune<'a>(&'a mut self, cx: &Ctx, tune_id: &str) -> Option<&'a TuneSettings> {
        if !self.tunes.contains_key(tune_id) {
            let list = settings_of(cx, tune_id);
            let entry = if list.is_empty() {
                None
            } else {
                // the setting whose id is the tune's (TheSession's first), else the oldest
                let number = |s: &str| s.parse::<f64>().unwrap_or(f64::NAN);
                let mut main = list[0].0.clone();
                for (id, _) in &list {
                    if main == tune_id {
                        break;
                    }
                    if id == tune_id || number(id) < number(&main) {
                        main = id.clone();
                    }
                }
                Some(TuneSettings { main, contours: list })
            };
            self.tunes.insert(tune_id.to_string(), entry);
        }
        self.tunes[tune_id].as_ref()
    }

    /// Semitones `setting_id` is written above its tune's main setting, None when the index does not know the
    /// tune or the setting.
    fn offset(&mut self, cx: &Ctx, tune_id: &str, setting_id: &str) -> Option<i32> {
        let key = (tune_id.to_string(), setting_id.to_string());
        if let Some(known) = self.offsets.get(&key) {
            return *known;
        }
        let v = self.tune(cx, tune_id).and_then(|t| {
            let contour = |id: &str| t.contours.iter().find(|(s, _)| s == id).map(|(_, c)| c.as_str());
            let c = contour(setting_id)?;
            let m = contour(&t.main)?;
            Some(if setting_id == t.main { 0 } else { setting_offset(c, m) })
        });
        self.offsets.insert(key, v);
        v
    }

    /// Writes `pitch` and `other_pitches` on a candidate made from `raw`, the window's tuning being `tuning`
    /// semitones off A = 440. Leaves it untouched when either is unknown.
    fn annotate(&mut self, cx: &Ctx, c: &mut Candidate, raw: &TranscriptionQueryRecord, tuning: f64) {
        if !tuning.is_finite() {
            return;
        }
        let tune_id = raw.setting.tune_id.as_str();
        let Some(own) = self.offset(cx, tune_id, &raw.setting_id) else { return };
        let own_key = (own + raw.transpose as i32).rem_euclid(12);
        c.pitch = Some(round_to(wrap_semitones(own_key as f64 + tuning), 3));
        // the tune's best score at every other whole pitch it was aligned at, in the order they were met
        let mut best: Vec<(i32, f64)> = Vec::new();
        for (sid, r, score) in &raw.other_keys {
            let Some(d) = self.offset(cx, tune_id, sid) else { continue };
            let k = (d + *r as i32).rem_euclid(12);
            let score = as_js_number(*score);
            if k == own_key {
                continue;
            }
            match best.iter_mut().find(|(bk, _)| *bk == k) {
                Some(entry) => {
                    if score > entry.1 {
                        entry.1 = score;
                    }
                }
                None => {
                    if score > 0.0 {
                        best.push((k, score));
                    }
                }
            }
        }
        if !best.is_empty() {
            c.other_pitches = best.iter().map(|(k, s)| (round_to(wrap_semitones(*k as f64 + tuning), 3), round_to(*s, 4))).collect();
        }
    }
}

/// A tune's settings as (settingId, contour), in the engine's order for that tune.
fn settings_of(cx: &Ctx, tune_id: &str) -> Vec<(String, String)> {
    cx.by_tune
        .get(tune_id)
        .map(|ids| ids.iter().map(|id| (id.clone(), cx.index.settings[id].contour.clone())).collect())
        .unwrap_or_default()
}

/// The loaded index, asked for windows' candidates.
pub struct TuneQuery {
    engine: QueryEngine,
    /// tune id -> its setting ids, as the engine lists them (the index of the engine is not public).
    by_tune: HashMap<String, Vec<String>>,
    played: Mutex<PlayedPitch>,
}

impl TuneQuery {
    /// An engine over `index`, folded to pitch classes.
    pub fn new(index: TuneIndex) -> TuneQuery {
        let mut by_tune: HashMap<String, Vec<String>> = HashMap::new();
        for (id, s) in &index.settings {
            by_tune.entry(s.tune_id.clone()).or_default().push(id.clone());
        }
        // numeric ids in numeric order, any other after them, by string (QueryEngine::use_tune_index)
        for ids in by_tune.values_mut() {
            ids.sort_by(|a, b| match (a.parse::<i64>(), b.parse::<i64>()) {
                (Ok(x), Ok(y)) => x.cmp(&y),
                (Ok(_), Err(_)) => std::cmp::Ordering::Less,
                (Err(_), Ok(_)) => std::cmp::Ordering::Greater,
                (Err(_), Err(_)) => a.cmp(b),
            });
        }
        let mut engine = configured();
        engine.use_tune_index(index);
        TuneQuery { engine, by_tune, played: Mutex::new(PlayedPitch::default()) }
    }

    fn index(&self) -> &TuneIndex {
        self.engine.tune_index.as_ref().expect("an index is loaded")
    }

    fn candidates(&self, raw: &[TranscriptionQueryRecord], tuning: f64) -> Vec<Candidate> {
        let mut played = self.played.lock().unwrap_or_else(|e| e.into_inner());
        let cx = Ctx { index: self.index(), by_tune: &self.by_tune };
        raw.iter()
            .map(|r| {
                let mut c = Candidate {
                    tune_id: r.setting.tune_id.clone(),
                    setting_id: r.setting_id.clone(),
                    display_name: normalize_display_name(&r.display_name),
                    score: as_js_number(r.score),
                    pitch: None,
                    other_pitches: Vec::new(),
                };
                played.annotate(&cx, &mut c, r, tuning);
                c
            })
            .collect()
    }

    /// Query the tune index with a contour; empty when the query errors out.
    pub fn query(&self, contour: &str, tuning: f64) -> Vec<Candidate> {
        let Ok(mut raw) = self.engine.run_contour_query(&contour.to_string()) else { return Vec::new() };
        raw.truncate(QUERY_RESULTS);
        // cut before mapping: the played pitch reads the engine's settings of each tune
        raw.truncate(TOP_N_CANDIDATES);
        self.candidates(&raw, tuning)
    }

    /// `contour` queried against an index of these tunes alone (their settings and names read back from the loaded
    /// index, already folded to pitch classes), one candidate a tune. A few settings load in a few milliseconds.
    pub fn shortlist(&self, contour: &str, tune_ids: &[String], tuning: f64) -> Vec<Candidate> {
        let index = self.index();
        let mut settings: HashMap<String, Setting> = HashMap::new();
        let mut aliases: HashMap<String, Vec<String>> = HashMap::new();
        for t in tune_ids {
            let Some(ids) = self.by_tune.get(t) else { continue };
            for id in ids {
                settings.insert(id.clone(), index.settings[id].clone());
            }
            let names = index.aliases.get(t).filter(|n| !n.is_empty()).cloned().unwrap_or_else(|| vec![t.clone()]);
            aliases.insert(t.clone(), names);
        }
        if settings.is_empty() {
            return Vec::new();
        }
        let mut mini = configured();
        mini.use_tune_index(TuneIndex { settings, aliases, grams: Default::default() });
        let Ok(mut raw) = mini.run_contour_query(&contour.to_string()) else { return Vec::new() };
        raw.truncate(QUERY_RESULTS);
        let mut seen = std::collections::HashSet::new();
        raw.retain(|r| seen.insert(r.setting.tune_id.clone()));
        self.candidates(&raw, tuning)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_trailing_article_moves_to_the_front() {
        assert_eq!(normalize_display_name("Mossy Banks, The"), "The Mossy Banks");
        assert_eq!(normalize_display_name("Kesh, the"), "the Kesh");
        assert_eq!(normalize_display_name("Foxhunters, An"), "An Foxhunters");
        assert_eq!(normalize_display_name("Banish Misfortune"), "Banish Misfortune");
        assert_eq!(normalize_display_name("Paddy, Thomas"), "Paddy, Thomas");
    }

    #[test]
    fn semitones_wrap_to_half_an_octave() {
        assert_eq!(wrap_semitones(7.0), -5.0);
        assert_eq!(wrap_semitones(-7.0), 5.0);
        assert_eq!(wrap_semitones(6.0), 6.0);
        assert_eq!(wrap_semitones(0.25), 0.25);
    }

    #[test]
    fn a_setting_a_fourth_up_is_offset_by_five() {
        // the same melody a, c, e, g, a, c ... five semitones up
        let low = "abcdefghabcdefghabcdefgh";
        let up: String = low.chars().map(|c| (b'a' + (c as u8 - b'a' + 5) % 12) as char).collect();
        assert_eq!(setting_offset(&up, low), 5);
        assert_eq!(setting_offset(low, low), 0);
    }

    #[test]
    fn scores_read_back_as_the_javascript_engine_did() {
        assert_eq!(as_js_number(0.48039216), 0.4803921580314636);
    }

    #[test]
    fn rounding_halves_go_up() {
        assert_eq!(round_to(0.0005, 3), 0.001);
        assert_eq!(round_to(1.23456, 4), 1.2346);
    }
}
