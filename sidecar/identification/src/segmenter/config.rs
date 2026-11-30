//! The detection settings (`detectionTemporalConfig.ts`'s `DETECTION_TEMPORAL_CONFIG`), measured on Cadence's
//! annotated sessions.

/// A tune must have scored at least this in a window to take part in the decode.
pub const MIN_CANDIDATE_PROBABILITY: f64 = 0.35;
pub const EPSILON: f64 = 0.000001;
pub const UNKNOWN_OBSERVATION_PROBABILITY: f64 = 0.35;
/// A tune absent from a window scores as this share of the unknown state's probability.
pub const ABSENT_OBSERVATION_RATIO: f64 = 0.8;
pub const SAME_TUNE_TRANSITION_COST: f64 = 0.0;
pub const TUNE_CHANGE_PENALTY: f64 = 0.65;
pub const UNKNOWN_STAY_PENALTY: f64 = 0.13;
pub const TUNE_TO_UNKNOWN_PENALTY: f64 = 0.325;
pub const UNKNOWN_TO_TUNE_PENALTY: f64 = 0.325;
pub const RAPID_CHANGE_PENALTY: f64 = 2.0;
/// A segment needs this many windows where its tune ranked first.
pub const MIN_SEGMENT_WINDOWS: usize = 2;
/// The last segment must have named its tune clearly once, by this lead over the next tune or by
/// `TAIL_CLEAR_LEAD_OVER_THIRD` over the third.
pub const TAIL_CLEAR_LEAD: f64 = 0.06;
pub const TAIL_CLEAR_LEAD_OVER_THIRD: f64 = 0.15;
/// Two segments of one tune closer than this many windows are one.
pub const SAME_TUNE_MERGE_GAP_WINDOWS: usize = 10;
pub const FLAT_WINDOW_TOP_N: usize = 3;
pub const FLAT_WINDOW_MARGIN_THRESHOLD: f64 = 0.05;
pub const PITCH_SPLIT_LAMBDA: f64 = 0.6;
pub const PITCH_SPLIT_TOLERANCE: f64 = 0.5;
